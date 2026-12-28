package io.github.kouhinata.kouhi.core.model

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentTest {
    private val line1 = PageRect(0.1f, 0.2f, 0.6f, 0.3f)
    private val line2 = PageRect(0.2f, 0.4f, 0.5f, 0.5f)
    private val pageText = "Page one text"
    private val layer = TextLayer(pageText, listOf(TextBox(0, 4, line1), TextBox(5, 8, line2)))

    private fun sample() = Document(
        metadata = DocumentMetadata(title = "Title", author = "Author", language = "en"),
        blocks = listOf(
            TextBlock("Hello world"),
            ImageBlock(ImageSource.Page(0), altText = "page 1", textLayer = layer),
            TableBlock(
                listOf(
                    listOf(TableCell("A", header = true), TableCell("B", header = true)),
                    listOf(TableCell("1"), TableCell("2")),
                ),
            ),
            MediaBlock(MediaKind.AUDIO, DocumentResource("audio/1.mp3", "audio/mpeg"), title = "Clip"),
            TextBlock("Last line"),
        ),
        contents = listOf(
            ContentsEntry("Start", 0, DocumentPosition(0, 0)),
            ContentsEntry("Page 1", 0, DocumentPosition(1, 0)),
        ),
    )

    @Test fun blockTextsAreReadAsStored() {
        val doc = sample()
        assertEquals("Hello world", doc.textOf(doc.blocks[0]))
        assertEquals(pageText, doc.textOf(doc.blocks[1]))
        assertEquals("A\tB\n1\t2", doc.textOf(doc.blocks[2]))
        assertEquals("", doc.textOf(doc.blocks[3]))
        assertEquals("Last line", doc.textOf(doc.blocks[4]))
        assertEquals(11, doc.textLength(doc.blocks[0]))
        assertTrue(doc.hasText)
    }

    @Test fun documentWithoutTextHasNoSelectableText() {
        val doc = Document(blocks = listOf(ImageBlock(ImageSource.Resource(DocumentResource("1.jpg", "image/jpeg")))))
        assertFalse(doc.hasText)
        assertFalse(Document().hasText)
    }

    @Test fun clampingKeepsPositionsInsideBlocks() {
        val doc = sample()
        assertEquals(DocumentPosition(0, 0), doc.clamp(DocumentPosition(-3, -5)))
        assertEquals(DocumentPosition(4, 9), doc.clamp(DocumentPosition(99, 100)))
        assertEquals(DocumentPosition(1, 13), doc.clamp(DocumentPosition(1, 500)))
        assertEquals(DocumentPosition(2, 7), doc.clamp(DocumentPosition(2, 99)))
        assertEquals(DocumentPosition(3, 0), doc.clamp(DocumentPosition(3, 4)))
        assertEquals(DocumentPosition(0, 0), Document().clamp(DocumentPosition(5, 5)))
        assertEquals(DocumentPosition(2, 1), doc.position(2, 1))
        assertEquals(DocumentPosition(4, 9), doc.position(4, 999))
    }

    @Test fun clampingRangesOrdersTheirEnds() {
        val doc = sample()
        val pastEnd = DocumentRange(DocumentPosition(9, 9), DocumentPosition(10, 0))
        assertEquals(DocumentRange(DocumentPosition(4, 0), DocumentPosition(4, 9)), doc.clamp(pastEnd))
        val inside = DocumentRange(DocumentPosition(1, 2), DocumentPosition(2, 99))
        assertEquals(DocumentRange(DocumentPosition(1, 2), DocumentPosition(2, 7)), doc.clamp(inside))
    }

    @Test fun progressIsZeroAtStartAndOneAtEnd() {
        val textDoc = Document(blocks = listOf(TextBlock("12345"), TextBlock("12345")))
        assertEquals(0f, textDoc.percent(DocumentPosition(0, 0)), 0f)
        assertEquals(0.5f, textDoc.percent(DocumentPosition(1, 0)), 0f)
        assertEquals(0.8f, textDoc.percent(DocumentPosition(1, 3)), 0f)
        assertEquals(1f, textDoc.percent(DocumentPosition(1, 5)), 0f)
        assertEquals(0f, textDoc.percent(DocumentPosition(-1, -1)), 0f)
        assertEquals(1f, textDoc.percent(DocumentPosition(99, 99)), 0f)
        val oneChar = Document(blocks = listOf(TextBlock("a")))
        assertEquals(1f, oneChar.percent(DocumentPosition(0, 1)), 0f)
    }

    @Test fun imageOnlyDocumentsCountEachPageAndReachTheEnd() {
        val comic = Document(blocks = List(4) { ImageBlock(ImageSource.Resource(DocumentResource("$it.png", "image/png"))) })
        assertEquals(0.25f, comic.percent(DocumentPosition(0, 0)), 0f)
        assertEquals(0.5f, comic.percent(DocumentPosition(1, 0)), 0f)
        assertEquals(0.75f, comic.percent(DocumentPosition(2, 99)), 0f)
        assertEquals(1f, comic.percent(DocumentPosition(3, 0)), 0f)
        val single = Document(blocks = listOf(ImageBlock(ImageSource.Page(0))))
        assertEquals(1f, single.percent(DocumentPosition(0, 0)), 0f)
        assertEquals(0f, Document().percent(DocumentPosition(0, 0)), 0f)
    }

    @Test fun documentsEndingInAnImageReachOneAtThatImage() {
        val mixed = Document(blocks = listOf(TextBlock("abcd"), ImageBlock(ImageSource.Page(0))))
        assertEquals(0f, mixed.percent(DocumentPosition(0, 0)), 0f)
        assertEquals(0.4f, mixed.percent(DocumentPosition(0, 2)), 0f)
        assertEquals(0.8f, mixed.percent(DocumentPosition(0, 4)), 0f)
        assertEquals(1f, mixed.percent(DocumentPosition(1, 0)), 0f)
    }

    @Test fun progressWeightsAreComputedOncePerDocumentAndRefreshWithTextLayers() {
        val counting = object : AbstractList<DocumentBlock>() {
            val items: List<DocumentBlock> = List(1_000) { TextBlock("abcd") }
            var reads = 0
            override val size: Int get() = items.size
            override fun get(index: Int): DocumentBlock {
                reads++
                return items[index]
            }
        }
        val doc = Document(blocks = counting)
        assertEquals(0.25f, doc.percent(DocumentPosition(250, 0)), 0f)
        val afterWarmup = counting.reads
        repeat(10) { doc.percent(DocumentPosition(it * 100, 2)) }
        assertTrue("weights should be cached, reads grew by ${counting.reads - afterWarmup}", counting.reads - afterWarmup < 100)

        val firstLayer = TextLayer("1234567890")
        val withImage = Document(
            blocks = listOf(
                TextBlock("12345"),
                ImageBlock(ImageSource.Page(0), textLayer = firstLayer),
                TextBlock("12345"),
            ),
        )
        assertEquals(0.5f, withImage.percent(DocumentPosition(1, 5)), 0f)
        val updated = withImage.withTextLayer(1, TextLayer("12345678901234567890"))
        assertEquals(0.5f, updated.percent(DocumentPosition(1, 10)), 0f)
        assertEquals(25f / 30f, updated.percent(DocumentPosition(2, 0)), 0f)
        assertEquals(1f, withImage.percent(DocumentPosition(2, 5)), 0f)
    }

    @Test fun rectsComeFromTheSharedTextLayer() {
        val doc = sample()
        val hit = DocumentRange(DocumentPosition(1, 1), DocumentPosition(1, 6))
        assertEquals(mapOf(1 to listOf(line1, line2)), doc.rectsFor(hit))
        assertEquals(emptyMap<Int, List<PageRect>>(), doc.rectsFor(DocumentRange(DocumentPosition(0, 0), DocumentPosition(0, 4))))
        assertEquals(emptyMap<Int, List<PageRect>>(), doc.rectsFor(DocumentRange(DocumentPosition(1, 2), DocumentPosition(1, 2))))
        val across = DocumentRange(DocumentPosition(0, 0), DocumentPosition(1, 13))
        assertEquals(mapOf(1 to listOf(line1, line2)), doc.rectsFor(across))
        val clamped = DocumentRange(DocumentPosition(1, 0), DocumentPosition(1, 999))
        assertEquals(mapOf(1 to listOf(line1, line2)), doc.rectsFor(clamped))
    }

    @Test fun textLayerUpdatesReplaceOnlyThatImageBlock() {
        val doc = sample()
        val fresh = TextLayer("Fresh text")
        val updated = doc.withTextLayer(1, fresh)
        assertEquals(fresh, (updated.blocks[1] as ImageBlock).textLayer)
        assertEquals("Fresh text", updated.textOf(updated.blocks[1]))
        assertEquals(doc, doc.withTextLayer(0, fresh))
        assertEquals(doc, doc.withTextLayer(3, fresh))
        assertEquals(doc, doc.withTextLayer(99, fresh))
        assertEquals(doc, doc.withTextLayer(1, layer))
        assertEquals(layer, (doc.blocks[1] as ImageBlock).textLayer)
        assertEquals(doc.metadata, updated.metadata)
        assertEquals(doc.contents, updated.contents)
    }

    @Test fun blocksCarryStylesLinksAndMediaDetails() {
        val target = DocumentPosition(4, 0)
        val link = TextLink(2, 4, LinkTarget.Position(target), LinkRole.FOOTNOTE)
        val block = TextBlock(
            text = "A note[1]",
            kind = TextBlockKind.Heading(2),
            spans = listOf(TextSpan(0, 6, InlineStyle(italic = true))),
            links = listOf(link),
        )
        assertEquals(TextBlockKind.Heading(2), block.kind)
        assertEquals(target, (link.target as LinkTarget.Position).position)
        assertEquals(LinkRole.FOOTNOTE, link.role)
        val item = TextBlock("item", kind = TextBlockKind.ListItem(ordered = true, level = 1))
        assertEquals(TextBlockKind.ListItem(true, 1), item.kind)
        assertEquals(TextBlockKind.Quote, TextBlock("q", kind = TextBlockKind.Quote).kind)
        assertEquals(TextBlockKind.Code, TextBlock("c", kind = TextBlockKind.Code).kind)
        val external = TextLink(0, 1, LinkTarget.Url("https://example.com"))
        assertEquals(LinkTarget.Url("https://example.com"), external.target)
        assertEquals(LinkRole.LINK, external.role)
        val media = MediaBlock(
            kind = MediaKind.VIDEO,
            resource = DocumentResource("clip.mp4", "video/mp4"),
            title = "Clip",
            poster = DocumentResource("poster.jpg", "image/jpeg"),
            width = 640,
            height = 360,
        )
        assertEquals("clip.mp4", media.resource.id)
        assertEquals("poster.jpg", media.poster?.id)
        val table = TableBlock(listOf(listOf(TableCell("A", header = true, colSpan = 2))), caption = "Cap")
        assertEquals("Cap", table.caption)
        assertEquals(2, table.rows.single().single().colSpan)
        val ruby = RubySpan(0, 1, "かん")
        assertEquals(ruby, TextBlock("漢", ruby = listOf(ruby)).ruby.single())
    }

    @Test fun contentReadsResourcesAndPagesLazily() {
        val image = byteArrayOf(1, 2, 3)
        val pageBytes = byteArrayOf(4, 5)
        val content = object : DocumentContent {
            override fun openResource(id: String): InputStream =
                if (id == "pic.png") ByteArrayInputStream(image) else throw IOException("missing $id")

            override fun renderPage(page: Int, widthPx: Int): ByteArray =
                if (page == 0 && widthPx > 0) pageBytes else throw IOException("no page $page")
        }
        val doc = Document(
            blocks = listOf(ImageBlock(ImageSource.Resource(DocumentResource("pic.png", "image/png")))),
            content = content,
        )
        doc.content.openResource("pic.png").use { assertArrayEquals(image, it.readBytes()) }
        assertArrayEquals(pageBytes, doc.content.renderPage(0, 100))
        assertEquals("missing nope.png", assertThrows(IOException::class.java) { doc.content.openResource("nope.png") }.message)
        assertEquals("no page 4", assertThrows(IOException::class.java) { doc.content.renderPage(4, 100) }.message)
        val copy = doc.withTextLayer(0, TextLayer("changed"))
        assertSame(content, copy.content)
        assertArrayEquals(pageBytes, copy.content.renderPage(0, 10))
    }

    @Test fun plainDocumentsHaveNoResources() {
        val doc = Document(blocks = listOf(TextBlock("plain")))
        assertSame(DocumentContent.None, doc.content)
        assertEquals("Document has no stored resources", assertThrows(IOException::class.java) { doc.content.openResource("any") }.message)
        assertEquals("Document does not support page images", assertThrows(IOException::class.java) { doc.content.renderPage(0, 10) }.message)
    }
}
