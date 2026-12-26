package io.github.kouhinata.kouhi.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManageStateTest {
    private val groups = listOf(
        SelectOptionUi(id = 10L, name = "Manga"),
        SelectOptionUi(id = 11L, name = "Novels"),
        SelectOptionUi(id = 12L, name = "Unused"),
    )
    private val tags = listOf(
        SelectOptionUi(id = 20L, name = "Fantasy"),
        SelectOptionUi(id = 21L, name = "Slow burn"),
        SelectOptionUi(id = 22L, name = "To reread"),
    )
    private val statuses = listOf(
        SelectOptionUi(id = 30L, name = "Reading"),
        SelectOptionUi(id = 31L, name = "Finished"),
    )

    private fun item(
        id: Long,
        groupIds: Set<Long> = emptySet(),
        tags: List<String> = emptyList(),
        statusName: String? = null,
    ) = LibraryItemUi(
        id = id,
        title = "Title $id",
        author = "Author $id",
        kind = LibraryKind.BOOK,
        format = "EPUB",
        coverPath = null,
        groupIds = groupIds,
        statusName = statusName,
        tags = tags,
    )

    private fun managedState(
        vararg items: LibraryItemUi = arrayOf(
            item(1, groupIds = setOf(10L), tags = listOf("Fantasy"), statusName = "Reading"),
            item(2, groupIds = setOf(10L), tags = listOf("Fantasy", "Slow burn"), statusName = "Reading"),
            item(3, groupIds = setOf(11L), tags = listOf("Slow burn"), statusName = "Finished"),
        ),
    ): LibraryUiState = LibraryUiState().withLibrary(
        items = items.toList(),
        groups = listOf(
            LibraryGroupUi(id = 10L, name = "Manga", itemCount = 2),
            LibraryGroupUi(id = 11L, name = "Novels", itemCount = 1),
        ),
        allGroups = groups,
        allStatuses = statuses,
        allTags = tags,
    )

    @Test
    fun renameValidationUsesSelectRulesAndLeavesSelfOut() {
        val others = listOf("Novels", "Mystery")

        assertEquals(RenameNameState.EMPTY, checkRenameName("", "Manga", others))
        assertEquals(RenameNameState.EMPTY, checkRenameName("   ", "Manga", others))
        assertFalse(RenameNameState.EMPTY.isError)
        assertFalse(RenameNameState.EMPTY.canRename)

        assertEquals(RenameNameState.UNCHANGED, checkRenameName("Manga", "Manga", others))
        assertEquals(RenameNameState.UNCHANGED, checkRenameName("  Manga  ", "Manga", others))
        assertFalse(RenameNameState.UNCHANGED.isError)
        assertFalse(RenameNameState.UNCHANGED.canRename)

        assertEquals(RenameNameState.VALID, checkRenameName("Manga", "manga", others))
        assertEquals(RenameNameState.VALID, checkRenameName("Comics", "Manga", others))
        assertEquals(RenameNameState.VALID, checkRenameName("  Comics  ", "Manga", others))
        assertTrue(RenameNameState.VALID.canRename)

        assertEquals(RenameNameState.DUPLICATE, checkRenameName("novels", "Manga", others))
        assertTrue(RenameNameState.DUPLICATE.isError)
        assertFalse(RenameNameState.DUPLICATE.canRename)

        val sixty = "a".repeat(ORGANISE_NAME_MAX_LENGTH)
        val sixtyOne = "a".repeat(ORGANISE_NAME_MAX_LENGTH + 1)
        assertEquals(RenameNameState.VALID, checkRenameName(sixty, "Manga", others))
        assertEquals(RenameNameState.TOO_LONG, checkRenameName(sixtyOne, "Manga", others))
        assertTrue(RenameNameState.TOO_LONG.isError)

        // Over-length wins over duplicate, and an over-60 current name is already an error on open.
        assertEquals(RenameNameState.TOO_LONG, checkRenameName(sixtyOne, "Manga", listOf(sixtyOne)))
        assertEquals(RenameNameState.TOO_LONG, checkRenameName(sixtyOne, sixtyOne, others))
    }

    @Test
    fun rowsCountCurrentTitlesAndKeepUnusedStoredValues() {
        val state = managedState()
        val groupRows = manageRowsFor(SelectOrganiseKind.GROUP, state.items, groups)
        assertEquals(listOf(10L, 11L, 12L), groupRows.map { it.id })
        assertEquals(listOf("Manga", "Novels", "Unused"), groupRows.map { it.name })
        assertEquals(listOf(2, 1, 0), groupRows.map { it.count })

        val tagRows = manageRowsFor(SelectOrganiseKind.TAG, state.items, tags)
        assertEquals(listOf(2, 2, 0), tagRows.map { it.count })

        val statusRows = manageRowsFor(SelectOrganiseKind.STATUS, state.items, statuses)
        assertEquals(listOf(2, 1), statusRows.map { it.count })

        // Tag and status names match stored values ignoring capitals, like the database collation.
        val mixed = listOf(item(1, tags = listOf("fantasy"), statusName = "READING"))
        assertEquals(1, manageRowsFor(SelectOrganiseKind.TAG, mixed, tags).first().count)
        assertEquals(1, manageRowsFor(SelectOrganiseKind.STATUS, mixed, statuses).first().count)
    }

    @Test
    fun manageSheetOpensWithTabsRowsAndCounts() {
        val closed = managedState()
        assertTrue(closed.canManageOrganisation)
        assertFalse(closed.manageOpen)

        val opened = closed.openManage()
        assertTrue(opened.manageOpen)
        assertEquals(ManageTab.GROUPS, opened.manageTab)
        assertEquals(3, opened.manageTabCount(ManageTab.GROUPS))
        assertEquals(3, opened.manageTabCount(ManageTab.TAGS))
        assertEquals(2, opened.manageTabCount(ManageTab.STATUSES))
        assertEquals(manageRowsFor(SelectOrganiseKind.GROUP, opened.items, groups), opened.manageRows)
        assertNull(opened.renameForm)
        assertNull(opened.manageDelete)
        assertNull(opened.manageNotice)

        val onTags = opened.selectManageTab(ManageTab.TAGS)
        assertEquals(ManageTab.TAGS, onTags.manageTab)
        assertEquals(manageRowsFor(SelectOrganiseKind.TAG, onTags.items, tags), onTags.manageRows)

        // Switching to the tab already open leaves the state alone.
        assertEquals(onTags, onTags.selectManageTab(ManageTab.TAGS))

        assertFalse(LibraryUiState().withLibrary(listOf(item(1)), emptyList()).canManageOrganisation)
        val select = closed.enterSelectMode()
        assertEquals(select, select.openManage())
    }

    @Test
    fun renameFormValidatesStartsSavesAndReportsNotice() {
        val base = managedState()
            .withLibrary(
                items = managedState().items,
                groups = emptyList(),
                allGroups = groups,
                allStatuses = statuses,
                allTags = tags,
            )
            .openManage()
        val row = base.manageRows.first()
        val editing = base.startRename(row)
        val form = editing.renameForm!!
        assertEquals(SelectOrganiseKind.GROUP, form.kind)
        assertEquals(10L, form.id)
        assertEquals("Manga", form.currentName)
        assertEquals("Manga", form.draft)
        assertEquals(RenameNameState.UNCHANGED, editing.renameNameState)
        assertFalse(editing.renameCanSave)

        val valid = editing.updateRenameDraft("Comics")
        assertEquals(RenameNameState.VALID, valid.renameNameState)
        assertTrue(valid.renameCanSave)

        val duplicate = editing.updateRenameDraft("novels")
        assertEquals(RenameNameState.DUPLICATE, duplicate.renameNameState)
        assertFalse(duplicate.renameCanSave)

        val tooLong = editing.updateRenameDraft("x".repeat(61))
        assertEquals(RenameNameState.TOO_LONG, tooLong.renameNameState)
        assertFalse(tooLong.renameCanSave)

        val blank = editing.updateRenameDraft("")
        assertEquals(RenameNameState.EMPTY, blank.renameNameState)
        assertFalse(blank.renameCanSave)

        val capitals = editing.updateRenameDraft("manga")
        assertEquals(RenameNameState.VALID, capitals.renameNameState)

        val saving = valid.renameStarted()
        assertTrue(saving.renameForm!!.saving)
        assertFalse(saving.renameCanSave)
        assertEquals(saving, saving.closeManage())
        assertEquals(saving, saving.cancelRename())
        assertEquals(saving, saving.selectManageTab(ManageTab.TAGS))

        val failed = saving.renameFailed()
        assertFalse(failed.renameForm!!.saving)
        assertTrue(failed.renameForm.failed)
        assertEquals(RenameNameState.VALID, failed.renameNameState)
        val retyped = failed.updateRenameDraft("Comics 2")
        assertFalse(retyped.renameForm!!.failed)

        // The reason shows with the failure (K-09, T-111) and clears on retype or retry.
        val failedDetail = saving.renameFailed("UNIQUE constraint failed")
        assertEquals("UNIQUE constraint failed", failedDetail.renameForm!!.failedDetail)
        assertNull(failedDetail.renameForm!!.failedReason)
        val failedDuplicate = saving.renameFailed(reason = ManageFailureReason.DUPLICATE)
        assertEquals(ManageFailureReason.DUPLICATE, failedDuplicate.renameForm!!.failedReason)
        assertNull(failedDuplicate.renameForm!!.failedDetail)
        val retypedDuplicate = failedDuplicate.updateRenameDraft("Comics 2")
        assertFalse(retypedDuplicate.renameForm!!.failed)
        assertNull(retypedDuplicate.renameForm!!.failedReason)

        val done = valid.renameSucceeded("Comics")
        assertNull(done.renameForm)
        assertEquals(ManageNotice(kind = SelectOrganiseKind.GROUP, name = "Manga", renamedTo = "Comics"), done.manageNotice)
        assertTrue(done.manageNotice!!.isRename)
        assertEquals(ManageTab.GROUPS, done.manageTab)

        val cancelled = valid.cancelRename()
        assertNull(cancelled.renameForm)
        assertTrue(cancelled.manageOpen)
    }

    @Test
    fun deleteDialogCapturesRowAndReportsCountNotice() {
        val base = managedState()
            .openManage()
            .selectManageTab(ManageTab.STATUSES)
        val row = base.manageRows.first()
        val confirming = base.requestManageDelete(row)
        val target = confirming.manageDelete!!
        assertEquals(SelectOrganiseKind.STATUS, target.kind)
        assertEquals(30L, target.id)
        assertEquals("Reading", target.name)
        assertEquals(2, target.count)
        assertFalse(target.deleting)
        assertFalse(target.failed)
        assertNull(confirming.renameForm)

        val saving = confirming.manageDeleteStarted()
        assertTrue(saving.manageDelete!!.deleting)
        assertEquals(saving, saving.cancelManageDelete())
        assertEquals(saving, saving.closeManage())
        assertEquals(saving, saving.requestManageDelete(row))

        val failed = saving.manageDeleteFailed()
        assertFalse(failed.manageDelete!!.deleting)
        assertTrue(failed.manageDelete.failed)

        val failedDetail = saving.manageDeleteFailed("Tag missing")
        assertEquals("Tag missing", failedDetail.manageDelete!!.failedDetail)
        assertNull(failedDetail.manageDelete!!.failedReason)
        val failedGone = saving.manageDeleteFailed(reason = ManageFailureReason.MISSING)
        assertEquals(ManageFailureReason.MISSING, failedGone.manageDelete!!.failedReason)
        assertNull(failedGone.manageDeleteStarted().manageDelete!!.failedReason)

        val done = confirming.manageDeleteSucceeded(2)
        assertNull(done.manageDelete)
        assertEquals(ManageNotice(kind = SelectOrganiseKind.STATUS, name = "Reading", count = 2), done.manageNotice)
        assertFalse(done.manageNotice!!.isRename)
        assertEquals(ManageTab.STATUSES, done.manageTab)

        val closed = confirming.closeManage()
        assertFalse(closed.manageOpen)
        assertNull(closed.manageDelete)
        assertNull(closed.manageNotice)
    }

    @Test
    fun refreshKeepsManageSheetAndClearsStaleGroupAndFilters() {
        val base = managedState()
            .selectGroup(10L)
            .withSearchQuery("manga")
            .openManage()
            .selectManageTab(ManageTab.TAGS)
        val filtered = base.copy(
            filter = LibraryFilter(kind = LibraryKind.BOOK, status = "Reading", tag = "Fantasy"),
        )
        val deleting = filtered
            .requestManageDelete(filtered.manageRows.first())
            .manageDeleteStarted()

        // A refresh while the delete is in flight keeps the dialog so success can still report it.
        val duringDelete = deleting.withLibrary(
            items = listOf(item(3, tags = listOf("Slow burn"), statusName = "Finished")),
            groups = emptyList(),
            allGroups = groups,
            allStatuses = statuses,
            allTags = tags,
        )
        assertEquals(deleting.manageDelete, duringDelete.manageDelete)
        assertNull(duringDelete.selectedGroupId)
        assertNull(duringDelete.filter.status)
        assertNull(duringDelete.filter.tag)
        assertEquals(LibraryKind.BOOK, duringDelete.filter.kind)
        assertTrue(duringDelete.manageOpen)
        assertEquals(ManageTab.TAGS, duringDelete.manageTab)

        // After the delete finishes the notice shows; the next refresh drops the deleted row's dialog.
        val finished = deleting.manageDeleteSucceeded(2)
        val afterDelete = finished.withLibrary(
            items = listOf(item(3, tags = listOf("Slow burn"), statusName = "Finished")),
            groups = emptyList(),
            allGroups = groups,
            allStatuses = statuses,
            allTags = tags.filter { it.id != 20L },
        )
        assertEquals(ManageNotice(SelectOrganiseKind.TAG, "Fantasy", count = 2), afterDelete.manageNotice)
        assertNull(afterDelete.manageDelete)
        assertEquals(ManageTab.TAGS, afterDelete.manageTab)
        assertEquals(listOf("Slow burn", "To reread"), afterDelete.manageRows.map { it.name })
        assertEquals(listOf(1, 0), afterDelete.manageRows.map { it.count })

        // A rename form whose stored value vanished on refresh is dropped.
        val groupsTab = filtered.selectManageTab(ManageTab.GROUPS)
        val editing = groupsTab.startRename(groupsTab.manageRows.first())
        assertEquals(SelectOrganiseKind.GROUP, editing.renameForm!!.kind)
        val vanished = editing.withLibrary(
            items = listOf(item(3, tags = listOf("Slow burn"), statusName = "Finished")),
            groups = emptyList(),
            allGroups = listOf(SelectOptionUi(11L, "Novels")),
            allStatuses = statuses,
            allTags = tags,
        )
        assertNull(vanished.renameForm)
        assertTrue(vanished.manageOpen)
    }

    @Test
    fun emptyLibraryRefreshKeepsManageStateAndStoredValues() {
        val base = LibraryUiState()
            .withLibrary(
                items = emptyList(),
                groups = emptyList(),
                allGroups = groups,
                allStatuses = statuses,
                allTags = tags,
            )
            .openManage()
            .selectManageTab(ManageTab.STATUSES)
        // Stored statuses still list with "No titles" over an empty library.
        assertEquals(listOf("Reading", "Finished"), base.manageRows.map { it.name })
        assertEquals(listOf(0, 0), base.manageRows.map { it.count })
        assertTrue(base.canManageOrganisation)

        val notice = ManageNotice(SelectOrganiseKind.STATUS, "Reading", count = 0)
        val withNotice = base.copy(manageNotice = notice)
        val refreshed = withNotice.withLibrary(
            items = emptyList(),
            groups = emptyList(),
            allGroups = groups,
            allStatuses = statuses.filter { it.id != 30L },
            allTags = tags,
        )
        assertTrue(refreshed.manageOpen)
        assertEquals(ManageTab.STATUSES, refreshed.manageTab)
        assertEquals(notice, refreshed.manageNotice)
        assertEquals(listOf("Finished"), refreshed.manageRows.map { it.name })

        val target = refreshed.requestManageDelete(refreshed.manageRows.first())
        val deleting = target.manageDeleteStarted()
        val lastDeleted = deleting.withLibrary(
            items = emptyList(),
            groups = emptyList(),
            allGroups = groups,
            allStatuses = emptyList(),
            allTags = tags,
        )
        assertEquals(deleting.manageDelete, lastDeleted.manageDelete)
        assertTrue(lastDeleted.manageOpen)
        assertEquals(ManageTab.STATUSES, lastDeleted.manageTab)
        assertTrue(lastDeleted.manageRows.isEmpty())

        val doneLast = lastDeleted.manageDeleteSucceeded(1)
        val emptyRefresh = doneLast.withLibrary(
            items = emptyList(),
            groups = emptyList(),
            allGroups = groups,
            allStatuses = emptyList(),
            allTags = tags,
        )
        assertEquals(ManageNotice(SelectOrganiseKind.STATUS, "Finished", count = 1), emptyRefresh.manageNotice)
        assertNull(emptyRefresh.manageDelete)
        assertTrue(emptyRefresh.manageRows.isEmpty())
    }
}
