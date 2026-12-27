package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.ItemGroupName
import io.github.kouhinata.kouhi.core.database.ItemProgress
import io.github.kouhinata.kouhi.core.database.ItemStatusName
import io.github.kouhinata.kouhi.core.database.ItemTagName
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.documents.importing.DetectedFormat
import io.github.kouhinata.kouhi.core.documents.importing.ImportFailure
import io.github.kouhinata.kouhi.core.documents.importing.ImportFormat
import io.github.kouhinata.kouhi.core.documents.importing.ImportOutcome
import io.github.kouhinata.kouhi.core.documents.pdf.PdfProblem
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
    fun backupWorkFlagChangesOnlyWhenNeededAndKeepsOpenSheets() {
        var state = LibraryUiState().openAddSheet()
        assertTrue(state.withBackupRunning(false) === state)

        state = state.withBackupRunning(true)
        assertTrue(state.backupRunning)
        assertTrue(state.showAddSheet)
        assertTrue(state.withBackupRunning(true) === state)

        state = state.withBackupRunning(false)
        assertFalse(state.backupRunning)
        assertTrue(state.showAddSheet)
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
            .copy(items = listOf(entity().toLibraryItem()))
            .openAddSheet()
        assertTrue(state.showAddSheet)

        state = state.closeAddSheet()
        assertFalse(state.showAddSheet)

        state = state.duplicateCheckStarted(3)
        assertTrue(state.isCheckingDuplicates)
        assertFalse(state.isImporting)
        assertEquals(0, state.progressDone)
        assertEquals(3, state.progressTotal)

        state = state.duplicateCheckProgress(2, 3)
        assertTrue(state.isCheckingDuplicates)
        assertEquals(2, state.progressDone)
        assertEquals(3, state.progressTotal)

        state = state.duplicateCheckFinished()
        assertFalse(state.isCheckingDuplicates)
        assertEquals(0, state.progressDone)
        assertEquals(0, state.progressTotal)

        state = state.duplicateCheckStarted(3)
        state = state.importStarted(3)
        assertFalse(state.isCheckingDuplicates)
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

    @Test
    fun libraryRowsShowTheFirstGroupNameAndLeaveUngroupedRowsAlone() {
        val items = listOf(
            entity(id = 1L, title = "The Glass Orchard"),
            entity(id = 2L, title = "Nine Tides of Sora", type = "comic", format = "cbz"),
            entity(id = 3L, title = "Field Notes", type = "book", format = "txt"),
        )
        val groups = listOf(
            ItemGroupName(itemId = 1L, groupId = 10L, name = "Novels"),
            ItemGroupName(itemId = 1L, groupId = 11L, name = "Short stories"),
            ItemGroupName(itemId = 2L, groupId = 12L, name = "Manga"),
            ItemGroupName(itemId = 3L, groupId = 13L, name = "   "),
            ItemGroupName(itemId = 99L, groupId = 14L, name = "Gone"),
        )

        val rows = libraryItemsWithGroups(items, groups)

        assertEquals(listOf(1L, 2L, 3L), rows.map { it.id })
        assertEquals(listOf("Novels", "Manga", null), rows.map { it.groupName })
        assertEquals(listOf(setOf(10L, 11L), setOf(12L), emptySet()), rows.map { it.groupIds })
        assertTrue(libraryItemsWithGroups(emptyList(), groups).isEmpty())
        assertEquals(listOf(null), libraryItemsWithGroups(items.take(1), emptyList()).map { it.groupName })
    }

    @Test
    fun libraryRowsCarryStatusTagsProgressAndGroupMemberships() {
        val items = listOf(
            entity(id = 1L, title = "The Glass Orchard"),
            entity(id = 2L, title = "Field Notes", type = "book", format = "txt"),
        )
        val groups = listOf(
            ItemGroupName(itemId = 1L, groupId = 10L, name = "Novels"),
            ItemGroupName(itemId = 1L, groupId = 11L, name = "Short stories"),
            ItemGroupName(itemId = 2L, groupId = 12L, name = "Notes"),
        )
        val statuses = listOf(
            ItemStatusName(itemId = 1L, name = "  On hold "),
            ItemStatusName(itemId = 2L, name = "   "),
        )
        val tags = listOf(
            ItemTagName(itemId = 1L, name = "Adventure"),
            ItemTagName(itemId = 1L, name = "Slow burn"),
            ItemTagName(itemId = 1L, name = "Drama"),
            ItemTagName(itemId = 2L, name = "  "),
        )
        val progress = listOf(
            ItemProgress(itemId = 1L, percent = 0.62),
            ItemProgress(itemId = 2L, percent = null),
        )

        val rows = libraryItemsWithGroups(items, groups, statuses, tags, progress)

        val first = rows[0]
        assertEquals("Novels", first.groupName)
        assertEquals(setOf(10L, 11L), first.groupIds)
        assertEquals("On hold", first.statusName)
        assertEquals(listOf("Adventure", "Slow burn", "Drama"), first.tags)
        assertEquals(62, first.progressPercent)

        val second = rows[1]
        assertEquals("Notes", second.groupName)
        assertEquals(setOf(12L), second.groupIds)
        assertNull(second.statusName)
        assertTrue(second.tags.isEmpty())
        assertNull(second.progressPercent)
    }

    @Test
    fun progressPercentStaysWithinZeroToHundredAndIgnoresUnknown() {
        assertEquals(0, progressPercentOf(0.0))
        assertEquals(62, progressPercentOf(0.62))
        assertEquals(63, progressPercentOf(0.625))
        assertEquals(100, progressPercentOf(1.0))
        assertEquals(0, progressPercentOf(-0.3))
        assertEquals(100, progressPercentOf(2.0))
        assertNull(progressPercentOf(null))
        assertNull(progressPercentOf(Double.NaN))
        assertNull(progressPercentOf(Double.POSITIVE_INFINITY))
    }

    @Test
    fun groupSummariesCountDistinctTitlesInGroupOrder() {
        val items = listOf(entity(id = 1L), entity(id = 2L), entity(id = 3L))
        val groups = listOf(
            ItemGroupName(itemId = 1L, groupId = 10L, name = "Novels"),
            ItemGroupName(itemId = 2L, groupId = 10L, name = "Novels"),
            ItemGroupName(itemId = 1L, groupId = 10L, name = "Novels"),
            ItemGroupName(itemId = 1L, groupId = 11L, name = "Short stories"),
            ItemGroupName(itemId = 99L, groupId = 12L, name = "Orphan"),
            ItemGroupName(itemId = 3L, groupId = 13L, name = " "),
        )

        val summaries = libraryGroupSummaries(groups, items)

        assertEquals(
            listOf(
                LibraryGroupUi(id = 10L, name = "Novels", itemCount = 2),
                LibraryGroupUi(id = 11L, name = "Short stories", itemCount = 1),
            ),
            summaries,
        )
        assertTrue(libraryGroupSummaries(emptyList(), items).isEmpty())
        assertTrue(libraryGroupSummaries(groups, emptyList()).isEmpty())
    }

    @Test
    fun groupSelectionNarrowsVisibleRowsAndClearsWhenGroupVanishes() {
        val items = listOf(entity(id = 1L), entity(id = 2L))
        val rows = libraryItemsWithGroups(
            items,
            listOf(
                ItemGroupName(itemId = 1L, groupId = 10L, name = "Novels"),
                ItemGroupName(itemId = 2L, groupId = 11L, name = "Manga"),
            ),
        )
        val groups = listOf(
            LibraryGroupUi(id = 10L, name = "Novels", itemCount = 1),
            LibraryGroupUi(id = 11L, name = "Manga", itemCount = 1),
        )
        var state = LibraryUiState().withLibrary(rows, groups)

        assertEquals(listOf(1L, 2L), state.visibleItems.map { it.id })
        assertNull(state.selectedGroupId)

        state = state.selectGroup(10L)
        assertEquals(10L, state.selectedGroupId)
        assertEquals(listOf(1L), state.visibleItems.map { it.id })

        state = state.selectGroup(999L)
        assertNull(state.selectedGroupId)
        assertEquals(listOf(1L, 2L), state.visibleItems.map { it.id })

        state = state.selectGroup(11L).withLibrary(
            rows,
            listOf(LibraryGroupUi(id = 10L, name = "Novels", itemCount = 1)),
        )
        assertNull(state.selectedGroupId)
        assertEquals(listOf(1L, 2L), state.visibleItems.map { it.id })

        state = state.selectGroup(null)
        assertNull(state.selectedGroupId)
        assertEquals(listOf(1L, 2L), state.visibleItems.map { it.id })
    }

    @Test
    fun folderOptionsOpenWithDefaultsAndToggleRemembersChoices() {
        var state = LibraryUiState().openAddSheet().openFolderOptions()

        assertFalse(state.showAddSheet)
        assertTrue(state.showFolderOptions)
        assertEquals(FolderImportOptions(), state.folderOptions)

        val changed = state.folderOptions
            .withKindToggled(LibraryKind.VIDEO)
            .withMinimumStepped(1)
            .copy(readInPlace = false, groupsFromSubfolders = false)
        state = state.withFolderOptions(changed)
        assertEquals(changed, state.folderOptions)

        state = state.closeFolderOptions()
        assertFalse(state.showFolderOptions)
        assertEquals(changed, state.folderOptions)

        state = state.openFolderOptions()
        assertTrue(state.showFolderOptions)
        assertEquals(FolderImportOptions(), state.folderOptions)
    }

    @Test
    fun folderProgressLifecycleCoversReadingImportDuplicatesAndCancel() {
        val plan = planFolderImport(
            listOf(
                FolderEntry("content://docs/a.epub", "a.epub", sizeBytes = 100L, firstLevelFolder = "Novels"),
                FolderEntry("content://docs/tiny.txt", "tiny.txt", sizeBytes = 10L),
            ),
            FolderImportOptions(minimumBytes = 50L),
        )
        var state = LibraryUiState()
            .copy(items = listOf(entity().toLibraryItem()))
            .openFolderOptions()
            .folderImportStarted()

        assertEquals(FolderProgressUi(reading = true), state.folderProgress)
        assertNull(state.folderProgress?.percent)
        assertTrue(state.failures.isEmpty())
        assertTrue(state.duplicates.isEmpty())
        assertNull(state.skippedReport)

        state = state.folderImporting(total = 5)
        assertEquals(FolderProgressUi(reading = false, done = 0, total = 5), state.folderProgress)
        assertEquals(0, state.folderProgress?.percent)

        state = state.folderProgressAt(done = 3, total = 5, currentFile = "Winter Letters.epub")
        assertEquals(3, state.folderProgress?.done)
        assertEquals(5, state.folderProgress?.total)
        assertEquals(60, state.folderProgress?.percent)
        assertEquals("Winter Letters.epub", state.folderProgress?.currentFile)

        val duplicate = DuplicateImportItem(0, "a.epub", 1L, "The Glass Orchard")
        state = state.showFolderDuplicates(listOf(duplicate))
        assertNull(state.folderProgress)
        assertEquals(listOf(duplicate), state.duplicates)

        state = state.folderImporting(total = 3)
        assertEquals(3, state.folderProgress?.total)
        state = state.folderProgressStopped()
        assertNull(state.folderProgress)

        state = state.clearDuplicates().folderImporting(total = 2).folderProgressAt(1, 2, "b.pdf")
        assertEquals(50, state.folderProgress?.percent)

        val failures = listOf(ImportFailureItem("broken.pdf", ImportFailure.Pdf(PdfProblem.DAMAGED)))
        val report = folderSkippedReport(plan.skipped, minimumBytes = 50L)
        state = state.folderImportFinished(failures, report)

        assertNull(state.folderProgress)
        assertEquals(failures, state.failures)
        assertEquals(report, state.skippedReport)
        assertEquals(listOf("tiny.txt"), state.skippedReport?.groups?.single()?.files)

        state = state.dismissSkipped()
        assertNull(state.skippedReport)
        assertEquals(1, state.items.size)
    }

    @Test
    fun folderProgressPercentStaysHonestForEveryStep() {
        assertEquals(60, FolderProgressUi(reading = false, done = 3, total = 5).percent)
        assertEquals(33, FolderProgressUi(reading = false, done = 1, total = 3).percent)
        assertEquals(100, FolderProgressUi(reading = false, done = 5, total = 5).percent)
        assertEquals(0, FolderProgressUi(reading = false, done = 0, total = 5).percent)
        assertNull(FolderProgressUi(reading = false, done = 1, total = 0).percent)
        assertNull(FolderProgressUi(reading = true, done = 1, total = 5).percent)
    }

    @Test
    fun ungroupedNoticeIsKeptUntilDismissed() {
        val ungrouped = listOf(
            UngroupedItem("file.epub", "Novels"),
            UngroupedItem("other.txt", "Novels"),
        )
        var state = LibraryUiState().copy(ungrouped = ungrouped).folderImportStarted()
        assertTrue(state.ungrouped.isEmpty())

        state = state.folderImportFinished(emptyList(), null, ungrouped)
        assertEquals(ungrouped, state.ungrouped)

        state = state.dismissUngrouped()
        assertTrue(state.ungrouped.isEmpty())
    }

    @Test
    fun pasteSheetOpensCleanFromTheAddSheet() {
        val failures = listOf(ImportFailureItem("bad.epub", ImportFailure.LibrarySaveFailed))
        var state = LibraryUiState()
            .copy(items = listOf(entity().toLibraryItem()))
            .copy(failures = failures)
            .openAddSheet()
            .openPasteSheet()

        assertFalse(state.showAddSheet)
        assertTrue(state.showPasteSheet)
        assertEquals("", state.pasteTitle)
        assertEquals("", state.pasteText)
        assertFalse(state.pasteDiscardOpen)
        assertFalse(state.pasteImporting)
        assertNull(state.pasteClipboardProblem)
        assertTrue(state.failures.isEmpty())
        assertEquals(1, state.items.size)
        assertFalse(state.pasteImportEnabled)
        assertFalse(state.pasteDraftPresent)
        assertFalse(state.requestClosePaste().showPasteSheet)
    }

    @Test
    fun pasteDraftKeepsTextExactlyAndTitleStaysOnOneLine() {
        var state = LibraryUiState().openPasteSheet()

        state = state.withPasteTitle("  Winter\nLetters  ")
        assertEquals("  Winter Letters  ", state.pasteTitle)
        assertTrue(state.pasteDraftPresent)
        assertFalse(state.pasteImportEnabled)

        state = state.withPasteClipboardProblem(PasteClipboardProblem.EMPTY)
        assertEquals(PasteClipboardProblem.EMPTY, state.pasteClipboardProblem)
        state = state.withPasteText("  Dear Kouhi — 12.500!  \n\n\tTrailing \n")
        assertEquals("  Dear Kouhi — 12.500!  \n\n\tTrailing \n", state.pasteText)
        assertNull(state.pasteClipboardProblem)
        assertTrue(state.pasteImportEnabled)
        assertTrue(state.pasteDraftPresent)

        val whitespaceOnly = state.withPasteTitle("  ").withPasteText(" \n\t\r\n ")
        assertFalse(whitespaceOnly.pasteImportEnabled)
        assertTrue(whitespaceOnly.pasteDraftPresent)
    }

    @Test
    fun pasteCloseWithoutDraftClosesCleanWhileAnyCharacterAsksToDiscard() {
        var clean = LibraryUiState().openPasteSheet().withPasteText("   ")
        // Whitespace alone cannot import but is still a draft the user typed.
        assertFalse(clean.pasteImportEnabled)
        clean = clean.requestClosePaste()
        assertTrue(clean.showPasteSheet)
        assertTrue(clean.pasteDiscardOpen)

        val blank = LibraryUiState().openPasteSheet().requestClosePaste()
        assertFalse(blank.showPasteSheet)
        assertFalse(blank.pasteDiscardOpen)
        assertEquals("", blank.pasteTitle)
        assertEquals("", blank.pasteText)

        var titled = LibraryUiState().openPasteSheet()
            .withPasteTitle("Winter Letters")
            .requestClosePaste()
        assertTrue(titled.showPasteSheet)
        assertTrue(titled.pasteDiscardOpen)
        assertEquals("Winter Letters", titled.pasteTitle)

        titled = titled.keepEditingPaste()
        assertFalse(titled.pasteDiscardOpen)
        assertTrue(titled.showPasteSheet)
        assertEquals("Winter Letters", titled.pasteTitle)

        titled = titled.requestClosePaste().discardPaste()
        assertFalse(titled.showPasteSheet)
        assertFalse(titled.pasteDiscardOpen)
        assertEquals("", titled.pasteTitle)
        assertEquals("", titled.pasteText)
    }

    @Test
    fun pasteImportLifecycleKeepsDraftOnSkipOrFailureAndClosesOnSuccess() {
        val draft = LibraryUiState().openPasteSheet()
            .withPasteTitle("Winter Letters")
            .withPasteText("Dear Kouhi — it’s raining in Banyuwangi…\n")
        val failure = ImportFailureItem("Winter Letters", ImportFailure.LibrarySaveFailed)
        val duplicate = DuplicateImportItem(0, "Winter Letters", 9L, "Old Letters")

        var state = draft.copy(failures = listOf(ImportFailureItem("old", ImportFailure.EmptyFile)))
            .pasteImportStarted()
        assertTrue(state.pasteImporting)
        assertTrue(state.failures.isEmpty())
        assertFalse(state.requestClosePaste().pasteDiscardOpen)
        assertTrue(state.requestClosePaste().showPasteSheet)

        val failed = state.pasteImportFailed(failure)
        assertFalse(failed.pasteImporting)
        assertEquals(listOf(failure), failed.failures)
        assertEquals("Winter Letters", failed.pasteTitle)
        assertEquals(draft.pasteText, failed.pasteText)
        assertTrue(failed.showPasteSheet)

        val discarded = failed.requestClosePaste().discardPaste()
        assertFalse(discarded.showPasteSheet)
        assertEquals("", discarded.pasteTitle)
        assertEquals("", discarded.pasteText)
        assertTrue(discarded.failures.isEmpty())

        state = state.pasteImportSkipped()
        assertFalse(state.pasteImporting)
        assertEquals(draft.pasteTitle, state.pasteTitle)
        assertEquals(draft.pasteText, state.pasteText)
        assertTrue(state.failures.isEmpty())

        state = state.showPasteDuplicates(listOf(duplicate))
        assertEquals(listOf(duplicate), state.duplicates)
        assertTrue(state.showPasteSheet)
        state = state.clearDuplicates()
        assertTrue(state.duplicates.isEmpty())

        state = state.pasteImportStarted().pasteImportSucceeded()
        assertFalse(state.showPasteSheet)
        assertFalse(state.pasteImporting)
        assertFalse(state.pasteDiscardOpen)
        assertEquals("", state.pasteTitle)
        assertEquals("", state.pasteText)
        assertTrue(state.failures.isEmpty())
    }
}
