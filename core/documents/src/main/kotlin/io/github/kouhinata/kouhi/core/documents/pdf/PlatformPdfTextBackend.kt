package io.github.kouhinata.kouhi.core.documents.pdf

import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.models.selection.SelectionBoundary
import androidx.annotation.RequiresApi
import io.github.kouhinata.kouhi.core.model.PageRect
import java.io.File

/** Android 15 and newer: the system PDF engine reads the text and its line boxes. */
@RequiresApi(35)
class PlatformPdfTextBackend(private val file: File) : PdfTextBackend {
    override fun open(password: String?): PdfTextSession {
        val renderer = openPlatformRenderer(file, password)
        return object : PdfTextSession {
            override val pageCount = renderer.pageCount

            override fun readPage(index: Int): PageText = renderer.openPage(index).use { page ->
                val width = page.width.toFloat()
                val height = page.height.toFloat()
                val text = page.textContents.joinToString("\n") { it.text }
                // Android 15's getTextContents() returns no bounds, so selection supplies line boxes.
                val bounds = page.textContents.flatMap { it.bounds }.ifEmpty { selectedLineBounds(page) }
                val rects = bounds.map {
                    PageRect(it.left / width, it.top / height, it.right / width, it.bottom / height)
                }
                PageText(index, text, lineTextBoxes(text, rects))
            }

            override fun close() = renderer.close()
        }
    }
}

@RequiresApi(35)
private fun selectedLineBounds(page: PdfRenderer.Page) =
    page.selectContent(SelectionBoundary(0), SelectionBoundary(Int.MAX_VALUE))
        ?.selectedTextContents
        ?.flatMap { it.bounds }
        .orEmpty()
