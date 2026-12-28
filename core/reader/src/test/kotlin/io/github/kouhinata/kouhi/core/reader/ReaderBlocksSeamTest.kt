package io.github.kouhinata.kouhi.core.reader

import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.txt.TxtDocumentProvider
import io.github.kouhinata.kouhi.core.model.TextBlock
import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBlocksSeamTest {
    private class BytesSource(private val bytes: ByteArray) : DocumentSource {
        override val name: String = "seam.txt"
        override fun sizeBytes(): Long = bytes.size.toLong()
        override fun open(): InputStream = ByteArrayInputStream(bytes)
    }

    private fun txt(text: String) =
        TxtDocumentProvider().open(BytesSource(text.toByteArray(Charsets.UTF_8)))

    @Test
    fun splitTxtBlocksContinueWithoutIndentOrTrailingGapWhileTextStaysExact() {
        val original = buildString {
            for (number in 1..160) {
                append("Line ")
                append(number.toString().padStart(3, '0'))
                append(": The quick brown fox jumps over the lazy dog.\n")
            }
        }
        val document = txt(original)
        val raw = document.blocks.map { (it as TextBlock).text }
        assertTrue(raw.size >= 2)
        assertEquals(original, raw.joinToString(""))
        assertTrue(raw.dropLast(1).all { it.endsWith("\n") && !it.endsWith("\n\n") })

        val blocks = readerBlocks(document, "TXT")
        assertEquals(document.blocks.size, blocks.size)
        assertEquals(listOf(true) + List(blocks.lastIndex) { false }, blocks.map { it.firstParagraph })
        assertTrue(blocks.first().splitBeforeNext)
        assertFalse(blocks.first().splitContinuation)
        assertFalse(blocks.first().firstLineIndented)
        for (entry in blocks.drop(1)) {
            assertTrue(entry.splitContinuation)
            assertFalse(entry.firstLineIndented)
        }
        assertTrue(blocks.dropLast(1).all { it.splitBeforeNext })
        assertFalse(blocks.last().splitBeforeNext)
    }

    @Test
    fun genuineBlankLinesStayVisibleAndNextParagraphKeepsItsIndent() {
        val original = "First paragraph line.\n\nAfter the blank line.\n"
        val document = txt(original)
        val blocks = readerBlocks(document, "TXT")
        assertEquals(2, blocks.size)
        val first = blocks[0]
        assertFalse(first.splitBeforeNext)
        assertFalse(first.splitContinuation)
        assertEquals("First paragraph line.\n\n", (first.block as TextBlock).text)
        val second = blocks[1]
        assertFalse(second.splitContinuation)
        assertFalse(second.splitBeforeNext)
        assertTrue(second.firstLineIndented)
        assertEquals(original, blocks.joinToString("") { (it.block as TextBlock).text })
    }

    @Test
    fun longParagraphSplitBeforeAGenuineBlankLineStillFlagsOnlyTheSeam() {
        val longParagraph = buildString {
            for (number in 1..150) {
                append("Para line $number: The quick brown fox jumps over the lazy dog.\n")
            }
        }
        val original = longParagraph + "\nNext paragraph.\n"
        val document = txt(original)
        val blocks = readerBlocks(document, "TXT")
        assertTrue(blocks.size >= 3)
        assertTrue(blocks[0].splitBeforeNext)
        assertFalse(blocks[0].splitContinuation)
        val paragraphEnd = blocks[blocks.lastIndex - 1]
        assertTrue((paragraphEnd.block as TextBlock).text.endsWith("\n\n"))
        assertTrue(paragraphEnd.splitContinuation)
        assertFalse(paragraphEnd.splitBeforeNext)
        assertFalse(paragraphEnd.firstLineIndented)
        val afterBlank = blocks.last()
        assertEquals("Next paragraph.\n", (afterBlank.block as TextBlock).text)
        assertFalse(afterBlank.splitContinuation)
        assertFalse(afterBlank.splitBeforeNext)
        assertTrue(afterBlank.firstLineIndented)
    }
}
