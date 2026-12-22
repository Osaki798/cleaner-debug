package ru.cleaner.app.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

enum class MediaFilter(val label: String) {
    ALL("Все"),
    PHOTOS("Фото"),
    VIDEOS("Видео");

    fun matches(item: MediaItem): Boolean = when (this) {
        ALL -> true
        PHOTOS -> !item.isVideo
        VIDEOS -> item.isVideo
    }
}

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val size: Long,
    val dateAdded: Long,
    val isVideo: Boolean,
) {
    val key: String get() = uri.toString()
}

fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
    )
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    else -> arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.WRITE_EXTERNAL_STORAGE,
    )
}

fun loadMedia(context: Context): List<MediaItem> {
    val photos = queryMedia(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, isVideo = false)
    val videos = queryMedia(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, isVideo = true)
    return (photos + videos).sortedByDescending { it.dateAdded }
}

private fun queryMedia(context: Context, collection: Uri, isVideo: Boolean): List<MediaItem> {
    val projection = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.DATE_ADDED,
    )
    val items = mutableListOf<MediaItem>()
    context.contentResolver.query(
        collection,
        projection,
        null,
        null,
        "${MediaStore.MediaColumns.DATE_ADDED} DESC",
    )?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idColumn)
            items += MediaItem(
                id = id,
                uri = ContentUris.withAppendedId(collection, id),
                name = cursor.getString(nameColumn).orEmpty(),
                size = cursor.getLong(sizeColumn),
                dateAdded = cursor.getLong(dateColumn),
                isVideo = isVideo,
            )
        }
    }
    return items
}
