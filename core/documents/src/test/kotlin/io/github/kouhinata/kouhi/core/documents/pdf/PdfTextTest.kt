package io.github.kouhinata.kouhi.core.documents.pdf

import io.github.kouhinata.kouhi.core.model.PageRect
import io.github.kouhinata.kouhi.core.model.TextBox
import io.github.kouhinata.kouhi.core.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfTextTest {
    private val line1 = PageRect(0.1f, 0.1f, 0.6f, 0.15f)
    private val line2 = PageRect(0.1f, 0.2f, 0.4f, 0.25f)

    @Test fun lineBoxesUseOffsetsInTheOriginalText() {
        val text = "Kouhi reads\r\nmany books"
        val boxes = lineTextLayer(text, listOf(line1, line2)).boxes
        assertEquals(TextBox(0, 11, line1), boxes[0])
        assertEquals(TextBox(13, 23, line2), boxes[1])
        assertEquals(listOf(line2), PageText(0, text, boxes).rectsFor(14, 18))
    }

    @Test fun unexpectedLineCountStillCoversThePage() {
        val boxes = lineTextLayer("one line", listOf(line1, line2)).boxes
        assertEquals(listOf(TextBox(0, 8, line1), TextBox(0, 8, line2)), boxes)
        assertEquals(emptyList<TextBox>(), lineTextLayer("", listOf(line1)).boxes)
        assertEquals(emptyList<TextBox>(), lineTextLayer("one", emptyList()).boxes)
    }

    @Test fun pageTextIsTheSharedTextLayer() {
        val page = PageText(3, "one two", listOf(TextBox(0, 3, line1), TextBox(4, 7, line2)))
        assertEquals(TextLayer("one two", page.boxes), page.layer)
        assertEquals("one two", page.text)
        assertEquals(listOf(line1, line2), page.rectsFor(1, 6))
        assertEquals(TextLayer("same"), PageText(0, TextLayer("same")).layer)
    }
}
