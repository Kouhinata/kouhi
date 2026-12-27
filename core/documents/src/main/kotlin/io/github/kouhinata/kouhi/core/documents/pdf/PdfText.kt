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

/** Turns line boxes from a PDF engine into character ranges of [text]. */
internal fun lineTextBoxes(text: String, rects: List<PageRect>): List<TextBox> {
    if (text.isEmpty() || rects.isEmpty()) return emptyList()
    val lines = mutableListOf<Pair<Int, Int>>()
    var start = 0
    while (start <= text.length) {
        val breakAt = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        val end = if (breakAt > start && text[breakAt - 1] == '\r') breakAt - 1 else breakAt
        if (end > start) lines += start to end
        if (breakAt == text.length) break
        start = breakAt + 1
    }
    return if (lines.size == rects.size) {
        lines.zip(rects) { (lineStart, lineEnd), rect -> TextBox(lineStart, lineEnd, rect) }
    } else {
        rects.map { TextBox(0, text.length, it) }
    }
}
