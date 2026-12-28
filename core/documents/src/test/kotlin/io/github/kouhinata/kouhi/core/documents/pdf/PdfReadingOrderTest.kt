package io.github.kouhinata.kouhi.core.documents.pdf

import io.github.kouhinata.kouhi.core.model.PageRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfReadingOrderTest {
    private fun line(left: Float, row: Int, width: Float = 0.35f) =
        PageRect(left, 0.1f + row * 0.03f, left + width, 0.12f + row * 0.03f)

    /** Two columns written row by row, the way some PDF makers store them. */
    private fun rows(leftText: String = "L", rightText: String = "R") = (0..2).flatMap { row ->
        listOf(
            PdfWord("$leftText$row", line(0.1f, row), if (row == 0) "" else "\n"),
            PdfWord("$rightText$row", line(0.55f, row), " "),
        )
    }

    @Test fun columnsAreReadOneAfterTheOther() {
        val layer = orderedTextLayer(rows())
        assertEquals("L0\nL1\nL2\nR0\nR1\nR2", layer.text)
        layer.boxes.forEach { assertEquals(layer.text[it.start] == 'L', it.rect.left < 0.5f) }
    }

    @Test fun rightToLeftScriptReadsTheRightColumnFirst() {
        assertEquals("ב0\nב1\nב2\nא0\nא1\nא2", orderedTextLayer(rows("א", "ב")).text)
    }

    @Test fun headingOverBothColumnsStaysBetweenThem() {
        val heading = PdfWord("HEAD", PageRect(0.1f, 0.02f, 0.9f, 0.05f))
        val words = listOf(heading) + rows().mapIndexed { i, word -> if (i == 0) word.copy(before = "\n") else word }
        assertEquals("HEAD\nL0\nL1\nL2\nR0\nR1\nR2", orderedTextLayer(words).text)
    }

    @Test fun singleColumnKeepsEngineTextExactly() {
        val words = (0..7).map { PdfWord("Line  $it,", line(0.1f, it, 0.8f), if (it == 0) "" else "\r\n") }
        val expected = words.joinToString("") { it.before + it.text } + "\n"
        assertEquals(expected, orderedTextLayer(words, "\n").text)
    }

    @Test fun narrowNumbersAreNotAColumn() {
        val rects = (0..5).flatMap { listOf(line(0.1f, it, 0.5f), line(0.85f, it, 0.04f)) }
        assertNull(columnOrder(rects))
    }

    @Test fun platformLinesAreReorderedWhenEveryLineHasABox() {
        val text = "L0\nR0\nL1\nR1\nL2\nR2"
        val rects = (0..2).flatMap { listOf(line(0.1f, it), line(0.55f, it)) }
        assertEquals("L0\nL1\nL2\nR0\nR1\nR2", lineTextLayer(text, rects).text)
        assertEquals(text, lineTextLayer(text, rects.dropLast(1)).text)
    }
}
