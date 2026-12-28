package io.github.kouhinata.kouhi.core.documents.markdown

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
import io.github.kouhinata.kouhi.core.model.TableBlock
import io.github.kouhinata.kouhi.core.model.TableCell
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import io.github.kouhinata.kouhi.core.model.TextLink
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

class MarkdownDocumentProviderTest {
    private val provider = MarkdownDocumentProvider()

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

    private fun failureOf(bytes: ByteArray, name: String = "notes.md"): DocumentFailure =
        failureOf(BytesSource(name, bytes))

    private fun textOf(document: Document): List<String> =
        document.blocks.filterIsInstance<TextBlock>().map { it.text }

    private fun styledText(block: TextBlock): List<Pair<String, InlineStyle>> =
        block.spans.map { block.text.substring(it.start, it.end) to it.style }

    private fun linkedText(block: TextBlock): List<Pair<String, LinkTarget>> =
        block.links.map { block.text.substring(it.start, it.end) to it.target }

    private fun normalMarkdown(png: ByteArray): String = listOf(
        "# Chapter 1 — Café",
        "",
        "Two  spaces, **bold**, *italic*, ***both***, ~~strike~~, `code()`,",
        "and a_b_c plus 2 * 3 * 4 and \\*escaped\\*.",
        "",
        "Soft",
        "break and CJK 日本",
        "語。 and hard  ",
        "break and back\\",
        "break.",
        "",
        "Entities: &ldquo;quoted&rdquo; &amp; &copy; &#x1F600; literal &nbsp;.",
        "",
        "[Kouhi](https://example.com/a?b=1&c=2 \"Title\") " +
            "[web](<https://example.com/a b>) " +
            "[top](#chapter-1-caf%C3%A9) " +
            "[bad](javascript:alert(1)) " +
            "<https://example.com> <hi@example.com>",
        "",
        "## Section two",
        "",
        "> Quoted line one.",
        "> Quoted line two.",
        "",
        "> Second quote with **bold**.",
        "",
        "- First item",
        "- Second item",
        "  - Nested A",
        "  - Nested B",
        "1. Ordered one",
        "2. Ordered two",
        "   1. Deeper",
        "",
        "```kotlin",
        "val x = 1  // **not bold**",
        "  indented",
        "```",
        "",
        "    indented code",
        "      keeps spaces",
        "",
        "| Name | Value |",
        "| :--- | ---: |",
        "| A &amp; B | `code()` |",
        "| C\\|D | **bold** |",
        "",
        "Setext title",
        "============",
        "",
        "![Picture](${dataUri(png)}) ",
        "",
        "![Gone](missing.png)",
        "",
        "---",
        "",
    ).joinToString("\n")

    // ---- normal Markdown and original text ---------------------------------------------------

    @Test
    fun normalMarkdownKeepsTextBlocksStylesLinksTableAndPictures() {
        val png = pngBytes()
        val doc = provider.open(BytesSource("story.md", utf8(normalMarkdown(png))))

        assertEquals(DocumentMetadata(), doc.metadata)
        assertEquals(
            listOf(
                "Chapter 1 — Café",
                "Two spaces, bold, italic, both, strike, code(), and a_b_c plus 2 * 3 * 4 and *escaped*.",
                "Soft break and CJK 日本語。 and hard\nbreak and back\nbreak.",
                "Entities: “quoted” & © 😀 literal \u00A0.",
                "Kouhi web top bad https://example.com hi@example.com",
                "Section two",
                "Quoted line one. Quoted line two.",
                "Second quote with bold.",
                "First item",
                "Second item",
                "Nested A",
                "Nested B",
                "Ordered one",
                "Ordered two",
                "Deeper",
                "val x = 1  // **not bold**\n  indented",
                "indented code\n  keeps spaces",
                "Setext title",
                "Gone",
            ),
            textOf(doc),
        )
        assertEquals(
            listOf(
                TextBlockKind.Heading(1),
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Paragraph,
                TextBlockKind.Heading(2),
                TextBlockKind.Quote,
                TextBlockKind.Quote,
                TextBlockKind.ListItem(ordered = false, level = 0),
                TextBlockKind.ListItem(ordered = false, level = 0),
                TextBlockKind.ListItem(ordered = false, level = 1),
                TextBlockKind.ListItem(ordered = false, level = 1),
                TextBlockKind.ListItem(ordered = true, level = 0),
                TextBlockKind.ListItem(ordered = true, level = 0, start = 2),
                TextBlockKind.ListItem(ordered = true, level = 1),
                TextBlockKind.Code,
                TextBlockKind.Code,
                TextBlockKind.Heading(1),
                TextBlockKind.Paragraph,
            ),
            doc.blocks.filterIsInstance<TextBlock>().map { it.kind },
        )

        val styled = doc.blocks[1] as TextBlock
        assertEquals(
            listOf(
                "bold" to InlineStyle(bold = true),
                "italic" to InlineStyle(italic = true),
                "both" to InlineStyle(bold = true, italic = true),
                "strike" to InlineStyle(strikethrough = true),
                "code()" to InlineStyle(code = true),
            ),
            styledText(styled),
        )
        assertEquals(
            listOf("bold" to InlineStyle(bold = true)),
            styledText(doc.blocks[7] as TextBlock),
        )

        val linked = doc.blocks[4] as TextBlock
        assertEquals(
            listOf(
                "Kouhi" to LinkTarget.Url("https://example.com/a?b=1&c=2"),
                "web" to LinkTarget.Url("https://example.com/a b"),
                "top" to LinkTarget.Position(DocumentPosition(0, 0)),
                "https://example.com" to LinkTarget.Url("https://example.com"),
                "hi@example.com" to LinkTarget.Url("mailto:hi@example.com"),
            ),
            linkedText(linked),
        )
        assertFalse(linked.links.any { linked.text.substring(it.start, it.end) == "bad" })

        val table = doc.blocks.filterIsInstance<TableBlock>().single()
        assertEquals(
            listOf(
                listOf(TableCell("Name", header = true), TableCell("Value", header = true)),
                listOf(TableCell("A & B"), TableCell("code()")),
                listOf(TableCell("C|D"), TableCell("bold")),
            ),
            table.rows,
        )
        assertEquals("Name\tValue\nA & B\tcode()\nC|D\tbold", table.plainText)

        val image = doc.blocks.filterIsInstance<ImageBlock>().single()
        assertEquals("Picture", image.altText)
        val resource = (image.source as ImageSource.Resource).resource
        assertEquals("data-image-0", resource.id)
        assertEquals("image/png", resource.mimeType)
        doc.content.openResource("data-image-0").use { stream ->
            assertArrayEquals(png, stream.readBytes())
        }
        assertTrue(doc.hasText)
    }

    @Test
    fun plainMarkdownWithoutMarkupKeepsTextAndHasNoResources() {
        val doc = provider.open(BytesSource("plain.md", utf8("Line one\nline two\n\nSecond paragraph.")))
        assertEquals(DocumentMetadata(), doc.metadata)
        assertEquals(listOf("Line one line two", "Second paragraph."), textOf(doc))
        assertEquals(listOf(TextBlockKind.Paragraph, TextBlockKind.Paragraph), doc.blocks.map { (it as TextBlock).kind })
        assertSame(DocumentContent.None, doc.content)
        assertTrue(doc.contents.isEmpty())
        safeReferenceRing(doc.blocks[0] as TextBlock)
    }

    private fun safeReferenceRing(block: TextBlock) {
        assertTrue(block.spans.isEmpty())
        assertTrue(block.links.isEmpty())
        assertTrue(block.ruby.isEmpty())
    }

    // ---- inline edge cases and anchors -------------------------------------------------------

    @Test
    fun inlineMarkupPreservesCodeSpacingEscapesAndSafeLinkSchemes() {
        val inline = listOf(
            "Inline `  two  spaces  ` and `` `backtick` `` and ``a  b`` and ` x `.",
            "",
            "Line with <br> tag and  ",
            "two space break and \\*literal\\* and &amp;lt;.",
            "",
            "2 * 3 * 4 and a_b_c and **unclosed and *italics.",
            "",
            "[safe](https://example.com) [mail](mailto:a@b.c) [bad](javascript:alert(1)) " +
                "[relative](other.md) [empty]() <tel:123> <https://example.com/x?a=1&amp;b=2>",
        ).joinToString("\n")
        val doc = provider.open(BytesSource("inline.md", utf8(inline)))
        assertEquals(
            listOf(
                "Inline  two  spaces  and `backtick` and a  b and x.",
                "Line with\ntag and\ntwo space break and *literal* and &lt;.",
                "2 * 3 * 4 and a_b_c and **unclosed and *italics.",
                "safe mail bad relative empty <tel:123> https://example.com/x?a=1&b=2",
            ),
            textOf(doc),
        )
        val first = doc.blocks[0] as TextBlock
        assertEquals(
            listOf(
                " two  spaces " to InlineStyle(code = true),
                "`backtick`" to InlineStyle(code = true),
                "a  b" to InlineStyle(code = true),
                "x" to InlineStyle(code = true),
            ),
            styledText(first),
        )
        val second = doc.blocks[3] as TextBlock
        assertEquals(
            listOf(
                "safe" to LinkTarget.Url("https://example.com"),
                "mail" to LinkTarget.Url("mailto:a@b.c"),
                "https://example.com/x?a=1&b=2" to LinkTarget.Url("https://example.com/x?a=1&b=2"),
            ),
            linkedText(second),
        )
    }

    @Test
    fun headingAnchorsResolveAndDuplicateSlugsGetSuffixes() {
        val markdown = "# Intro\n\n## Café — One\n\n# Intro\n\n" +
            "[first](#intro) [cafe](#caf%C3%A9-one) [second](#intro-1) [missing](#nope)"
        val doc = provider.open(BytesSource("anchors.md", utf8(markdown)))
        val links = (doc.blocks.last() as TextBlock).links
        assertEquals(
            listOf(
                "first" to LinkTarget.Position(DocumentPosition(0, 0)),
                "cafe" to LinkTarget.Position(DocumentPosition(1, 0)),
                "second" to LinkTarget.Position(DocumentPosition(2, 0)),
            ),
            linkedText(doc.blocks.last() as TextBlock),
        )
        assertEquals(3, links.size)
    }

    @Test
    fun imagesAndLinksInsideParagraphsSplitOnlyWhenTheImageResolves() {
        val png = pngBytes(3)
        val markdown = "Before ![A](${dataUri(png)}) after ![None](missing.png) end."
        val doc = provider.open(BytesSource("split.md", utf8(markdown)))
        assertEquals(3, doc.blocks.size)
        assertEquals("Before", (doc.blocks[0] as TextBlock).text)
        val image = doc.blocks[1] as ImageBlock
        assertEquals("A", image.altText)
        assertEquals(ImageSource.Resource(DocumentResource("data-image-0", "image/png")), image.source)
        assertEquals("after None end.", (doc.blocks[2] as TextBlock).text)
    }

    // ---- encodings, broken Markdown and sizes ------------------------------------------------

    @Test
    fun encodingsBomsAndDamagedTextAreHandled() {
        val body = "café — “quoted” 5€"
        val latin = provider.open(
            BytesSource("latin.md", "# Title\n\n$body".toByteArray(Charset.forName("windows-1252"))),
        )
        assertEquals(listOf("Title", body), textOf(latin))
        assertFalse(latin.damagedText)

        val utf16 = "Snow ☃ — fine"
        val utf16Le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + utf16.toByteArray(Charsets.UTF_16LE)
        assertEquals(listOf(utf16), textOf(provider.open(BytesSource("le.md", utf16Le))))
        val utf16Be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + utf16.toByteArray(Charsets.UTF_16BE)
        assertEquals(listOf(utf16), textOf(provider.open(BytesSource("be.md", utf16Be))))

        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + utf8("# BOM title")
        assertEquals(listOf("BOM title"), textOf(provider.open(BytesSource("bom.md", bom))))

        val before = "A long enough plain line with café inside it. "
        val broken = before.toByteArray(Charsets.UTF_8) + byteArrayOf(0xFF.toByte()) + " end".toByteArray(Charsets.UTF_8)
        val damaged = provider.open(BytesSource("damaged.md", broken))
        assertEquals("$before\uFFFD end", (damaged.blocks.single() as TextBlock).text)
        assertTrue(damaged.damagedText)

        assertEquals(
            DocumentFailure.NotText("MD"),
            failureOf(byteArrayOf(0, 1, 2, 3)),
        )
        assertEquals(
            DocumentFailure.NotText("MD"),
            failureOf(utf8("bad \u0001 control")),
        )
        assertEquals(
            DocumentFailure.UnsupportedEncoding("MD", "UTF-32"),
            failureOf(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, 0, 0x41, 0, 0, 0)),
        )
        assertEquals(DocumentFailure.EmptyFile("MD"), failureOf(ByteArray(0)))
        assertEquals(
            DocumentFailure.EmptyFile("MD"),
            failureOf(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())),
        )
    }

    @Test
    fun brokenMarkdownStaysTolerableAndEmptyContentExplainsWhy() {
        val tolerant = provider.open(
            BytesSource(
                "broken.md",
                utf8(
                    "**bold and *italic\n\n`code\n\n[text](no closing\n\n" +
                        "| a | b |\n| --- |\nrow\n\n```\nstill code\n  **raw**\n",
                ),
            ),
        )
        assertEquals(
            listOf(
                "**bold and *italic",
                "`code",
                "[text](no closing",
                "| a | b | | --- | row",
                "still code\n  **raw**",
            ),
            textOf(tolerant),
        )
        assertEquals(TextBlockKind.Code, (tolerant.blocks.last() as TextBlock).kind)

        assertEquals(
            DocumentFailure.Damaged("MD", "the file has no readable content"),
            failureOf(utf8("   \n\t\n")),
        )
        assertEquals(
            DocumentFailure.Damaged("MD", "the file has no readable content"),
            failureOf(utf8("---\n\n***\n")),
        )
        assertEquals(
            DocumentFailure.Damaged("MD", "the file has no readable content"),
            failureOf(utf8("#   \n\n##\n")),
        )
    }

    @Test
    fun imagesResolveOnlyDataUrisAndIgnoreUnsafeOnes() {
        val png = pngBytes(9)
        val doc = provider.open(
            BytesSource(
                "pic.md",
                utf8(
                    "![One](${dataUri(png)})\n\n" +
                        "![Two](https://example.com/pic.png)\n\n" +
                        "![Three](data:image/png;base64,!!!!)\n\n" +
                        "![Four](data:text/plain,hello)\n",
                ),
            ),
        )
        val images = doc.blocks.filterIsInstance<ImageBlock>()
        assertEquals(1, images.size)
        assertEquals("One", images.single().altText)
        assertEquals(listOf("Two", "Three", "Four"), textOf(doc))
        doc.content.openResource((images.single().source as ImageSource.Resource).resource.id).use { stream ->
            assertArrayEquals(png, stream.readBytes())
        }
    }

    // ---- large file --------------------------------------------------------------------------

    @Test
    fun largeMarkdownKeepsEveryBlockAndAllText() {
        val chapters = 50
        val paragraphs = 25
        val builder = StringBuilder()
        var expectedChars = 0L
        for (chapter in 0 until chapters) {
            val heading = "Chapter $chapter"
            expectedChars += heading.length
            builder.append("# ").append(heading).append("\n\n")
            for (paragraph in 0 until paragraphs) {
                val text = "Paragraph $chapter.$paragraph — café, “quotes”, 0123456789 😀."
                expectedChars += text.length
                builder.append(text).append("\n\n")
            }
        }
        val longParagraph = "Long sentence with café and 日本語. ".repeat(5_000).trimEnd()
        expectedChars += longParagraph.length
        builder.append(longParagraph).append("\n\n")
        val codeLines = (0 until 60).map { "code line $it  ~ **literal**" }
        val code = codeLines.joinToString("\n")
        expectedChars += code.length
        builder.append("```\n").append(code).append("\n```\n")

        val doc = provider.open(BytesSource("large.md", utf8(builder.toString())))

        val expectedBlocks = chapters * (paragraphs + 1) + 1 + 1
        assertEquals(expectedBlocks, doc.blocks.size)
        assertEquals(chapters, doc.blocks.count { it is TextBlock && it.kind is TextBlockKind.Heading })
        assertEquals(expectedChars, doc.blocks.sumOf { doc.textLength(it).toLong() })
        assertEquals("Chapter 0", (doc.blocks.first() as TextBlock).text)
        assertEquals(
            "Paragraph 0.0 — café, “quotes”, 0123456789 😀.",
            (doc.blocks[1] as TextBlock).text,
        )
        assertEquals(longParagraph, (doc.blocks[doc.blocks.size - 2] as TextBlock).text)
        assertEquals(code, (doc.blocks.last() as TextBlock).text)
        assertEquals(TextBlockKind.Code, (doc.blocks.last() as TextBlock).kind)
    }

    // ---- sizes and source failures -----------------------------------------------------------

    @Test
    fun oversizeEmptyAndFailedSourcesUsePlainReasons() {
        var opened = false
        val known = BytesSource("big.md", ByteArray(0), knownSize = 5L, onOpen = { opened = true })
        assertEquals(
            DocumentFailure.TooLarge("MD"),
            failureOf(known, MarkdownDocumentProvider(maxBytes = 4)),
        )
        assertFalse(opened)
        val unknown = BytesSource("big2.md", utf8("12345"), knownSize = null)
        assertEquals(
            DocumentFailure.TooLarge("MD"),
            failureOf(unknown, MarkdownDocumentProvider(maxBytes = 4)),
        )
        val exact = MarkdownDocumentProvider(maxBytes = 4).open(
            BytesSource("exact.md", utf8("1234"), knownSize = null),
        )
        assertEquals(listOf("1234"), textOf(exact))
        val empty = BytesSource("empty.md", ByteArray(0), knownSize = 0L, onOpen = { opened = true })
        assertEquals(DocumentFailure.EmptyFile("MD"), failureOf(empty))

        val missing = object : DocumentSource {
            override val name = "gone.md"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw FileNotFoundException("gone")
        }
        assertEquals(DocumentFailure.MissingFile, failureOf(missing))
        val denied = object : DocumentSource {
            override val name = "locked.md"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw SecurityException("no access")
        }
        assertEquals(DocumentFailure.PermissionDenied, failureOf(denied))
        val broken = object : DocumentSource {
            override val name = "broken-io.md"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw IOException("disk went away")
        }
        assertEquals(DocumentFailure.Unreadable("disk went away"), failureOf(broken))
        val outOfMemory = object : DocumentSource {
            override val name = "huge.md"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw OutOfMemoryError("no memory")
        }
        assertEquals(DocumentFailure.OutOfMemory("MD"), failureOf(outOfMemory))
    }

    @Test
    fun filesOnDiskOpenAndFoldersAreRejected() {
        val file = File(System.getProperty("java.io.tmpdir"), "kouhi-markdown-${UUID.randomUUID()}.md")
        try {
            file.writeText("# From disk\n\nBody", Charsets.UTF_8)
            val doc = provider.open(FileDocumentSource(file, "disk.md"))
            assertEquals(listOf("From disk", "Body"), textOf(doc))
            val missing = File(file.parentFile, "missing-${UUID.randomUUID()}.md")
            assertEquals(DocumentFailure.MissingFile, failureOf(FileDocumentSource(missing, "missing.md")))
        } finally {
            file.delete()
        }
        val dir = File(System.getProperty("java.io.tmpdir"), "kouhi-markdown-dir-${UUID.randomUUID()}")
        assertTrue(dir.mkdirs())
        try {
            assertEquals(
                DocumentFailure.Unreadable("The location is a folder, not a file."),
                failureOf(FileDocumentSource(dir, "folder.md")),
            )
        } finally {
            dir.delete()
        }
    }
}
