package io.github.kouhinata.kouhi.core.documents.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import java.io.File
import kotlin.math.roundToInt

/** Page images for the image blocks of the reading layout. Blocking; call off the main thread. */
interface PdfPages : AutoCloseable {
    val pageCount: Int
    fun render(index: Int, widthPx: Int): Bitmap

    companion object {
        /**
         * The platform draws the pages. It cannot open a protected file below Android 15, so
         * PdfBox draws those, which is slower. Throws [PdfOpenException].
         */
        fun open(context: Context, file: File, password: String? = null): PdfPages = try {
            PlatformPages(openPlatformRenderer(file, password.takeIf { Build.VERSION.SDK_INT >= 35 }))
        } catch (error: PdfOpenException) {
            val locked = error.problem == PdfProblem.PASSWORD_REQUIRED
            if (!locked || password == null || Build.VERSION.SDK_INT >= 35) throw error
            BoxPages(PdfBoxDocuments.load(context, file, password))
        }

        private const val MAX_PIXELS = 12_000_000f

        /** Keeps a huge page from exhausting memory. */
        internal fun size(width: Float, height: Float, widthPx: Int): Pair<Int, Int> {
            var scale = widthPx / width
            val pixels = width * scale * height * scale
            if (pixels > MAX_PIXELS) scale *= kotlin.math.sqrt(MAX_PIXELS / pixels)
            return maxOf(1, (width * scale).roundToInt()) to maxOf(1, (height * scale).roundToInt())
        }
    }

    private class PlatformPages(private val renderer: PdfRenderer) : PdfPages {
        override val pageCount = renderer.pageCount

        @Synchronized
        override fun render(index: Int, widthPx: Int): Bitmap = renderer.openPage(index).use { page ->
            val (width, height) = size(page.width.toFloat(), page.height.toFloat(), widthPx)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }

        @Synchronized
        override fun close() = renderer.close()
    }

    private class BoxPages(private val document: PDDocument) : PdfPages {
        private val renderer = PDFRenderer(document)
        override val pageCount = document.numberOfPages

        @Synchronized
        override fun render(index: Int, widthPx: Int): Bitmap {
            val box = document.getPage(index).cropBox
            val turned = document.getPage(index).rotation % 180 != 0
            val pointWidth = if (turned) box.height else box.width
            val (width, _) = size(pointWidth, if (turned) box.width else box.height, widthPx)
            return renderer.renderImage(index, width / pointWidth, ImageType.RGB)
        }

        @Synchronized
        override fun close() = document.close()
    }
}
