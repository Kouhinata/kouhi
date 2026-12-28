package io.github.kouhinata.kouhi.core.documents.pdf

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.FileDocumentSource
import io.github.kouhinata.kouhi.core.model.ContentsEntry
import io.github.kouhinata.kouhi.core.model.DocumentPosition
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfDocumentProviderTest {
    private class Fake(
        private val texts: List<String> = listOf("a", "b"),
        private val openProblem: PdfProblem? = null,
        private val brokenOutline: Boolean = false,
    ) : PdfEngine {
        var opened = 0
        var closed = 0
        var pagesRead = 0

        override fun openPages(file: File, password: String?): PdfPageImages {
            openProblem?.let { throw PdfOpenException(it) }
            opened++
            return object : PdfPageImages {
                override val pageCount = texts.size
                override fun encodedPage(index: Int, widthPx: Int) =
                    if (index < pageCount) byteArrayOf(index.toByte()) else error("no such page")
                override fun close() {
                    closed++
                }
            }
        }

        override fun contents(file: File, password: String?) =
            if (brokenOutline) throw IOException("bad outline") else listOf(ContentsEntry("One", 0, DocumentPosition(0)))

        override fun textBackend(file: File) = PdfTextBackend {
            object : PdfTextSession {
                override val pageCount = texts.size
                override fun readPage(index: Int): PageText {
                    pagesRead++
                    return PageText(index, texts[index])
                }
                override fun close() = Unit
            }
        }
    }

    private fun source(bytes: String = "%PDF-1.7") = FileDocumentSource(
        File.createTempFile("test", ".pdf").apply {
            deleteOnExit()
            writeText(bytes)
        },
    )

    private fun failure(engine: PdfEngine, bytes: String = "%PDF-1.7") = assertThrows(DocumentProblemException::class.java) {
        PdfDocumentProvider(engine).open(source(bytes))
    }.failure

    @Test fun eachPageIsOneImageBlockAndOneOpenServesThemAll() {
        val engine = Fake()
        val document = PdfDocumentProvider(engine).open(source())
        assertEquals(listOf(ImageSource.Page(0), ImageSource.Page(1)), document.blocks.map { (it as ImageBlock).source })
        assertEquals("One", document.contents.single().title)
        assertArrayEquals(byteArrayOf(1), document.content.renderPage(1, 100))
        assertEquals(1, engine.opened)
        assertThrows(IOException::class.java) { document.content.renderPage(9, 100) }
    }

    @Test fun openingAnotherPdfClosesTheFirst() {
        val engine = Fake()
        val first = PdfDocumentProvider(engine).open(source())
        PdfDocumentProvider(engine).open(source())
        assertEquals(1, engine.closed)
        assertArrayEquals(byteArrayOf(0), first.content.renderPage(0, 100))
        assertEquals(3, engine.opened)
    }

    @Test fun failuresSayWhy() {
        assertEquals(DocumentFailure.EmptyFile("PDF"), failure(Fake(), ""))
        assertEquals(DocumentFailure.PasswordRequired("PDF"), failure(Fake(openProblem = PdfProblem.PASSWORD_REQUIRED)))
        assertEquals(DocumentFailure.Damaged("PDF"), failure(Fake(openProblem = PdfProblem.DAMAGED)))
        assertEquals(DocumentFailure.Damaged("PDF", "no pages inside"), failure(Fake(texts = emptyList())))
    }

    @Test fun brokenOutlineStillOpens() {
        assertEquals(emptyList<ContentsEntry>(), PdfDocumentProvider(Fake(brokenOutline = true)).open(source()).contents)
    }

    @Test fun textCheckStopsAtTheFirstPageWithText() = runBlocking {
        val engine = Fake(listOf("", "words") + List(500) { "more" })
        val content = PdfDocumentProvider(engine).open(source()).content as PdfDocumentContent
        assertNull(content.textProblem())
        // The reader of pages may run a little ahead, but never through the whole file.
        assertTrue(engine.pagesRead < 502)
    }

    @Test fun scannedPdfSaysItHasNoText() = runBlocking {
        val content = PdfDocumentProvider(Fake(listOf("", " "))).open(source()).content as PdfDocumentContent
        assertEquals(PdfTextEvent.Finished(TextStatus.NO_SEARCHABLE_TEXT), content.textProblem())
    }
}
