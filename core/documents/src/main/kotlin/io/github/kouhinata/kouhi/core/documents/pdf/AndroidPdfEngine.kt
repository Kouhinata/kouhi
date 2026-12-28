package io.github.kouhinata.kouhi.core.documents.pdf

import android.content.Context
import android.graphics.Bitmap
import io.github.kouhinata.kouhi.core.model.ContentsEntry
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** PDF on a real device: platform pages, with PdfBox for what each Android version lacks. */
class AndroidPdfEngine(private val context: () -> Context) : PdfEngine {
    override fun openPages(file: File, password: String?): PdfPageImages {
        val pages = PdfPages.open(context(), file, password)
        return object : PdfPageImages {
            override val pageCount = pages.pageCount

            override fun encodedPage(index: Int, widthPx: Int): ByteArray {
                val bitmap = pages.render(index, widthPx)
                try {
                    val bytes = ByteArrayOutputStream()
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)) {
                        throw IOException("Cannot encode page ${index + 1}")
                    }
                    return bytes.toByteArray()
                } finally {
                    bitmap.recycle()
                }
            }

            override fun close() = pages.close()
        }
    }

    override fun contents(file: File, password: String?): List<ContentsEntry> =
        PdfOutline(context()).read(file, password)

    override fun textBackend(file: File): PdfTextBackend = pdfTextBackend(context(), file)
}
