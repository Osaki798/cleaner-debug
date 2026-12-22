package ru.cleaner.app.viewmodel

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import ru.cleaner.app.data.StorageCleaner
import ru.cleaner.app.data.StorageScan
import ru.cleaner.app.ui.toReadableSize

data class StorageUiState(
    val isBusy: Boolean = false,
    val progress: String? = null,
    val scan: StorageScan? = null,
    val selectedPaths: Set<String> = emptySet(),
    val message: String? = null,
)

class StorageViewModel(application: Application) : AndroidViewModel(application) {

    private val cleaner = StorageCleaner()

    var state by mutableStateOf(StorageUiState())
        private set

    fun scan() = runBusy("Не удалось просмотреть файлы") {
        val scan = rescan()
        val selection = scan.defaultSelection()
        state = state.copy(scan = scan, selectedPaths = selection, message = scan.summary(selection))
    }

    fun toggle(path: String) {
        val selected = state.selectedPaths
        state = state.copy(selectedPaths = if (path in selected) selected - path else selected + path)
    }

    fun selectedBytes(): Long {
        val sizes = state.scan?.sizesByPath().orEmpty()
        return state.selectedPaths.sumOf { sizes[it] ?: 0L }
    }

    fun deleteSelected() = runBusy("Не удалось удалить выбранное") {
        val freed = selectedBytes()
        val paths = state.selectedPaths.toList()
        val deleted = withContext(Dispatchers.IO) { cleaner.delete(paths) }
        val scan = rescan()
        state = state.copy(
            scan = scan,
            selectedPaths = scan.defaultSelection(),
            message = "Удалено объектов: $deleted, освобождено ${freed.toReadableSize()}.",
        )
    }

    private suspend fun rescan(): StorageScan = withContext(Dispatchers.IO) {
        val scanContext = coroutineContext
        var lastProgressUpdateAt = 0L
        cleaner.scan(
            onProgress = { text ->
                val now = SystemClock.elapsedRealtime()
                if (now - lastProgressUpdateAt >= 250L) {
                    lastProgressUpdateAt = now
                    viewModelScope.launch { state = state.copy(progress = text) }
                }
            },
            checkCancelled = { scanContext.ensureActive() },
        )
    }

    private fun runBusy(errorMessage: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            state = state.copy(isBusy = true, message = null)
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                state = state.copy(message = "$errorMessage: ${error.localizedMessage ?: "неизвестная ошибка"}")
            } finally {
                state = state.copy(isBusy = false, progress = null)
            }
        }
    }
}

private fun StorageScan.defaultSelection(): Set<String> = buildSet {
    duplicateGroups.forEach { group ->
        group.files.drop(1).forEach { add(it.file.absolutePath) }
    }
    junk.forEach { add(it.file.absolutePath) }
}

private fun StorageScan.summary(selection: Set<String>): String {
    val sizes = sizesByPath()
    val bytes = selection.sumOf { sizes[it] ?: 0L }
    return "Готово к удалению: ${selection.size} объектов, освободим ${bytes.toReadableSize()}. " +
        "Проверьте список перед удалением."
}

private fun StorageScan.sizesByPath(): Map<String, Long> = buildMap {
    duplicateGroups.forEach { group -> group.files.forEach { put(it.file.absolutePath, it.size) } }
    largeFiles.forEach { put(it.file.absolutePath, it.size) }
    junk.forEach { put(it.file.absolutePath, it.size) }
}
