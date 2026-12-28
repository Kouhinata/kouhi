package io.github.kouhinata.kouhi.core.documents.pdf

import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.content.PdfPageTextContent
import android.graphics.pdf.models.selection.SelectionBoundary
import androidx.annotation.RequiresApi
import io.github.kouhinata.kouhi.core.model.PageRect
import io.github.kouhinata.kouhi.core.model.TextLayer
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
                val contents = page.textContents
                val text = contents.joinToString("\n") { it.text }
                // Android 15 returns the page as one unbounded string. Each word gets its own
                // box from a short selection so the shared reading order can keep columns apart.
                val words = if (contents.size == 1 && contents[0].bounds.isEmpty()) {
                    wordLayer(page, text, width, height)
                } else {
                    null
                }
                val layer = words ?: lineTextLayer(text, lineBounds(page, contents, width, height))
                PageText(index, layer)
            }

            override fun close() = renderer.close()
        }
    }
}

@RequiresApi(35)
private fun wordLayer(page: PdfRenderer.Page, text: String, width: Float, height: Float): TextLayer? {
    if (text.isEmpty()) return TextLayer(text)
    val count = text.codePointCount(0, text.length)
    // Selection indexes count from the first printable character the engine wrote; the probe
    // tells how many leading break characters were skipped to find that position.
    val probe = page.selectContent(SelectionBoundary(0), SelectionBoundary(count))
        ?.selectedTextContents?.firstOrNull() ?: return null
    val shown = probe.text.codePointCount(0, probe.text.length)
    val shift = count - shown
    if (shift < 0 || !text.startsWith(probe.text)) return null
    return wordTextLayer(text) { start, stop, word ->
        val selected = page.selectContent(
            SelectionBoundary(shift + start),
            SelectionBoundary(shift + stop),
        )?.selectedTextContents?.firstOrNull()
        val bounds = selected?.bounds.orEmpty()
        if (selected?.text != word || bounds.isEmpty()) {
            null
        } else {
            PageRect(
                bounds.minOf { it.left } / width,
                bounds.minOf { it.top } / height,
                bounds.maxOf { it.right } / width,
                bounds.maxOf { it.bottom } / height,
            )
        }
    }
}

@RequiresApi(35)
private fun lineBounds(
    page: PdfRenderer.Page,
    contents: List<PdfPageTextContent>,
    width: Float,
    height: Float,
): List<PageRect> {
    val bounds = contents.flatMap { it.bounds }.ifEmpty { selectedLineBounds(page) }
    return bounds.map {
        PageRect(it.left / width, it.top / height, it.right / width, it.bottom / height)
    }
}

@RequiresApi(35)
private fun selectedLineBounds(page: PdfRenderer.Page): List<RectF> =
    page.selectContent(SelectionBoundary(0), SelectionBoundary(Int.MAX_VALUE))
        ?.selectedTextContents
        ?.flatMap { it.bounds }
        .orEmpty()
