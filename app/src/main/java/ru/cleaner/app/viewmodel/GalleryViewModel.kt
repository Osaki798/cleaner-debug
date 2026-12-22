package ru.cleaner.app.viewmodel

import android.app.Application
import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import ru.cleaner.app.data.MediaFilter
import ru.cleaner.app.data.MediaItem
import ru.cleaner.app.data.MediaThumbnails
import ru.cleaner.app.data.isLowEndDevice
import ru.cleaner.app.data.loadMedia

data class GalleryUiState(
    val items: List<MediaItem> = emptyList(),
    val filter: MediaFilter = MediaFilter.ALL,
    val selectedKeys: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val pendingConfirmation: IntentSender? = null,
    val message: String? = null,
) {
    val visibleItems: List<MediaItem>
        get() = items.filter { filter.matches(it) }

    val selectedItems: List<MediaItem>
        get() = items.filter { it.key in selectedKeys }
}

private data class LegacyDeleteBatch(
    val deleted: Int,
    val blocked: IntentSender?,
    val remaining: List<Uri>,
)

class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application
    private val resolver: ContentResolver = application.contentResolver
    private val lowEndDevice = application.isLowEndDevice()
    private val thumbnails = MediaThumbnails(lowEndDevice = lowEndDevice)
    private val thumbnailSlots = Semaphore(if (lowEndDevice) 2 else 4)
    private var pendingUris: List<Uri> = emptyList()
    private var deletedCount = 0

    var state by mutableStateOf(GalleryUiState())
        private set

    fun load() = viewModelScope.launch {
        state = state.copy(isLoading = true)
        val items = withContext(Dispatchers.IO) { loadMedia(appContext) }
        val available = items.mapTo(HashSet()) { it.key }
        state = state.copy(
            items = items,
            isLoading = false,
            selectedKeys = state.selectedKeys.intersect(available),
        )
    }

    suspend fun thumbnail(item: MediaItem): Bitmap? = thumbnailSlots.withPermit {
        withContext(Dispatchers.IO) { thumbnails.load(resolver, item) }
    }

    fun toggleSelection(key: String) {
        val selected = state.selectedKeys
        state = state.copy(selectedKeys = if (key in selected) selected - key else selected + key)
    }

    fun setFilter(filter: MediaFilter) {
        state = state.copy(filter = filter)
    }

    fun deleteSelected() {
        val uris = state.selectedItems.map { it.uri }
        if (uris.isEmpty()) return
        pendingUris = uris
        deletedCount = 0
        state = state.copy(message = null)
        runDeletion()
    }

    fun onConfirmationResult(confirmed: Boolean) {
        state = state.copy(pendingConfirmation = null)
        if (!confirmed) {
            pendingUris = emptyList()
            state = state.copy(message = "Удаление отменено. Ничего не удалили.")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            deletedCount = pendingUris.size
            pendingUris = emptyList()
            finishDeletion()
        } else {
            runDeletion()
        }
    }

    private fun runDeletion() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val request = MediaStore.createDeleteRequest(resolver, pendingUris)
            state = state.copy(pendingConfirmation = request.intentSender)
            return
        }
        viewModelScope.launch {
            val batch = withContext(Dispatchers.IO) { deleteWithLegacyApi(pendingUris) }
            deletedCount += batch.deleted
            pendingUris = batch.remaining
            val blocked = batch.blocked
            if (blocked != null) {
                state = state.copy(pendingConfirmation = blocked)
            } else {
                finishDeletion()
            }
        }
    }

    private fun deleteWithLegacyApi(uris: List<Uri>): LegacyDeleteBatch {
        var deleted = 0
        uris.forEachIndexed { index, uri ->
            try {
                resolver.delete(uri, null, null)
                deleted++
            } catch (error: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && error is RecoverableSecurityException) {
                    return LegacyDeleteBatch(
                        deleted = deleted,
                        blocked = error.userAction.actionIntent.intentSender,
                        remaining = uris.drop(index),
                    )
                }
            }
        }
        return LegacyDeleteBatch(deleted = deleted, blocked = null, remaining = emptyList())
    }

    private fun finishDeletion() {
        val message = if (deletedCount > 0) {
            "Удалено файлов: $deletedCount."
        } else {
            "Ничего не удалили. Проверьте доступ к фото и видео."
        }
        state = state.copy(selectedKeys = emptySet(), message = message)
        load()
    }
}
