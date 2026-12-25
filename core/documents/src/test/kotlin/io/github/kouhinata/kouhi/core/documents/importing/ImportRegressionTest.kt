package io.github.kouhinata.kouhi.core.documents.importing

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportRegressionTest {
    @get:Rule val folder = TemporaryFolder()

    private val print = StreamFingerprint(3L, "abc")

    @Test fun identicalFileInOneBatchIsFound() {
        val repeats = RepeatTracker(listOf(3L, 3L))
        assertNull(repeats.earlierName(print))
        repeats.record(print, "a.txt")
        assertEquals("a.txt", repeats.earlierName(print))
    }

    @Test fun aUniqueSizeIsNotRead() {
        val repeats = RepeatTracker(listOf(3L, 4L))
        assertNull(repeats.fingerprint(3L) { error("must not read") })
    }

    @Test fun oversizedFirstPageFallsBackToTheNextImage() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1)
        val book = folder.newFile("big.cbz")
        ZipOutputStream(book.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write(png.copyOf(13 * 1024 * 1024))
            zip.putNextEntry(ZipEntry("2.png"))
            zip.write(png)
        }
        assertEquals(png.size, FormatInspector.inspect(book, "big.cbz").coverBytes?.size)
    }

    @Test fun fb2OverFourMegabytesIsRead() {
        val book = file(
            "big.fb2",
            "<FictionBook><description><title-info><book-title>Big</book-title></title-info></description>" +
                "<body><p>" + "a".repeat(5 * 1024 * 1024) + "</p></body></FictionBook>",
        )
        assertEquals("Big", FormatInspector.inspect(book, "big.fb2").title)
    }

    @Test fun htmlTitleUsesTheDeclaredCharset() {
        val page = folder.newFile("p.html")
        page.writeBytes("<meta charset=windows-1252><title>Caf\u00e9</title>".toByteArray(charset("windows-1252")))
        assertEquals("Caf\u00e9", FormatInspector.inspect(page, "p.html").title)
    }

    @Test fun mhtmlTitleIsDecoded() {
        val page = file(
            "p.mhtml",
            "MIME-Version: 1.0\r\nContent-Type: multipart/related; boundary=\"x\"\r\n\r\n--x\r\n" +
                "Content-Type: text/html; charset=utf-8\r\nContent-Transfer-Encoding: quoted-printable\r\n\r\n" +
                "<meta charset=3Dutf-8><title>Caf=C3=A9 =\r\nbaru</title>\r\n--x--\r\n",
        )
        assertEquals("Caf\u00e9 baru", FormatInspector.inspect(page, "p.mhtml").title)
    }

    @Test fun titleSpacingInsideALineIsKept() {
        val page = file("s.html", "<title>\n  Two  spaces\n  here </title>")
        assertEquals("Two  spaces here", FormatInspector.inspect(page, "s.html").title)
    }

    private fun file(name: String, text: String): File = folder.newFile(name).apply { writeText(text) }
}
