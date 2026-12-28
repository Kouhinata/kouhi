package io.github.kouhinata.kouhi.core.documents.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportFormatTest {
    @Test fun everyFormatHasAUniqueCodeAndExtension() {
        val formats = ImportFormat.entries
        assertEquals(23, formats.size)
        assertEquals(formats.size, formats.map { it.code }.toSet().size)
        assertEquals(formats.size, formats.map { it.type to it.code }.toSet().size)
        for (format in formats) {
            assertTrue(format.code, format.code == format.code.lowercase())
            assertTrue(format.displayName.isNotEmpty())
        }
        assertEquals(listOf("book", "comic", "video"), ImportType.entries.map { it.value })
    }

    @Test fun detectorUsesExtensionThenArchiveThenMime() {
        assertEquals(DetectedFormat.Supported(ImportFormat.EPUB), FormatDetector.detect("Moon.EPUB"))
        assertEquals(DetectedFormat.Supported(ImportFormat.MARKDOWN), FormatDetector.detect("notes.markdown"))
        assertEquals(DetectedFormat.Supported(ImportFormat.HTML), FormatDetector.detect("page.htm"))
        assertEquals(DetectedFormat.Supported(ImportFormat.MHTML), FormatDetector.detect("mail.mht"))
        assertEquals(DetectedFormat.Supported(ImportFormat.TS), FormatDetector.detect("show.ts"))
        assertEquals(DetectedFormat.Archive("ZIP"), FormatDetector.detect("bundle.zip"))
        assertEquals(DetectedFormat.Archive("RAR"), FormatDetector.detect("bundle.rar"))
        assertEquals(DetectedFormat.Archive("7Z"), FormatDetector.detect("bundle.7z"))
        assertEquals(DetectedFormat.UnsupportedContainer("CBR"), FormatDetector.detect("comic.cbr"))
        assertEquals(DetectedFormat.UnsupportedContainer("CB7"), FormatDetector.detect("comic.cb7"))
        assertEquals(DetectedFormat.Unknown("xyz"), FormatDetector.detect("notes.xyz"))
        assertEquals(DetectedFormat.Unknown("folder"), FormatDetector.detect("notes.folder"))
        assertEquals(DetectedFormat.Unknown(null), FormatDetector.detect("README"))
        assertEquals(DetectedFormat.Unknown(null), FormatDetector.detect(".hidden"))
        assertEquals(DetectedFormat.Supported(ImportFormat.PDF), FormatDetector.detect("no-ext", "application/pdf"))
        assertEquals(
            DetectedFormat.Supported(ImportFormat.EPUB),
            FormatDetector.detect("book.epub", "application/octet-stream"),
        )
        assertEquals(DetectedFormat.Archive("ZIP"), FormatDetector.detect("x", "application/zip"))
        assertEquals(DetectedFormat.Unknown(null), FormatDetector.detect("x", "application/octet-stream"))
    }

    @Test fun extensionAndTitleHelpers() {
        assertEquals("epub", FormatDetector.extensionOf("dir/Moon.EPUB"))
        assertEquals("txt", FormatDetector.extensionOf("notes.TXT"))
        assertNull(FormatDetector.extensionOf("README"))
        assertNull(FormatDetector.extensionOf(".epub"))
        assertNull(FormatDetector.extensionOf("dot."))
        assertNull(FormatDetector.extensionOf("bad ext.t-x"))
        assertNull(FormatDetector.extensionOf("file." + "a".repeat(20)))
        assertEquals("My Book", FormatDetector.titleFromName("folder/My Book.epub"))
        assertEquals("README", FormatDetector.titleFromName("folder/README"))
        assertEquals("A.B", FormatDetector.titleFromName("A.B.mobi"))
    }

    @Test fun naturalCompareOrdersNumbersByValue() {
        val names = listOf("page10.png", "page2.png", "page1.png")
        val sorted = names.sortedWith { left, right -> naturalCompare(left, right) }
        assertEquals(listOf("page1.png", "page2.png", "page10.png"), sorted)
        assertTrue(naturalCompare("page2.png", "page10.png") < 0)
        assertTrue(naturalCompare("a2", "a02") < 0)
        assertEquals(0, naturalCompare("a1", "a1"))
        assertEquals(0, naturalCompare("Page1", "page1"))
    }

    @Test fun zipPathsAreNormalizedAndResolved() {
        assertEquals("OEBPS/images/cover.png", normalizeZipPath("./OEBPS/images/../images/cover.png"))
        assertEquals("images/a b.png", normalizeZipPath("images/a b.png"))
        assertEquals("a/b", normalizeZipPath("../a/b"))
        assertEquals("", normalizeZipPath("../../"))
        assertEquals("OEBPS/images/cover art.png", resolveZipPath("OEBPS", "images/cover%20art.png#frag"))
        assertEquals("top/x.png", resolveZipPath("OEBPS", "/top/x.png"))
        assertEquals("OEBPS/x.png", resolveZipPath("", "OEBPS/x.png"))
        assertEquals("png", "folder/a.PNG".extensionLower())
        assertEquals("", "noext".extensionLower())
    }

    @Test fun imageSniffing() {
        assertEquals("png", sniffImage(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertEquals("jpg", sniffImage(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals("gif", sniffImage("GIF89a".toByteArray(Charsets.US_ASCII)))
        assertEquals("webp", sniffImage("RIFF1234WEBP".toByteArray(Charsets.US_ASCII)))
        assertEquals("bmp", sniffImage("BMrest".toByteArray(Charsets.US_ASCII)))
        assertNull(sniffImage("<svg></svg>".toByteArray()))
        assertNull(sniffImage(byteArrayOf(1, 2, 3)))
    }
}
