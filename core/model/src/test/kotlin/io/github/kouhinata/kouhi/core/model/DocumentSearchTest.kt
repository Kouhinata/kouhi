package io.github.kouhinata.kouhi.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentSearchTest {
    @Test fun searchKeepsOriginalOffsetsAndIgnoresCase() {
        val doc = Document(blocks = listOf(TextBlock("Naïve CAFÉ, café.")))
        val hits = DocumentSearch.find(doc, "café").toList()
        assertEquals(
            listOf(
                DocumentRange(DocumentPosition(0, 6), DocumentPosition(0, 10)),
                DocumentRange(DocumentPosition(0, 12), DocumentPosition(0, 16)),
            ),
            hits,
        )
        val text = (doc.blocks.single() as TextBlock).text
        assertEquals("CAFÉ", text.substring(hits[0].start.offset, hits[0].end.offset))
        assertEquals("café", text.substring(hits[1].start.offset, hits[1].end.offset))
        assertEquals(listOf("Naïve CAFÉ, café."), doc.blocks.map { (it as TextBlock).text })
    }

    @Test fun searchCoversImageTextLayersAndTables() {
        val rect = PageRect(0f, 0f, 0.5f, 0.1f)
        val layer = TextLayer("echo page", listOf(TextBox(0, 4, rect)))
        val table = TableBlock(listOf(listOf(TableCell("echo")), listOf(TableCell("other"))))
        val doc = Document(
            blocks = listOf(
                TextBlock("first echo"),
                ImageBlock(ImageSource.Page(0), textLayer = layer),
                MediaBlock(MediaKind.AUDIO, DocumentResource("a.mp3")),
                table,
            ),
        )
        val hits = DocumentSearch.find(doc, "ECHO").toList()
        assertEquals(
            listOf(
                DocumentRange(DocumentPosition(0, 6), DocumentPosition(0, 10)),
                DocumentRange(DocumentPosition(1, 0), DocumentPosition(1, 4)),
                DocumentRange(DocumentPosition(3, 0), DocumentPosition(3, 4)),
            ),
            hits,
        )
        assertEquals(mapOf(1 to listOf(rect)), doc.rectsFor(hits[1]))
    }

    @Test fun searchDoesNotCrossBlocksOrOverlapItself() {
        val doc = Document(blocks = listOf(TextBlock("alpha"), TextBlock("beta"), TextBlock("aaaa")))
        assertTrue(DocumentSearch.find(doc, "abet").toList().isEmpty())
        assertEquals(emptyList<DocumentRange>(), DocumentSearch.find(doc, "").toList())
        assertEquals(emptyList<DocumentRange>(), DocumentSearch.find(doc, "zzz").toList())
        assertEquals(
            listOf(DocumentRange(DocumentPosition(0, 0), DocumentPosition(0, 5))),
            DocumentSearch.find(doc, "ALPHA").toList(),
        )
        assertEquals(
            listOf(
                DocumentRange(DocumentPosition(2, 0), DocumentPosition(2, 2)),
                DocumentRange(DocumentPosition(2, 2), DocumentPosition(2, 4)),
            ),
            DocumentSearch.find(doc, "aa").toList(),
        )
    }

    @Test fun searchOffsetsCountTheStoredTextUnits() {
        val doc = Document(blocks = listOf(TextBlock("😀 café\ncafé")))
        val hits = DocumentSearch.find(doc, "CAFÉ").toList()
        assertEquals(
            listOf(
                DocumentRange(DocumentPosition(0, 3), DocumentPosition(0, 7)),
                DocumentRange(DocumentPosition(0, 8), DocumentPosition(0, 12)),
            ),
            hits,
        )
        assertEquals("café", (doc.blocks.single() as TextBlock).text.substring(3, 7))
    }
}
