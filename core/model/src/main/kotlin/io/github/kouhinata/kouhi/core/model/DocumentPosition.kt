package io.github.kouhinata.kouhi.core.model

/**
 * A stable place in a document: the block and a UTF-16 offset inside its text.
 * The same value is used for resume, bookmarks, highlights, contents and links (FR-014, G5),
 * so changing text size or margins never moves the reader's place (FR-011).
 * Non-text blocks use offset 0.
 */
data class DocumentPosition(val block: Int, val offset: Int = 0) : Comparable<DocumentPosition> {
    override fun compareTo(other: DocumentPosition): Int {
        val byBlock = block.compareTo(other.block)
        return if (byBlock != 0) byBlock else offset.compareTo(other.offset)
    }

    /** Stored as `block:offset` in `progress.position`, `bookmark.position` and `highlight.position`. */
    fun encode(): String = "$block:$offset"

    companion object {
        /** Reads a stored position; null when the stored text is not a position. */
        fun parse(value: String?): DocumentPosition? {
            if (value == null) return null
            val parts = value.split(':')
            if (parts.size != 2) return null
            val block = parseNonNegative(parts[0]) ?: return null
            val offset = parseNonNegative(parts[1]) ?: return null
            return DocumentPosition(block, offset)
        }
    }
}

/** The text selected between two positions, for highlights and search hits (FR-014, FR-073). */
data class DocumentRange(val start: DocumentPosition, val end: DocumentPosition) {
    init {
        require(start <= end) { "A range starts at or before it ends" }
    }

    /** Stored as `block:offset-block:offset` in `highlight.position`. */
    fun encode(): String = "${start.encode()}-${end.encode()}"

    companion object {
        /** Reads a stored range; null when the stored text is not an ordered range. */
        fun parse(value: String?): DocumentRange? {
            if (value == null) return null
            val parts = value.split('-')
            if (parts.size != 2) return null
            val start = DocumentPosition.parse(parts[0]) ?: return null
            val end = DocumentPosition.parse(parts[1]) ?: return null
            if (start > end) return null
            return DocumentRange(start, end)
        }
    }
}

private fun parseNonNegative(text: String): Int? {
    if (text.isEmpty() || text.length > 10) return null
    if (text.any { it !in '0'..'9' }) return null
    return text.toIntOrNull()?.takeIf { it >= 0 }
}
