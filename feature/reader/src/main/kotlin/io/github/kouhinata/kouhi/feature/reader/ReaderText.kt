package io.github.kouhinata.kouhi.feature.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.TextBlock

/**
 * One text block's original characters with its inline styles applied (K-04, T-202).
 * Span ranges are clamped to the text; links wait for their own task (T-220).
 */
internal fun readerAnnotatedText(block: TextBlock): AnnotatedString {
    val text = block.text
    if (block.spans.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        for (span in block.spans) {
            val style = span.style.toSpanStyle() ?: continue
            val start = span.start.coerceIn(0, text.length)
            val end = span.end.coerceIn(start, text.length)
            if (start < end) addStyle(style, start, end)
        }
    }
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
