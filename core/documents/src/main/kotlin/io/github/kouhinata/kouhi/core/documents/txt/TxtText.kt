package io.github.kouhinata.kouhi.core.documents.txt

import io.github.kouhinata.kouhi.core.model.TextBlock

/** Decodes TXT bytes without changing any character, then groups lines into paragraph blocks. */
internal object TxtText {
    private const val MAX_BLOCK_CHARS = 4_000
    private val SENTENCE_ENDS = setOf('.', '!', '?', '。', '！', '？')

    fun decode(bytes: ByteArray): String = TxtEncoding.decode(bytes)

    /** True when [text] holds control characters that plain text never uses (NUL, ESC and the like). */
    fun hasBinaryControls(text: String): Boolean = text.any { ch ->
        ch.code < 0x20 && ch != '\t' && ch != '\n' && ch != '\r' && ch != '\u000B' && ch != '\u000C'
    }

    /** Splits [text] before each paragraph start; joining the blocks gives back [text] exactly. */
    fun blocks(text: String): List<TextBlock> {
        if (text.isEmpty()) return emptyList()
        val blocks = ArrayList<TextBlock>()
        var blockStart = 0
        var blankAfterText = false
        var hasText = false
        var pos = 0
        while (pos < text.length) {
            val lineStart = pos
            var contentEnd = lineStart
            while (contentEnd < text.length && text[contentEnd] != '\n' && text[contentEnd] != '\r') contentEnd++
            var lineEnd = contentEnd
            if (lineEnd < text.length) {
                lineEnd += if (text[lineEnd] == '\r' && lineEnd + 1 < text.length && text[lineEnd + 1] == '\n') 2 else 1
            }
            val blank = (lineStart until contentEnd).all { text[it].isWhitespace() }
            if (blank) {
                if (hasText) blankAfterText = true
            } else {
                if (blankAfterText) {
                    appendSplitBlocks(text, blockStart, lineStart, blocks)
                    blockStart = lineStart
                    blankAfterText = false
                    hasText = false
                }
                hasText = true
            }
            pos = lineEnd
        }
        if (blockStart < text.length) appendSplitBlocks(text, blockStart, text.length, blocks)
        return blocks
    }

    private fun appendSplitBlocks(text: String, start: Int, end: Int, blocks: MutableList<TextBlock>) {
        var from = start
        while (end - from > MAX_BLOCK_CHARS) {
            val split = splitPoint(text, from, end)
            blocks += TextBlock(text.substring(from, split))
            from = split
        }
        if (from < end) blocks += TextBlock(text.substring(from, end))
    }

    private fun splitPoint(text: String, start: Int, end: Int): Int {
        val cap = start + MAX_BLOCK_CHARS
        for (index in cap downTo start + 1) {
            if (!validSplit(text, index, start, end)) continue
            val previous = text[index - 1]
            if (previous == '\n') return index
            if (previous == '\r' && (index >= end || text[index] != '\n')) return index
        }
        for (index in cap downTo start + 1) {
            if (text[index - 1] !in SENTENCE_ENDS) continue
            if (!validSplit(text, index, start, end)) continue
            var after = index
            while (after < cap && (text[after] == ' ' || text[after] == '\t')) after++
            return after
        }
        for (index in cap downTo start + 1) {
            if (text[index - 1] != ' ' && text[index - 1] != '\t') continue
            if (!validSplit(text, index, start, end)) continue
            return index
        }
        var split = cap
        while (split > start + 1 && !validSplit(text, split, start, end)) split--
        return split
    }

    private fun validSplit(text: String, index: Int, start: Int, end: Int): Boolean {
        if (index <= start || index >= end) return false
        val before = text[index - 1]
        val after = text[index]
        if (before.isHighSurrogate() && after.isLowSurrogate()) return false
        if (before == '\r' && after == '\n') return false
        return true
    }

}
