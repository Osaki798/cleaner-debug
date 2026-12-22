package ru.cleaner.app.data

import android.os.Environment
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.CancellationException

private const val LARGE_FILE_BYTES = 100L * 1024 * 1024
private const val LARGE_FILES_LIMIT = 50
private const val HASH_PROGRESS_STEP = 25
private const val HASH_BUFFER_BYTES = 64 * 1024
private const val FINGERPRINT_BUFFER_BYTES = 16 * 1024
private const val SCAN_PROGRESS_STEP = 256
private const val THUMBNAILS_DIR = ".thumbnails"
private const val ANDROID_DIR = "Android"
private const val INSTALLER_EXTENSION = "apk"
private val SYSTEM_SOUND_DIRS = setOf("Alarms", "Notifications", "Ringtones")
private val TEMP_EXTENSIONS = setOf("tmp", "temp", "crdownload", "part")

data class StoredFile(val file: File, val size: Long)

data class FileGroup(val files: List<StoredFile>) {
    val reclaimableBytes: Long = files.first().size * (files.size - 1)
}

enum class JunkKind(val title: String) {
    TEMP_FILE("Временный файл"),
    THUMBNAILS("Кэш миниатюр"),
    EMPTY_FOLDER("Пустая папка"),
    INSTALLER("Установочный APK"),
}

data class JunkItem(val file: File, val size: Long, val kind: JunkKind)

data class StorageScan(
    val scannedFiles: Int,
    val totalBytes: Long,
    val duplicateGroups: List<FileGroup>,
    val largeFiles: List<StoredFile>,
    val junk: List<JunkItem>,
    val unreadableFolders: Int,
)

/**
 * Works only inside the shared user storage. The Android folder (app data, OBB, media sandboxes)
 * and system sound folders are never listed or deleted, and folders are removed only when they
 * are empty or are the regenerable thumbnail cache.
 */
class StorageCleaner {

    private val root: File = Environment.getExternalStorageDirectory()

    fun scan(
        onProgress: (String) -> Unit,
        checkCancelled: () -> Unit = {},
    ): StorageScan {
        val files = mutableListOf<StoredFile>()
        val junk = mutableListOf<JunkItem>()
        var unreadable = 0
        var nextProgressFileCount = SCAN_PROGRESS_STEP
        val pending = ArrayDeque<File>().apply { add(root) }
        onProgress("Читаю папки")

        while (pending.isNotEmpty()) {
            checkCancelled()
            val directory = pending.removeLast()
            val children = directory.listFiles()
            if (children == null) {
                unreadable++
                continue
            }
            if (children.isEmpty() && directory != root) {
                junk += JunkItem(directory, 0L, JunkKind.EMPTY_FOLDER)
            }
            children.forEachIndexed { index, child ->
                if (index % 64 == 0) checkCancelled()
                if (child.isSymlink() || isProtectedFolder(child)) return@forEachIndexed
                when {
                    child.isDirectory && child.name == THUMBNAILS_DIR ->
                        junk += JunkItem(child, child.totalSize(), JunkKind.THUMBNAILS)
                    child.isDirectory -> pending.add(child)
                    child.isFile -> {
                        val stored = StoredFile(child, child.length())
                        files += stored
                        when (child.extension.lowercase()) {
                            in TEMP_EXTENSIONS -> junk += JunkItem(child, stored.size, JunkKind.TEMP_FILE)
                            INSTALLER_EXTENSION -> junk += JunkItem(child, stored.size, JunkKind.INSTALLER)
                        }
                        if (files.size >= nextProgressFileCount) {
                            onProgress("Просмотрено файлов: ${files.size}")
                            nextProgressFileCount += SCAN_PROGRESS_STEP
                        }
                    }
                }
            }
        }

        onProgress("Сверяю быстрые признаки файлов")
        return StorageScan(
            scannedFiles = files.size,
            totalBytes = files.sumOf { it.size },
            duplicateGroups = findDuplicates(files, onProgress, checkCancelled),
            largeFiles = files
                .filter { it.size >= LARGE_FILE_BYTES }
                .sortedByDescending { it.size }
                .take(LARGE_FILES_LIMIT),
            junk = junk.sortedByDescending { it.size },
            unreadableFolders = unreadable,
        )
    }

    fun delete(paths: Collection<String>): Int = paths.count { path -> deleteIfAllowed(File(path)) }

    private fun deleteIfAllowed(target: File): Boolean {
        if (!target.exists() || target.isSymlink() || !isInsideUserStorage(target)) return false
        return when {
            target.isFile -> target.delete()
            target.name == THUMBNAILS_DIR -> target.removeCacheTree()
            target.isDirectory && target.listFiles()?.isEmpty() == true -> target.delete()
            else -> false
        }
    }

    private fun isInsideUserStorage(target: File): Boolean {
        if (target.isSymlink()) return false
        val rootPath = root.canonicalPath
        val targetPath = target.canonicalPath
        val prefix = rootPath + File.separator
        if (!targetPath.startsWith(prefix)) return false
        val pathSegments = targetPath.removePrefix(prefix).split(File.separatorChar)
        return pathSegments.isNotEmpty() &&
            pathSegments.none { it.equals(ANDROID_DIR, ignoreCase = true) } &&
            pathSegments.first() !in SYSTEM_SOUND_DIRS
    }

    private fun isProtectedFolder(child: File): Boolean =
        child.isDirectory && (
            child.name.equals(ANDROID_DIR, ignoreCase = true) ||
                child.parentFile?.absolutePath == root.absolutePath && child.name in SYSTEM_SOUND_DIRS
            )

    private fun findDuplicates(
        files: List<StoredFile>,
        onProgress: (String) -> Unit,
        checkCancelled: () -> Unit,
    ): List<FileGroup> {
        val candidates = files
            .filter { it.size > 0 }
            .groupBy { it.size }
            .values
            .filter { it.size > 1 }
            .flatten()

        val fingerprintGroups = HashMap<String, MutableList<StoredFile>>()
        candidates.forEachIndexed { index, stored ->
            if (index % HASH_PROGRESS_STEP == 0) {
                onProgress("Сравниваю части файлов: ${index + 1} из ${candidates.size}")
            }
            checkCancelled()
            val fingerprint = stored.file.edgeFingerprint(checkCancelled) ?: return@forEachIndexed
            fingerprintGroups.getOrPut("${stored.size}:$fingerprint") { mutableListOf() }.add(stored)
        }

        val fullHashCandidates = fingerprintGroups.values.filter { it.size > 1 }.flatten()
        val byHash = HashMap<String, MutableList<StoredFile>>()
        fullHashCandidates.forEachIndexed { index, stored ->
            if (index % HASH_PROGRESS_STEP == 0) {
                onProgress("Проверяю совпавшие файлы: ${index + 1} из ${fullHashCandidates.size}")
            }
            checkCancelled()
            val hash = stored.file.sha256(checkCancelled) ?: return@forEachIndexed
            byHash.getOrPut(hash) { mutableListOf() }.add(stored)
        }

        return byHash.values
            .filter { it.size > 1 }
            .map { copies -> FileGroup(copies.sortedBy { it.file.absolutePath }) }
            .sortedByDescending { it.reclaimableBytes }
    }
}

private fun File.isSymlink(): Boolean = runCatching {
    val resolvedParent = parentFile?.canonicalFile ?: return false
    canonicalFile != File(resolvedParent, name)
}.getOrDefault(true)

private fun File.removeCacheTree(): Boolean {
    val prefix = canonicalPath + File.separator
    var complete = true
    walkBottomUp().forEach { entry ->
        if (entry == this) return@forEach
        val insideCache = entry.canonicalPath.startsWith(prefix) &&
            !entry.isSymlink() &&
            !entry.isAndroidPath()
        if (!insideCache || !entry.delete()) complete = false
    }
    return complete && delete()
}

private fun File.totalSize(): Long = walkTopDown()
    .onEnter { entry -> !entry.isAndroidPath() }
    .filter { it.isFile && !it.isSymlink() }
    .sumOf { it.length() }

private fun File.isAndroidPath(): Boolean = runCatching {
    canonicalPath.split(File.separatorChar).any { it.equals(ANDROID_DIR, ignoreCase = true) }
}.getOrDefault(true)

private fun File.edgeFingerprint(checkCancelled: () -> Unit): String? = try {
    val length = length()
    val sampleSize = minOf(FINGERPRINT_BUFFER_BYTES.toLong(), (length + 1) / 2).toInt()
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(sampleSize)
    RandomAccessFile(this, "r").use { input ->
        input.readFully(buffer)
        digest.update(buffer)
        if (length > sampleSize) {
            checkCancelled()
            input.seek(length - sampleSize)
            input.readFully(buffer)
            digest.update(buffer)
        }
    }
    digest.digest().joinToString(separator = "") { byte -> "%02x".format(byte) }
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    null
}

private fun File.sha256(checkCancelled: () -> Unit): String? = try {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(HASH_BUFFER_BYTES)
        while (true) {
            checkCancelled()
            val read = input.read(buffer)
            if (read == -1) break
            digest.update(buffer, 0, read)
        }
    }
    digest.digest().joinToString(separator = "") { byte -> "%02x".format(byte) }
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    null
}
