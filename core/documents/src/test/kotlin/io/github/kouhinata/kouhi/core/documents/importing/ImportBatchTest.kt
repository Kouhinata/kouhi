package io.github.kouhinata.kouhi.core.documents.importing

import io.github.kouhinata.kouhi.core.documents.pdf.PdfOpenException
import io.github.kouhinata.kouhi.core.documents.pdf.PdfProblem
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportBatchTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun failureForFormat(fileName: String, file: File): ImportFailure? = try {
        FormatInspector.inspect(file, fileName)
        null
    } catch (error: ImportProblemException) {
        error.failure
    }

    @Test fun failureForMapsEveryErrorKind() {
        assertEquals(
            ImportFailure.Damaged("EPUB"),
            failureFor(ImportProblemException(ImportFailure.Damaged("EPUB"))),
        )
        assertEquals(
            ImportFailure.Pdf(PdfProblem.PASSWORD_REQUIRED),
            failureFor(PdfOpenException(PdfProblem.PASSWORD_REQUIRED)),
        )
        assertEquals(ImportFailure.PermissionDenied, failureFor(SecurityException("nope")))
        assertEquals(ImportFailure.OutOfMemory, failureFor(OutOfMemoryError("low")))
        assertTrue(failureFor(IOException("disk full")) is ImportFailure.Unreadable)
        assertTrue(failureFor(IllegalStateException("broken")) is ImportFailure.Unreadable)
    }

    @Test fun runnerKeepsGoingAfterFailuresAndReportsProgress() {
        val seen = ArrayList<Int>()
        val runner = ImportBatchRunner<Int> { index, _ ->
            seen += index
            when (index) {
                0 -> 10
                1 -> throw ImportProblemException(ImportFailure.Damaged("TXT"))
                2 -> throw PdfOpenException(PdfProblem.DAMAGED)
                3 -> throw SecurityException("no access")
                4 -> throw OutOfMemoryError()
                5 -> throw IOException("disk full")
                else -> index
            }
        }
        val progress = ArrayList<Pair<Int, Int>>()
        val outcomes = runner.run(listOf("a", "b", "c", "d", "e", "f", "g")) { done, total ->
            progress += done to total
        }
        assertEquals(7, outcomes.size)
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), seen)
        assertTrue(outcomes[0].succeeded)
        assertEquals(10, outcomes[0].result)
        assertEquals(ImportFailure.Damaged("TXT"), outcomes[1].failure)
        assertEquals(ImportFailure.Pdf(PdfProblem.DAMAGED), outcomes[2].failure)
        assertEquals(ImportFailure.PermissionDenied, outcomes[3].failure)
        assertEquals(ImportFailure.OutOfMemory, outcomes[4].failure)
        assertTrue(outcomes[5].failure is ImportFailure.Unreadable)
        assertTrue(outcomes[6].succeeded)
        assertEquals("g", outcomes[6].displayName)
        assertNull(outcomes[6].failure)
        assertEquals(7, progress.size)
        assertEquals(1 to 7, progress.first())
        assertEquals(7 to 7, progress.last())
        assertNotNull(outcomes[1].failure)
        assertFalse(outcomes[1].succeeded)
    }

    @Test fun cancellationIsNotSwallowed() {
        val runner = ImportBatchRunner<Int> { _, _ -> throw CancellationException("cancelled") }
        try {
            runner.run(listOf("a", "b"))
            fail("Expected cancellation to propagate")
        } catch (_: CancellationException) {
            // expected
        }
    }

    @Test fun fiveHundredMixedFilesNeverAbortTheBatch() {
        val names = ArrayList<String>()
        val files = LinkedHashMap<String, File>()
        val expectedFailures = LinkedHashMap<String, ImportFailure?>()
        for (index in 0 until 500) {
            val fileName: String
            val file: File
            val expected: ImportFailure?
            when {
                index % 50 == 0 -> {
                    fileName = "file%03d.txt".format(index)
                    file = temp.newFile(fileName).also { it.writeBytes(ByteArray(0)) }
                    expected = ImportFailure.EmptyFile
                }
                index % 37 == 0 -> {
                    fileName = "file%03d.xyz".format(index)
                    file = temp.newFile(fileName).also { it.writeText("odd") }
                    expected = ImportFailure.UnsupportedFormat("xyz")
                }
                index % 41 == 0 -> {
                    fileName = "file%03d.pdf".format(index)
                    file = temp.newFile(fileName).also { it.writeText("not a pdf") }
                    expected = ImportFailure.Damaged("PDF")
                }
                index % 43 == 0 -> {
                    fileName = "file%03d.zip".format(index)
                    file = temp.newFile(fileName).also { it.writeText("zip") }
                    expected = ImportFailure.ArchiveNotSupported("ZIP")
                }
                index % 29 == 0 -> {
                    fileName = "file%03d.html".format(index)
                    file = temp.newFile(fileName).also {
                        it.writeText("<html><head><title>Page $index</title></head></html>")
                    }
                    expected = null
                }
                else -> {
                    fileName = "file%03d.txt".format(index)
                    file = temp.newFile(fileName).also { it.writeText("Sample $index") }
                    expected = null
                }
            }
            names += fileName
            files[fileName] = file
            expectedFailures[fileName] = expected
        }
        val progress = ArrayList<Int>()
        val runner = ImportBatchRunner<ImportMetadata> { _, displayName ->
            FormatInspector.inspect(files.getValue(displayName), displayName, null)
        }
        val outcomes = runner.run(names) { done, _ -> progress += done }
        assertEquals(500, outcomes.size)
        assertEquals((1..500).toList(), progress)
        var successes = 0
        var failures = 0
        for (outcome in outcomes) {
            val expected = expectedFailures.getValue(outcome.displayName)
            val actual = outcome.failure ?: failureForFormat(outcome.displayName, files.getValue(outcome.displayName))
            if (expected == null) {
                assertNull("${outcome.displayName} should import", actual)
                assertNotNull("${outcome.displayName} should have metadata", outcome.result)
                assertTrue(outcome.succeeded)
                successes++
            } else {
                assertEquals(outcome.displayName, expected, actual)
                assertFalse(outcome.succeeded)
                failures++
            }
        }
        assertTrue(successes > 0)
        assertTrue(failures > 0)
        assertEquals(500, successes + failures)
        assertEquals(10, outcomes.count { it.failure == ImportFailure.EmptyFile })
        for ((index, outcome) in outcomes.withIndex()) {
            assertEquals(names[index], outcome.displayName)
        }
    }
}
