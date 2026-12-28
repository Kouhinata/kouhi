package io.github.kouhinata.kouhi.feature.reader

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.RubySpan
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
    fun splitSeamDisplayDropsOnlyOneTrailingLineBreak() {
        assertEquals("one\r\ntwo", readerAnnotatedText(TextBlock("one\r\ntwo\r\n"), dropTrailingLineBreak = true).text)
        assertEquals("one\r\ntwo\r\n", readerAnnotatedText(TextBlock("one\r\ntwo\r\n")).text)
        assertEquals("one\ntwo", readerAnnotatedText(TextBlock("one\ntwo\n"), dropTrailingLineBreak = true).text)
        assertEquals("one\r\ntwo", readerAnnotatedText(TextBlock("one\r\ntwo\r"), dropTrailingLineBreak = true).text)
        assertEquals("one\ntwo\n", readerAnnotatedText(TextBlock("one\ntwo\n\n"), dropTrailingLineBreak = true).text)
        assertEquals("one\r\ntwo", readerAnnotatedText(TextBlock("one\r\ntwo"), dropTrailingLineBreak = true).text)
        assertEquals("", readerAnnotatedText(TextBlock(""), dropTrailingLineBreak = true).text)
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

    @Test
    fun rubyReadingFollowsItsBaseAndKeepsOriginalCharacters() {
        val annotated = readerAnnotatedText(
            TextBlock(
                text = "Ruby 漢 done.",
                ruby = listOf(RubySpan(start = 5, end = 6, text = "かん")),
            ),
        )

        assertEquals("Ruby 漢(かん) done.", annotated.text)
        val reading = annotated.spanStyles.single()
        assertEquals(6, reading.start)
        assertEquals(10, reading.end)
        assertEquals(0.75.em, reading.item.fontSize)
    }

    @Test
    fun rubyInsertionShiftsExistingStyleRanges() {
        val annotated = readerAnnotatedText(
            TextBlock(
                text = "Ruby 漢 done.",
                spans = listOf(
                    TextSpan(start = 0, end = 4, style = InlineStyle(bold = true)),
                    TextSpan(start = 5, end = 6, style = InlineStyle(underline = true)),
                    TextSpan(start = 6, end = 11, style = InlineStyle(italic = true)),
                ),
                ruby = listOf(RubySpan(start = 5, end = 6, text = "かん")),
            ),
        )

        assertEquals("Ruby 漢(かん) done.", annotated.text)
        val byStyle = annotated.spanStyles.associateBy { it.start }
        assertEquals(4, byStyle.getValue(0).end)
        assertEquals(FontWeight.Bold, byStyle.getValue(0).item.fontWeight)
        assertEquals(5, byStyle.getValue(5).start)
        assertEquals(6, byStyle.getValue(5).end)
        assertEquals(TextDecoration.Underline, byStyle.getValue(5).item.textDecoration)
        assertEquals(10, byStyle.getValue(10).start)
        assertEquals(15, byStyle.getValue(10).end)
        assertEquals(FontStyle.Italic, byStyle.getValue(10).item.fontStyle)
    }

    @Test
    fun multipleRubiesStayInOrderAndStartAtBaseEndMovesAfterReading() {
        val annotated = readerAnnotatedText(
            TextBlock(
                text = "漢字abc",
                spans = listOf(TextSpan(start = 1, end = 2, style = InlineStyle(bold = true))),
                ruby = listOf(
                    RubySpan(start = 0, end = 1, text = "かん"),
                    RubySpan(start = 1, end = 2, text = "じ"),
                ),
            ),
        )

        assertEquals("漢(かん)字(じ)abc", annotated.text)
        val bold = annotated.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals(5, bold.start)
        assertEquals(6, bold.end)
        assertEquals("字", annotated.text.substring(bold.start, bold.end))
    }

    @Test
    fun invalidOrOverlappingRubySpansAreDroppedWithoutTouchingText() {
        val text = "abc"
        val annotated = readerAnnotatedText(
            TextBlock(
                text = text,
                ruby = listOf(
                    RubySpan(start = 2, end = 1, text = "x"),
                    RubySpan(start = -2, end = 0, text = "x"),
                    RubySpan(start = 3, end = 5, text = "x"),
                    RubySpan(start = 0, end = 1, text = ""),
                    RubySpan(start = 0, end = 2, text = "one"),
                    RubySpan(start = 1, end = 3, text = "overlap"),
                ),
            ),
        )

        assertEquals("ab(one)c", annotated.text)
        assertEquals(1, annotated.spanStyles.size)
    }
}
