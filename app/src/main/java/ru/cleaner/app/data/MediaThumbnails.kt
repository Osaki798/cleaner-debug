package ru.cleaner.app.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size

private const val THUMBNAIL_PX = 256
private const val CACHE_SHARE_NORMAL = 8
private const val CACHE_SHARE_LOW_END = 16

/**
 * Thumbnails are decoded at small sizes and kept in a bounded LRU cache. Low-end devices get a
 * smaller share of the heap, so scrolling a large gallery does not trigger garbage collection pauses.
 */
class MediaThumbnails(lowEndDevice: Boolean) {

    private val cache = object : LruCache<String, Bitmap>(cacheSizeBytes(lowEndDevice)) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(resolver: ContentResolver, item: MediaItem): Bitmap? {
        cache.get(item.key)?.let { return it }
        val bitmap = decode(resolver, item) ?: return null
        cache.put(item.key, bitmap)
        return bitmap
    }

    private fun decode(resolver: ContentResolver, item: MediaItem): Bitmap? = runCatching {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                resolver.loadThumbnail(item.uri, Size(THUMBNAIL_PX, THUMBNAIL_PX), null)
            item.isVideo ->
                MediaStore.Video.Thumbnails.getThumbnail(resolver, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
            else ->
                MediaStore.Images.Thumbnails.getThumbnail(resolver, item.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
        }
    }.getOrNull()
}

private fun cacheSizeBytes(lowEndDevice: Boolean): Int {
    val share = if (lowEndDevice) CACHE_SHARE_LOW_END else CACHE_SHARE_NORMAL
    return (Runtime.getRuntime().maxMemory() / share).toInt()
}
