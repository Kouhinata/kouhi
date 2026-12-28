package io.github.kouhinata.kouhi.core.documents.epub

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProviders
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.FileDocumentSource
import io.github.kouhinata.kouhi.core.model.ContentsEntry
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentMetadata
import io.github.kouhinata.kouhi.core.model.DocumentPosition
import io.github.kouhinata.kouhi.core.model.DocumentResource
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.LinkRole
import io.github.kouhinata.kouhi.core.model.LinkTarget
import io.github.kouhinata.kouhi.core.model.RubySpan
import io.github.kouhinata.kouhi.core.model.TableBlock
import io.github.kouhinata.kouhi.core.model.TableCell
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import io.github.kouhinata.kouhi.core.model.TextLink
import io.github.kouhinata.kouhi.core.model.TextSpan
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EpubDocumentProviderTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val provider = EpubDocumentProvider()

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

    private class FailingSource(
        override val name: String,
        private val error: Throwable,
    ) : DocumentSource {
        override fun sizeBytes(): Long? = null
        override fun open(): InputStream = throw error
    }

    private fun utf8(text: String): ByteArray = text.toByteArray(Charsets.UTF_8)

    private fun pngBytes(marker: Byte = 7): ByteArray =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, marker)

    private fun zipBytes(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                if (!name.endsWith('/')) zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun containerXml(opfPath: String = "OEBPS/content.opf"): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0">""" +
            """<rootfiles><rootfile full-path="$opfPath" """ +
            """media-type="application/oebps-package+xml"/></rootfiles></container>"""

    private fun packageXml(
        manifest: String,
        spine: String,
        metadata: String = """<dc:title>Hello</dc:title><dc:creator>Writer</dc:creator><dc:language>en</dc:language>""",
        version: String = "3.0",
    ): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" """ +
            """version="$version"><metadata>$metadata</metadata><manifest>$manifest</manifest>""" +
            """<spine>$spine</spine></package>"""

    private fun xhtml(body: String, head: String = "<title>Chapter</title>"): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">""" +
            """<head>$head</head><body>$body</body></html>"""

    private fun epubEntries(
        opf: String,
        extraFiles: Map<String, ByteArray> = emptyMap(),
        container: String? = containerXml(),
    ): LinkedHashMap<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        entries["mimetype"] = utf8("application/epub+zip")
        if (container != null) entries["META-INF/container.xml"] = utf8(container)
        entries["OEBPS/content.opf"] = utf8(opf)
        entries.putAll(extraFiles)
        return entries
    }

    private fun minimalEntries(
        body: String = "<p>Hello</p>",
        manifestExtra: String = "",
        spineExtra: String = "",
        metadata: String = """<dc:title>Hello</dc:title><dc:creator>Writer</dc:creator><dc:language>en</dc:language>""",
        extraFiles: Map<String, ByteArray> = emptyMap(),
        version: String = "3.0",
    ): LinkedHashMap<String, ByteArray> {
        val manifest = """<item id="ch" href="ch.xhtml" media-type="application/xhtml+xml"/>$manifestExtra"""
        val spine = """<itemref idref="ch"/>$spineExtra"""
        val opf = packageXml(manifest, spine, metadata, version)
        return epubEntries(opf, mapOf("OEBPS/ch.xhtml" to utf8(xhtml(body))) + extraFiles)
    }

    private fun failureOf(
        bytes: ByteArray,
        opener: DocumentProvider = provider,
        name: String = "book.epub",
    ): DocumentFailure =
        assertThrows(DocumentProblemException::class.java) {
            opener.open(BytesSource(name, bytes))
        }.failure

    private fun failureOf(entries: Map<String, ByteArray>, opener: DocumentProvider = provider): DocumentFailure =
        failureOf(zipBytes(entries), opener)

    private fun textOf(document: Document): List<String> =
        document.blocks.filterIsInstance<TextBlock>().map { it.text }

    // ---- normal EPUB and original text ------------------------------------------------------

    private fun normalEntries(): LinkedHashMap<String, ByteArray> {
        val ch1 = "<h1 id=\"top\">Chapter 1 — Café</h1>" +
            "<p id=\"p1\">  Two  spaces, <em>italics</em>, <strong>bold</strong>, <u>under</u>, " +
            "<s>struck</s>, H<sub>2</sub>O and x<sup>2</sup>, <code>code()</code>.  </p>" +
            "<p id=\"p2\">Entities: &ldquo;quoted&rdquo; &amp; &lt;safe&gt; &nbsp;— &#x1F600; " +
            "and literal &amp;nbsp;.</p>" +
            "<p id=\"p3\"><![CDATA[<raw> &nbsp; text]]></p>" +
            "<blockquote><p>Quoted line.<br/>Next line.</p></blockquote>" +
            "<ul><li>First</li><li>Second<ol><li>Nested A</li><li>Nested B</li></ol></li></ul>" +
            "<pre>line one\n  line two</pre>" +
            "<table><caption>Captions &amp; data</caption><thead><tr><th>Name</th>" +
            "<th colspan=\"2\">Value</th></tr></thead><tbody><tr><td>A</td>" +
            "<td rowspan=\"2\">B</td><td>C</td></tr><tr><td>D</td><td>E</td></tr></tbody></table>" +
            "<p><img src=\"../images/pic%20one.png\" alt=\"A &amp; B\"/></p>" +
            "<p id=\"p4\">Ruby <ruby>漢<rp>(</rp><rt>かん</rt><rp>)</rp></ruby> done.</p>" +
            "<p id=\"p6\"><a href=\"ch2.xhtml#target\">Go to two</a></p>"
        val ch2 = "<h2 id=\"target\">Chapter 2</h2>" +
            "<p id=\"q1\">See <a href=\"ch1.xhtml#p1\" type=\"noteref\">note</a> and " +
            "<a href=\"https://example.com/a?b=1#c\">web</a>.</p>" +
            "<p>Jump <a href=\"#target\">up</a>; <a href=\"#missing\">broken</a> " +
            "<a href=\"javascript:alert(1)\">skip</a> <a href=\"ch1.xhtml#p4\">ruby</a>.</p>" +
            "<p id=\"q4\">End.</p>"
        val nav = "<nav epub:type=\"landmarks\"><ol><li><a href=\"text/ch2.xhtml\">Landmark</a></li></ol></nav>" +
            "<nav epub:type=\"toc\"><ol>" +
            "<li><a href=\"text/ch1.xhtml\">One</a><ol>" +
            "<li><a href=\"text/ch1.xhtml#p1\">Inner</a></li></ol></li>" +
            "<li><a href=\"text/ch2.xhtml\">Two</a></li>" +
            "</ol></nav>"
        val metadata = "<dc:title>  The\n      Moon  </dc:title><dc:creator>Lin</dc:creator>" +
            "<dc:language>en</dc:language>"
        val manifest = "<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>" +
            "<item id=\"c1\" href=\"text/ch1.xhtml\" media-type=\"application/xhtml+xml\"/>" +
            "<item id=\"c2\" href=\"text/ch2.xhtml\" media-type=\"application/xhtml+xml\"/>" +
            "<item id=\"pic\" href=\"images/pic%20one.png\" media-type=\"image/png\"/>"
        val spine = "<itemref idref=\"c1\"/><itemref idref=\"c2\"/>"
        val opf = packageXml(manifest, spine, metadata)
        return epubEntries(
            opf,
            mapOf(
                "OEBPS/nav.xhtml" to utf8(xhtml(nav)),
                "OEBPS/text/ch1.xhtml" to utf8(xhtml(ch1)),
                "OEBPS/text/ch2.xhtml" to utf8(xhtml(ch2)),
                "OEBPS/images/pic one.png" to pngBytes(),
            ),
        )
    }

    @Test
    fun normalEpubKeepsOriginalTextStructureLinksAndContents() {
        val doc = provider.open(BytesSource("moon.epub", zipBytes(normalEntries())))

        assertEquals(DocumentMetadata(title = "The Moon", author = "Lin", language = "en"), doc.metadata)
        assertEquals(18, doc.blocks.size)
        assertEquals(
            listOf(
                "Chapter 1 — Café",
                "Two spaces, italics, bold, under, struck, H2O and x2, code().",
                "Entities: “quoted” & <safe> \u00A0— 😀 and literal &nbsp;.",
                "<raw> &nbsp; text",
                "Quoted line.\nNext line.",
                "First",
                "Second",
                "Nested A",
                "Nested B",
                "line one\n  line two",
                "Ruby 漢 done.",
                "Go to two",
                "Chapter 2",
                "See note and web.",
                "Jump up; broken skip ruby.",
                "End.",
            ),
            textOf(doc),
        )
        assertEquals(
            listOf(
                TextBlockKind.Heading(1),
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
                TextBlockKind.Heading(2),
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
            ),
            doc.blocks.filterIsInstance<TextBlock>().map { it.kind },
        )

        val styled = doc.blocks[1] as TextBlock
        assertEquals(7, styled.spans.size)
        val text = styled.text
        fun styledSpan(part: String, offset: Int, style: InlineStyle) {
            val start = text.indexOf(part) + offset
            assertTrue(start >= offset)
            assertEquals(TextSpan(start, start + part.length, style), styled.spans.single { it.start == start })
        }
        styledSpan("italics", 0, InlineStyle(italic = true))
        styledSpan("bold", 0, InlineStyle(bold = true))
        styledSpan("under", 0, InlineStyle(underline = true))
        styledSpan("struck", 0, InlineStyle(strikethrough = true))
        val h2o = text.indexOf("H2O")
        assertEquals(TextSpan(h2o + 1, h2o + 2, InlineStyle(subscript = true)), styled.spans.single { it.start == h2o + 1 })
        val x2 = text.indexOf("x2")
        assertEquals(TextSpan(x2 + 1, x2 + 2, InlineStyle(superscript = true)), styled.spans.single { it.start == x2 + 1 })
        val codeStart = text.indexOf("code()")
        assertEquals(TextSpan(codeStart, codeStart + 6, InlineStyle(code = true)), styled.spans.last())

        val table = doc.blocks[10] as TableBlock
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

        val image = doc.blocks[11] as ImageBlock
        assertEquals("A & B", image.altText)
        assertEquals(
            ImageSource.Resource(DocumentResource("OEBPS/images/pic one.png", "image/png")),
            image.source,
        )
        doc.content.openResource("OEBPS/images/pic one.png").use { stream ->
            assertArrayEquals(pngBytes(), stream.readBytes())
        }

        val ruby = doc.blocks[12] as TextBlock
        assertEquals(listOf(RubySpan(5, 6, "かん")), ruby.ruby)
        assertEquals(listOf(TextLink(0, 9, LinkTarget.Position(DocumentPosition(14, 0)))), (doc.blocks[13] as TextBlock).links)
        assertEquals(
            listOf(
                TextLink(4, 8, LinkTarget.Position(DocumentPosition(1, 0)), LinkRole.FOOTNOTE),
                TextLink(13, 16, LinkTarget.Url("https://example.com/a?b=1#c")),
            ),
            (doc.blocks[15] as TextBlock).links,
        )
        assertEquals(
            listOf(
                TextLink(5, 7, LinkTarget.Position(DocumentPosition(14, 0))),
                TextLink(21, 25, LinkTarget.Position(DocumentPosition(12, 0))),
            ),
            (doc.blocks[16] as TextBlock).links,
        )

        assertEquals(
            listOf(
                ContentsEntry("One", 0, DocumentPosition(0, 0)),
                ContentsEntry("Inner", 1, DocumentPosition(1, 0)),
                ContentsEntry("Two", 0, DocumentPosition(14, 0)),
            ),
            doc.contents,
        )
        assertTrue(doc.hasText)
        assertEquals(1f, doc.percent(DocumentPosition(doc.blocks.lastIndex, doc.textLength(doc.blocks.last()))), 0f)
    }

    // ---- T-203 audit fixes: whitespace, nested lists, block separation ---------------------

    @Test
    fun nestedListsKeepDirectNestedItemsAtDeeperLevel() {
        val unordered = provider.open(
            BytesSource(
                "nested.epub",
                zipBytes(minimalEntries(body = "<ul><li>a</li><ul><li>b</li></ul></ul>")),
            ),
        )
        assertEquals(listOf("a", "b"), textOf(unordered))
        assertEquals(
            listOf(
                TextBlockKind.ListItem(ordered = false, level = 0),
                TextBlockKind.ListItem(ordered = false, level = 1),
            ),
            unordered.blocks.filterIsInstance<TextBlock>().map { it.kind },
        )

        val ordered = provider.open(
            BytesSource(
                "nested-ol.epub",
                zipBytes(minimalEntries(body = "<ol><li>one</li><ol><li>two</li></ol></ol>")),
            ),
        )
        assertEquals(listOf("one", "two"), textOf(ordered))
        assertEquals(
            listOf(
                TextBlockKind.ListItem(ordered = true, level = 0),
                TextBlockKind.ListItem(ordered = true, level = 1),
            ),
            ordered.blocks.filterIsInstance<TextBlock>().map { it.kind },
        )
    }

    @Test
    fun looseTextAndOtherElementsInsideListsAreNotDropped() {
        val body = "<ul>loose text<li>a</li><span>item span</span>" +
            "<div><p>wrapped one</p><p>wrapped two</p></div></ul>"
        val doc = provider.open(BytesSource("loose.epub", zipBytes(minimalEntries(body = body))))
        assertEquals(listOf("loose text", "a", "item span", "wrapped one\nwrapped two"), textOf(doc))
    }

    @Test
    fun blockElementsInsideListItemsAndTableCellsSeparateWithLineBreaks() {
        val body = "<ul>" +
            "<li><blockquote><p>One</p><p>Two</p></blockquote></li>" +
            "<li><div><p>Three</p><p>Four</p></div></li>" +
            "<li><div><ul><li>Nested</li></ul></div></li>" +
            "</ul>" +
            "<table><caption><p>Cap One</p><p>Cap Two</p></caption>" +
            "<tr><td><p>A</p><p>B</p></td><td><div><p>C</p><p>D</p></div></td></tr></table>"
        val doc = provider.open(BytesSource("blocks.epub", zipBytes(minimalEntries(body = body))))
        val texts = doc.blocks.filterIsInstance<TextBlock>()
        assertEquals(
            listOf(
                "One\nTwo",
                "Three\nFour",
                "Nested",
            ),
            texts.map { it.text },
        )
        assertEquals(
            listOf(
                TextBlockKind.ListItem(ordered = false, level = 0),
                TextBlockKind.ListItem(ordered = false, level = 0),
                TextBlockKind.ListItem(ordered = false, level = 1),
            ),
            texts.map { it.kind },
        )
        val table = doc.blocks.filterIsInstance<TableBlock>().single()
        assertEquals("Cap One\nCap Two", table.caption)
        assertEquals(listOf(TableCell("A\nB"), TableCell("C\nD")), table.rows.single())
    }

    @Test
    fun whitespaceCollapsesLikeBrowserOutsidePre() {
        val body = "<p>The quick brown\n    fox jumps.</p>" +
            "<div>Intro\n  <p>Body</p></div>" +
            "<p>  trimmed  <br/>  next   line  </p>" +
            "<p>\u00A0A\u3000\u3000B\u00A0</p>" +
            "<p>日本\n語</p>" +
            "<p>中文\n测试</p>" +
            "<p>日 本</p>" +
            "<p>日\n<em>本</em></p>" +
            "<pre>  line one\n\tline  two  </pre>"
        val doc = provider.open(BytesSource("space.epub", zipBytes(minimalEntries(body = body))))
        assertEquals(
            listOf(
                "The quick brown fox jumps.",
                "Intro",
                "Body",
                "trimmed\nnext line",
                "\u00A0A\u3000\u3000B\u00A0",
                "日本語",
                "中文测试",
                "日 本",
                "日本",
                "  line one\n\tline  two  ",
            ),
            textOf(doc),
        )
    }

    @Test
    fun fullWidthCjkPunctuationCollapsesAcrossLineBreaksButKoreanSpacesStay() {
        val body = "<p>他来了，\n  我们走吧！\n  好。</p>" +
            "<p>대한민국은\n  아시아의\n  나라입니다.</p>"
        val doc = provider.open(BytesSource("cjk-punct.epub", zipBytes(minimalEntries(body = body))))
        assertEquals(
            listOf(
                "他来了，我们走吧！好。",
                "대한민국은 아시아의 나라입니다.",
            ),
            textOf(doc),
        )
    }

    @Test
    fun collapsedOffsetsFollowSpansLinksRubiesAndAnchors() {
        val body = "<p>  First   <em>brave</em>   <span id=\"anchor\">second</span>  </p>" +
            "<p>  See   <a href=\"#anchor\">  the   link  </a>  and " +
            "<ruby>漢<rt>かん</rt></ruby>   now.</p>"
        val doc = provider.open(BytesSource("offsets.epub", zipBytes(minimalEntries(body = body))))
        val first = doc.blocks[0] as TextBlock
        assertEquals("First brave second", first.text)
        assertEquals(
            listOf(TextSpan(6, 11, InlineStyle(italic = true))),
            first.spans,
        )
        val second = doc.blocks[1] as TextBlock
        assertEquals("See the link and 漢 now.", second.text)
        val link = second.links.single()
        assertEquals("the link", second.text.substring(link.start, link.end))
        assertEquals(LinkTarget.Position(DocumentPosition(0, 12)), link.target)
        assertEquals(listOf(RubySpan(17, 18, "かん")), second.ruby)
    }

    @Test
    fun tableCellsAndCaptionsCollapseWhitespace() {
        val body = "<table><caption>  Captions   &amp; data  </caption>" +
            "<tr><th>  Name  </th><td>  A\n  B  </td><td><pre>  keep\n  me  </pre></td></tr></table>"
        val doc = provider.open(BytesSource("table-space.epub", zipBytes(minimalEntries(body = body))))
        val table = doc.blocks.filterIsInstance<TableBlock>().single()
        assertEquals("Captions & data", table.caption)
        assertEquals(
            listOf(TableCell("Name", header = true), TableCell("A B"), TableCell("  keep\n  me  ")),
            table.rows.single(),
        )
    }

    // ---- NCX contents and metadata defaults -------------------------------------------------

    @Test
    fun epub2FallsBackToNcxContentsAndLeavesMissingMetadataNull() {
        val chapter = "<p>Start</p><h2 id=\"mid\">Middle</h2><p id=\"end\">End</p>"
        val ncx = """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><navMap>""" +
            """<navPoint id="p1" playOrder="1"><navLabel><text>Start
                here</text></navLabel><content src="text/ch.xhtml"/>""" +
            """<navPoint id="p2" playOrder="2"><navLabel><text>Middle</text></navLabel>""" +
            """<content src="text/ch.xhtml#mid"/>""" +
            """<navPoint id="p3" playOrder="3"><navLabel><text>Gone</text></navLabel>""" +
            """<content src="text/ch.xhtml#missing"/></navPoint></navPoint></navPoint>""" +
            """<navPoint id="p4" playOrder="4"><navLabel><text>Second</text></navLabel>""" +
            """<content src="text/ch.xhtml#end"/></navPoint>""" +
            """</navMap></ncx>"""
        val manifest = "<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>" +
            "<item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/>" +
            "<item id=\"ch\" href=\"text/ch.xhtml\" media-type=\"application/xhtml+xml\"/>"
        val spine = "<itemref idref=\"ch\"/>"
        val opf = """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<package xmlns="http://www.idpf.org/2007/opf" version="2.0"><manifest>$manifest</manifest>""" +
            """<spine toc="ncx">$spine</spine></package>"""
        val entries = epubEntries(
            opf,
            mapOf(
                "OEBPS/nav.xhtml" to utf8(xhtml("<nav><ol></ol></nav>")),
                "OEBPS/toc.ncx" to utf8(ncx),
                "OEBPS/text/ch.xhtml" to utf8(xhtml(chapter)),
            ),
        )

        val doc = provider.open(BytesSource("old.epub", zipBytes(entries)))

        assertEquals(DocumentMetadata(), doc.metadata)
        assertEquals(listOf("Start", "Middle", "End"), textOf(doc))
        assertEquals(
            listOf(
                ContentsEntry("Start here", 0, DocumentPosition(0, 0)),
                ContentsEntry("Middle", 1, DocumentPosition(1, 0)),
                ContentsEntry("Second", 0, DocumentPosition(2, 0)),
            ),
            doc.contents,
        )
    }

    // ---- large book -------------------------------------------------------------------------

    @Test
    fun largeEpubKeepsEveryBlockAndAllText() {
        val chapters = 80
        val paragraphs = 40
        val manifest = StringBuilder()
        val spine = StringBuilder()
        val files = LinkedHashMap<String, ByteArray>()
        var expectedChars = 0L
        for (chapter in 0 until chapters) {
            val heading = "Chapter $chapter"
            expectedChars += heading.length
            val body = StringBuilder("<h2>$heading</h2>")
            for (paragraph in 0 until paragraphs) {
                val text = "Paragraph $chapter.$paragraph — café, “quotes”, 0123456789 😀."
                expectedChars += text.length
                body.append("<p>").append(text).append("</p>")
            }
            manifest.append("<item id=\"c").append(chapter)
                .append("\" href=\"text/ch").append(chapter)
                .append(".xhtml\" media-type=\"application/xhtml+xml\"/>")
            spine.append("<itemref idref=\"c").append(chapter).append("\"/>")
            files["OEBPS/text/ch$chapter.xhtml"] = utf8(xhtml(body.toString()))
        }
        val opf = packageXml(
            manifest.toString(),
            spine.toString(),
            "<dc:title>Large Book</dc:title><dc:creator>Writer</dc:creator><dc:language>en</dc:language>",
        )

        val doc = provider.open(BytesSource("large.epub", zipBytes(epubEntries(opf, files))))

        val expectedBlocks = chapters * (paragraphs + 1)
        assertEquals(expectedBlocks, doc.blocks.size)
        assertEquals(chapters, doc.blocks.count { it is TextBlock && it.kind is TextBlockKind.Heading })
        assertEquals(expectedChars, doc.blocks.sumOf { doc.textLength(it).toLong() })
        assertEquals("Chapter 0", (doc.blocks.first() as TextBlock).text)
        assertEquals(
            "Paragraph 0.0 — café, “quotes”, 0123456789 😀.",
            (doc.blocks[1] as TextBlock).text,
        )
        val last = doc.blocks.last() as TextBlock
        assertEquals("Paragraph ${chapters - 1}.${paragraphs - 1} — café, “quotes”, 0123456789 😀.", last.text)
        assertTrue(doc.blocks.all { it is TextBlock && it.text.isNotEmpty() })
    }

    // ---- encodings --------------------------------------------------------------------------

    @Test
    fun declaredEncodingAndUtf16BomDecodeExactly() {
        val latinText = "café £ 5"
        val latinXml = """<?xml version="1.0" encoding="ISO-8859-1"?>""" +
            """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Café</title></head>""" +
            """<body><p>$latinText</p></body></html>"""
        val latinEntries = minimalEntries()
        latinEntries["OEBPS/ch.xhtml"] = latinXml.toByteArray(Charset.forName("ISO-8859-1"))
        assertEquals(
            listOf(latinText),
            textOf(provider.open(BytesSource("latin.epub", zipBytes(latinEntries)))),
        )

        val utf16Text = "Snow ☃ — fine"
        val utf16Xml = """<?xml version="1.0" encoding="UTF-16"?>""" +
            """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Snow</title></head>""" +
            """<body><p>$utf16Text</p></body></html>"""
        val utf16Bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            utf16Xml.toByteArray(Charsets.UTF_16LE)
        val utf16Entries = minimalEntries()
        utf16Entries["OEBPS/ch.xhtml"] = utf16Bytes
        assertEquals(
            listOf(utf16Text),
            textOf(provider.open(BytesSource("utf16.epub", zipBytes(utf16Entries)))),
        )
    }

    // ---- broken books -----------------------------------------------------------------------

    @Test
    fun brokenContainersAndPackagesExplainWhatIsWrong() {
        val good = zipBytes(minimalEntries())
        assertEquals(listOf("Hello"), textOf(provider.open(BytesSource("good.epub", good))))

        assertEquals(
            DocumentFailure.Damaged("EPUB", "the archive cannot be opened"),
            failureOf(utf8("plain text")),
        )
        assertEquals(
            DocumentFailure.Damaged("EPUB", "the archive is empty"),
            failureOf(zipBytes(mapOf("empty/" to ByteArray(0)))),
        )

        val noContainer = minimalEntries().also { it.remove("META-INF/container.xml") }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "META-INF/container.xml is missing"),
            failureOf(noContainer),
        )

        val badContainer = minimalEntries().also { it["META-INF/container.xml"] = utf8("<container><broken") }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "META-INF/container.xml is not valid XML"),
            failureOf(badContainer),
        )

        val noRootfile = minimalEntries().also { it["META-INF/container.xml"] = utf8("<container/>") }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "META-INF/container.xml has no rootfile"),
            failureOf(noRootfile),
        )

        val blankRootfile = minimalEntries().also {
            it["META-INF/container.xml"] = utf8("""<container><rootfile full-path="  "/></container>""")
        }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "META-INF/container.xml has no package path"),
            failureOf(blankRootfile),
        )

        val noOpf = minimalEntries().also { it.remove("OEBPS/content.opf") }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/content.opf is missing"),
            failureOf(noOpf),
        )

        val badOpf = minimalEntries().also { it["OEBPS/content.opf"] = utf8("<package><broken") }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/content.opf is not valid XML"),
            failureOf(badOpf),
        )

        val notPackage = minimalEntries().also { it["OEBPS/content.opf"] = utf8("<notpackage/>") }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/content.opf is not an EPUB package"),
            failureOf(notPackage),
        )

        val noManifest = minimalEntries().also {
            it["OEBPS/content.opf"] = utf8(
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0">""" +
                    """<spine><itemref idref="ch"/></spine></package>""",
            )
        }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/content.opf has no manifest"),
            failureOf(noManifest),
        )

        val noSpine = minimalEntries().also {
            it["OEBPS/content.opf"] = utf8(
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><manifest>""" +
                    """<item id="ch" href="ch.xhtml" media-type="application/xhtml+xml"/>""" +
                    """</manifest></package>""",
            )
        }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/content.opf has no spine"),
            failureOf(noSpine),
        )

        val emptySpine = minimalEntries().also {
            it["OEBPS/content.opf"] = utf8(
                packageXml("""<item id="ch" href="ch.xhtml" media-type="application/xhtml+xml"/>""", ""),
            )
        }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/content.opf has no reading order"),
            failureOf(emptySpine),
        )

        val blankIdref = minimalEntries().also {
            it["OEBPS/content.opf"] = utf8(
                packageXml("""<item id="ch" href="ch.xhtml" media-type="application/xhtml+xml"/>""", "<itemref/>"),
            )
        }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/content.opf has an itemref without idref"),
            failureOf(blankIdref),
        )

        val unknownIdref = minimalEntries().also {
            it["OEBPS/content.opf"] = utf8(
                packageXml(
                    """<item id="ch" href="ch.xhtml" media-type="application/xhtml+xml"/>""",
                    """<itemref idref="missing"/>""",
                ),
            )
        }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/content.opf refers to missing manifest item \"missing\""),
            failureOf(unknownIdref),
        )
    }

    @Test
    fun brokenContentDocumentsExplainWhatIsWrong() {
        val missingChapter = minimalEntries().also { it.remove("OEBPS/ch.xhtml") }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/ch.xhtml is missing"),
            failureOf(missingChapter),
        )

        val malformed = minimalEntries().also { it["OEBPS/ch.xhtml"] = utf8(xhtml("<p>oops")) }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/ch.xhtml is not valid XML"),
            failureOf(malformed),
        )

        val notXhtml = minimalEntries().also {
            it["OEBPS/ch.xhtml"] = utf8("""<?xml version="1.0"?><foo>Hello</foo>""")
        }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/ch.xhtml is not an XHTML document"),
            failureOf(notXhtml),
        )

        val noText = minimalEntries(body = "")
        assertEquals(
            DocumentFailure.Damaged("EPUB", "the book has no readable content"),
            failureOf(noText),
        )

        val invalidUtf8 = utf8("""<?xml version="1.0" encoding="UTF-8"?><html><body><p>""") +
            byteArrayOf(0xFF.toByte()) + utf8("</p></body></html>")
        val badBytes = minimalEntries().also { it["OEBPS/ch.xhtml"] = invalidUtf8 }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/ch.xhtml has invalid UTF-8 text"),
            failureOf(badBytes),
        )

        val unknownEncoding = utf8(
            """<?xml version="1.0" encoding="X-Unknown-99"?><html><body><p>x</p></body></html>""",
        )
        val badEncoding = minimalEntries().also { it["OEBPS/ch.xhtml"] = unknownEncoding }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "OEBPS/ch.xhtml has an unknown text encoding"),
            failureOf(badEncoding),
        )
    }

    // ---- DRM --------------------------------------------------------------------------------

    @Test
    fun drmIsRejectedButFontObfuscationIsAllowed() {
        val rights = minimalEntries().also { it["META-INF/rights.xml"] = utf8("<rights/>") }
        assertEquals(
            DocumentFailure.DrmProtected("EPUB"),
            failureOf(rights),
        )

        val encrypted = minimalEntries().also {
            it["META-INF/encryption.xml"] = utf8(
                """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">""" +
                    """<EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">""" +
                    """<EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>""" +
                    """</EncryptedData></encryption>""",
            )
        }
        assertEquals(DocumentFailure.DrmProtected("EPUB"), failureOf(encrypted))

        val badEncryption = minimalEntries().also { it["META-INF/encryption.xml"] = utf8("<encryption><broken") }
        assertEquals(
            DocumentFailure.Damaged("EPUB", "META-INF/encryption.xml is not valid XML"),
            failureOf(badEncryption),
        )

        val fontsOnly = minimalEntries().also {
            it["META-INF/encryption.xml"] = utf8(
                """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">""" +
                    """<EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">""" +
                    """<EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>""" +
                    """</EncryptedData><EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">""" +
                    """<EncryptionMethod Algorithm="http://ns.adobe.com/pdf/enc#RC"/>""" +
                    """</EncryptedData></encryption>""",
            )
        }
        val doc = provider.open(BytesSource("fonts.epub", zipBytes(fontsOnly)))
        assertEquals(listOf("Hello"), textOf(doc))
    }

    // ---- sizes and source failures ----------------------------------------------------------

    @Test
    fun oversizeBooksAndEntriesStopWithTooLarge() {
        val bytes = zipBytes(minimalEntries())
        var opened = false
        val small = EpubDocumentProvider(maxBytes = bytes.size.toLong() - 1)
        val known = BytesSource("known.epub", bytes, onOpen = { opened = true })
        assertEquals(
            DocumentFailure.TooLarge("EPUB"),
            assertThrows(DocumentProblemException::class.java) { small.open(known) }.failure,
        )
        assertFalse(opened)

        val unknown = BytesSource("unknown.epub", bytes, knownSize = null, onOpen = { opened = true })
        assertEquals(
            DocumentFailure.TooLarge("EPUB"),
            assertThrows(DocumentProblemException::class.java) { small.open(unknown) }.failure,
        )
        assertTrue(opened)

        val exact = EpubDocumentProvider(maxBytes = bytes.size.toLong())
            .open(BytesSource("exact.epub", bytes, knownSize = null))
        assertEquals(listOf("Hello"), textOf(exact))

        val hugeMetadata = minimalEntries().also {
            it["META-INF/container.xml"] = utf8(" ".repeat(4 * 1024 * 1024) + containerXml())
        }
        assertEquals(DocumentFailure.TooLarge("EPUB"), failureOf(hugeMetadata))
    }

    @Test
    fun emptyAndUnreadableSourcesUsePlainReasons() {
        var opened = false
        val knownEmpty = BytesSource("empty.epub", ByteArray(0), knownSize = 0L, onOpen = { opened = true })
        assertEquals(
            DocumentFailure.EmptyFile("EPUB"),
            assertThrows(DocumentProblemException::class.java) { provider.open(knownEmpty) }.failure,
        )
        assertFalse(opened)

        val unknownEmpty = BytesSource("unknown.epub", ByteArray(0), knownSize = null)
        assertEquals(
            DocumentFailure.EmptyFile("EPUB"),
            assertThrows(DocumentProblemException::class.java) { provider.open(unknownEmpty) }.failure,
        )

        val emptyFile = temp.newFile("empty.epub")
        assertEquals(
            DocumentFailure.EmptyFile("EPUB"),
            assertThrows(DocumentProblemException::class.java) {
                provider.open(FileDocumentSource(emptyFile, "empty.epub"))
            }.failure,
        )

        val missing = File(temp.root, "missing.epub")
        assertEquals(
            DocumentFailure.MissingFile,
            assertThrows(DocumentProblemException::class.java) {
                provider.open(FileDocumentSource(missing, "missing.epub"))
            }.failure,
        )

        val folder = temp.newFolder("folder.epub")
        assertEquals(
            DocumentFailure.Unreadable("The location is a folder, not a file."),
            assertThrows(DocumentProblemException::class.java) {
                provider.open(FileDocumentSource(folder, "folder.epub"))
            }.failure,
        )

        fun failing(error: Throwable): DocumentFailure =
            assertThrows(DocumentProblemException::class.java) {
                provider.open(FailingSource("bad.epub", error))
            }.failure

        assertEquals(DocumentFailure.PermissionDenied, failing(SecurityException("no access")))
        assertEquals(DocumentFailure.MissingFile, failing(FileNotFoundException("gone")))
        assertEquals(DocumentFailure.Unreadable("disk went away"), failing(IOException("disk went away")))
        assertEquals(DocumentFailure.OutOfMemory("EPUB"), failing(OutOfMemoryError("no memory")))
    }

    // ---- resources and registry -------------------------------------------------------------

    @Test
    fun resourcesOpenFromFilesAndStreamsAndMissingImagesStayVisible() {
        val png = pngBytes(9)
        val body = "<p><img src=\"images/p%20x.png\" alt=\"A &amp; B\"/></p>" +
            "<p>After</p>" +
            "<p><img src=\"images/missing.png\" alt=\"gone\"/></p>" +
            "<p><img src=\"https://example.com/x.png\" alt=\"web\"/></p>"
        val entries = minimalEntries(
            body = body,
            manifestExtra = """<item id="pic" href="images/p%20x.png" media-type="image/png"/>""",
            extraFiles = mapOf("OEBPS/images/p x.png" to png),
        )

        val fromBytes = provider.open(BytesSource("pics.epub", zipBytes(entries)))
        assertEquals(4, fromBytes.blocks.size)
        assertEquals("gone", (fromBytes.blocks[2] as ImageBlock).altText)
        assertEquals("web", (fromBytes.blocks[3] as TextBlock).text)
        val image = fromBytes.blocks[0] as ImageBlock
        assertEquals(ImageSource.Resource(DocumentResource("OEBPS/images/p x.png", "image/png")), image.source)
        assertEquals("A & B", image.altText)
        assertEquals("After", (fromBytes.blocks[1] as TextBlock).text)
        repeat(2) {
            fromBytes.content.openResource("OEBPS/images/p x.png").use { stream ->
                assertArrayEquals(png, stream.readBytes())
            }
        }
        assertThrows(FileNotFoundException::class.java) {
            fromBytes.content.openResource("OEBPS/images/none.png")
        }
        fromBytes.content.openResource("OEBPS/images/p x.png").use { stream ->
            assertArrayEquals(png, stream.readBytes())
        }

        val fileBytes = zipBytes(entries)
        val file = temp.newFile("pics.epub")
        file.writeBytes(fileBytes)
        val fromFile = provider.open(FileDocumentSource(file, "pics.epub"))
        fromFile.content.openResource("OEBPS/images/p x.png").use { stream ->
            assertArrayEquals(png, stream.readBytes())
        }
        assertThrows(FileNotFoundException::class.java) {
            fromFile.content.openResource("OEBPS/images/none.png")
        }
        fromFile.content.openResource("OEBPS/images/p x.png").use { stream ->
            assertArrayEquals(png, stream.readBytes())
        }
        assertArrayEquals(fileBytes, file.readBytes())
    }

    @Test
    fun picturesInsideParagraphSvgAndTableCellsAreKept() {
        val body = "<p><svg xmlns=\"http://www.w3.org/2000/svg\"><image href=\"a.png\"/></svg></p>" +
            "<table><tr><td>Text</td><td><img src=\"b.png\"/></td></tr></table>" +
            "<table><tr><td><img src=\"c.png\"/></td></tr></table>"
        val doc = provider.open(BytesSource("pics.epub", zipBytes(minimalEntries(body = body))))
        val pictures = doc.blocks.filterIsInstance<ImageBlock>()
            .map { (it.source as ImageSource.Resource).resource.id.substringAfterLast('/') }
        assertEquals(listOf("a.png", "b.png", "c.png"), pictures)
        assertEquals(4, doc.blocks.size)
    }

    @Test
    fun coverSvgChapterIsOpenedThroughItsXlinkImage() {
        val cover = """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink">""" +
            """<image xlink:href="images/cover.png"/></svg>"""
        val png = pngBytes(3)
        val entries = minimalEntries(
            manifestExtra = """<item id="cover" href="images/cover.png" media-type="image/png"/>""",
            extraFiles = mapOf(
                "OEBPS/ch.xhtml" to utf8(cover),
                "OEBPS/images/cover.png" to png,
            ),
        )

        val doc = provider.open(BytesSource("cover.epub", zipBytes(entries)))
        assertEquals(1, doc.blocks.size)
        val image = doc.blocks.single() as ImageBlock
        assertEquals(
            ImageSource.Resource(DocumentResource("OEBPS/images/cover.png", "image/png")),
            image.source,
        )
        doc.content.openResource("OEBPS/images/cover.png").use { stream ->
            assertArrayEquals(png, stream.readBytes())
        }
    }

    @Test
    fun svgPictureInsideListItemIsKept() {
        val body = "<ul><li><svg xmlns=\"http://www.w3.org/2000/svg\"><image href=\"d.png\"/></svg></li></ul>"
        val doc = provider.open(BytesSource("list.epub", zipBytes(minimalEntries(body = body))))
        assertEquals(1, doc.blocks.size)
        val image = doc.blocks.single() as ImageBlock
        assertEquals(
            ImageSource.Resource(DocumentResource("OEBPS/d.png", null)),
            image.source,
        )
    }

    @Test
    fun defaultRegistryOpensEpubAndKeepsTxt() {
        val bytes = zipBytes(minimalEntries(body = "<p>From registry</p>"))
        assertEquals("EPUB", DocumentProviders.registry.providerFor("story.epub")?.format)
        assertEquals("EPUB", DocumentProviders.registry.providerFor("Story", "EPUB")?.format)
        assertEquals("TXT", DocumentProviders.registry.providerFor("Story", "txt")?.format)
        assertNull(DocumentProviders.registry.providerFor("archive.zip"))
        assertTrue(DocumentProviders.canOpen("CBZ"))
        assertTrue(DocumentProviders.canOpen("FOLDER"))
        assertTrue(DocumentProviders.canOpen("PDF"))
        assertTrue(!DocumentProviders.canOpen("MOBI"))
        assertTrue(!DocumentProviders.canOpen("MP4"))

        val doc = DocumentProviders.open(BytesSource("story.epub", bytes))
        assertEquals(listOf("From registry"), textOf(doc))
        val hinted = DocumentProviders.open(BytesSource("Story", bytes), format = "epub")
        assertEquals(listOf("From registry"), textOf(hinted))
        val txt = DocumentProviders.open(BytesSource("note.txt", utf8("Plain text")))
        assertEquals(listOf("Plain text"), textOf(txt))
        assertSame(EpubDocumentProvider::class.java, DocumentProviders.registry.providerFor("a.EPUB")?.javaClass)
        assertTrue(DocumentProviders.registry.providerFor("a.epub") is EpubDocumentProvider)
    }
}
