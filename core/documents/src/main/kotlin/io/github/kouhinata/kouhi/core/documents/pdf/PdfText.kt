package io.github.kouhinata.kouhi.core.documents.pdf

import io.github.kouhinata.kouhi.core.model.PageRect
import io.github.kouhinata.kouhi.core.model.TextBox
import io.github.kouhinata.kouhi.core.model.TextLayer

/** The shared text layer of one PDF page, with its page index. Both backends produce this. */
data class PageText(val page: Int, val layer: TextLayer) {
    constructor(page: Int, text: String, boxes: List<TextBox> = emptyList()) : this(page, TextLayer(text, boxes))

    val text: String get() = layer.text
    val boxes: List<TextBox> get() = layer.boxes

    /** Rectangles to paint for a highlight or search hit. */
    fun rectsFor(start: Int, end: Int): List<PageRect> = layer.rectsFor(start, end)
}

/**
 * Joins the text of a PDF engine with its line boxes. When every line has one box the columns are
 * put in reading order; otherwise the text stays as it came and each box covers all of it.
 */
internal fun lineTextLayer(text: String, rects: List<PageRect>): TextLayer {
    if (text.isEmpty() || rects.isEmpty()) return TextLayer(text)
    val lines = mutableListOf<IntRange>()
    var start = 0
    while (start <= text.length) {
        val breakAt = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        val end = if (breakAt > start && text[breakAt - 1] == '\r') breakAt - 1 else breakAt
        if (end > start) lines += start until end
        if (breakAt == text.length) break
        start = breakAt + 1
    }
    if (lines.size != rects.size) return TextLayer(text, rects.map { TextBox(0, text.length, it) })
    var previousEnd = 0
    val words = lines.zip(rects) { line, rect ->
        PdfWord(text.substring(line), rect, text.substring(previousEnd, line.first)).also { previousEnd = line.last + 1 }
    }
    return orderedTextLayer(words, text.substring(previousEnd))
}

/**
 * Builds a text layer for an engine that returns the whole page as one string and can only box
 * a range on request (Android 15). [rectOf] receives each word's code-point range and text;
 * returning null gives up so the caller can fall back to line boxes.
 */
internal fun wordTextLayer(
    text: String,
    rectOf: (startCp: Int, stopCp: Int, word: String) -> PageRect?,
): TextLayer? {
    val words = ArrayList<PdfWord>()
    val before = StringBuilder()
    var position = 0
    var index = 0
    while (position < text.length) {
        val codePoint = text.codePointAt(position)
        if (Character.isWhitespace(codePoint)) {
            before.appendCodePoint(codePoint)
            position += Character.charCount(codePoint)
            index++
            continue
        }
        val startAt = position
        val start = index
        while (position < text.length) {
            val next = text.codePointAt(position)
            if (Character.isWhitespace(next)) break
            position += Character.charCount(next)
            index++
        }
        val word = text.substring(startAt, position)
        val rect = rectOf(start, index, word) ?: return null
        words += PdfWord(word, rect, before.toString())
        before.setLength(0)
    }
    if (words.isEmpty()) return TextLayer(text)
    return orderedTextLayer(words, before.toString())
}
