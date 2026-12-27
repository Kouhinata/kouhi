package io.github.kouhinata.kouhi.feature.reader

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTextTest {
    @Test
    fun plainTextComesBackUntouchedWithNoStyles() {
        val text = "Line one\ncontinues here.\u00A0Kept as is."
        val annotated = readerAnnotatedText(TextBlock(text = text))

        assertEquals(text, annotated.text)
        assertTrue(annotated.spanStyles.isEmpty())
    }

    @Test
    fun spansStyleTheirRangeWithoutChangingAnyCharacter() {
        val text = "Hello brave world"
        val bold = InlineStyle(bold = true)
        val italicUnderline = InlineStyle(italic = true, underline = true)
        val code = InlineStyle(code = true, superscript = true)
        val annotated = readerAnnotatedText(
            TextBlock(
                text = text,
                spans = listOf(
                    TextSpan(start = 0, end = 5, style = bold),
                    TextSpan(start = 6, end = 11, style = italicUnderline),
                    TextSpan(start = 12, end = 17, style = code),
                ),
            ),
        )

        assertEquals(text, annotated.text)
        val spans = annotated.spanStyles
        assertEquals(3, spans.size)
        assertEquals(listOf(0, 6, 12), spans.map { it.start })
        assertEquals(listOf(5, 11, 17), spans.map { it.end })
        assertEquals(FontWeight.Bold, spans[0].item.fontWeight)
        assertNull(spans[0].item.fontStyle)
        assertEquals(FontStyle.Italic, spans[1].item.fontStyle)
        assertEquals(TextDecoration.Underline, spans[1].item.textDecoration)
        assertEquals(FontFamily.Monospace, spans[2].item.fontFamily)
        assertEquals(BaselineShift.Superscript, spans[2].item.baselineShift)
    }

    @Test
    fun outOfRangeAndEmptySpansAreClampedOrDropped() {
        val text = "abcde"
        val annotated = readerAnnotatedText(
            TextBlock(
                text = text,
                spans = listOf(
                    TextSpan(start = 10, end = 20, style = InlineStyle(bold = true)),
                    TextSpan(start = 4, end = 1, style = InlineStyle(italic = true)),
                    TextSpan(start = 3, end = 3, style = InlineStyle(underline = true)),
                    TextSpan(start = -2, end = 2, style = InlineStyle(bold = true)),
                ),
            ),
        )

        assertEquals(text, annotated.text)
        val spans = annotated.spanStyles
        assertEquals(1, spans.size)
        assertEquals(0, spans.single().start)
        assertEquals(2, spans.single().end)
        assertEquals(FontWeight.Bold, spans.single().item.fontWeight)
    }

    @Test
    fun emptyInlineStyleMapsToNothing() {
        assertNull(InlineStyle().toSpanStyle())
    }

    @Test
    fun combinedUnderlineAndStrikethroughKeepsBothLines() {
        val style = InlineStyle(underline = true, strikethrough = true).toSpanStyle()
        assertEquals(
            TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough)),
            style?.textDecoration,
        )
    }

    @Test
    fun scriptShiftsMapSuperscriptAndSubscript() {
        val sup = InlineStyle(superscript = true).toSpanStyle()
        val sub = InlineStyle(subscript = true).toSpanStyle()
        assertEquals(BaselineShift.Superscript, sup?.baselineShift)
        assertEquals(BaselineShift.Subscript, sub?.baselineShift)
    }

    @Test
    fun codeUsesMonospace() {
        val style = InlineStyle(code = true).toSpanStyle()
        assertEquals(FontFamily.Monospace, style?.fontFamily)
    }
}
