package io.github.kouhinata.kouhi.core.documents.html

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.FileDocumentSource
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentContent
import io.github.kouhinata.kouhi.core.model.DocumentMetadata
import io.github.kouhinata.kouhi.core.model.DocumentPosition
import io.github.kouhinata.kouhi.core.model.DocumentResource
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.LinkTarget
import io.github.kouhinata.kouhi.core.model.RubySpan
import io.github.kouhinata.kouhi.core.model.TableBlock
import io.github.kouhinata.kouhi.core.model.TableCell
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import io.github.kouhinata.kouhi.core.model.TextLink
import io.github.kouhinata.kouhi.core.model.TextSpan
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Base64
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlDocumentProviderTest {
    private val provider = HtmlDocumentProvider()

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

    private fun utf8(text: String): ByteArray = text.toByteArray(Charsets.UTF_8)

    private fun pngBytes(marker: Byte = 7): ByteArray =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, marker)

    private fun dataUri(bytes: ByteArray): String =
        "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)

    private fun failureOf(
        source: DocumentSource,
        opener: DocumentProvider = provider,
    ): DocumentFailure =
        assertThrows(DocumentProblemException::class.java) { opener.open(source) }.failure

    private fun failureOf(bytes: ByteArray, name: String = "page.html"): DocumentFailure =
        failureOf(BytesSource(name, bytes))

    private fun textOf(document: Document): List<String> =
        document.blocks.filterIsInstance<TextBlock>().map { it.text }

    private fun normalHtml(png: ByteArray): String = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="utf-8">
          <title>  The   Moon
          Page </title>
          <meta name="Author" content=" Lin &amp; Bo ">
          <style>p { color: red }</style>
          <script>if (a < b && c) { x = '&nbsp;'; }</script>
        </head>
        <body style="margin:0">
        <!-- comment -- with dashes -->
        <h1 id="top">Chapter 1 — Café</h1>
        <p id="p1" class="lead" @click="go()" [ng]="x">  Two  spaces, <em>italics</em>, <strong>bold</strong>,
          <u>under</u>, <s>strike</s>, H<sub>2</sub>O and x<sup>2</sup>, <code>code()</code>.  </p>
        <p id="p2">Entities: &ldquo;quoted&rdquo; &amp; &lt;safe&gt; &nbsp;— &#x1F600; and literal &amp;nbsp;.</p>
        <p id="p3">${'\u00A0'}A${'\u3000'}${'\u3000'}B${'\u00A0'}</p>
        <p id="cjk">日本
        語。中文
        测试。대한민국은
        아시아의 나라입니다.</p>
        <p id="legacy">Hello <o:p>legacy</o:p> world.</p>
        <blockquote><p>Quoted line.<br/>Next line.</p></blockquote>
        <ul><li>First</li><li>Second<ol><li>Nested A</li><li>Nested B</li></ol></li></ul>
        <pre>line one
          line two</pre>
        <table><caption>Captions &amp; data</caption><thead><tr><th>Name</th><th colspan="2">Value</th></tr></thead>
        <tbody><tr><td>A</td><td rowspan="2">B</td><td>C</td></tr><tr><td>D</td><td>E</td></tr></tbody></table>
        <p id="pic"><img src="${dataUri(png)}" alt="A &amp; B"/><img src="missing.png" alt="Gone"/></p>
        <p id="p4">Ruby <ruby>漢<rp>(</rp><rt>かん</rt><rp>)</rp></ruby> done.</p>
        <p id="p6"><a href="page.html#top">Top</a> and <a href="https://example.com/a?b=1#c">web</a></p>
        <p id="p7">Jump <a href="#p2">there</a>; <a href="other.html">out</a> <a href="javascript:alert(1)">js</a> <a href="#missing">none</a></p>
        <script>document.write('<p>no</p>')</script>
        <template><p>hidden template</p></template>
        <noscript><p>hidden noscript</p></noscript>
        <iframe>hidden frame</iframe>
        </body></html>
    """.trimIndent()

    // ---- normal HTML and original text ------------------------------------------------------

    @Test
    fun normalHtmlKeepsOriginalTextStructureSpansLinksAndImages() {
        val png = pngBytes()
        val doc = provider.open(BytesSource("page.html", utf8(normalHtml(png))))

        assertEquals(DocumentMetadata(title = "The Moon Page", author = "Lin & Bo", language = "en"), doc.metadata)
        assertEquals(
            listOf(
                "Chapter 1 — Café",
                "Two spaces, italics, bold, under, strike, H2O and x2, code().",
                "Entities: “quoted” & <safe> \u00A0— 😀 and literal &nbsp;.",
                "\u00A0A\u3000\u3000B\u00A0",
                "日本語。中文测试。대한민국은 아시아의 나라입니다.",
                "Hello legacy world.",
                "Quoted line.\nNext line.",
                "First",
                "Second",
                "Nested A",
                "Nested B",
                "line one\n  line two",
                "Gone",
                "Ruby 漢 done.",
                "Top and web",
                "Jump there; out js none",
            ),
            textOf(doc),
        )
        assertEquals(18, doc.blocks.size)
        assertEquals(
            listOf(
                TextBlockKind.Heading(1),
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Quote,
                TextBlockKind.ListItem(ordered = false, level = 0),
                TextBlockKind.ListItem(ordered = false, level = 0),
                TextBlockKind.ListItem(ordered = true, level = 1),
                TextBlockKind.ListItem(ordered = true, level = 1),
                TextBlockKind.Code,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
            ),
            doc.blocks.filterIsInstance<TextBlock>().map { it.kind },
        )

        val styled = doc.blocks[1] as TextBlock
        val text = styled.text
        assertEquals(7, styled.spans.size)
        fun styledSpan(part: String, offset: Int, style: InlineStyle) {
            val start = text.indexOf(part) + offset
            assertEquals(TextSpan(start, start + part.length, style), styled.spans.single { it.start == start })
        }
        styledSpan("italics", 0, InlineStyle(italic = true))
        styledSpan("bold", 0, InlineStyle(bold = true))
        styledSpan("under", 0, InlineStyle(underline = true))
        styledSpan("strike", 0, InlineStyle(strikethrough = true))
        val h2o = text.indexOf("H2O")
        assertEquals(TextSpan(h2o + 1, h2o + 2, InlineStyle(subscript = true)), styled.spans.single { it.start == h2o + 1 })
        val x2 = text.indexOf("x2")
        assertEquals(TextSpan(x2 + 1, x2 + 2, InlineStyle(superscript = true)), styled.spans.single { it.start == x2 + 1 })
        val codeStart = text.indexOf("code()")
        assertEquals(TextSpan(codeStart, codeStart + 6, InlineStyle(code = true)), styled.spans.last())

        val table = doc.blocks[12] as TableBlock
        assertEquals("Captions & data", table.caption)
        assertEquals(
            listOf(
                listOf(TableCell("Name", header = true), TableCell("Value", header = true, colSpan = 2)),
                listOf(TableCell("A"), TableCell("B", rowSpan = 2), TableCell("C")),
                listOf(TableCell("D"), TableCell("E")),
            ),
            table.rows,
        )
        assertEquals("Name\tValue\nA\tB\tC\nD\tE", table.plainText)

        val image = doc.blocks[13] as ImageBlock
        assertEquals("A & B", image.altText)
        assertEquals(ImageSource.Resource(DocumentResource("data-image-0", "image/png")), image.source)
        doc.content.openResource("data-image-0").use { stream ->
            assertArrayEquals(png, stream.readBytes())
        }

        val ruby = doc.blocks[15] as TextBlock
        assertEquals(listOf(RubySpan(5, 6, "かん")), ruby.ruby)

        assertEquals(
            listOf(
                TextLink(0, 3, LinkTarget.Position(DocumentPosition(0, 0))),
                TextLink(8, 11, LinkTarget.Url("https://example.com/a?b=1#c")),
            ),
            (doc.blocks[16] as TextBlock).links,
        )
        assertEquals(
            listOf(TextLink(5, 10, LinkTarget.Position(DocumentPosition(2, 0)))),
            (doc.blocks[17] as TextBlock).links,
        )
        assertTrue(doc.hasText)
        assertEquals(1f, doc.percent(DocumentPosition(doc.blocks.lastIndex, doc.textLength(doc.blocks.last()))), 0f)
    }

    @Test
    fun plainHtmlWithoutMetadataKeepsEveryCharacter() {
        val html = "<p>  Line one\n line two — café!</p><p>Second.</p>"
        val doc = provider.open(BytesSource("plain.html", utf8(html)))
        assertEquals(DocumentMetadata(), doc.metadata)
        assertEquals(listOf("Line one line two — café!", "Second."), textOf(doc))
        assertTrue(doc.contents.isEmpty())
        assertSame(DocumentContent.None, doc.content)
    }

    @Test
    fun anchorsInInlineElementsAndEncodedFragmentsResolve() {
        val html = "<p>Start <span id=\"café\">here</span> and <a name=\"old\"></a>end.</p>" +
            "<p><a href=\"#caf%C3%A9\">first</a> <a href=\"#old\">second</a> " +
            "<a href=\"#gone\">third</a> <a href=\"https://example.com\">fourth</a> " +
            "<a href=\"mailto:hi@example.com\">fifth</a> <a href=\"tel:123\">sixth</a></p>"
        val doc = provider.open(BytesSource("anchors.html", utf8(html)))
        val first = doc.blocks[0] as TextBlock
        assertEquals("Start here and end.", first.text)
        val second = doc.blocks[1] as TextBlock
        assertEquals("first second third fourth fifth sixth", second.text)
        assertEquals(
            listOf(
                TextLink(0, 5, LinkTarget.Position(DocumentPosition(0, 6))),
                TextLink(6, 12, LinkTarget.Position(DocumentPosition(0, 15))),
                TextLink(19, 25, LinkTarget.Url("https://example.com")),
                TextLink(26, 31, LinkTarget.Url("mailto:hi@example.com")),
            ),
            second.links,
        )
        assertEquals("sixth", second.text.substring(32, 37))
    }

    // ---- encodings and broken pages ---------------------------------------------------------

    @Test
    fun declaredCharsetsAndBomsDecodeExactly() {
        val latinText = "café — “quoted” 5€"
        val latinHtml = "<html><head><meta charset=\"windows-1252\"><title>Café</title></head>" +
            "<body><p>$latinText</p></body></html>"
        val latin = provider.open(BytesSource("latin.html", latinHtml.toByteArray(Charset.forName("windows-1252"))))
        assertEquals(listOf(latinText), textOf(latin))
        assertEquals("Café", latin.metadata.title)

        val chinese = "中华人民共和国是世界上历史最悠久的国家之一。"
        val gbkHtml = "<html><head><meta http-equiv=\"Content-Type\" content=\"text/html; charset=GBK\">" +
            "</head><body><p>$chinese</p></body></html>"
        assertEquals(
            listOf(chinese),
            textOf(provider.open(BytesSource("gbk.html", gbkHtml.toByteArray(Charset.forName("GBK"))))),
        )

        val utf16Text = "Snow ☃ — fine"
        val utf16Html = "<html><body><p>$utf16Text</p></body></html>"
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + utf16Html.toByteArray(Charsets.UTF_16LE)
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + utf16Html.toByteArray(Charsets.UTF_16BE)
        assertEquals(listOf(utf16Text), textOf(provider.open(BytesSource("le.html", le))))
        assertEquals(listOf(utf16Text), textOf(provider.open(BytesSource("be.html", be))))

        val bomBody = "héllo"
        val bomHtml = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            utf8("<html><body><p>$bomBody</p></body></html>")
        assertEquals(listOf(bomBody), textOf(provider.open(BytesSource("bom.html", bomHtml))))
    }

    @Test
    fun brokenHtmlRepairsWhenPossibleAndExplainsWhenNot() {
        val unclosed = "<html><body><p>Unclosed <b>bold"
        assertEquals(listOf("Unclosed bold"), textOf(provider.open(BytesSource("broken.html", utf8(unclosed)))))

        val unquotedAttr = "<p class=lead data-x=1>Text with <br>break</p>"
        assertEquals(listOf("Text with\nbreak"), textOf(provider.open(BytesSource("attrs.html", utf8(unquotedAttr)))))

        assertEquals(
            DocumentFailure.Damaged("HTML", "the file has no readable content"),
            failureOf(utf8("<html><head><title>Empty</title></head><body></body></html>")),
        )
        assertEquals(
            DocumentFailure.Damaged("HTML", "the file has no readable content"),
            failureOf(utf8("<script>var x = 1;</script><style>p{}</style><!-- only comment -->")),
        )

        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D)
        assertEquals(DocumentFailure.NotText("HTML"), failureOf(png))
    }

    // ---- large page -------------------------------------------------------------------------

    @Test
    fun largeHtmlKeepsEveryBlockAndAllText() {
        val chapters = 60
        val paragraphs = 40
        val html = StringBuilder("<html><head><title>Large Page</title></head><body>")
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
        }
        val longText = "Long sentence with café and 日本語. ".repeat(6_000)
        expectedChars += longText.trimEnd().length
        html.append("<p>").append(longText).append("</p></body></html>")

        val doc = provider.open(BytesSource("large.html", utf8(html.toString())))

        val expectedBlocks = chapters * (paragraphs + 1) + 1
        assertEquals(expectedBlocks, doc.blocks.size)
        assertEquals(chapters, doc.blocks.count { it is TextBlock && it.kind is TextBlockKind.Heading })
        assertEquals(expectedChars, doc.blocks.sumOf { doc.textLength(it).toLong() })
        assertEquals("Chapter 0", (doc.blocks.first() as TextBlock).text)
        assertEquals(
            "Paragraph 0.0 — café, “quotes”, 0123456789 😀.",
            (doc.blocks[1] as TextBlock).text,
        )
        assertEquals(longText.trimEnd(), (doc.blocks.last() as TextBlock).text)
        assertTrue(doc.blocks.all { it is TextBlock && it.text.isNotEmpty() })
    }

    // ---- sizes and source failures ----------------------------------------------------------

    @Test
    fun oversizeEmptyAndFailedSourcesUsePlainReasons() {
        var opened = false
        val known = BytesSource("big.html", ByteArray(0), knownSize = 5L, onOpen = { opened = true })
        assertEquals(
            DocumentFailure.TooLarge("HTML"),
            failureOf(known, HtmlDocumentProvider(maxBytes = 4)),
        )
        assertFalse(opened)

        val unknown = BytesSource("big2.html", utf8("<p>12345</p>"), knownSize = null)
        assertEquals(
            DocumentFailure.TooLarge("HTML"),
            failureOf(unknown, HtmlDocumentProvider(maxBytes = 4)),
        )
        val exact = HtmlDocumentProvider(maxBytes = 12).open(BytesSource("exact.html", utf8("<p>1234</p>"), knownSize = null))
        assertEquals(listOf("1234"), textOf(exact))

        val empty = BytesSource("empty.html", ByteArray(0), knownSize = 0L, onOpen = { opened = true })
        assertEquals(DocumentFailure.EmptyFile("HTML"), failureOf(empty))
        assertEquals(
            DocumentFailure.EmptyFile("HTML"),
            failureOf(BytesSource("unknown.html", ByteArray(0), knownSize = null)),
        )
        assertEquals(
            DocumentFailure.EmptyFile("HTML"),
            failureOf(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())),
        )

        val missing = object : DocumentSource {
            override val name = "gone.html"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw FileNotFoundException("gone")
        }
        assertEquals(DocumentFailure.MissingFile, failureOf(missing))

        val denied = object : DocumentSource {
            override val name = "locked.html"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw SecurityException("no access")
        }
        assertEquals(DocumentFailure.PermissionDenied, failureOf(denied))

        val broken = object : DocumentSource {
            override val name = "broken-io.html"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw IOException("disk went away")
        }
        assertEquals(DocumentFailure.Unreadable("disk went away"), failureOf(broken))

        val outOfMemory = object : DocumentSource {
            override val name = "huge.html"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw OutOfMemoryError("no memory")
        }
        assertEquals(DocumentFailure.OutOfMemory("HTML"), failureOf(outOfMemory))
    }

    @Test
    fun filesOnDiskOpenAndFoldersAreRejected() {
        val file = File(System.getProperty("java.io.tmpdir"), "kouhi-html-${UUID.randomUUID()}.html")
        try {
            file.writeText("<p>From disk</p>", Charsets.UTF_8)
            val doc = provider.open(FileDocumentSource(file, "disk.html"))
            assertEquals(listOf("From disk"), textOf(doc))
            val missing = File(file.parentFile, "missing-${UUID.randomUUID()}.html")
            assertEquals(DocumentFailure.MissingFile, failureOf(FileDocumentSource(missing, "missing.html")))
        } finally {
            file.delete()
        }
        val dir = File(System.getProperty("java.io.tmpdir"), "kouhi-html-dir-${UUID.randomUUID()}")
        assertTrue(dir.mkdirs())
        try {
            assertEquals(
                DocumentFailure.Unreadable("The location is a folder, not a file."),
                failureOf(FileDocumentSource(dir, "folder.html")),
            )
        } finally {
            dir.delete()
        }
    }
}
