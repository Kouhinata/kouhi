package io.github.kouhinata.kouhi.core.documents.importing

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.Base64
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FormatInspectorTest {
    @get:Rule
    val temp = TemporaryFolder()

    // ---- fixture helpers --------------------------------------------------------------------

    private fun file(name: String, bytes: ByteArray): File =
        temp.newFile(name).also { it.writeBytes(bytes) }

    private fun textFile(name: String, text: String): File = file(name, text.toByteArray(Charsets.UTF_8))

    private fun zipFile(name: String, entries: Map<String, ByteArray>, directories: List<String> = emptyList()): File {
        val target = temp.newFile(name)
        ZipOutputStream(target.outputStream()).use { zip ->
            for (directory in directories) {
                zip.putNextEntry(ZipEntry(directory))
                zip.closeEntry()
            }
            for ((entryName, bytes) in entries) {
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return target
    }

    private fun pngBytes(marker: Byte = 1): ByteArray =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, marker)

    private fun jpegBytes(marker: Byte = 2): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), marker, 0, 0, 0)

    private fun putShort(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    private fun putInt(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }

    private fun utf8(text: String): ByteArray = text.toByteArray(Charsets.UTF_8)

    private fun assertFailure(format: String, file: File, block: (ImportFailure) -> Unit) {
        try {
            FormatInspector.inspect(file, format)
            fail("Expected an import failure for ${file.name}")
        } catch (error: ImportProblemException) {
            block(error.failure)
        }
    }

    private fun assertFailureName(name: String, file: File, block: (ImportFailure) -> Unit) {
        try {
            FormatInspector.inspect(file, name)
            fail("Expected an import failure for $name")
        } catch (error: ImportProblemException) {
            block(error.failure)
        }
    }

    // ---- general failures -------------------------------------------------------------------

    @Test fun missingAndEmptyFilesFailWithPlainReasons() {
        val missing = File(temp.root, "missing.txt")
        assertFailureName("missing.txt", missing) { assertEquals(ImportFailure.Unreadable(null), it) }
        val empty = file("empty.txt", ByteArray(0))
        assertFailureName("empty.txt", empty) { assertEquals(ImportFailure.EmptyFile, it) }
    }

    @Test fun unsupportedArchivesAndContainersAreNamed() {
        val bytes = utf8("data")
        assertFailure("notes.xyz", file("notes.xyz", bytes)) {
            assertEquals(ImportFailure.UnsupportedFormat("xyz"), it)
        }
        assertFailure("README", file("README", bytes)) {
            assertEquals(ImportFailure.UnsupportedFormat(null), it)
        }
        assertFailure("bundle.zip", file("bundle.zip", bytes)) {
            assertEquals(ImportFailure.ArchiveNotSupported("ZIP"), it)
        }
        assertFailure("bundle.rar", file("bundle.rar", bytes)) {
            assertEquals(ImportFailure.ArchiveNotSupported("RAR"), it)
        }
        assertFailure("comic.cbr", file("comic.cbr", bytes)) {
            assertEquals(ImportFailure.ContainerNotSupported("CBR"), it)
        }
        assertFailure("comic.cb7", file("comic.cb7", bytes)) {
            assertEquals(ImportFailure.ContainerNotSupported("CB7"), it)
        }
    }

    // ---- EPUB -------------------------------------------------------------------------------

    private val containerXml = """
        <?xml version="1.0"?>
        <container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0">
          <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>
    """.trimIndent()

    private fun epubOpf(coverMeta: String, coverItem: String): String = """
        <?xml version="1.0"?>
        <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="2.0">
          <metadata>
            <dc:title>  The
              Moon  </dc:title>
            <dc:creator>Lin</dc:creator>
            $coverMeta
          </metadata>
          <manifest>
            $coverItem
            <item id="chapter" href="text/chapter.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
        </package>
    """.trimIndent()

    private fun epub(name: String, extra: Map<String, ByteArray> = emptyMap(), opf: String? = null, coverEntry: String = "OEBPS/images/cover.png"): File {
        val entries = LinkedHashMap<String, ByteArray>()
        entries["mimetype"] = utf8("application/epub+zip")
        entries["META-INF/container.xml"] = utf8(containerXml)
        entries["OEBPS/content.opf"] = utf8(
            opf ?: epubOpf(
                """<meta name="cover" content="cover"/>""",
                """<item id="cover" href="images/cover.png" media-type="image/png"/>""",
            ),
        )
        entries[coverEntry] = pngBytes(7)
        entries.putAll(extra)
        return zipFile(name, entries)
    }

    @Test fun epubReadsTitleAuthorAndCover() {
        val metadata = FormatInspector.inspect(epub("moon.epub"), "moon.epub")
        assertEquals("The Moon", metadata.title)
        assertEquals("Lin", metadata.author)
        assertEquals("image/png", metadata.coverMime)
        assertArrayEquals(pngBytes(7), metadata.coverBytes!!)
    }

    @Test fun epubFindsCoverImagePropertyAndPercentEncodedPath() {
        val opf = epubOpf(
            coverMeta = "",
            coverItem = """<item id="c" href="images/cover%20art.png" properties="cover-image" media-type="image/png"/>""",
        )
        val book = epub("prop.epub", opf = opf, coverEntry = "OEBPS/images/cover art.png")
        val metadata = FormatInspector.inspect(book, "prop.epub")
        assertTrue(opf.contains("cover-image"))
        assertEquals("image/png", metadata.coverMime)
        assertArrayEquals(pngBytes(7), metadata.coverBytes!!)
    }

    @Test fun epubWithoutCoverStillImports() {
        val opf = epubOpf("", """<item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/>""")
        val book = epub("nocover.epub", opf = opf)
        val metadata = FormatInspector.inspect(book, "nocover.epub")
        assertEquals("The Moon", metadata.title)
        assertNull(metadata.coverBytes)
        assertNull(metadata.coverMime)
    }

    @Test fun epubDrmIsRejectedButFontObfuscationIsAllowed() {
        val encrypted = """
            <?xml version="1.0"?>
            <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"
                xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData>
                <enc:EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>
              </enc:EncryptedData>
            </encryption>
        """.trimIndent()
        val drmBook = epub("locked.epub", extra = mapOf("META-INF/encryption.xml" to utf8(encrypted)))
        assertFailure("locked.epub", drmBook) {
            assertEquals(ImportFailure.DrmProtected("EPUB"), it)
        }
        val rightsBook = epub("rights.epub", extra = mapOf("META-INF/rights.xml" to utf8("<rights/>")))
        assertFailure("rights.epub", rightsBook) {
            assertEquals(ImportFailure.DrmProtected("EPUB"), it)
        }
        val fontObfuscated = """
            <?xml version="1.0"?>
            <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"
                xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData>
                <enc:EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
              </enc:EncryptedData>
            </encryption>
        """.trimIndent()
        val openBook = epub("fonts.epub", extra = mapOf("META-INF/encryption.xml" to utf8(fontObfuscated)))
        assertEquals("The Moon", FormatInspector.inspect(openBook, "fonts.epub").title)
    }

    @Test fun epubDamageEmptyAndOversize() {
        val notZip = textFile("fake.epub", "plain text")
        assertFailure("fake.epub", notZip) { assertEquals(ImportFailure.Damaged("EPUB"), it) }

        val emptyZip = zipFile("empty.epub", emptyMap(), directories = listOf("empty/"))
        assertFailure("empty.epub", emptyZip) { assertEquals(ImportFailure.EmptyArchive("EPUB"), it) }

        val noContainer = zipFile("nocon.epub", mapOf("mimetype" to utf8("application/epub+zip")))
        assertFailure("nocon.epub", noContainer) { assertEquals(ImportFailure.Damaged("EPUB"), it) }

        val badXml = zipFile(
            "bad.epub",
            mapOf("META-INF/container.xml" to utf8("<container><broken")),
        )
        assertFailure("bad.epub", badXml) { assertEquals(ImportFailure.Damaged("EPUB"), it) }

        val hugeXml = ByteArray(4 * 1024 * 1024 + 1) { ' '.code.toByte() }
        val huge = zipFile("huge.epub", mapOf("META-INF/container.xml" to hugeXml))
        assertFailure("huge.epub", huge) { assertEquals(ImportFailure.TooLarge("EPUB"), it) }
    }

    @Test fun epubMissingCssOrCoverIsNotFatal() {
        val missingCover = epub(
            "missingcover.epub",
            opf = epubOpf(
                """<meta name="cover" content="cover"/>""",
                """<item id="cover" href="images/absent.png" media-type="image/png"/>""",
            ),
            coverEntry = "OEBPS/images/other.png",
        )
        val metadata = FormatInspector.inspect(missingCover, "missingcover.epub")
        assertNull(metadata.coverBytes)
        assertEquals("The Moon", metadata.title)
    }

    // ---- CBZ / CBT --------------------------------------------------------------------------

    @Test fun cbzUsesNaturalOrderForCoverAndReadsComicInfo() {
        val entries = linkedMapOf(
            "page10.jpg" to jpegBytes(10),
            "__MACOSX/._page0.png" to pngBytes(99),
            ".hidden.png" to pngBytes(98),
            "page1.png" to pngBytes(3),
            "ComicInfo.xml" to utf8("<ComicInfo><Title>Star Run</Title><Writer>Kai</Writer></ComicInfo>"),
        )
        val book = zipFile("star.cbz", entries)
        val metadata = FormatInspector.inspect(book, "star.cbz")
        assertEquals("Star Run", metadata.title)
        assertEquals("Kai", metadata.author)
        assertEquals("image/png", metadata.coverMime)
        assertArrayEquals(pngBytes(3), metadata.coverBytes!!)
    }

    @Test fun cbzBadComicInfoDoesNotFailImport() {
        val entries = mapOf(
            "001.jpg" to jpegBytes(1),
            "ComicInfo.xml" to utf8("<ComicInfo><Title>broken"),
        )
        val metadata = FormatInspector.inspect(zipFile("noinfo.cbz", entries), "noinfo.cbz")
        assertNull(metadata.title)
        assertEquals("image/jpeg", metadata.coverMime)
    }

    @Test fun cbzShiftJisEntryNamesFallBackFromUtf8() {
        val target = temp.newFile("shiftjis.cbz")
        ZipOutputStream(target.outputStream(), Charset.forName("Shift_JIS")).use { zip ->
            zip.putNextEntry(ZipEntry("第1話.jpg"))
            zip.write(jpegBytes(9))
            zip.closeEntry()
        }
        val metadata = FormatInspector.inspect(target, "shiftjis.cbz")
        assertEquals("image/jpeg", metadata.coverMime)
        assertArrayEquals(jpegBytes(9), metadata.coverBytes!!)
    }

    @Test fun cbzFailures() {
        val damaged = textFile("bad.cbz", "not a zip")
        assertFailure("bad.cbz", damaged) { assertEquals(ImportFailure.Damaged("CBZ"), it) }
        val empty = zipFile("empty.cbz", emptyMap(), directories = listOf("dir/"))
        assertFailure("empty.cbz", empty) { assertEquals(ImportFailure.EmptyArchive("CBZ"), it) }
        val noImages = zipFile("text.cbz", mapOf("readme.txt" to utf8("hi")))
        assertFailure("text.cbz", noImages) { assertEquals(ImportFailure.Damaged("CBZ"), it) }
    }

    private fun tarHeader(name: String, size: Long, typeFlag: Char = '0'): ByteArray {
        val header = ByteArray(512)
        val nameBytes = utf8(name)
        nameBytes.copyInto(header, 0, 0, minOf(nameBytes.size, 100))
        val sizeText = "%011o".format(Locale.ROOT, size).toByteArray(Charsets.US_ASCII)
        sizeText.copyInto(header, 124)
        header[156] = typeFlag.code.toByte()
        return header
    }

    private fun writeTarData(out: ByteArrayOutputStream, data: ByteArray) {
        out.write(data)
        out.write(ByteArray((512 - data.size % 512) % 512))
    }

    private fun tarBytes(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((name, data) in entries) {
            out.write(tarHeader(name, data.size.toLong()))
            writeTarData(out, data)
        }
        out.write(ByteArray(1024))
        return out.toByteArray()
    }

    private fun paxRecord(key: String, value: String): ByteArray {
        val body = " $key=$value\n"
        var length = body.toByteArray(Charsets.UTF_8).size + 1
        while (true) {
            val bytes = "$length$body".toByteArray(Charsets.UTF_8)
            if (bytes.size == length) return bytes
            length = bytes.size
        }
    }

    @Test fun cbtReadsCoverAndComicInfo() {
        val tar = tarBytes(
            listOf(
                "comic/page10.jpg" to jpegBytes(10),
                "comic/page2.png" to pngBytes(2),
                "comic/ComicInfo.xml" to utf8("<ComicInfo><Title>Tar Tale</Title><Writer>Sam</Writer></ComicInfo>"),
            ),
        )
        val book = file("tale.cbt", tar)
        val metadata = FormatInspector.inspect(book, "tale.cbt")
        assertEquals("Tar Tale", metadata.title)
        assertEquals("Sam", metadata.author)
        assertEquals("image/png", metadata.coverMime)
        assertArrayEquals(pngBytes(2), metadata.coverBytes!!)

        val empty = file("empty.cbt", ByteArray(1024))
        assertFailure("empty.cbt", empty) { assertEquals(ImportFailure.EmptyArchive("CBT"), it) }
        val short = file("short.cbt", ByteArray(10))
        assertFailure("short.cbt", short) { assertEquals(ImportFailure.Damaged("CBT"), it) }
        val noImages = file("noimg.cbt", tarBytes(listOf("readme.txt" to utf8("x"))))
        assertFailure("noimg.cbt", noImages) { assertEquals(ImportFailure.Damaged("CBT"), it) }
        val truncated = file("cut.cbt", tarBytes(listOf("a.png" to pngBytes())).copyOf(515))
        assertFailure("cut.cbt", truncated) { assertEquals(ImportFailure.Damaged("CBT"), it) }
    }

    @Test fun cbtReadsGnuLongNameAndPaxPathHeaders() {
        val longGnuName = "chapters/".repeat(15) + "gnu-page.png"
        assertTrue(longGnuName.length > 100)
        val gnu = ByteArrayOutputStream()
        val longData = utf8(longGnuName) + byteArrayOf(0)
        gnu.write(tarHeader("././@LongLink", longData.size.toLong(), 'L'))
        writeTarData(gnu, longData)
        gnu.write(tarHeader(longGnuName.take(100), pngBytes(7).size.toLong()))
        writeTarData(gnu, pngBytes(7))
        gnu.write(ByteArray(1024))
        val gnuMetadata = FormatInspector.inspect(file("gnu.cbt", gnu.toByteArray()), "gnu.cbt")
        assertEquals("image/png", gnuMetadata.coverMime)
        assertArrayEquals(pngBytes(7), gnuMetadata.coverBytes!!)

        val longPaxName = "chapters/".repeat(15) + "pax-page.jpg"
        assertTrue(longPaxName.length > 100)
        val pax = paxRecord("path", longPaxName)
        val paxArchive = ByteArrayOutputStream()
        paxArchive.write(tarHeader("PaxHeaders/pax-page", pax.size.toLong(), 'x'))
        writeTarData(paxArchive, pax)
        paxArchive.write(tarHeader("placeholder.bin", jpegBytes(8).size.toLong()))
        writeTarData(paxArchive, jpegBytes(8))
        paxArchive.write(ByteArray(1024))
        val paxMetadata = FormatInspector.inspect(file("pax.cbt", paxArchive.toByteArray()), "pax.cbt")
        assertEquals("image/jpeg", paxMetadata.coverMime)
        assertArrayEquals(jpegBytes(8), paxMetadata.coverBytes!!)
    }

    // ---- PalmDB / MOBI ----------------------------------------------------------------------

    private fun palmFile(
        fileName: String,
        palmName: String,
        palmType: String,
        palmCreator: String,
        records: List<ByteArray>,
    ): File {
        val header = ByteArray(78)
        val palmNameBytes = utf8(palmName)
        palmNameBytes.copyInto(header, 0, 0, minOf(palmNameBytes.size, 31))
        palmType.toByteArray(Charsets.US_ASCII).copyInto(header, 60)
        palmCreator.toByteArray(Charsets.US_ASCII).copyInto(header, 64)
        putShort(header, 76, records.size)
        val tableSize = records.size * 8
        val offsets = IntArray(records.size)
        var offset = 78 + tableSize
        for (index in records.indices) {
            offsets[index] = offset
            offset += records[index].size
        }
        val out = ByteArray(offset)
        header.copyInto(out)
        for (index in records.indices) {
            putInt(out, 78 + index * 8, offsets[index])
            records[index].copyInto(out, offsets[index])
        }
        return file(fileName, out)
    }

    private fun mobiRecord0(
        author: String?,
        exthTitle: String?,
        fullName: String,
        hasCover: Boolean,
        crypto: Int = 0,
    ): ByteArray {
        val headerLength = 232
        val exthOffset = 16 + headerLength
        val items = ArrayList<Pair<Int, ByteArray>>()
        if (author != null) items += 100 to utf8(author)
        if (exthTitle != null) items += 503 to utf8(exthTitle)
        if (hasCover) items += 201 to byteArrayOf(0, 0, 0, 0)
        val exthLength = 12 + items.sumOf { 8 + it.second.size }
        val exth = ByteArray(exthLength)
        "EXTH".toByteArray(Charsets.US_ASCII).copyInto(exth, 0)
        putInt(exth, 4, exthLength)
        putInt(exth, 8, items.size)
        var pos = 12
        for ((type, payload) in items) {
            putInt(exth, pos, type)
            putInt(exth, pos + 4, 8 + payload.size)
            payload.copyInto(exth, pos + 8)
            pos += 8 + payload.size
        }
        val nameBytes = utf8(fullName)
        val record0 = ByteArray(exthOffset + exthLength + nameBytes.size)
        putShort(record0, 0, 1)
        putShort(record0, 8, 1)
        putShort(record0, 12, crypto)
        "MOBI".toByteArray(Charsets.US_ASCII).copyInto(record0, 16)
        putInt(record0, 20, headerLength)
        putInt(record0, 28, 65001)
        putInt(record0, 84, exthOffset + exthLength)
        putInt(record0, 88, nameBytes.size)
        putInt(record0, 108, if (hasCover) 2 else -1)
        putInt(record0, 128, 0x40)
        exth.copyInto(record0, exthOffset)
        nameBytes.copyInto(record0, exthOffset + exthLength)
        return record0
    }

    private fun mobi(
        fileName: String,
        author: String? = "Mobi Author",
        exthTitle: String? = "Mobi Title",
        fullName: String = "Header Title",
        cover: ByteArray? = pngBytes(5),
        crypto: Int = 0,
    ): File {
        val records = ArrayList<ByteArray>()
        records += mobiRecord0(author, exthTitle, fullName, cover != null, crypto)
        records += utf8("Hello text")
        if (cover != null) records += cover
        return palmFile(fileName, "Palm Name", "BOOK", "MOBI", records)
    }

    @Test fun mobiReadsExthTitleAuthorAndCover() {
        val metadata = FormatInspector.inspect(mobi("book.mobi"), "book.mobi")
        assertEquals("Mobi Title", metadata.title)
        assertEquals("Mobi Author", metadata.author)
        assertEquals("image/png", metadata.coverMime)
        assertArrayEquals(pngBytes(5), metadata.coverBytes!!)

        val azw3 = FormatInspector.inspect(mobi("book.azw3", exthTitle = null), "book.azw3")
        assertEquals("Header Title", azw3.title)
        val noCover = FormatInspector.inspect(mobi("plain.azw", cover = null, exthTitle = null, author = null), "plain.azw")
        assertEquals("Header Title", noCover.title)
        assertNull(noCover.author)
        assertNull(noCover.coverBytes)
    }

    @Test fun palmDocAndDrmAndDamage() {
        val record0 = ByteArray(16)
        putShort(record0, 0, 1)
        val palmDoc = palmFile("old.prc", "Palm Book", "TEXt", "REAd", listOf(record0))
        assertEquals("Palm Book", FormatInspector.inspect(palmDoc, "old.prc").title)

        val locked = mobi("locked.mobi", crypto = 1)
        assertFailure("locked.mobi", locked) { assertEquals(ImportFailure.DrmProtected("MOBI"), it) }
        val lockedAzw3 = mobi("locked.azw3", crypto = 2)
        assertFailure("locked.azw3", lockedAzw3) { assertEquals(ImportFailure.DrmProtected("AZW3"), it) }

        val bad = textFile("bad.prc", "random bytes that are not a palm book at all")
        assertFailure("bad.prc", bad) { assertEquals(ImportFailure.Damaged("PRC"), it) }

        val truncated = file("cut.mobi", mobi("full.mobi").readBytes().copyOf(100))
        assertFailure("cut.mobi", truncated) { assertEquals(ImportFailure.Damaged("MOBI"), it) }

        val wrongMagic = palmFile("wrong.mobi", "Name", "BOOK", "MOBI", listOf(ByteArray(32)))
        assertFailure("wrong.mobi", wrongMagic) { assertEquals(ImportFailure.Damaged("MOBI"), it) }

        val exthLengthOffset = 78 + 3 * 8 + 16 + 232 + 4
        val badExth = mobi("source.mobi").readBytes().also { putInt(it, exthLengthOffset, 0x7FFFFFFF) }
        assertFailure("badexth.mobi", file("badexth.mobi", badExth)) {
            assertEquals(ImportFailure.Damaged("MOBI"), it)
        }
    }

    @Test fun mobiRejectsBadBoundsWithoutThrowingRawError() {
        val fileBytes = mobi("source.mobi").readBytes()
        putInt(fileBytes, 78, 0x7FFFFFFF)
        val broken = file("badtable.mobi", fileBytes)
        assertFailure("badtable.mobi", broken) { assertEquals(ImportFailure.Damaged("MOBI"), it) }
    }

    // ---- FB2 --------------------------------------------------------------------------------

    private fun fb2Xml(title: String = "Fire Bird", author: String = "Jane Doe", coverPng: ByteArray? = pngBytes(9)): String =
        buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""")
            append("""<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">""")
            append("<description><title-info>")
            append("<book-title>").append(title).append("</book-title>")
            append("<author><first-name>").append(author.substringBefore(' ')).append("</first-name>")
            append("<last-name>").append(author.substringAfter(' ', "")).append("</last-name></author>")
            if (coverPng != null) {
                append("""<coverpage><image l:href="#cover.png"/></coverpage>""")
            }
            append("</title-info></description><body/>")
            if (coverPng != null) {
                append("""<binary id="cover.png" content-type="image/png">""")
                append(Base64.getEncoder().encodeToString(coverPng))
                append("</binary>")
            }
            append("</FictionBook>")
        }

    @Test fun fb2ReadsMetadataAndBase64Cover() {
        val book = textFile("bird.fb2", fb2Xml())
        val metadata = FormatInspector.inspect(book, "bird.fb2")
        assertEquals("Fire Bird", metadata.title)
        assertEquals("Jane Doe", metadata.author)
        assertEquals("image/png", metadata.coverMime)
        assertArrayEquals(pngBytes(9), metadata.coverBytes!!)
    }

    @Test fun fb2WithoutCoverAndMalformedAndXxe() {
        val plain = FormatInspector.inspect(textFile("plain.fb2", fb2Xml(coverPng = null)), "plain.fb2")
        assertEquals("Fire Bird", plain.title)
        assertNull(plain.coverBytes)

        val broken = textFile("broken.fb2", "<FictionBook><description>")
        assertFailure("broken.fb2", broken) { assertEquals(ImportFailure.Damaged("FB2"), it) }

        val secret = textFile("secret.txt", "TOP-SECRET-VALUE")
        val xxe = """<?xml version="1.0"?><!DOCTYPE FictionBook [<!ENTITY xxe SYSTEM "${secret.toURI()}">]>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info>
            <book-title>&xxe;</book-title></title-info></description><body/></FictionBook>"""
        val xxeFile = textFile("xxe.fb2", xxe)
        val title = try {
            FormatInspector.inspect(xxeFile, "xxe.fb2").title
        } catch (error: ImportProblemException) {
            assertTrue(error.failure is ImportFailure.Damaged)
            null
        }
        assertTrue(title == null || !title.contains("TOP-SECRET"))
    }

    // ---- text formats -----------------------------------------------------------------------

    @Test fun plainTextMarkdownAndUtf16Pass() {
        assertEquals(ImportMetadata(), FormatInspector.inspect(textFile("notes.txt", "Hello world"), "notes.txt"))
        assertEquals(
            ImportMetadata(),
            FormatInspector.inspect(textFile("readme.md", "# Title\nBody"), "readme.md"),
        )
        val utf16 = file("wide.txt", byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 'H'.code.toByte(), 0, 'i'.code.toByte(), 0))
        assertEquals(ImportMetadata(), FormatInspector.inspect(utf16, "wide.txt"))
    }

    @Test fun binaryDisguisedAsTextIsRejected() {
        val binary = file("fake.txt", byteArrayOf('a'.code.toByte(), 0, 'b'.code.toByte()))
        assertFailure("fake.txt", binary) { assertEquals(ImportFailure.NotText("TXT"), it) }
        val binaryMd = file("fake.md", byteArrayOf(1, 0, 2))
        assertFailure("fake.md", binaryMd) { assertEquals(ImportFailure.NotText("MD"), it) }
    }

    @Test fun htmlTitleIsDecoded() {
        val html = textFile(
            "page.html",
            "<html><head><title>Tom &amp; Jerry &#39;s Day</title></head><body>x</body></html>",
        )
        assertEquals("Tom & Jerry 's Day", FormatInspector.inspect(html, "page.html").title)
        val noTitle = textFile("notitle.htm", "<html><body>Hi</body></html>")
        assertNull(FormatInspector.inspect(noTitle, "notitle.htm").title)
    }

    @Test fun htmlEntitiesDecodeOnceAndNamedOnesResolve() {
        // "&amp;lt;" is the six characters & l t ; in the page, not a "<" (K-04, T-111).
        val once = textFile(
            "once.html",
            "<title>1 &amp;lt; 2 &amp;#60; &#38;#60;</title>",
        )
        assertEquals("1 &lt; 2 &#60; &#60;", FormatInspector.inspect(once, "once.html").title)

        val named = textFile(
            "named.html",
            "<title>Caf&eacute; &mdash; d&eacute;j&agrave; &hellip; &copy; &#x2014; &Eacute;</title>",
        )
        assertEquals(
            "Café — déjà … © — É",
            FormatInspector.inspect(named, "named.html").title,
        )

        val unknown = textFile("unknown.html", "<title>A &frobnicate; B</title>")
        assertEquals("A &frobnicate; B", FormatInspector.inspect(unknown, "unknown.html").title)
    }

    @Test fun mhtmlAndRtfValidation() {
        val mhtml = textFile(
            "mail.mht",
            "MIME-Version: 1.0\r\nContent-Type: multipart/related; boundary=x\r\n\r\n--x\r\n" +
                "Content-Type: text/html\r\n\r\n<html><title>Mail</title></html>",
        )
        assertEquals("Mail", FormatInspector.inspect(mhtml, "mail.mht").title)
        val subject = textFile(
            "subject.mht",
            "MIME-Version: 1.0\r\nContent-Type: multipart/related; boundary=x\r\n" +
                "Subject: =?utf-8?Q?Caf=C3=A9_Page?=\r\n\r\n--x\r\n" +
                "Content-Type: text/html\r\n\r\n<p>no title</p>",
        )
        assertEquals("Café Page", FormatInspector.inspect(subject, "subject.mht").title)
        val badMhtml = textFile("bad.mht", "just some words")
        assertFailure("bad.mht", badMhtml) { assertEquals(ImportFailure.Damaged("MHTML"), it) }

        val rtf = textFile("doc.rtf", "{\\rtf1\\ansi Hello}")
        assertEquals(ImportMetadata(), FormatInspector.inspect(rtf, "doc.rtf"))
        val rtfBom = file("bom.rtf", byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + utf8("{\\rtf1 hi}"))
        assertEquals(ImportMetadata(), FormatInspector.inspect(rtfBom, "bom.rtf"))
        val badRtf = textFile("bad.rtf", "not rtf")
        assertFailure("bad.rtf", badRtf) { assertEquals(ImportFailure.Damaged("RTF"), it) }
    }

    // ---- DOCX / ODT -------------------------------------------------------------------------

    @Test fun docxReadsCoreProperties() {
        val entries = mapOf(
            "[Content_Types].xml" to utf8("""<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>"""),
            "word/document.xml" to utf8("""<?xml version="1.0"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body/></w:document>"""),
            "docProps/core.xml" to utf8(
                """<?xml version="1.0"?><cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Report</dc:title><dc:creator>Ada</dc:creator></cp:coreProperties>""",
            ),
        )
        val metadata = FormatInspector.inspect(zipFile("report.docx", entries), "report.docx")
        assertEquals("Report", metadata.title)
        assertEquals("Ada", metadata.author)

        val noBody = zipFile("nobody.docx", entries - "word/document.xml")
        assertFailure("nobody.docx", noBody) { assertEquals(ImportFailure.Damaged("DOCX"), it) }
        val empty = zipFile("empty.docx", emptyMap(), directories = listOf("dir/"))
        assertFailure("empty.docx", empty) { assertEquals(ImportFailure.EmptyArchive("DOCX"), it) }
        val contentTypes = zipFile("badtypes.docx", mapOf("[Content_Types].xml" to utf8("<Types><oops")))
        assertFailure("badtypes.docx", contentTypes) { assertEquals(ImportFailure.Damaged("DOCX"), it) }
        val notXml = zipFile(
            "notxml.docx",
            mapOf(
                "[Content_Types].xml" to utf8("<Types/>"),
                "word/document.xml" to utf8("plain words"),
            ),
        )
        assertFailure("notxml.docx", notXml) { assertEquals(ImportFailure.Damaged("DOCX"), it) }
    }

    @Test fun odtReadsMetaAndChecksMimetype() {
        val entries = mapOf(
            "mimetype" to utf8("application/vnd.oasis.opendocument.text"),
            "content.xml" to utf8("""<?xml version="1.0"?><office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"/>"""),
            "meta.xml" to utf8(
                """<?xml version="1.0"?><office:document-meta xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:meta="urn:oasis:names:tc:opendocument:xmlns:meta:1.0"><office:meta><dc:title>Notes</dc:title><meta:initial-creator>Bob</meta:initial-creator></office:meta></office:document-meta>""",
            ),
        )
        val metadata = FormatInspector.inspect(zipFile("notes.odt", entries), "notes.odt")
        assertEquals("Notes", metadata.title)
        assertEquals("Bob", metadata.author)

        val wrongMime = zipFile(
            "sheet.odt",
            entries + ("mimetype" to utf8("application/vnd.oasis.opendocument.spreadsheet")),
        )
        assertFailure("sheet.odt", wrongMime) { assertEquals(ImportFailure.Damaged("ODT"), it) }
        val noContent = zipFile("nocon.odt", entries - "content.xml")
        assertFailure("nocon.odt", noContent) { assertEquals(ImportFailure.Damaged("ODT"), it) }
    }

    // ---- PDF / video pure checks ------------------------------------------------------------

    @Test fun pdfHeaderIsCheckedInPureLayer() {
        assertEquals(ImportMetadata(), FormatInspector.inspect(textFile("doc.pdf", "%PDF-1.7\nbody"), "doc.pdf"))
        val noHeader = textFile("fake.pdf", "not a pdf")
        assertFailure("fake.pdf", noHeader) { assertEquals(ImportFailure.Damaged("PDF"), it) }
    }

    @Test fun supportedVideoExtensionsReturnEmptyMetadataForAndroidLayer() {
        for ((index, extension) in listOf("mp4", "mkv", "webm", "mov", "avi", "ts").withIndex()) {
            val video = file("clip$index.$extension", byteArrayOf(1, 2, 3))
            val metadata = FormatInspector.inspect(video, video.name)
            assertNotNull(metadata)
            assertNull(metadata.title)
        }
    }
}
