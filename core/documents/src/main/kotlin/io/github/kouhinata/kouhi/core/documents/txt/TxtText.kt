package io.github.kouhinata.kouhi.core.documents.txt

import io.github.kouhinata.kouhi.core.model.TextBlock

/** Decodes TXT bytes without changing any character, then groups lines into paragraph blocks. */
internal object TxtText {
    private const val MAX_BLOCK_CHARS = 4_000
    private const val MAX_LINE_CHARS = 32_000
    private val SENTENCE_ENDS = setOf('.', '!', '?', '。', '！', '？')

    fun decode(bytes: ByteArray): String = TxtEncoding.decode(bytes)

    fun decodeChecked(bytes: ByteArray): DecodedText = TxtEncoding.decodeChecked(bytes)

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
            if (split >= end) break
            blocks += TextBlock(text.substring(from, split))
            from = split
        }
        if (from < end) blocks += TextBlock(text.substring(from, end))
    }

    private fun splitPoint(text: String, start: Int, end: Int): Int {
        for (index in start + MAX_BLOCK_CHARS downTo start + 1) {
            if (isLineEnd(text, index, start, end)) return index
        }
        // A block boundary shows as a new line, so a long line stays whole up to a larger limit.
        val cap = start + MAX_LINE_CHARS
        for (index in start + MAX_BLOCK_CHARS + 1..minOf(cap, end)) {
            if (isLineEnd(text, index, start, end)) return index
        }
        if (end <= cap) return end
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

    private fun isLineEnd(text: String, index: Int, start: Int, end: Int): Boolean {
        if (!validSplit(text, index, start, end)) return false
        return text[index - 1] == '\n' || text[index - 1] == '\r'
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
