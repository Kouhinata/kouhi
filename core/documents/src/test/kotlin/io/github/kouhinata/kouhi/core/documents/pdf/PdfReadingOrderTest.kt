package io.github.kouhinata.kouhi.core.documents.pdf

import io.github.kouhinata.kouhi.core.model.PageRect
import io.github.kouhinata.kouhi.core.model.TextBox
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

    @Test fun platformWordSelectionsKeepColumnsTogether() {
        val text = "L0 R0\nL1 R1\nL2 R2"
        val rects = mapOf(
            "L0" to line(0.1f, 0), "R0" to line(0.55f, 0),
            "L1" to line(0.1f, 1), "R1" to line(0.55f, 1),
            "L2" to line(0.1f, 2), "R2" to line(0.55f, 2),
        )
        val positions = mutableListOf<Triple<Int, Int, String>>()
        val layer = wordTextLayer(text) { start, stop, word ->
            positions += Triple(start, stop, word)
            rects[word]
        }
        assertEquals("L0\nL1\nL2\nR0\nR1\nR2", layer!!.text)
        assertEquals(
            listOf(
                Triple(0, 2, "L0"), Triple(3, 5, "R0"),
                Triple(6, 8, "L1"), Triple(9, 11, "R1"),
                Triple(12, 14, "L2"), Triple(15, 17, "R2"),
            ),
            positions,
        )
    }

    @Test fun platformWordsKeepSingleColumnTextExactly() {
        val text = "one two\r\nthree "
        val rects = listOf(line(0.1f, 0), line(0.25f, 0), line(0.1f, 1))
        var token = 0
        val layer = wordTextLayer(text) { _, _, word ->
            assertEquals(listOf("one", "two", "three")[token], word)
            rects[token++]
        }
        assertEquals(text, layer!!.text)
        assertEquals(TextBox(0, 3, rects[0]), layer.boxes[0])
        assertEquals(TextBox(4, 7, rects[1]), layer.boxes[1])
        assertEquals(TextBox(9, 14, rects[2]), layer.boxes[2])
    }

    @Test fun platformWordRangesCountCodePoints() {
        val text = "\uD83D\uDE00 hi"
        val positions = mutableListOf<Triple<Int, Int, String>>()
        val layer = wordTextLayer(text) { start, stop, word ->
            positions += Triple(start, stop, word)
            line(0.1f, 0)
        }
        assertEquals(listOf(Triple(0, 1, "\uD83D\uDE00"), Triple(2, 4, "hi")), positions)
        assertEquals(text, layer!!.text)
    }

    @Test fun platformWordsGiveUpWhenAWordHasNoBox() {
        assertNull(wordTextLayer("one two") { _, _, _ -> null })
    }
}
