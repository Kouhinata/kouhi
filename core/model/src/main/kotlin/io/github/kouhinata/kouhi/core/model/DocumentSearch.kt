package io.github.kouhinata.kouhi.core.model

/** Text search over the shared model, used by every format including PDF text layers (FR-014, G5). */
object DocumentSearch {
    /**
     * Case-insensitive and offset-preserving: the document text is never changed (K-04).
     * Matches never cross a block boundary.
     */
    fun find(document: Document, query: String): Sequence<DocumentRange> = sequence {
        if (query.isEmpty()) return@sequence
        document.blocks.forEachIndexed { index, block ->
            val text = document.textOf(block)
            var from = 0
            while (from <= text.length - query.length) {
                val at = text.indexOf(query, from, ignoreCase = true)
                if (at < 0) break
                yield(DocumentRange(DocumentPosition(index, at), DocumentPosition(index, at + query.length)))
                from = at + query.length
            }
        }
    }
}
