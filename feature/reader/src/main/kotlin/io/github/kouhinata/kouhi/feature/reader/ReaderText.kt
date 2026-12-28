package io.github.kouhinata.kouhi.feature.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.RubySpan
import io.github.kouhinata.kouhi.core.model.TextBlock

/**
 * One text block's original characters with its inline styles applied (K-04, T-202).
 * Ruby readings follow their base as small parenthetical text, keeping every original character.
 * Span ranges are clamped to the text; links wait for their own task (T-220).
 */
internal fun readerAnnotatedText(block: TextBlock, dropTrailingLineBreak: Boolean = false): AnnotatedString {
    val raw = block.text
    val text = if (dropTrailingLineBreak) raw.dropTrailingLineBreak() else raw
    val rubies = acceptedRubySpans(text, block.ruby)
    if (block.spans.isEmpty() && rubies.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(readerTextWithRuby(text, rubies))
        for (span in block.spans) {
            val style = span.style.toSpanStyle() ?: continue
            val start = span.start.coerceIn(0, text.length)
            val end = span.end.coerceIn(start, text.length)
            if (start < end) {
                val mappedStart = mappedStart(start, rubies)
                val mappedEnd = mappedEnd(end, rubies)
                addStyle(style, mappedStart, mappedEnd)
            }
        }
        var insertedBefore = 0
        for (ruby in rubies) {
            val start = ruby.end + insertedBefore
            val end = start + ruby.text.length + 2
            addStyle(RubyReadingStyle, start, end)
            insertedBefore += ruby.text.length + 2
        }
    }
}

private val RubyReadingStyle = SpanStyle(fontSize = 0.75.em)

/** Drops one line ending at a split seam; the stored block text stays untouched (K-04). */
private fun String.dropTrailingLineBreak(): String {
    if (isEmpty()) return this
    val last = this[length - 1]
    if (last != '\n' && last != '\r') return this
    var end = length - 1
    if (last == '\n' && end > 0 && this[end - 1] == '\r') end--
    return substring(0, end)
}

private fun acceptedRubySpans(text: String, ruby: List<RubySpan>): List<RubySpan> {
    if (ruby.isEmpty()) return emptyList()
    val accepted = ArrayList<RubySpan>(ruby.size)
    var lastEnd = 0
    for (span in ruby.sortedBy { it.start }) {
        if (span.start < 0 || span.end > text.length) continue
        if (span.start >= span.end || span.start < lastEnd) continue
        if (span.text.isEmpty()) continue
        accepted += span
        lastEnd = span.end
    }
    return accepted
}

private fun readerTextWithRuby(text: String, rubies: List<RubySpan>): String {
    if (rubies.isEmpty()) return text
    val out = StringBuilder(text.length + rubies.sumOf { it.text.length + 2 })
    var cursor = 0
    for (ruby in rubies) {
        out.append(text, cursor, ruby.end)
        out.append('(').append(ruby.text).append(')')
        cursor = ruby.end
    }
    out.append(text, cursor, text.length)
    return out.toString()
}

private fun mappedStart(position: Int, rubies: List<RubySpan>): Int {
    var inserted = 0
    for (ruby in rubies) {
        if (ruby.end <= position) inserted += ruby.text.length + 2 else break
    }
    return position + inserted
}

private fun mappedEnd(position: Int, rubies: List<RubySpan>): Int {
    var inserted = 0
    for (ruby in rubies) {
        if (ruby.end < position) inserted += ruby.text.length + 2 else break
    }
    return position + inserted
}

/** Maps the shared inline style model onto Compose styling; null when nothing changes (T-202). */
internal fun InlineStyle.toSpanStyle(): SpanStyle? {
    val decoration = when {
        underline && strikethrough -> TextDecoration.Underline + TextDecoration.LineThrough
        underline -> TextDecoration.Underline
        strikethrough -> TextDecoration.LineThrough
        else -> null
    }
    val shift = when {
        superscript -> BaselineShift.Superscript
        subscript -> BaselineShift.Subscript
        else -> null
    }
    if (!bold && !italic && decoration == null && shift == null && !code) return null
    return SpanStyle(
        fontWeight = if (bold) FontWeight.Bold else null,
        fontStyle = if (italic) FontStyle.Italic else null,
        textDecoration = decoration,
        baselineShift = shift,
        fontFamily = if (code) FontFamily.Monospace else null,
    )
}
