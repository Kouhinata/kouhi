package io.github.kouhinata.kouhi.core.model

/** A rectangle as fractions of its page or image, origin top left, so it is valid at any zoom. */
data class PageRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Where the characters [start] until [end] of a text layer's text are drawn. */
data class TextBox(val start: Int, val end: Int, val rect: PageRect)

/**
 * The text attached to a page image (PDF pages, G5, FR-010), exactly as the file stores it (K-04).
 * The reading layout, search, contents, highlights and resume all share this one shape.
 */
data class TextLayer(val text: String, val boxes: List<TextBox> = emptyList()) {
    /** Rectangles to paint for a highlight or search hit between [start] and [end]. */
    fun rectsFor(start: Int, end: Int): List<PageRect> {
        if (start >= end) return emptyList()
        return boxes.filter { it.start < end && it.end > start }.map { it.rect }
    }
}
