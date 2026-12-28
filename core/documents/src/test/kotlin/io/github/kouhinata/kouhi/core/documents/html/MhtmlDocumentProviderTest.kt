package io.github.kouhinata.kouhi.core.documents.html

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.FileDocumentSource
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentMetadata
import io.github.kouhinata.kouhi.core.model.DocumentPosition
import io.github.kouhinata.kouhi.core.model.DocumentResource
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.LinkTarget
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import io.github.kouhinata.kouhi.core.model.TextLink
import io.github.kouhinata.kouhi.core.model.TextSpan
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.Base64
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class MhtmlDocumentProviderTest {
    private val provider = MhtmlDocumentProvider()

    private class BytesSource(
        override val name: String,
        private val bytes: ByteArray,
        private val knownSize: Long? = bytes.size.toLong(),
        private val onOpen: (() -> Unit)? = null,
    ) : DocumentSource {
        override fun sizeBytes(): Long? = knownSize
        override fun open(): InputStream {
            onOpen?.invoke()
            return ByteArrayInputStream(bytes)
        }
    }

    private fun textBytes(text: String): ByteArray = text.toByteArray(Charsets.UTF_8)

    private fun pngBytes(marker: Byte = 7): ByteArray =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, marker)

    private fun dataUri(bytes: ByteArray): String =
        "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)

    private fun failureOf(
        source: DocumentSource,
        opener: DocumentProvider = provider,
    ): DocumentFailure =
        assertThrows(DocumentProblemException::class.java) { opener.open(source) }.failure

    private fun failureOf(bytes: ByteArray, name: String = "page.mhtml"): DocumentFailure =
        failureOf(BytesSource(name, bytes))

    private fun textOf(document: Document): List<String> =
        document.blocks.filterIsInstance<TextBlock>().map { it.text }

    private fun base64Line(bytes: ByteArray): String =
        Base64.getMimeEncoder(72, "\r\n".toByteArray()).encodeToString(bytes)

    private fun multipart(
        htmlHeaders: String,
        htmlBody: String,
        extraParts: List<String>,
        topHeaders: String = "MIME-Version: 1.0\r\n" +
            "Content-Type: multipart/related; type=\"text/html\"; boundary=\"----=_Kouhi\"; start=\"<root@kouhi>\"\r\n" +
            "Subject: Archive Subject\r\n",
    ): String = buildString {
        append(topHeaders)
        append("\r\n------=_Kouhi\r\n")
        append(htmlHeaders)
        append("\r\n\r\n")
        append(htmlBody)
        for (part in extraParts) {
            append("\r\n------=_Kouhi\r\n")
            append(part)
        }
        append("\r\n------=_Kouhi--\r\n")
    }

    // ---- normal MHTML and original text ------------------------------------------------------

    @Test
    fun multipartMhtmlKeepsTextStylesLinksAndPictures() {
        val absolutePng = pngBytes(1)
        val cidPng = pngBytes(2)
        val relativePng = pngBytes(3)
        val inlinePng = pngBytes(4)

        val html = """
            <!DOCTYPE html>
            <html lang="en"><head>
            <meta charset="utf-8">
            <title> Saved   Page </title>
            <style>p { color: red }</style>
            <script>var x = 1 < 2;</script>
            </head><body>
            <h1 id="top">Archive — Café</h1>
            <p id="p1">  Two  spaces, <strong>bold</strong>, <em>italics</em>, <code>code()</code>,
               <s>old</s> and <u>new</u>. Entities: &ldquo;quoted&rdquo; &amp; &lt;safe&gt;. </p>
            <p id="cjk">日本語の文章。中文测试。한국어 문장.</p>
            <p id="p2">Absolute <img src="https://example.com/page/pic.png" alt="Abs">
               Relative <img src="pic-rel.png" alt="Rel">
               Cid <img src="cid:logo@kouhi" alt="Cid">
               Inline <img src="${dataUri(inlinePng)}" alt="Inline">
               Missing <img src="missing.png" alt="Gone"></p>
            <ul><li>First item</li><li>Second item</li></ul>
            <pre>kept   spacing
              second line</pre>
            <p id="p3"><a href="https://example.com/page/pic.png#top">Top</a> and
               <a href="#p1">Jump</a> <a href="other.html">Out</a></p>
            <script>document.write('<p>hidden</p>')</script>
            </body></html>
        """.trimIndent()
        val quotedHtml = html
            .replace("—", "=E2=80=94")
            .replace("Café", "Caf=C3=A9")
            .replace("日本語の文章。", "=E6=97=A5=E6=9C=AC=E8=AA=9E=E3=81=AE=E6=96=87=E7=AB=A0=E3=80=82")
            .replace("中文测试。", "=E4=B8=AD=E6=96=87=E6=B5=8B=E8=AF=95=E3=80=82")
            .replace("한국어 문장.", "=ED=95=9C=EA=B5=AD=EC=96=B4 =EB=AC=B8=EC=9E=A5.")
        val extraParts = listOf(
            "Content-Type: image/png\r\n" +
                "Content-Transfer-Encoding: base64\r\n" +
                "Content-Location: https://example.com/page/pic.png\r\n\r\n" +
                base64Line(absolutePng),
            "Content-Type: image/png\r\n" +
                "Content-Transfer-Encoding: base64\r\n" +
                "Content-Location: https://example.com/page/pic-rel.png\r\n\r\n" +
                base64Line(relativePng),
            "Content-Type: image/png\r\n" +
                "Content-Transfer-Encoding: quoted-printable\r\n" +
                "Content-ID: <logo@kouhi>\r\n\r\n" +
                quotedPrintable(cidPng),
        )
        val body = multipart(
            "Content-Type: text/html; charset=\"utf-8\"\r\n" +
                "Content-ID: <root@kouhi>\r\n" +
                "Content-Location: https://example.com/page/index.html\r\n" +
                "Content-Transfer-Encoding: quoted-printable",
            quotedHtml,
            extraParts,
        )
        val doc = provider.open(BytesSource("saved.mhtml", textBytes(body)))

        assertEquals(DocumentMetadata(title = "Saved Page", language = "en"), doc.metadata)
        assertEquals(
            listOf(
                "Archive — Café",
                "Two spaces, bold, italics, code(), old and new. Entities: “quoted” & <safe>.",
                "日本語の文章。中文测试。한국어 문장.",
                "Absolute",
                "Relative",
                "Cid",
                "Inline",
                "Missing Gone",
                "First item",
                "Second item",
                "kept   spacing\n  second line",
                "Top and Jump Out",
            ),
            textOf(doc),
        )
        val kinds = doc.blocks.filterIsInstance<TextBlock>().map { it.kind }
        assertEquals(
            listOf(
                TextBlockKind.Heading(1),
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.ListItem(ordered = false, level = 0),
                TextBlockKind.ListItem(ordered = false, level = 0),
                TextBlockKind.Code,
                TextBlockKind.Paragraph,
            ),
            kinds,
        )
        val formatted = doc.blocks[1] as TextBlock
        val formattedText = formatted.text
        assertEquals(
            TextSpan(formattedText.indexOf("bold"), formattedText.indexOf("bold") + 4, InlineStyle(bold = true)),
            formatted.spans[0],
        )
        assertEquals(
            TextSpan(formattedText.indexOf("italics"), formattedText.indexOf("italics") + 7, InlineStyle(italic = true)),
            formatted.spans[1],
        )

        assertEquals(16, doc.blocks.size)
        val images = doc.blocks.filterIsInstance<ImageBlock>().toList()
        assertEquals(listOf("Abs", "Rel", "Cid", "Inline"), images.map { it.altText })
        assertEquals(
            listOf("mhtml-1", "mhtml-2", "mhtml-3", "data-image-0"),
            images.map { (it.source as ImageSource.Resource).resource.id },
        )
        images.zip(listOf(absolutePng, relativePng, cidPng, inlinePng)).forEach { (image, bytes) ->
            val resource = (image.source as ImageSource.Resource).resource
            doc.content.openResource(resource.id).use { stream ->
                assertArrayEquals(bytes, stream.readBytes())
            }
        }
        assertEquals(
            listOf(
                TextLink(0, 3, LinkTarget.Url("https://example.com/page/pic.png#top")),
                TextLink(8, 12, LinkTarget.Position(DocumentPosition(1, 0))),
            ),
            (doc.blocks.last() as TextBlock).links,
        )
    }

    @Test
    fun singlePartHtmlAndSubjectFallbackAndPartCharsetWork() {
        val latinHtml = "<html><body><p>café — “déjà vu” 5€</p></body></html>"
        val single = "MIME-Version: 1.0\r\n" +
            "Subject:  A Saved\n Subject Line \r\n" +
            "Content-Type: text/html; charset=windows-1252\r\n" +
            "Content-Transfer-Encoding: base64\r\n\r\n" +
            base64Line(latinHtml.toByteArray(charset("windows-1252")))
        val doc = provider.open(BytesSource("single.mht", textBytes(single)))
        assertEquals(DocumentMetadata(title = "A Saved Subject Line"), doc.metadata)
        assertEquals(listOf("café — “déjà vu” 5€"), textOf(doc))

        val noTitleHtml = "<html><head><meta name=\"author\" content=\"Ann\"></head><body><p>Body</p></body></html>"
        val part = multipart(
            "Content-Type: text/html\r\nContent-ID: <root@kouhi>",
            noTitleHtml,
            emptyList(),
        )
        val fallback = provider.open(BytesSource("fallback.mhtml", textBytes(part)))
        assertEquals(DocumentMetadata(title = "Archive Subject", author = "Ann"), fallback.metadata)

        val metaTitleWins = noTitleHtml.replace("<head>", "<head><title>Real Title</title>")
        val withTitle = multipart(
            "Content-Type: text/html\r\nContent-ID: <root@kouhi>",
            metaTitleWins,
            emptyList(),
        )
        assertEquals(
            "Real Title",
            provider.open(BytesSource("title.mhtml", textBytes(withTitle))).metadata.title,
        )
    }

    @Test
    fun contentBaseAndCidPercentEncodingsResolvePictures() {
        val first = pngBytes(11)
        val second = pngBytes(12)
        val part = multipart(
            "Content-Type: text/html\r\n" +
                "Content-ID: <root@kouhi>\r\n" +
                "Content-Location: /saved/page.html",
            "<p><img src=\"folder/a%20b.png\" alt=\"Base\"><img src=\"cid:part%40kouhi\" alt=\"Cid\"></p>",
            listOf(
                "Content-Type: image/png\r\n" +
                    "Content-Transfer-Encoding: base64\r\n" +
                    "Content-Base: https://example.com/saved/\r\n" +
                    "Content-Location: folder/a b.png\r\n\r\n" +
                    base64Line(first),
                "Content-Type: image/png\r\n" +
                    "Content-Transfer-Encoding: base64\r\n" +
                    "Content-ID: <part@kouhi>\r\n\r\n" +
                    base64Line(second),
            ),
            topHeaders = "MIME-Version: 1.0\r\n" +
                "Content-Type: multipart/related; boundary=\"----=_Kouhi\"; start=\"root@kouhi\"\r\n",
        )
        val doc = provider.open(BytesSource("base.mhtml", textBytes(part)))
        val images = doc.blocks.filterIsInstance<ImageBlock>()
        assertEquals(listOf("Base", "Cid"), images.map { it.altText })
        doc.content.openResource((images[0].source as ImageSource.Resource).resource.id).use { stream ->
            assertArrayEquals(first, stream.readBytes())
        }
        doc.content.openResource((images[1].source as ImageSource.Resource).resource.id).use { stream ->
            assertArrayEquals(second, stream.readBytes())
        }
    }

    // ---- broken MHTML ------------------------------------------------------------------------

    @Test
    fun brokenMhtmlExplainsWhatIsWrong() {
        assertEquals(
            DocumentFailure.Damaged("MHTML", "the file has no MIME header"),
            failureOf(textBytes("this is not a MIME message at all")),
        )
        assertEquals(
            DocumentFailure.Damaged("MHTML", "the file has no MIME content type"),
            failureOf(textBytes("Subject: only a subject\r\n\r\nno content type")),
        )
        assertEquals(
            DocumentFailure.Damaged("MHTML", "the multipart boundary is missing"),
            failureOf(textBytes("MIME-Version: 1.0\r\nContent-Type: multipart/related\r\n\r\nbody")),
        )
        val wrongBoundary = "MIME-Version: 1.0\r\n" +
            "Content-Type: multipart/related; boundary=\"----=_Kouhi\"\r\n\r\n" +
            "--wrong--\r\nContent-Type: text/html\r\n\r\n<p>Text</p>\r\n--wrong--\r\n"
        assertEquals(
            DocumentFailure.Damaged("MHTML", "the multipart boundary is missing"),
            failureOf(textBytes(wrongBoundary)),
        )
        val imageOnly = multipart(
            "Content-Type: image/png\r\nContent-ID: <root@kouhi>",
            base64Line(pngBytes()),
            emptyList(),
        )
        assertEquals(
            DocumentFailure.Damaged("MHTML", "the file has no HTML part"),
            failureOf(textBytes(imageOnly)),
        )
        val badBase64 = multipart(
            "Content-Type: text/html\r\nContent-Transfer-Encoding: base64\r\nContent-ID: <root@kouhi>",
            "A",
            emptyList(),
        )
        assertEquals(
            DocumentFailure.Damaged("MHTML", "a part has invalid base64 data"),
            failureOf(textBytes(badBase64)),
        )
        val noContent = multipart(
            "Content-Type: text/html\r\nContent-ID: <root@kouhi>",
            "<html><body><script>var a = 1;</script></body></html>",
            emptyList(),
        )
        assertEquals(
            DocumentFailure.Damaged("MHTML", "the file has no readable content"),
            failureOf(textBytes(noContent)),
        )
        val malformedPartHeader = multipart(
            "Content-Type: text/html\r\nContent-ID: <root@kouhi>\r\nthis line is not a header",
            "<p>Text</p>",
            emptyList(),
        )
        assertEquals(
            DocumentFailure.Damaged("MHTML", "a part is not valid MIME"),
            failureOf(textBytes(malformedPartHeader)),
        )
        assertEquals(
            DocumentFailure.NotText("MHTML"),
            failureOf(byteArrayOf(0, 1, 2, 3)),
        )
        assertEquals(
            DocumentFailure.EmptyFile("MHTML"),
            failureOf(ByteArray(0)),
        )
        assertEquals(
            DocumentFailure.EmptyFile("MHTML"),
            failureOf(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())),
        )
    }

    // ---- large archive -----------------------------------------------------------------------

    @Test
    fun largeMhtmlKeepsEveryBlockTextAndImage() {
        val chapters = 20
        val paragraphs = 30
        val html = StringBuilder("<html><head><title>Large Archive</title></head><body>")
        var expectedChars = 0L
        for (chapter in 0 until chapters) {
            val heading = "Chapter $chapter"
            expectedChars += heading.length
            html.append("<h2>").append(heading).append("</h2>")
            for (paragraph in 0 until paragraphs) {
                val text = "Paragraph $chapter.$paragraph — café, “quotes”, 0123456789 😀."
                expectedChars += text.length
                html.append("<p>").append(text).append("</p>")
            }
            html.append("<p><img src=\"pic$chapter.png\" alt=\"Picture $chapter\"></p>")
        }
        html.append("</body></html>")
        val parts = (0 until chapters).map { index ->
            "Content-Type: image/png\r\n" +
                "Content-Transfer-Encoding: base64\r\n" +
                "Content-Location: https://example.com/pic$index.png\r\n\r\n" +
                base64Line(pngBytes(index.toByte()))
        }
        val body = multipart(
            "Content-Type: text/html; charset=utf-8\r\n" +
                "Content-ID: <root@kouhi>\r\n" +
                "Content-Location: https://example.com/index.html",
            html.toString(),
            parts,
        )
        val doc = provider.open(BytesSource("large.mhtml", textBytes(body)))

        assertEquals(DocumentMetadata(title = "Large Archive", language = null), doc.metadata)
        assertEquals(chapters * (paragraphs + 1) + chapters, doc.blocks.size)
        assertEquals(expectedChars, doc.blocks.sumOf { doc.textLength(it).toLong() })
        val images = doc.blocks.filterIsInstance<ImageBlock>()
        assertEquals(chapters, images.size)
        assertEquals("Picture 0", images.first().altText)
        assertEquals("Picture 19", images.last().altText)
        doc.content.openResource((images[19].source as ImageSource.Resource).resource.id).use { stream ->
            assertArrayEquals(pngBytes(19), stream.readBytes())
        }
    }

    // ---- sizes and source failures -----------------------------------------------------------

    @Test
    fun oversizeEmptyAndFailedSourcesUsePlainReasons() {
        var opened = false
        val known = BytesSource("big.mhtml", ByteArray(0), knownSize = 5L, onOpen = { opened = true })
        assertEquals(
            DocumentFailure.TooLarge("MHTML"),
            failureOf(known, MhtmlDocumentProvider(maxBytes = 4)),
        )
        assertFalse(opened)
        val unknown = BytesSource("big2.mhtml", textBytes("<p>12345</p>"), knownSize = null)
        assertEquals(
            DocumentFailure.TooLarge("MHTML"),
            failureOf(unknown, MhtmlDocumentProvider(maxBytes = 4)),
        )
        val empty = BytesSource("empty.mhtml", ByteArray(0), knownSize = 0L, onOpen = { opened = true })
        assertEquals(DocumentFailure.EmptyFile("MHTML"), failureOf(empty))

        val missing = object : DocumentSource {
            override val name = "gone.mhtml"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw FileNotFoundException("gone")
        }
        assertEquals(DocumentFailure.MissingFile, failureOf(missing))
        val denied = object : DocumentSource {
            override val name = "locked.mhtml"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw SecurityException("no access")
        }
        assertEquals(DocumentFailure.PermissionDenied, failureOf(denied))
        val broken = object : DocumentSource {
            override val name = "broken-io.mhtml"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw IOException("disk went away")
        }
        assertEquals(DocumentFailure.Unreadable("disk went away"), failureOf(broken))
        val outOfMemory = object : DocumentSource {
            override val name = "huge.mhtml"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw OutOfMemoryError("no memory")
        }
        assertEquals(DocumentFailure.OutOfMemory("MHTML"), failureOf(outOfMemory))
    }

    @Test
    fun filesOnDiskOpenAndFoldersAreRejected() {
        val fixture = multipart(
            "Content-Type: text/html\r\nContent-ID: <root@kouhi>",
            "<p>From disk</p>",
            emptyList(),
        )
        val file = File(System.getProperty("java.io.tmpdir"), "kouhi-mhtml-${UUID.randomUUID()}.mht")
        try {
            file.writeText(fixture, Charsets.UTF_8)
            val doc = provider.open(FileDocumentSource(file, "disk.mht"))
            assertEquals(listOf("From disk"), textOf(doc))
            val missing = File(file.parentFile, "missing-${UUID.randomUUID()}.mht")
            assertEquals(DocumentFailure.MissingFile, failureOf(FileDocumentSource(missing, "missing.mht")))
        } finally {
            file.delete()
        }
        val dir = File(System.getProperty("java.io.tmpdir"), "kouhi-mhtml-dir-${UUID.randomUUID()}")
        assertTrue(dir.mkdirs())
        try {
            assertEquals(
                DocumentFailure.Unreadable("The location is a folder, not a file."),
                failureOf(FileDocumentSource(dir, "folder.mht")),
            )
        } finally {
            dir.delete()
        }
    }

    private fun quotedPrintable(bytes: ByteArray): String {
        val out = StringBuilder()
        var column = 0
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            val token = "=" + value.toString(16).uppercase().padStart(2, '0')
            if (column + token.length > 72) {
                out.append("=\r\n")
                column = 0
            }
            out.append(token)
            column += token.length
        }
        return out.toString()
    }
}
