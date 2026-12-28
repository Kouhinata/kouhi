package io.github.kouhinata.kouhi.core.documents.text

internal const val HARD_BREAK = '\u000B'
internal const val PRESERVE_START = '\u000E'
internal const val PRESERVE_END = '\u000F'
internal const val INLINE_PRESERVE_START = '\u0010'
internal const val INLINE_PRESERVE_END = '\u0011'

internal fun isCollapsibleWhitespace(ch: Char): Boolean =
    ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\u000C'

internal fun isCjkCodePoint(cp: Int): Boolean =
    cp in 0x3001..0x303F ||
        cp in 0x3040..0x30FF ||
        cp in 0x3400..0x4DBF ||
        cp in 0x4E00..0x9FFF ||
        cp in 0xF900..0xFAFF ||
        cp in 0xFF01..0xFF60 ||
        cp in 0xFF66..0xFF9F ||
        cp in 0x20000..0x2FA1F ||
        cp in 0x30000..0x323AF

internal data class CollapsedText(val text: String, val map: IntArray) {
    fun offset(rawOffset: Int): Int = map[rawOffset.coerceIn(0, map.lastIndex)]
}

/**
 * Collapses browser-style whitespace outside preserved regions (owner decision 2026-12-28).
 * The returned [CollapsedText.map] gives the collapsed UTF-16 offset for every raw offset.
 */
internal fun collapseWhitespace(raw: CharSequence): CollapsedText {
    val out = StringBuilder(raw.length)
    val map = IntArray(raw.length + 1)
    var preserved = false
    var inlinePreserved = false
    var index = 0
    while (index < raw.length) {
        map[index] = out.length
        val ch = raw[index]
        if (inlinePreserved) {
            when (ch) {
                INLINE_PRESERVE_END -> inlinePreserved = false
                HARD_BREAK -> out.append('\n')
                else -> out.append(ch)
            }
            index++
            continue
        }
        if (preserved) {
            when (ch) {
                PRESERVE_END -> preserved = false
                HARD_BREAK -> out.append('\n')
                else -> out.append(ch)
            }
            index++
            continue
        }
        when {
            ch == INLINE_PRESERVE_START -> {
                inlinePreserved = true
                index++
            }
            ch == PRESERVE_START -> {
                preserved = true
                index++
            }
            ch == HARD_BREAK -> {
                out.append('\n')
                index++
            }
            isCollapsibleWhitespace(ch) -> {
                var end = index + 1
                var hasLineBreak = ch == '\n' || ch == '\r'
                while (end < raw.length && isCollapsibleWhitespace(raw[end])) {
                    if (raw[end] == '\n' || raw[end] == '\r') hasLineBreak = true
                    end++
                }
                val before = out.length
                val nextChar = if (end < raw.length) raw[end] else null
                val drop = when {
                    before == 0 || out[before - 1] == '\n' -> true
                    nextChar == null || nextChar == HARD_BREAK ||
                        nextChar == PRESERVE_START || nextChar == PRESERVE_END -> true
                    hasLineBreak &&
                        isCjkCodePoint(Character.codePointBefore(out, before)) &&
                        isCjkCodePoint(Character.codePointAt(raw, end)) -> true
                    else -> false
                }
                if (!drop) out.append(' ')
                val after = out.length
                for (rawIndex in index + 1..end) map[rawIndex] = after
                index = end
            }
            else -> {
                out.append(ch)
                index++
            }
        }
    }
    map[raw.length] = out.length
    return CollapsedText(out.toString(), map)
}

/** Maps a raw span through [collapsed], trimming spaces the collapse removed at both ends. */
internal fun mapCollapsedSpan(collapsed: CollapsedText, rawStart: Int, rawEnd: Int): IntRange? {
    var start = collapsed.offset(rawStart)
    while (start < collapsed.text.length && collapsed.text[start] == ' ') start++
    var end = collapsed.offset(rawEnd)
    while (end > start && collapsed.text[end - 1] == ' ') end--
    return if (start < end) start until end else null
}
