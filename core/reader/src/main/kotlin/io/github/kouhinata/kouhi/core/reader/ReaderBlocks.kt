package io.github.kouhinata.kouhi.core.reader

import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentBlock
import io.github.kouhinata.kouhi.core.model.TableBlock
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import kotlin.math.roundToInt

/** One block to draw in the reading layout plus the display facts its neighbours give it (T-202). */
data class ReaderBlock(
    val index: Int,
    val block: DocumentBlock,
    val firstParagraph: Boolean = false,
    val orderedNumber: Int? = null,
)

/**
 * Turns the document's blocks into the drawable reading list without changing any text (K-04):
 * empty text blocks and row-less tables are skipped, the first paragraph loses its indent
 * (mockup `.prose p:first-of-type`) and ordered list items count their ordinal for the marker.
 */
fun readerBlocks(document: Document): List<ReaderBlock> {
    val result = ArrayList<ReaderBlock>(document.blocks.size)
    var seenParagraph = false
    val orderedCounters = HashMap<Int, Int>()
    document.blocks.forEachIndexed { index, block ->
        when (block) {
            is TextBlock -> {
                if (block.text.isEmpty()) return@forEachIndexed
                when (val kind = block.kind) {
                    TextBlockKind.Paragraph -> {
                        result += ReaderBlock(
                            index = index,
                            block = block,
                            firstParagraph = !seenParagraph,
                        )
                        seenParagraph = true
                        orderedCounters.clear()
                    }
                    is TextBlockKind.ListItem -> {
                        if (kind.ordered) {
                            val level = kind.level
                            orderedCounters.keys.filter { it > level }.forEach { orderedCounters.remove(it) }
                            val next = (orderedCounters[level] ?: 0) + 1
                            orderedCounters[level] = next
                            result += ReaderBlock(index = index, block = block, orderedNumber = next)
                        } else {
                            orderedCounters.clear()
                            result += ReaderBlock(index = index, block = block)
                        }
                    }
                    else -> {
                        orderedCounters.clear()
                        result += ReaderBlock(index = index, block = block)
                    }
                }
            }
            is TableBlock -> {
                if (block.rows.isNotEmpty()) {
                    orderedCounters.clear()
                    result += ReaderBlock(index = index, block = block)
                }
            }
            else -> {
                orderedCounters.clear()
                result += ReaderBlock(index = index, block = block)
            }
        }
    }
    return result
}

/** Reading progress 0..100 for the block at the top of the viewport plus how far it has scrolled (T-202). */
fun readerProgressPercent(
    document: Document,
    blockIndex: Int,
    fractionInBlock: Float,
    atEnd: Boolean,
): Int {
    if (document.blocks.isEmpty()) return 0
    if (atEnd) return 100
    val block = blockIndex.coerceIn(0, document.blocks.lastIndex)
    val length = document.textLength(document.blocks[block])
    val within = if (length > 0) {
        (length * fractionInBlock.coerceIn(0f, 1f)).toInt().coerceIn(0, length)
    } else {
        0
    }
    val position = document.position(block, within)
    return (document.percent(position) * 100f).roundToInt().coerceIn(0, 100)
}
