package io.github.kouhinata.kouhi.core.documents.pdf

/** A rectangle as fractions of the page, origin top left, so it is valid at any zoom. */
data class PageRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Where the characters [start] until [end] of a page's text are drawn. */
data class TextBox(val start: Int, val end: Int, val rect: PageRect)

/** The text of one page exactly as the file stores it (K-04). Both backends produce this. */
data class PageText(val page: Int, val text: String, val boxes: List<TextBox> = emptyList()) {
    /** Rectangles to paint for a highlight or search hit. */
    fun rectsFor(start: Int, end: Int): List<PageRect> = boxes.filter { it.start < end && it.end > start }.map { it.rect }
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

/** A position in the document, used by search, highlights, contents and resume. */
data class TextLocator(val page: Int, val start: Int = 0, val end: Int = start)

/** A table of contents entry. */
data class OutlineEntry(val title: String, val level: Int, val locator: TextLocator)

object TextSearch {
    /** Case-insensitive and offset-preserving: the page text is never changed. */
    fun find(pages: Iterable<PageText>, query: String): Sequence<TextLocator> = sequence {
        if (query.isEmpty()) return@sequence
        for (page in pages) {
            var from = 0
            while (true) {
                val at = page.text.indexOf(query, from, ignoreCase = true)
                if (at < 0) break
                yield(TextLocator(page.page, at, at + query.length))
                from = at + query.length
            }
        }
    }
}
