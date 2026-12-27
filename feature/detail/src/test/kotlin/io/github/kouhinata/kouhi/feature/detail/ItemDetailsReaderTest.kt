package io.github.kouhinata.kouhi.feature.detail

import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.database.ItemDetailRow
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemDetailsReaderTest {
    private val root: File = Files.createTempDirectory("kouhi-detail-reader-test").toFile()
    private val importsDir = File(root, "imports").apply { mkdirs() }

    @After
    fun cleanUp() {
        root.deleteRecursively()
    }

    private class FakeItemDao(
        private val detail: ItemDetailRow? = null,
        private val failure: Exception? = null,
    ) : ItemDao {
        override fun observeAll(): Flow<List<ItemEntity>> = flowOf(emptyList())
        override suspend fun getAll(): List<ItemEntity> = emptyList()
        override suspend fun findById(id: Long): ItemEntity? = null
        override suspend fun findDetailById(id: Long): ItemDetailRow? {
            failure?.let { throw it }
            return detail
        }

        override suspend fun deleteByIds(ids: List<Long>): Int = 0
        override suspend fun insert(item: ItemEntity): Long = 0L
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

    private fun reader(
        dao: ItemDao,
        locale: () -> Locale = { Locale.UK },
        timeZone: () -> TimeZone = { TimeZone.getTimeZone("UTC") },
        displayName: (String) -> String? = { null },
    ) = ItemDetailsReader(
        itemDao = dao,
        importsDirectory = importsDir,
        locale = locale,
        timeZone = timeZone,
        displayName = displayName,
    )

    private fun ItemDetailsUi.fact(label: DetailFactLabel): ItemDetailsFact? =
        facts.firstOrNull { it.label == label }

    private fun sampleRow() = ItemDetailRow(
        id = 12L,
        title = "Harbor Notes",
        author = null,
        format = "txt",
        location = File(importsDir, "pasted.txt").absolutePath,
        sizeBytes = 1229L,
        addedAt = 1_797_000_000_000L,
        sourceName = null,
        progressPercent = 0.0,
    )

    @Test
    fun foundRowBecomesTheSheetModel() = runBlocking {
        val result = reader(FakeItemDao(detail = sampleRow())).load(12L)
        assertTrue(result is ItemDetailsReadResult.Found)
        val details = (result as ItemDetailsReadResult.Found).details
        assertEquals(12L, details.id)
        assertEquals("Harbor Notes", details.title)
        assertEquals(
            listOf(
                DetailFactLabel.FORMAT,
                DetailFactLabel.SIZE,
                DetailFactLabel.LOCATION,
                DetailFactLabel.ADDED,
                DetailFactLabel.PROGRESS,
            ),
            details.facts.map { it.label },
        )
        assertEquals(0, (details.facts.last() as ItemDetailsFact.Progress).percent)
    }

    @Test
    fun everyLoadUsesTheCurrentLocaleAndTimeZone() = runBlocking {
        var locale = Locale.UK
        var timeZone = TimeZone.getTimeZone("UTC")
        val detailReader = reader(FakeItemDao(detail = sampleRow()), locale = { locale }, timeZone = { timeZone })

        val first = (detailReader.load(12L) as ItemDetailsReadResult.Found).details
        assertEquals(
            formatDetailAdded(sampleRow().addedAt, Locale.UK, TimeZone.getTimeZone("UTC")),
            (first.fact(DetailFactLabel.ADDED) as ItemDetailsFact.Text).value,
        )

        locale = Locale.US
        timeZone = TimeZone.getTimeZone("GMT+02:00")
        val second = (detailReader.load(12L) as ItemDetailsReadResult.Found).details
        assertEquals(
            formatDetailAdded(sampleRow().addedAt, Locale.US, TimeZone.getTimeZone("GMT+02:00")),
            (second.fact(DetailFactLabel.ADDED) as ItemDetailsFact.Text).value,
        )
        assertNotEquals(
            (first.fact(DetailFactLabel.ADDED) as ItemDetailsFact.Text).value,
            (second.fact(DetailFactLabel.ADDED) as ItemDetailsFact.Text).value,
        )
    }

    @Test
    fun missingRowIsReportedAsMissing() = runBlocking {
        assertEquals(ItemDetailsReadResult.Missing, reader(FakeItemDao()).load(99L))
    }

    @Test
    fun databaseFailureKeepsItsReasonForTheErrorMessage() = runBlocking {
        val result = reader(FakeItemDao(failure = IllegalStateException("disk I/O error"))).load(12L)
        assertEquals(ItemDetailsReadResult.Failed("disk I/O error"), result)
    }

    @Test
    fun failureWithoutMessageStillReportsFailure() = runBlocking {
        val result = reader(FakeItemDao(failure = IllegalStateException("   "))).load(12L)
        assertEquals(ItemDetailsReadResult.Failed(null), result)
    }

    @Test
    fun opaqueContentLocationUsesProviderFileNameThenTitle() = runBlocking {
        val opaque = "content://com.android.providers.downloads.documents/document/msf%3A123"
        val requested = mutableListOf<String>()
        val withName = (reader(
            FakeItemDao(detail = sampleRow().copy(location = opaque)),
            displayName = { uri ->
                requested += uri
                "Downloaded Book.epub"
            },
        ).load(12L) as ItemDetailsReadResult.Found).details
        assertEquals(listOf(opaque), requested)
        assertEquals(
            ItemLocation.ReadablePath("Downloaded Book.epub"),
            (withName.fact(DetailFactLabel.LOCATION) as ItemDetailsFact.Location).location,
        )

        val withoutName = (reader(
            FakeItemDao(detail = sampleRow().copy(location = opaque)),
            displayName = { "   " },
        ).load(12L) as ItemDetailsReadResult.Found).details
        assertEquals(
            ItemLocation.ReadablePath("Harbor Notes"),
            (withoutName.fact(DetailFactLabel.LOCATION) as ItemDetailsFact.Location).location,
        )
    }

    @Test
    fun readableContentLocationDoesNotQueryTheProvider() = runBlocking {
        val readable =
            "content://com.android.externalstorage.documents/document/primary%3ABooks%2FFile.epub"
        val details = (reader(
            FakeItemDao(detail = sampleRow().copy(location = readable)),
            displayName = { error("provider should not be queried") },
        ).load(12L) as ItemDetailsReadResult.Found).details
        assertEquals(
            ItemLocation.ReadablePath("Books/File.epub"),
            (details.fact(DetailFactLabel.LOCATION) as ItemDetailsFact.Location).location,
        )
    }

    @Test
    fun cancellationIsNeverSwallowed() = runBlocking {
        var cancelled = false
        try {
            reader(FakeItemDao(failure = CancellationException("cancelled"))).load(12L)
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }
}
