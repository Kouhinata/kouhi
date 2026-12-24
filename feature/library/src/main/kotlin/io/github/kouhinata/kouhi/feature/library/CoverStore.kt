package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/** Turns imported cover images or rendered pages into small JPEG files under `filesDir/covers`. */
internal class CoverStore(private val context: Context) {
    fun saveBytes(bytes: ByteArray): File? = try {
        val bitmap = decodeScaled(bytes)
        if (bitmap == null) null else saveBitmap(bitmap)
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }

    fun saveBitmap(bitmap: Bitmap): File? {
        val directory = File(context.filesDir, COVERS_DIR)
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) return null
        val target = File(directory, "${UUID.randomUUID()}.jpg")
        val partial = File(directory, "${target.name}.part")
        return try {
            val scaled = scaleDown(bitmap, MAX_EDGE)
            val written = partial.outputStream().buffered().use { output ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
            }
            if (!written || !partial.renameTo(target)) {
                partial.delete()
                null
            } else {
                target
            }
        } catch (_: OutOfMemoryError) {
            partial.delete()
            null
        } catch (_: Exception) {
            partial.delete()
            null
        }
    }

    private fun decodeScaled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(width, height) }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (maxOf(w, h) / 2 >= MAX_EDGE) {
            sample *= 2
            w /= 2
            h /= 2
        }
        return sample
    }

    private fun scaleDown(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val largest = maxOf(width, height)
        if (largest <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / largest
        val targetWidth = maxOf(1, (width * scale).roundToInt())
        val targetHeight = maxOf(1, (height * scale).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }

    internal companion object {
        const val COVERS_DIR = "covers"
        private const val MAX_EDGE = 720
        private const val JPEG_QUALITY = 85
    }
}
