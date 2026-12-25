package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.documents.importing.fingerprintStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PasteTextTest {
    private val root: File = Files.createTempDirectory("kouhi-paste-test").toFile()

    @After
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun typedTitleWinsTrimmed() {
        assertEquals(
            "Winter Letters",
            pasteTitleFromDraft("  Winter Letters \t", "Dear Kouhi — it’s raining…\nMore text"),
        )
        assertEquals("Only title", pasteTitleFromDraft("Only title", ""))
    }

    @Test
    fun blankTitleUsesFirstNonBlankLineTrimmed() {
        val text = "\n \t\r\n  Winter Letters  \n\nDear Kouhi — it’s raining in Banyuwangi…"

        assertEquals("Winter Letters", pasteTitleFromDraft("", text))
        assertEquals("Winter Letters", pasteTitleFromDraft("   ", text))
        assertEquals("Winter Letters", pasteTitleFromDraft("\n\t", text))
    }

    @Test
    fun firstLineFallbackKeepsInnerSpacingAndHandlesEveryLineBreak() {
        assertEquals(
            "My   Winter\tLetters",
            pasteTitleFromDraft("", " \nMy   Winter\tLetters\nsecond line"),
        )
        assertEquals("Winter Letters", pasteTitleFromDraft("", "\r\n\r\n  Winter Letters  \r\nDears"))
        assertEquals("Winter Letters", pasteTitleFromDraft("", "first\nsecond".replace('\n', '\r')))
    }

    @Test
    fun titleInputStaysOnOneLine() {
        assertEquals("Winter Letters", pasteTitleInput("Winter\nLetters"))
        assertEquals("Winter Letters", pasteTitleInput("Winter\r\nLetters"))
        assertEquals("Winter Letters", pasteTitleInput("Winter\rLetters"))
        assertEquals("  keep outer spaces  ", pasteTitleInput("  keep outer spaces  "))
        assertEquals("Winter Letters", pasteTitleFromDraft("  Winter\nLetters  ", ""))
    }

    @Test
    fun blankTitleAndWhitespaceTextGiveNoTitle() {
        assertEquals("", pasteTitleFromDraft("  \t ", "   \n\t\r\n  "))
        assertEquals("", pasteTitleFromDraft("", ""))
    }

    @Test
    fun anyCharacterInTitleOrTextCountsAsADraft() {
        assertFalse(pasteHasDraft("", ""))
        assertTrue(pasteHasDraft(" ", ""))
        assertTrue(pasteHasDraft("", "\n"))
        assertTrue(pasteHasDraft("", "a"))
        assertTrue(pasteHasDraft("a", ""))
        assertTrue(pasteHasDraft("Winter", "Dear"))
    }

    @Test
    fun importNeedsNonWhitespaceText() {
        assertFalse(pasteCanImport(""))
        assertFalse(pasteCanImport("   "))
        assertFalse(pasteCanImport("\n\t\r\n "))
        assertTrue(pasteCanImport("a"))
        assertTrue(pasteCanImport("  a  "))
        assertTrue(pasteCanImport("\n  Dear Kouhi  \n"))
    }

    @Test
    fun characterCountUsesEnUsThousandsCommas() {
        assertEquals("0", pasteCharacterCount(0))
        assertEquals("1", pasteCharacterCount(1))
        assertEquals("999", pasteCharacterCount(999))
        assertEquals("1,000", pasteCharacterCount(1_000))
        assertEquals("12,345", pasteCharacterCount(12_345))
        assertEquals("1,234,567", pasteCharacterCount(1_234_567))
    }

    @Test
    fun pasteAtCursorInsertsWithoutOverwriting() {
        val middle = insertPastedText("Hello world", 5, 5, " big")
        assertEquals("Hello big world", middle.text)
        assertEquals(9, middle.cursor)

        val start = insertPastedText("world", 0, 0, "Hello ")
        assertEquals("Hello world", start.text)
        assertEquals(6, start.cursor)

        val end = insertPastedText("Hello", 5, 5, " world")
        assertEquals("Hello world", end.text)
        assertEquals(11, end.cursor)
    }

    @Test
    fun pasteReplacesOnlyTheSelectedRange() {
        val replaced = insertPastedText("Hello brave world", 6, 11, "dear")
        assertEquals("Hello dear world", replaced.text)
        assertEquals(10, replaced.cursor)

        val reversed = insertPastedText("Hello brave world", 11, 6, "dear")
        assertEquals("Hello dear world", reversed.text)
        assertEquals(10, reversed.cursor)

        val everything = insertPastedText("old", 0, 3, "new")
        assertEquals("new", everything.text)
        assertEquals(3, everything.cursor)
    }

    @Test
    fun pasteClampsOddSelectionsAndKeepsSurroundingCharactersByteForByte() {
        val text = "  Dear Kouhi — 12.500!\r\n\r\n  Indented line  \n"
        val after = insertPastedText(text, 2, 2, "Dear ")
        assertTrue(after.text.startsWith("  Dear Dear Kouhi — 12.500!"))
        assertTrue(after.text.endsWith("\r\n\r\n  Indented line  \n"))

        val clamped = insertPastedText(text, -4, 9999, "X")
        assertEquals("X", clamped.text)
        assertEquals(1, clamped.cursor)

        val emoji = insertPastedText("a😀b", 1, 3, "X")
        assertEquals("aXb", emoji.text)
        assertEquals(2, emoji.cursor)
    }

    @Test
    fun fingerprintMatchesUtf8ByteSizeAndSha256() {
        val text = "Café costs: 12.500 — paid, 03/01/2026!\r\n\r\n  Indented  \n"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val fromStream = fingerprintStream(bytes.inputStream())

        assertEquals(fromStream, pastedTextFingerprint(text))
        assertEquals(bytes.size.toLong(), pastedTextFingerprint(text).size)

        assertTrue(pastedTextFingerprint("trailing ").size > pastedTextFingerprint("trailing").size)
        assertTrue(
            pastedTextFingerprint("line\nbreak").sha256 != pastedTextFingerprint("line\r\nbreak").sha256,
        )
        assertEquals(pastedTextFingerprint("same"), pastedTextFingerprint("same"))
    }

    @Test
    fun pastedTextFileKeepsEveryByteAndIsATxtFile() {
        val directory = File(root, "imports")
        val text = "Dear Kouhi — it’s raining in Banyuwangi…\n\n  “Don’t wait up,” she wrote.  \r\n\r\n  "
        val bytes = text.toByteArray(Charsets.UTF_8)

        val file = writePastedTextFile(directory, bytes, id = "paste-1")

        assertEquals(File(directory, "paste-1.txt"), file)
        assertTrue(file.isFile)
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(text, file.readText(Charsets.UTF_8))
        assertFalse(File(directory, "paste-1.part").exists())
        assertTrue(directory.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test
    fun pastedTextFileUsesUniqueTxtNamesByDefault() {
        val directory = File(root, "imports")
        val bytes = "same text".toByteArray()

        val first = writePastedTextFile(directory, bytes)
        val second = writePastedTextFile(directory, bytes)

        assertTrue(first.name.endsWith(".txt"))
        assertTrue(second.name.endsWith(".txt"))
        assertTrue(first != second)
        assertEquals(setOf(first, second), directory.listFiles()!!.toSet())
    }

    @Test
    fun pastedTextWriteFailsPlainlyWhenTheDirectoryCannotBeCreated() {
        val blocked = File(root, "not-a-folder").apply { writeText("file") }

        try {
            writePastedTextFile(blocked, "text".toByteArray(), id = "blocked")
            fail("Expected an IOException when the imports folder is a file")
        } catch (_: IOException) {
        }
        assertTrue(blocked.isFile)
    }
}
