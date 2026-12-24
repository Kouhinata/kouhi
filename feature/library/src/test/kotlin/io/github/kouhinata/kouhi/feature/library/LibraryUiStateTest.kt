package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.documents.importing.DetectedFormat
import io.github.kouhinata.kouhi.core.documents.importing.ImportFailure
import io.github.kouhinata.kouhi.core.documents.importing.ImportFormat
import io.github.kouhinata.kouhi.core.documents.importing.ImportOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryUiStateTest {
    private fun entity(
        id: Long = 1L,
        title: String = "The Glass Orchard",
        author: String? = "Ilse Marchetti",
        type: String = "book",
        format: String? = "epub",
        coverPath: String? = "/data/covers/one.jpg",
    ) = ItemEntity(
        id = id,
        title = title,
        author = author,
        otherTitles = null,
        type = type,
        format = format,
        sourceId = null,
        location = "/data/imports/one.epub",
        coverPath = coverPath,
        sizeBytes = 1234L,
        synopsis = null,
        statusId = null,
        addedAt = 100L,
        updatedAt = 100L,
    )

    @Test
    fun itemEntityMapsToLibraryRow() {
        val row = entity().toLibraryItem()

        assertEquals(1L, row.id)
        assertEquals("The Glass Orchard", row.title)
        assertEquals("Ilse Marchetti", row.author)
        assertEquals(LibraryKind.BOOK, row.kind)
        assertEquals("EPUB", row.format)
        assertEquals("/data/covers/one.jpg", row.coverPath)
    }

    @Test
    fun itemEntityMappingKeepsOptionalFieldsHonest() {
        val row = entity(author = "  ", format = null, coverPath = " ").toLibraryItem()

        assertNull(row.author)
        assertEquals("", row.format)
        assertNull(row.coverPath)
    }

    @Test
    fun kindsFollowTheSchemaTypes() {
        assertEquals(LibraryKind.BOOK, entity(type = "book").toLibraryItem().kind)
        assertEquals(LibraryKind.COMIC, entity(type = "comic").toLibraryItem().kind)
        assertEquals(LibraryKind.VIDEO, entity(type = "video").toLibraryItem().kind)
        assertEquals("CBZ", entity(type = "comic", format = "cbz").toLibraryItem().format)
    }

    @Test
    fun failedImportsKeepsOnlyFailuresInOrder() {
        val outcomes = listOf(
            ImportOutcome("good.epub", result = 1L),
            ImportOutcome("notes.zip", failure = ImportFailure.ArchiveNotSupported("ZIP")),
            ImportOutcome("mystery.bin", failure = ImportFailure.UnsupportedFormat("bin")),
            ImportOutcome("another.pdf", result = 2L),
        )

        val failures = failedImports(outcomes)

        assertEquals(2, failures.size)
        assertEquals("notes.zip", failures[0].fileName)
        assertEquals(ImportFailure.ArchiveNotSupported("ZIP"), failures[0].failure)
        assertEquals("mystery.bin", failures[1].fileName)
        assertEquals(ImportFailure.UnsupportedFormat("bin"), failures[1].failure)
    }

    @Test
    fun detectedFailureCoversUnsupportedDetectionsOnly() {
        assertNull(detectedFailure(DetectedFormat.Supported(ImportFormat.EPUB)))
        assertEquals(
            ImportFailure.ArchiveNotSupported("ZIP"),
            detectedFailure(DetectedFormat.Archive("ZIP")),
        )
        assertEquals(
            ImportFailure.ContainerNotSupported("CBR"),
            detectedFailure(DetectedFormat.UnsupportedContainer("CBR")),
        )
        assertEquals(
            ImportFailure.UnsupportedFormat("xyz"),
            detectedFailure(DetectedFormat.Unknown("xyz")),
        )
        assertEquals(
            ImportFailure.UnsupportedFormat(null),
            detectedFailure(DetectedFormat.Unknown(null)),
        )
    }

    @Test
    fun importLifecycleSetsProgressAndKeepsReasonsUntilReplacedOrDismissed() {
        var state = LibraryUiState()
            .withItems(listOf(entity().toLibraryItem()))
            .openAddSheet()
        assertTrue(state.showAddSheet)

        state = state.closeAddSheet()
        assertFalse(state.showAddSheet)

        state = state.importStarted(3)
        assertTrue(state.isImporting)
        assertEquals(0, state.progressDone)
        assertEquals(3, state.progressTotal)
        assertTrue(state.failures.isEmpty())

        state = state.withProgress(2, 3)
        assertEquals(2, state.progressDone)
        assertEquals(3, state.progressTotal)
        assertTrue(state.isImporting)

        val failures = listOf(ImportFailureItem("bad.zip", ImportFailure.ArchiveNotSupported("ZIP")))
        state = state.importFinished(failures)
        assertFalse(state.isImporting)
        assertEquals(0, state.progressDone)
        assertEquals(0, state.progressTotal)
        assertEquals(failures, state.failures)
        assertEquals(1, state.items.size)

        state = state.dismissFailures()
        assertTrue(state.failures.isEmpty())
        assertEquals(1, state.items.size)

        state = state.importStarted(1).importFinished(failures)
        state = state.importStarted(2)
        assertTrue(state.failures.isEmpty())
        assertTrue(state.isImporting)
    }

    @Test
    fun duplicatePromptShowsThenClearsOnChoiceAndImportStart() {
        val duplicates = listOf(
            DuplicateImportItem(0, "one.epub", 7L, "The Glass Orchard"),
            DuplicateImportItem(2, "two.pdf", 9L, "Plain Pages"),
        )
        var state = LibraryUiState()
            .openAddSheet()
            .showDuplicates(duplicates)

        assertEquals(duplicates, state.duplicates)
        assertFalse(state.showAddSheet)

        state = state.clearDuplicates()
        assertTrue(state.duplicates.isEmpty())

        state = state.showDuplicates(duplicates).importStarted(3)
        assertTrue(state.duplicates.isEmpty())
        assertTrue(state.isImporting)
        assertEquals(3, state.progressTotal)
    }

    @Test
    fun noticeSliceKeepsFirstLinesAndCountsTheRest() {
        val items = (1..8).map { ImportFailureItem("file$it.xyz", ImportFailure.UnsupportedFormat("xyz")) }

        val slice = noticeSlice(items)

        assertEquals(3, slice.visible.size)
        assertEquals(listOf("file1.xyz", "file2.xyz", "file3.xyz"), slice.visible.map { it.fileName })
        assertEquals(5, slice.hiddenCount)

        val short = noticeSlice(items.take(2))
        assertEquals(2, short.visible.size)
        assertEquals(0, short.hiddenCount)

        val empty = noticeSlice(emptyList<DuplicateImportItem>())
        assertTrue(empty.visible.isEmpty())
        assertEquals(0, empty.hiddenCount)
    }
}
