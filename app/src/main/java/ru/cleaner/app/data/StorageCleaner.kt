package ru.cleaner.app.data

import android.os.Environment
import java.io.File
import java.security.MessageDigest

private const val LARGE_FILE_BYTES = 100L * 1024 * 1024
private const val LARGE_FILES_LIMIT = 50
private const val HASH_PROGRESS_STEP = 25
private const val HASH_BUFFER_BYTES = 64 * 1024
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

    fun scan(onProgress: (String) -> Unit): StorageScan {
        val files = mutableListOf<StoredFile>()
        val junk = mutableListOf<JunkItem>()
        var unreadable = 0
        val pending = ArrayDeque<File>().apply { add(root) }
        onProgress("Читаю папки")

        while (pending.isNotEmpty()) {
            val directory = pending.removeLast()
            val children = directory.listFiles()
            if (children == null) {
                unreadable++
                continue
            }
            if (children.isEmpty() && directory != root) {
                junk += JunkItem(directory, 0L, JunkKind.EMPTY_FOLDER)
            }
            for (child in children) {
                if (child.isSymlink() || isProtectedFolder(child)) continue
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
                    }
                }
            }
        }

        onProgress("Ищу одинаковые файлы")
        return StorageScan(
            scannedFiles = files.size,
            totalBytes = files.sumOf { it.size },
            duplicateGroups = findDuplicates(files, onProgress),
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
        if (!target.exists() || !isInsideUserStorage(target)) return false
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
        val topFolder = targetPath.removePrefix(prefix).substringBefore(File.separator)
        return topFolder != ANDROID_DIR && topFolder !in SYSTEM_SOUND_DIRS
    }

    private fun isProtectedFolder(child: File): Boolean =
        child.isDirectory &&
            child.parentFile?.absolutePath == root.absolutePath &&
            (child.name == ANDROID_DIR || child.name in SYSTEM_SOUND_DIRS)

    private fun findDuplicates(files: List<StoredFile>, onProgress: (String) -> Unit): List<FileGroup> {
        val candidates = files
            .filter { it.size > 0 }
            .groupBy { it.size }
            .values
            .filter { it.size > 1 }
            .flatten()

        val byHash = HashMap<String, MutableList<StoredFile>>()
        candidates.forEachIndexed { index, stored ->
            if (index % HASH_PROGRESS_STEP == 0) {
                onProgress("Сверяю содержимое: ${index + 1} из ${candidates.size}")
            }
            val hash = stored.file.sha256() ?: return@forEachIndexed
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
        val insideCache = entry.canonicalPath.startsWith(prefix) && !entry.isSymlink()
        if (!insideCache || !entry.delete()) complete = false
    }
    return complete && delete()
}

private fun File.totalSize(): Long = walkTopDown().filter { it.isFile && !it.isSymlink() }.sumOf { it.length() }

private fun File.sha256(): String? = runCatching {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(HASH_BUFFER_BYTES)
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            digest.update(buffer, 0, read)
        }
    }
    digest.digest().joinToString(separator = "") { byte -> "%02x".format(byte) }
}.getOrNull()
