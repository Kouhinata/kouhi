package io.github.kouhinata.kouhi.feature.library

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes a saved cover off the main thread and keeps recently shown covers in a small cache. */
@Composable
internal fun rememberCover(path: String?): ImageBitmap? {
    val cover by produceState<ImageBitmap?>(initialValue = path?.let(CoverCache::get), key1 = path) {
        val cached = path?.let(CoverCache::get)
        value = cached
        if (path != null && cached == null) {
            val loaded = withContext(Dispatchers.IO) { loadCover(path) }
            if (loaded != null) {
                CoverCache.put(path, loaded)
                value = loaded
            }
        }
    }
    return cover
}

private fun loadCover(path: String): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0) {
        null
    } else {
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(width, height) }
        BitmapFactory.decodeFile(path, options)?.asImageBitmap()
    }
} catch (_: OutOfMemoryError) {
    null
} catch (_: Exception) {
    null
}

private fun sampleSize(width: Int, height: Int): Int {
    var sample = 1
    var w = width
    var h = height
    while (maxOf(w, h) / 2 >= TARGET_EDGE) {
        sample *= 2
        w /= 2
        h /= 2
    }
    return sample
}

private const val TARGET_EDGE = 160

private object CoverCache {
    private const val CACHE_BYTES = 8 * 1024 * 1024

    private val cache = object : LruCache<String, ImageBitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    fun get(path: String): ImageBitmap? = try {
        cache.get(path)
    } catch (_: Exception) {
        null
    }

    fun put(path: String, cover: ImageBitmap) {
        try {
            cache.put(path, cover)
        } catch (_: Exception) {
        }
    }
}
