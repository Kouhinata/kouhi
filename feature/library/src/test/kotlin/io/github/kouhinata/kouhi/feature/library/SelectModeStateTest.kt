package io.github.kouhinata.kouhi.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectModeStateTest {
    private fun item(
        id: Long,
        title: String = "Title $id",
        author: String? = "Author $id",
        kind: LibraryKind = LibraryKind.BOOK,
        groupIds: Set<Long> = emptySet(),
        statusName: String? = null,
        tags: List<String> = emptyList(),
        progressPercent: Int? = null,
    ) = LibraryItemUi(
        id = id,
        title = title,
        author = author,
        kind = kind,
        format = "EPUB",
        coverPath = null,
        groupIds = groupIds,
        statusName = statusName,
        tags = tags,
        progressPercent = progressPercent,
    )

    private fun state(vararg items: LibraryItemUi): LibraryUiState =
        LibraryUiState().withLibrary(items.toList(), emptyList())

    private fun LibraryUiState.withAll(
        groupOptions: List<SelectOptionUi> = emptyList(),
        statusOptions: List<SelectOptionUi> = emptyList(),
        tagOptions: List<SelectOptionUi> = emptyList(),
    ): LibraryUiState = withLibrary(
        items = items,
        groups = groups,
        allGroups = groupOptions,
        allStatuses = statusOptions,
        allTags = tagOptions,
    )

    @Test
    fun selectModeEntersCleanAndLeavesOnEmptyLibrary() {
        val base = state(item(1), item(2))
            .withSearchQuery("Title")
            .openSortSheet()
            .enterSelectMode()

        assertTrue(base.selectMode)
        assertTrue(base.selectedIds.isEmpty())
        assertEquals(0, base.selectedCount)
        assertFalse(base.showSortSheet)
        assertFalse(base.showFilterSheet)
        assertEquals(base, base.enterSelectMode())
        assertFalse(base.canClearSelection)
        assertTrue(base.canSelectAll)
        assertFalse(base.canActOnSelection)

        val emptied = base.toggleSelected(1L).withLibrary(emptyList(), emptyList())
        assertFalse(emptied.selectMode)
        assertTrue(emptied.selectedIds.isEmpty())
        assertNull(emptied.deleteConfirm)
        assertNull(emptied.organise)
        assertNull(emptied.selectNotice)

        val empty = LibraryUiState().enterSelectMode()
        assertFalse(empty.selectMode)
    }

    @Test
    fun toggleAndSelectAllOnlyTouchVisibleRows() {
        val rows = listOf(
            item(1, title = "Alpha"),
            item(2, title = "Beta", groupIds = setOf(10L)),
            item(3, title = "Gamma"),
        )
        val groups = listOf(LibraryGroupUi(id = 10L, name = "Shelf", itemCount = 1))
        val base = LibraryUiState().withLibrary(rows, groups).enterSelectMode()

        val one = base.toggleSelected(1L)
        assertEquals(setOf(1L), one.selectedIds)
        assertEquals(1, one.selectedCount)
        assertEquals(listOf("Alpha"), one.selectedItems.map { it.title })
        assertEquals(one, one.toggleSelected(99L))

        val toggledOff = one.toggleSelected(1L)
        assertTrue(toggledOff.selectedIds.isEmpty())
        assertFalse(toggledOff.canClearSelection)

        val inGroup = one.selectGroup(10L)
        assertEquals(listOf(2L), inGroup.selectableItems.map { it.id })
        assertEquals(inGroup, inGroup.toggleSelected(3L))
        assertTrue(inGroup.canSelectAll)

        val allInGroup = inGroup.selectAllVisible()
        assertEquals(setOf(1L, 2L), allInGroup.selectedIds)
        assertEquals(2, allInGroup.selectedCount)
        assertFalse(allInGroup.canSelectAll)
        assertEquals(allInGroup, allInGroup.selectAllVisible())

        val cleared = allInGroup.clearSelection()
        assertTrue(cleared.selectedIds.isEmpty())
        assertTrue(cleared.selectMode)
        assertFalse(cleared.canClearSelection)
        assertTrue(cleared.canSelectAll)

        val query = base.toggleSelected(1L).withSearchQuery("Gamma")
        assertEquals(listOf(3L), query.selectableItems.map { it.id })
        assertEquals(query, query.toggleSelected(1L))
        assertEquals(setOf(1L, 3L), query.selectAllVisible().selectedIds)
    }

    @Test
    fun selectionPrunesOnRefreshAndKeepsNotice() {
        val notice = SelectNotice(kind = SelectNoticeKind.TAG, count = 2, name = "Fantasy")
        val base = state(item(1), item(2), item(3))
            .enterSelectMode()
            .toggleSelected(1L)
            .toggleSelected(2L)
            .copy(selectNotice = notice)

        val refreshed = base.withLibrary(listOf(item(2), item(3)), emptyList())
        assertEquals(setOf(2L), refreshed.selectedIds)
        assertEquals(1, refreshed.selectedCount)
        assertEquals(notice, refreshed.selectNotice)

        val prunedWithoutDialog = refreshed.withLibrary(listOf(item(3)), emptyList())
        assertTrue(prunedWithoutDialog.selectedIds.isEmpty())
        assertEquals(notice, prunedWithoutDialog.selectNotice)

        val confirm = refreshed.requestDelete()
        assertEquals(1, confirm.deleteConfirm?.count)
        val pruned = confirm.withLibrary(listOf(item(3)), emptyList())
        assertNull(pruned.deleteConfirm)
        assertTrue(pruned.selectedIds.isEmpty())
        assertNull(pruned.selectNotice)
    }

    @Test
    fun organiseSheetOffersExistingOptionsAndCreatesNewOnes() {
        val base = state(item(1), item(2))
            .withAll(
                groupOptions = listOf(SelectOptionUi(10L, "Novels")),
                statusOptions = listOf(SelectOptionUi(11L, "Reading")),
                tagOptions = listOf(SelectOptionUi(12L, "Fantasy")),
            )
            .enterSelectMode()
        assertEquals(base, base.openOrganise(SelectOrganiseKind.GROUP))
        assertTrue(base.organiseOptions.isEmpty())
        assertNull(base.organiseNameProblem)
        assertFalse(base.organiseCanApply)

        val opened = base.toggleSelected(1L).openOrganise(SelectOrganiseKind.GROUP)
        assertEquals(SelectOrganiseKind.GROUP, opened.organise?.kind)
        assertEquals(listOf(SelectOptionUi(10L, "Novels")), opened.organiseOptions)
        assertFalse(opened.organiseCanApply)
        assertTrue(opened.organiseTypedName.isEmpty())
        assertNull(opened.organiseNameProblem)

        val picked = opened.selectOrganiseOption(10L)
        assertEquals(10L, picked.organise?.selectedId)
        assertTrue(picked.organiseCanApply)
        assertEquals(picked, picked.selectOrganiseOption(99L))
        val unpicked = picked.selectOrganiseOption(10L)
        assertNull(unpicked.organise?.selectedId)
        assertFalse(unpicked.organiseCanApply)

        val typed = picked.withOrganiseQuery("  My Shelf  ")
        assertNull(typed.organise?.selectedId)
        assertEquals("My Shelf", typed.organiseTypedName)
        assertTrue(typed.organiseCanApply)
        val blank = typed.withOrganiseQuery("   ")
        assertFalse(blank.organiseCanApply)
        assertTrue(blank.organiseTypedName.isEmpty())

        val duplicate = picked.withOrganiseQuery("  nOvElS ")
        assertEquals(OrganiseNameProblem.DUPLICATE, duplicate.organiseNameProblem)
        assertFalse(duplicate.organiseCanApply)

        val maxName = "a".repeat(ORGANISE_NAME_MAX_LENGTH)
        val tooLong = "a".repeat(ORGANISE_NAME_MAX_LENGTH + 1)
        assertNull(picked.withOrganiseQuery(maxName).organiseNameProblem)
        assertTrue(picked.withOrganiseQuery(maxName).organiseCanApply)
        assertEquals(OrganiseNameProblem.TOO_LONG, picked.withOrganiseQuery(tooLong).organiseNameProblem)
        assertFalse(picked.withOrganiseQuery(tooLong).organiseCanApply)

        assertEquals("One Two", picked.withOrganiseQuery("One\nTwo").organise?.query)

        val tagSheet = base.toggleSelected(1L).openOrganise(SelectOrganiseKind.TAG)
        assertEquals(listOf(SelectOptionUi(12L, "Fantasy")), tagSheet.organiseOptions)
        assertEquals(OrganiseNameProblem.DUPLICATE, tagSheet.withOrganiseQuery("fantasy").organiseNameProblem)
        assertTrue(tagSheet.selectOrganiseOption(12L).organiseCanApply)

        val statusSheet = base.toggleSelected(1L).openOrganise(SelectOrganiseKind.STATUS)
        assertEquals(listOf(SelectOptionUi(11L, "Reading")), statusSheet.organiseOptions)
        assertTrue(statusSheet.selectOrganiseOption(11L).organiseCanApply)
    }

    @Test
    fun organiseSavingFailureAndSuccessTransitions() {
        val opened = state(item(1))
            .withAll(groupOptions = listOf(SelectOptionUi(10L, "Novels")))
            .enterSelectMode()
            .toggleSelected(1L)
            .openOrganise(SelectOrganiseKind.GROUP)
            .withOrganiseQuery("My Shelf")

        val saving = opened.organiseStarted()
        assertTrue(saving.organise?.saving == true)
        assertFalse(saving.organiseCanApply)
        assertEquals(saving, saving.closeOrganise())
        assertEquals(saving, saving.withOrganiseQuery("Other"))
        assertEquals(saving, saving.selectOrganiseOption(10L))

        val failed = saving.organiseFailed()
        assertFalse(failed.organise?.saving == true)
        assertTrue(failed.organise?.failed == true)
        assertTrue(failed.organiseCanApply)

        val notice = SelectNotice(kind = SelectNoticeKind.GROUP, count = 1, name = "My Shelf")
        val done = failed.organiseSucceeded(notice)
        assertNull(done.organise)
        assertEquals(notice, done.selectNotice)

        val closed = failed.closeOrganise()
        assertNull(closed.organise)
        assertEquals(failed.selectedIds, closed.selectedIds)

        val emptied = saving.withLibrary(listOf(item(2)), emptyList())
        assertNull(emptied.organise)
        assertTrue(emptied.selectedIds.isEmpty())
    }

    @Test
    fun deleteConfirmationCoversCancelBusyFailureAndSuccess() {
        val base = state(item(1), item(2), item(3))
            .enterSelectMode()
            .toggleSelected(1L)
            .toggleSelected(3L)
        assertNull(state(item(1)).enterSelectMode().requestDelete().deleteConfirm)
        assertNull(base.clearSelection().requestDelete().deleteConfirm)
        val confirm = base.requestDelete()
        assertEquals(2, confirm.deleteConfirm?.count)
        assertNull(confirm.organise)
        assertNull(confirm.selectNotice)
        assertNull(confirm.cancelDelete().deleteConfirm)

        val deleting = confirm.deleteStarted()
        assertTrue(deleting.deleteConfirm?.deleting == true)
        assertFalse(deleting.canActOnSelection)
        assertEquals(deleting, deleting.cancelDelete())
        assertEquals(deleting, deleting.requestDelete())
        assertEquals(deleting, deleting.toggleSelected(2L))

        val failed = deleting.deleteFailed()
        assertTrue(failed.deleteConfirm?.failed == true)
        assertFalse(failed.deleteConfirm?.deleting == true)
        assertTrue(failed.canActOnSelection)

        val done = failed.deleteSucceeded(setOf(1L, 3L), 2)
        assertNull(done.deleteConfirm)
        assertTrue(done.selectedIds.isEmpty())
        assertEquals(SelectNotice(kind = SelectNoticeKind.DELETED, count = 2), done.selectNotice)

        val nothingDeleted = failed.deleteSucceeded(emptySet(), 0)
        assertNull(nothingDeleted.deleteConfirm)
        assertNull(nothingDeleted.selectNotice)

        val leftSelect = failed.copy(selectMode = false, selectedIds = emptySet(), deleteConfirm = null)
        assertNull(leftSelect.deleteSucceeded(emptySet(), 2).selectNotice)
    }

    @Test
    fun filteredSelectViewIsReportedAndShowAllRestoresEveryRow() {
        val rows = listOf(
            item(1, title = "Alpha", groupIds = setOf(10L)),
            item(2, title = "Beta", groupIds = setOf(20L)),
            item(3, title = "Gamma"),
        )
        val groups = listOf(
            LibraryGroupUi(id = 10L, name = "Shelf", itemCount = 1),
            LibraryGroupUi(id = 20L, name = "Other", itemCount = 1),
        )
        val base = LibraryUiState().withLibrary(rows, groups).enterSelectMode()
        assertFalse(base.selectFiltered)
        assertEquals(base, base.showAllInSelect())

        val searched = base.withSearchQuery("Alpha").toggleSelected(1L)
        assertTrue(searched.selectFiltered)
        assertEquals(1, searched.selectableItems.size)
        val shownFromSearch = searched.showAllInSelect()
        assertFalse(shownFromSearch.selectFiltered)
        assertEquals("", shownFromSearch.searchQuery)
        assertEquals(3, shownFromSearch.selectableItems.size)
        assertTrue(shownFromSearch.selectMode)
        assertEquals(setOf(1L), shownFromSearch.selectedIds)

        val grouped = base.selectGroup(10L)
        assertTrue(grouped.selectFiltered)
        assertEquals(listOf(1L), grouped.selectableItems.map { it.id })
        val shownFromGroup = grouped.showAllInSelect()
        assertNull(shownFromGroup.selectedGroupId)
        assertFalse(shownFromGroup.selectFiltered)
        assertEquals(3, shownFromGroup.selectableItems.size)

        val kindFiltered = base.selectFilterKind(LibraryKind.BOOK)
        assertTrue(kindFiltered.selectFiltered)
        val shownFromFilter = kindFiltered.showAllInSelect()
        assertFalse(shownFromFilter.selectFiltered)
        assertEquals(LibraryFilter(), shownFromFilter.filter)

        val busy = base.withSearchQuery("Alpha").toggleSelected(1L)
            .openOrganise(SelectOrganiseKind.GROUP)
            .organiseStarted()
        assertEquals(busy, busy.showAllInSelect())

        val deleting = base.withSearchQuery("Alpha").toggleSelected(1L)
            .requestDelete()
            .deleteStarted()
        assertEquals(deleting, deleting.showAllInSelect())

        val outside = base.exitSelectMode().withSearchQuery("Alpha")
        assertFalse(outside.selectFiltered)
        assertEquals(outside, outside.showAllInSelect())
    }

    @Test
    fun noticeClearsOnSelectionChangesAndActions() {
        val notice = SelectNotice(kind = SelectNoticeKind.STATUS, count = 1, name = "Reading")
        val base = state(item(1), item(2))
            .enterSelectMode()
            .toggleSelected(1L)
            .copy(selectNotice = notice)

        assertNull(base.toggleSelected(2L).selectNotice)
        assertNull(base.selectAllVisible().selectNotice)
        assertNull(base.clearSelection().selectNotice)
        assertNull(base.openOrganise(SelectOrganiseKind.TAG).selectNotice)
        assertNull(base.requestDelete().selectNotice)
        assertNull(base.exitSelectMode().selectNotice)
        assertNull(base.dismissSelectNotice().selectNotice)
        assertEquals(base, base.dismissSelectNotice().copy(selectNotice = notice))
    }

    @Test
    fun shareTextAndRowSubtitleAndNameHelpers() {
        assertEquals(
            "The Glass Orchard\nSalt & Ember",
            shareTitlesText(listOf(" The Glass Orchard ", "Salt & Ember")),
        )
        assertNull(shareTitlesText(emptyList()))
        assertNull(shareTitlesText(listOf("  ", "")))

        val selected = state(
            item(1, title = "Alpha"),
            item(2, title = "Beta"),
            item(3, title = "Gamma"),
        )
            .enterSelectMode()
            .toggleSelected(3L)
            .toggleSelected(1L)
        assertEquals("Alpha\nGamma", selected.selectedShareText)
        assertNull(state(item(1)).enterSelectMode().selectedShareText)

        assertEquals("Ilse Marchetti, Novel, 62%", selectRowSubtitle("Ilse Marchetti", "Novel", 62))
        assertEquals("Novel, 18%", selectRowSubtitle(null, "Novel", 18))
        assertEquals("Novel", selectRowSubtitle("   ", "Novel", null))
        assertEquals("Book, 0%", selectRowSubtitle(null, "Book", 0))
        assertEquals("", selectRowSubtitle(null, " ", null))

        assertEquals("One Two Three ", organiseNameInput("One\r\nTwo\rThree\n"))
        assertNull(checkOrganiseName("   ", listOf("Novels")))
        assertEquals(OrganiseNameProblem.DUPLICATE, checkOrganiseName(" novels ", listOf("Novels")))
        assertNull(checkOrganiseName("Novels", emptyList()))
        assertEquals(
            OrganiseNameProblem.TOO_LONG,
            checkOrganiseName("a".repeat(ORGANISE_NAME_MAX_LENGTH + 1), emptyList()),
        )
    }
}
