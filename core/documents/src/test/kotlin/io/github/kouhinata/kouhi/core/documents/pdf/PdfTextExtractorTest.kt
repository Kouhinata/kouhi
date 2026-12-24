package io.github.kouhinata.kouhi.core.documents.pdf

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextExtractorTest {
    private class Fake(private val pages: List<String?>) : PdfTextBackend {
        var closed = false
        override fun open(password: String?): PdfTextSession {
            if (password == "bad") throw PdfOpenException(PdfProblem.WRONG_PASSWORD)
            return object : PdfTextSession {
                override val pageCount = pages.size
                override fun readPage(index: Int) = PageText(index, pages[index] ?: error("broken page"))
                override fun close() {
                    closed = true
                }
            }
        }
    }

    private fun run(backend: PdfTextBackend, limits: TextLimits = TextLimits(), password: String? = null, first: Int = 0, clock: () -> Long = { 0 }) =
        runBlocking { PdfTextExtractor(backend, limits, clock = clock).extract(100, password, first).toList() }

    private fun status(events: List<PdfTextEvent>) = (events.last() as PdfTextEvent.Finished).status

    @Test fun pagesArriveStartingAtTheOneBeingRead() {
        val backend = Fake(listOf("a", "b", "c"))
        val events = run(backend, first = 1)
        assertEquals(listOf(1, 2, 0), events.filterIsInstance<PdfTextEvent.Page>().map { it.text.page })
        assertEquals(TextStatus.COMPLETE, status(events))
        assertTrue(backend.closed)
    }

    @Test fun scannedFileHasNoSearchableText() {
        assertEquals(TextStatus.NO_SEARCHABLE_TEXT, status(run(Fake(listOf("", "  ")))))
    }

    @Test fun oneBrokenPageDoesNotStopTheRest() {
        val events = run(Fake(listOf(null, "b")))
        assertTrue(events[1] is PdfTextEvent.PageFailed)
        assertEquals("b", (events[2] as PdfTextEvent.Page).text.text)
    }

    @Test fun sizeAndTimeGuards() {
        assertEquals(TextStatus.FILE_TOO_LARGE, status(run(Fake(listOf("a")), TextLimits(maxBytes = 10))))
        var now = 0L
        assertEquals(TextStatus.TIME_LIMIT, status(run(Fake(listOf("a", "b")), TextLimits(maxMillis = 5), clock = { now += 4; now })))
    }

    @Test fun wrongPasswordIsReported() {
        val failed = run(Fake(listOf("a")), password = "bad").single() as PdfTextEvent.Failed
        assertEquals(PdfProblem.WRONG_PASSWORD, failed.problem)
    }

    @Test fun outOfMemoryReportsThePage() {
        val backend = object : PdfTextBackend {
            override fun open(password: String?) = object : PdfTextSession {
                override val pageCount = 2
                override fun readPage(index: Int): PageText {
                    if (index == 1) throw OutOfMemoryError("test")
                    return PageText(index, "a")
                }
                override fun close() = Unit
            }
        }
        val failed = run(backend).last() as PdfTextEvent.Failed
        assertEquals(PdfProblem.OUT_OF_MEMORY, failed.problem)
        assertEquals(1, failed.page)
        assertEquals("", failed.detail)
    }

    @Test fun searchKeepsOriginalOffsets() {
        val page = PageText(2, "Naïve CAFÉ, café.", listOf(TextBox(6, 10, PageRect(0f, 0f, 1f, 1f))))
        val hits = TextSearch.find(listOf(page), "café").toList()
        assertEquals(listOf(TextLocator(2, 6, 10), TextLocator(2, 12, 16)), hits)
        assertEquals("CAFÉ", page.text.substring(hits[0].start, hits[0].end))
        assertEquals(1, page.rectsFor(hits[0].start, hits[0].end).size)
        assertEquals(0, TextSearch.find(listOf(page), "").count())
    }
}
