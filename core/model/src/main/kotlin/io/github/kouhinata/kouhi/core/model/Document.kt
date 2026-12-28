package io.github.kouhinata.kouhi.core.model

/** What the file itself says about the book; any field may be missing. */
data class DocumentMetadata(
    val title: String? = null,
    val author: String? = null,
    val language: String? = null,
)

/** One contents entry (FR-014); [level] is the nesting depth, 0 at the top. */
data class ContentsEntry(
    val title: String,
    val level: Int,
    val position: DocumentPosition,
)

/**
 * The one content model every format opens into (FR-010, K-05, ARCHITECTURE).
 * Text is stored as the file has it; name replacement and cleanup happen at display time (K-04).
 */
data class Document(
    val metadata: DocumentMetadata = DocumentMetadata(),
    val blocks: List<DocumentBlock> = emptyList(),
    val contents: List<ContentsEntry> = emptyList(),
    val content: DocumentContent = DocumentContent.None,
    /** True when damaged bytes in the file show as U+FFFD, so the reader can say so (K-09). */
    val damagedText: Boolean = false,
) {
    /** True when at least one block has text to search, select or read aloud. */
    val hasText: Boolean
        get() = blocks.any { textOf(it).isNotEmpty() }

    /** Cumulative block weights for [percent], built once for this Document instance. */
    private val cumulativeWeights: LongArray by lazy {
        val weights = LongArray(blocks.size + 1)
        for (index in blocks.indices) {
            val length = textLength(blocks[index])
            weights[index + 1] = weights[index] + maxOf(1, length).toLong()
        }
        weights
    }

    /** The text of [block] in the shared position space; empty for blocks with no text. */
    fun textOf(block: DocumentBlock): String = when (block) {
        is TextBlock -> block.text
        is ImageBlock -> block.textLayer?.text.orEmpty()
        is TableBlock -> block.plainText
        is MediaBlock -> ""
    }

    fun textLength(block: DocumentBlock): Int = textOf(block).length

    /** Puts [position] inside the document: valid block, offset within its text. */
    fun clamp(position: DocumentPosition): DocumentPosition {
        if (blocks.isEmpty()) return DocumentPosition(0, 0)
        val block = position.block.coerceIn(0, blocks.lastIndex)
        val offset = position.offset.coerceIn(0, textLength(blocks[block]))
        return DocumentPosition(block, offset)
    }

    fun clamp(range: DocumentRange): DocumentRange {
        val start = clamp(range.start)
        val end = clamp(range.end)
        return if (start <= end) DocumentRange(start, end) else DocumentRange(end, start)
    }

    fun position(block: Int, offset: Int = 0): DocumentPosition = clamp(DocumentPosition(block, offset))

    /**
     * How far through the document [position] is, from 0 to 1 for the progress bar and resume (FR-014).
     * Text counts by characters; an image or media block counts as one unit,
     * and its only position is the whole page so the last page reaches 1.
     */
    fun percent(position: DocumentPosition): Float {
        if (blocks.isEmpty()) return 0f
        val place = clamp(position)
        val weights = cumulativeWeights
        val total = weights.last()
        if (total <= 0L) return 0f
        val length = textLength(blocks[place.block])
        val within = if (length > 0) minOf(place.offset, length).toLong() else 1L
        return (weights[place.block] + within).toFloat() / total.toFloat()
    }

    /**
     * Rectangles to paint for [range], keyed by block index (PDF highlights, G5).
     * Flowing text has no rectangles here; the reading layout draws its own selection.
     */
    fun rectsFor(range: DocumentRange): Map<Int, List<PageRect>> {
        val fixed = clamp(range)
        if (fixed.start >= fixed.end) return emptyMap()
        val rects = LinkedHashMap<Int, List<PageRect>>()
        for (index in fixed.start.block..fixed.end.block) {
            val block = blocks.getOrNull(index) as? ImageBlock ?: continue
            val layer = block.textLayer ?: continue
            val start = if (index == fixed.start.block) fixed.start.offset else 0
            val end = if (index == fixed.end.block) fixed.end.offset else layer.text.length
            val found = layer.rectsFor(start, end)
            if (found.isNotEmpty()) rects[index] = found
        }
        return rects
    }

    /** Returns a copy with the text layer of image block [blockIndex] replaced; others stay as they are. */
    fun withTextLayer(blockIndex: Int, layer: TextLayer): Document {
        val block = blocks.getOrNull(blockIndex) as? ImageBlock ?: return this
        if (block.textLayer == layer) return this
        val updated = blocks.toMutableList()
        updated[blockIndex] = block.copy(textLayer = layer)
        return copy(blocks = updated)
    }
}
