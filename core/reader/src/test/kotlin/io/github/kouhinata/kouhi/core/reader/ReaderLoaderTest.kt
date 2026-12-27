package io.github.kouhinata.kouhi.core.reader

import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.database.ItemDetailRow
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentBlock
import io.github.kouhinata.kouhi.core.model.DocumentMetadata
import io.github.kouhinata.kouhi.core.model.TableBlock
import io.github.kouhinata.kouhi.core.model.TableCell
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderLoaderTest {
    private class FakeItemDao(
        private val item: ItemEntity? = null,
        private val error: Exception? = null,
    ) : ItemDao {
        override fun observeAll(): Flow<List<ItemEntity>> = flowOf(emptyList())

        override suspend fun getAll(): List<ItemEntity> = emptyList()

        override suspend fun findById(id: Long): ItemEntity? {
            error?.let { throw it }
            return item?.takeIf { it.id == id }
        }

        override suspend fun findDetailById(id: Long): ItemDetailRow? = null

        override suspend fun deleteByIds(ids: List<Long>): Int = 0

        override suspend fun insert(item: ItemEntity): Long = item.id

        override suspend fun updateImported(
            id: Long,
            title: String,
            author: String?,
            type: String,
            format: String,
            location: String,
            coverPath: String?,
            sizeBytes: Long,
            updatedAt: Long,
        ): Int = 0
    }

    private fun item(
        id: Long = 1L,
        title: String = "Harbor Notes",
        format: String? = "txt",
        location: String? = "/data/app/files/imports/story.txt",
    ) = ItemEntity(
        id = id,
        title = title,
        author = null,
        otherTitles = null,
        type = "NOVEL",
        format = format,
        sourceId = null,
        location = location,
        coverPath = null,
        sizeBytes = null,
        synopsis = null,
        statusId = null,
        addedAt = 0L,
        updatedAt = 0L,
    )

    private data class Opened(
        val location: String,
        val displayName: String?,
        val format: String?,
    )

    @Test
    fun loadsTxtOffTheMainThreadAndKeepsTextUnchanged() = runBlocking {
        val text = "Line one\ncontinues here.\n\nLine two."
        val opened = ArrayList<Opened>()
        val loader = ReaderLoader(
            itemDao = FakeItemDao(item()),
            opener = ReaderOpener { location, displayName, format ->
                opened += Opened(location, displayName, format)
                Document(
                    metadata = DocumentMetadata(title = "Document Title"),
                    blocks = listOf(TextBlock(text = text)),
                )
            },
        )

        val result = loader.load(1L)

        assertTrue(result is ReaderLoadResult.Loaded)
        val content = (result as ReaderLoadResult.Loaded).content
        assertEquals(1L, content.id)
        assertEquals("Harbor Notes", content.title)
        assertEquals("TXT", content.format)
        assertEquals(text, (content.document.blocks.single() as TextBlock).text)
        assertEquals(
            listOf(Opened("/data/app/files/imports/story.txt", null, "txt")),
            opened,
        )
    }

    @Test
    fun contentUriResolvesProviderNameAndFallsBackToStoredTitle() = runBlocking {
        val uri = "content://com.android.providers.downloads.documents/document/msf%3A123"
        val seen = ArrayList<String?>()
        val loader = ReaderLoader(
            itemDao = FakeItemDao(item(title = "  ", format = null, location = uri)),
            opener = ReaderOpener { _, displayName, _ ->
                seen += displayName
                Document(metadata = DocumentMetadata(title = "Doc Name"))
            },
            displayName = { "From Provider.txt" },
        )
        val named = loader.load(1L) as ReaderLoadResult.Loaded
        assertEquals("Doc Name", named.content.title)
        assertEquals("From Provider.txt", seen.single())
        assertNull(named.content.format)

        val fallbackSeen = ArrayList<String?>()
        val fallbackLoader = ReaderLoader(
            itemDao = FakeItemDao(item(title = "Harbor Notes", format = "txt", location = uri)),
            opener = ReaderOpener { _, displayName, _ ->
                fallbackSeen += displayName
                Document()
            },
            displayName = { null },
        )
        val fallback = fallbackLoader.load(1L) as ReaderLoadResult.Loaded
        assertEquals("Harbor Notes", fallback.content.title)
        assertEquals("Harbor Notes", fallbackSeen.single())
    }

    @Test
    fun missingRowAndBlankLocationArePlainReasons() = runBlocking {
        var calls = 0
        val opener = ReaderOpener { _, _, _ ->
            calls++
            Document()
        }
        val missing = ReaderLoader(FakeItemDao(item(id = 9L)), opener).load(1L)
        assertEquals(ReaderLoadResult.Missing, missing)

        val noLocation = ReaderLoader(FakeItemDao(item(location = "   ")), opener).load(1L)
        assertEquals(
            ReaderLoadResult.Failed(failure = DocumentFailure.MissingFile, fileName = "Harbor Notes"),
            noLocation,
        )
        assertEquals(0, calls)
    }

    @Test
    fun providerFailureKeepsItsPlainReason() = runBlocking {
        val loader = ReaderLoader(
            itemDao = FakeItemDao(item()),
            opener = ReaderOpener { _, _, _ ->
                throw DocumentProblemException(DocumentFailure.NotText("TXT"))
            },
        )
        assertEquals(
            ReaderLoadResult.Failed(failure = DocumentFailure.NotText("TXT"), fileName = "Harbor Notes"),
            loader.load(1L),
        )
    }

    @Test
    fun unexpectedOpenAndReadErrorsKeepTheirDetail() = runBlocking {
        val brokenOpen = ReaderLoader(
            itemDao = FakeItemDao(item()),
            opener = ReaderOpener { _, _, _ -> error("disk hiccup") },
        )
        assertEquals(
            ReaderLoadResult.Failed(
                failure = DocumentFailure.Unreadable("disk hiccup"),
                fileName = "Harbor Notes",
            ),
            brokenOpen.load(1L),
        )

        val brokenDatabase = ReaderLoader(
            itemDao = FakeItemDao(item(), error = IllegalStateException("database locked")),
            opener = ReaderOpener { _, _, _ -> Document() },
        )
        assertEquals(
            ReaderLoadResult.Failed(detail = "database locked"),
            brokenDatabase.load(1L),
        )

        val silentFailure = ReaderLoader(
            itemDao = FakeItemDao(item()),
            opener = ReaderOpener { _, _, _ -> throw IllegalStateException() },
        )
        assertEquals(
            ReaderLoadResult.Failed(
                failure = DocumentFailure.Unreadable(null),
                fileName = "Harbor Notes",
            ),
            silentFailure.load(1L),
        )
    }

    @Test
    fun failedContentUriNamesTheProviderFileThenTitleNeverTheOpaqueId() = runBlocking {
        val uri = "content://com.android.providers.downloads.documents/document/msf%3A123"
        val opener = ReaderOpener { _, _, _ -> throw DocumentProblemException(DocumentFailure.MissingFile) }
        suspend fun nameFor(title: String, providerName: String?): String? {
            val loader = ReaderLoader(FakeItemDao(item(title = title, location = uri)), opener) { providerName }
            return (loader.load(1L) as ReaderLoadResult.Failed).fileName
        }
        assertEquals("From Provider.txt", nameFor("Harbor Notes", "From Provider.txt"))
        assertEquals("Harbor Notes", nameFor("Harbor Notes", null))
        assertNull(nameFor("  ", null))
    }

    @Test
    fun failedAppCopyNeverShowsItsStoredRandomName() = runBlocking {
        val path = "/data/app/files/imports/0b6f9c2e-1111-2222-3333-444455556666.txt"
        val loader = ReaderLoader(
            itemDao = FakeItemDao(item(title = " ", location = path)),
            opener = ReaderOpener { _, _, _ -> throw DocumentProblemException(DocumentFailure.MissingFile) },
        )
        assertNull((loader.load(1L) as ReaderLoadResult.Failed).fileName)
    }

    @Test
    fun titleFallsBackFromBlankStoredTitleToDocumentThenSourceName() = runBlocking {
        val loader = ReaderLoader(
            itemDao = FakeItemDao(item(title = " ", location = "/tmp/Some Book.txt")),
            opener = ReaderOpener { _, _, _ -> Document(metadata = DocumentMetadata(title = "  ")) },
        )
        val loaded = loader.load(1L) as ReaderLoadResult.Loaded
        assertEquals("Some Book.txt", loaded.content.title)
    }

    @Test
    fun formatLabelUsesStoredCodeThenLocationExtension() {
        assertEquals("TXT", readerFormatLabel(" txt ", "/books/story.bin"))
        assertEquals("MD", readerFormatLabel(null, "/books/notes.md"))
        assertEquals("HTML", readerFormatLabel("", "content://docs/notes.html?x=1"))
        assertEquals("TXT", readerFormatLabel(null, "/books/story.txt#chapter"))
        assertNull(readerFormatLabel("   ", "content://docs/document/msf%3A123"))
        assertNull(readerFormatLabel(null, "/books/file."))
        assertNull(readerFormatLabel(null, null))
    }

    @Test
    fun blocksSkipEmptyTextAndNumberOrderedItemsByLevel() {
        val empty = TextBlock("")
        val first = TextBlock("First")
        val second = TextBlock("Second")
        val heading = TextBlock("A heading", TextBlockKind.Heading(2))
        val one = TextBlock("One", TextBlockKind.ListItem(ordered = true, level = 0))
        val two = TextBlock("Two", TextBlockKind.ListItem(ordered = true, level = 0))
        val nested = TextBlock("Nested", TextBlockKind.ListItem(ordered = true, level = 1))
        val three = TextBlock("Three", TextBlockKind.ListItem(ordered = true, level = 0))
        val bullet = TextBlock("Bullet", TextBlockKind.ListItem(ordered = false))
        val afterBullet = TextBlock("Fresh", TextBlockKind.ListItem(ordered = true, level = 0))
        val emptyTable = TableBlock(rows = emptyList())
        val table = TableBlock(rows = listOf(listOf(TableCell("A"), TableCell("B"))))
        val document = Document(
            blocks = listOf<DocumentBlock>(
                empty,
                first,
                second,
                heading,
                one,
                two,
                nested,
                three,
                bullet,
                afterBullet,
                emptyTable,
                table,
            ),
        )

        val blocks = readerBlocks(document)

        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 11), blocks.map { it.index })
        assertEquals("First", (blocks[0].block as TextBlock).text)
        assertTrue(blocks[0].firstParagraph)
        assertEquals("Second", (blocks[1].block as TextBlock).text)
        assertEquals(false, blocks[1].firstParagraph)
        assertEquals(listOf(1, 2, 1, 3), blocks.subList(3, 7).map { it.orderedNumber })
        assertNull(blocks[7].orderedNumber)
        assertEquals(1, blocks[8].orderedNumber)
        assertEquals("A\tB", (blocks[9].block as TableBlock).plainText)
        assertEquals(listOf(first, second, heading), blocks.subList(0, 3).map { it.block })
    }

    @Test
    fun progressFollowsTheBlockAtTheTopOfTheViewport() {
        val document = Document(
            blocks = listOf(
                TextBlock("abcde"),
                TextBlock("fghij"),
            ),
        )
        assertEquals(0, readerProgressPercent(Document(), 0, 0f, false))
        assertEquals(0, readerProgressPercent(document, 0, 0f, false))
        assertEquals(20, readerProgressPercent(document, 0, 0.5f, false))
        assertEquals(50, readerProgressPercent(document, 1, 0f, false))
        assertEquals(80, readerProgressPercent(document, 1, 0.6f, false))
        assertEquals(100, readerProgressPercent(document, 1, 1f, false))
        assertEquals(100, readerProgressPercent(document, 0, 0f, true))
        assertEquals(100, readerProgressPercent(document, 99, 1f, false))
        assertEquals(0, readerProgressPercent(document, -3, 0f, false))
    }
}
