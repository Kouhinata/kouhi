package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room3.withWriteTransaction
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.kouhinata.kouhi.core.database.GroupDao
import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.database.ItemProgress
import io.github.kouhinata.kouhi.core.database.ItemStatusName
import io.github.kouhinata.kouhi.core.database.ItemTagName
import io.github.kouhinata.kouhi.core.database.KouhiDatabase
import io.github.kouhinata.kouhi.core.database.LibraryWorkKind
import io.github.kouhinata.kouhi.core.database.LibraryWorkLock
import io.github.kouhinata.kouhi.core.database.OrganisationDao
import io.github.kouhinata.kouhi.core.database.entities.ItemGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemTagEntity
import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.StatusEntity
import io.github.kouhinata.kouhi.core.database.entities.TagEntity
import io.github.kouhinata.kouhi.core.documents.importing.IMPORTS_DIR
import io.github.kouhinata.kouhi.core.documents.importing.ImportFailure
import io.github.kouhinata.kouhi.core.documents.importing.ImportProblemException
import io.github.kouhinata.kouhi.core.documents.importing.RepeatTracker
import io.github.kouhinata.kouhi.core.documents.importing.failureFor
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the user chose when picked files match items already in the library. */
private enum class DuplicateChoice { SKIP, UPDATE }

/** Holds the library list, import progress, failure reasons and sheets (FR-001, FR-002, T-107). */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val importer: LibraryImporter,
    private val itemDao: ItemDao,
    private val groupDao: GroupDao,
    private val organisationDao: OrganisationDao,
    private val database: KouhiDatabase,
    private val sortStore: LibrarySortStore,
    @ApplicationContext private val appContext: Context,
    private val workLock: LibraryWorkLock,
) : ViewModel() {
    private val _state = MutableStateFlow(LibraryUiState(sort = sortStore.load()))
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()
    private val sortSubscription = sortStore.observe { sort ->
        _state.update { it.withStoredSort(sort) }
    }
    private val importQueue = Mutex()
    private var pendingDuplicateChoice: CompletableDeferred<DuplicateChoice>? = null
    private var folderJob: Job? = null
    private var folderRunId = 0
    private val folderPermissionLock = Any()
    private val trackedFolderPermissions = LinkedHashSet<String>()
    private val activeFolderRuns = HashMap<Int, String>()
    private var folderPermissionEpoch = 0L

    init {
        viewModelScope.launch {
            workLock.owner.collect { owner ->
                _state.update { it.withBackupRunning(owner == LibraryWorkKind.BACKUP) }
            }
        }
        viewModelScope.launch {
            val organisation = combine(
                organisationDao.observeItemStatuses(),
                organisationDao.observeItemTags(),
                organisationDao.observeProgress(),
                groupDao.observeTopLevelGroups(),
                organisationDao.observeStatuses(),
            ) { statuses, tags, progress, groupEntities, statusEntities ->
                LibraryOrganisationData(
                    statuses = statuses,
                    tags = tags,
                    progress = progress,
                    groupEntities = groupEntities,
                    statusEntities = statusEntities,
                )
            }
            combine(
                itemDao.observeAll(),
                groupDao.observeItemGroups(),
                organisation,
                organisationDao.observeTags(),
            ) { items, groups, org, tagEntities ->
                LibraryListData(
                    items = libraryItemsWithGroups(items, groups, org.statuses, org.tags, org.progress),
                    groups = libraryGroupSummaries(groups, items),
                    allGroups = org.groupEntities.map { SelectOptionUi(id = it.id, name = it.name) },
                    allStatuses = org.statusEntities.map { SelectOptionUi(id = it.id, name = it.name) },
                    allTags = tagEntities.map { SelectOptionUi(id = it.id, name = it.name) },
                )
            }.collect { data ->
                _state.update { current ->
                    current.withLibrary(
                        items = data.items,
                        groups = data.groups,
                        allGroups = data.allGroups,
                        allStatuses = data.allStatuses,
                        allTags = data.allTags,
                    )
                }
            }
        }
    }

    private data class LibraryOrganisationData(
        val statuses: List<ItemStatusName>,
        val tags: List<ItemTagName>,
        val progress: List<ItemProgress>,
        val groupEntities: List<LibraryGroupEntity>,
        val statusEntities: List<StatusEntity>,
    )

    private data class LibraryListData(
        val items: List<LibraryItemUi>,
        val groups: List<LibraryGroupUi>,
        val allGroups: List<SelectOptionUi>,
        val allStatuses: List<SelectOptionUi>,
        val allTags: List<SelectOptionUi>,
    )

    /** Narrows the list to one group chip; null selects All groups (T-105). */
    fun selectGroup(groupId: Long?) {
        _state.update { it.selectGroup(groupId) }
    }

    /** Search text filters rows live on every keystroke (FR-005, T-106). */
    fun updateSearchQuery(query: String) {
        _state.update { it.withSearchQuery(query) }
    }

    fun clearSearch() {
        _state.update { it.clearSearch() }
    }

    fun clearSearchAndFilters() {
        _state.update { it.clearSearchAndFilters() }
    }

    fun openSortSheet() {
        _state.update { it.openSortSheet() }
    }

    fun closeSortSheet() {
        _state.update { it.closeSortSheet() }
    }

    /** Applies the picked order and remembers it for the next app launch (T-106). */
    fun selectSort(sort: LibrarySort) {
        _state.update { it.selectSort(sort) }
        sortStore.save(sort)
    }

    fun openFilterSheet() {
        _state.update { it.openFilterSheet() }
    }

    fun closeFilterSheet() {
        _state.update { it.closeFilterSheet() }
    }

    fun selectFilterKind(kind: LibraryKind?) {
        _state.update { it.selectFilterKind(kind) }
    }

    fun selectFilterStatus(status: String?) {
        _state.update { it.selectFilterStatus(status) }
    }

    fun selectFilterTag(tag: String?) {
        _state.update { it.selectFilterTag(tag) }
    }

    fun clearFilters() {
        _state.update { it.clearFilters() }
    }

    // --- Select mode (FR-004, K-08, T-107) ---

    fun enterSelectMode() {
        _state.update { it.enterSelectMode() }
    }

    fun exitSelectMode() {
        _state.update { it.exitSelectMode() }
    }

    fun toggleSelected(id: Long) {
        _state.update { it.toggleSelected(id) }
    }

    fun selectAllVisible() {
        _state.update { it.selectAllVisible() }
    }

    fun clearSelection() {
        _state.update { it.clearSelection() }
    }

    /** Shows every title again while staying in Select mode (T-107). */
    fun showAllInSelect() {
        _state.update { it.showAllInSelect() }
    }

    fun openOrganise(kind: SelectOrganiseKind) {
        _state.update { it.openOrganise(kind) }
    }

    fun closeOrganise() {
        _state.update { it.closeOrganise() }
    }

    fun updateOrganiseQuery(query: String) {
        _state.update { it.withOrganiseQuery(query) }
    }

    fun selectOrganiseOption(id: Long) {
        _state.update { it.selectOrganiseOption(id) }
    }

    /** Switches the open organisation sheet between set and remove; picks and drafts clear (T-110). */
    fun setOrganiseRemove(remove: Boolean) {
        _state.update { it.withOrganiseRemove(remove) }
    }

    /** Creates the typed group, status or tag when needed and assigns it, or clears the chosen membership, in one transaction (T-107, T-110). */
    fun applyOrganise() {
        val before = _state.value
        val sheet = before.organise ?: return
        if (!before.organiseCanApply) return
        val ids = before.selectedIds.toList()
        if (ids.isEmpty()) return
        val kind = sheet.kind
        val typed = before.organiseTypedName
        val pickedId = sheet.selectedId
        val removing = sheet.remove
        _state.update { it.organiseStarted() }
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val count = ids.size
                val notice = database.withWriteTransaction {
                    if (removing) {
                        when (kind) {
                            SelectOrganiseKind.GROUP -> {
                                var changed = 0
                                for (chunk in ids.chunked(SQLITE_ID_CHUNK)) {
                                    changed += groupDao.countGroupedItems(chunk)
                                    groupDao.deleteItemGroups(chunk)
                                }
                                removeNotice(kind, changed, before.selectedCount)
                            }
                            SelectOrganiseKind.TAG -> {
                                val tagId = pickedId ?: throw IllegalStateException("No tag picked")
                                val name = before.organiseOptions.firstOrNull { it.id == tagId }?.name
                                    ?: throw IllegalStateException("Tag missing")
                                var changed = 0
                                for (chunk in ids.chunked(SQLITE_ID_CHUNK)) {
                                    changed += organisationDao.deleteItemTag(chunk, tagId)
                                }
                                removeNotice(kind, changed, before.selectedCount, name)
                            }
                            SelectOrganiseKind.STATUS -> {
                                var changed = 0
                                for (chunk in ids.chunked(SQLITE_ID_CHUNK)) {
                                    changed += organisationDao.countItemsWithStatus(chunk)
                                }
                                for (chunk in ids.chunked(SQLITE_ID_CHUNK)) {
                                    organisationDao.updateItemStatus(chunk, null, now)
                                }
                                removeNotice(kind, changed, before.selectedCount)
                            }
                        }
                    } else {
                        when (kind) {
                            SelectOrganiseKind.GROUP -> {
                                val groupId: Long
                                val name: String
                                if (typed.isNotEmpty()) {
                                    groupId = createGroup(typed, now)
                                    name = typed
                                } else {
                                    groupId = pickedId ?: throw IllegalStateException("No group picked")
                                    name = before.allGroups.firstOrNull { it.id == groupId }?.name
                                        ?: throw IllegalStateException("Group missing")
                                }
                                for (chunk in ids.chunked(SQLITE_ID_CHUNK)) {
                                    for (itemId in chunk) {
                                        groupDao.insertItemGroup(ItemGroupEntity(itemId = itemId, groupId = groupId))
                                    }
                                }
                                for (chunk in ids.chunked(SQLITE_ID_CHUNK)) {
                                    groupDao.deleteOtherItemGroups(chunk, groupId)
                                }
                                SelectNotice(SelectNoticeKind.GROUP, count, name)
                            }
                            SelectOrganiseKind.TAG -> {
                                val tagId: Long
                                val name: String
                                if (typed.isNotEmpty()) {
                                    tagId = createTag(typed)
                                    name = typed
                                } else {
                                    tagId = pickedId ?: throw IllegalStateException("No tag picked")
                                    name = before.allTags.firstOrNull { it.id == tagId }?.name
                                        ?: throw IllegalStateException("Tag missing")
                                }
                                for (chunk in ids.chunked(SQLITE_ID_CHUNK)) {
                                    for (itemId in chunk) {
                                        organisationDao.insertItemTag(ItemTagEntity(itemId = itemId, tagId = tagId))
                                    }
                                }
                                SelectNotice(SelectNoticeKind.TAG, count, name)
                            }
                            SelectOrganiseKind.STATUS -> {
                                val statusId: Long
                                val name: String
                                if (typed.isNotEmpty()) {
                                    statusId = createStatus(typed)
                                    name = typed
                                } else {
                                    statusId = pickedId ?: throw IllegalStateException("No status picked")
                                    name = before.allStatuses.firstOrNull { it.id == statusId }?.name
                                        ?: throw IllegalStateException("Status missing")
                                }
                                for (chunk in ids.chunked(SQLITE_ID_CHUNK)) {
                                    organisationDao.updateItemStatus(chunk, statusId, now)
                                }
                                SelectNotice(SelectNoticeKind.STATUS, count, name)
                            }
                        }
                    }
                }
                _state.update { it.organiseSucceeded(notice) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                Log.w("KouhiOrganise", "Could not save the selected titles", error)
                _state.update { it.organiseFailed(errorDetailOf(error.message)) }
            }
        }
    }

    private suspend fun createGroup(name: String, now: Long): Long {
        // Same UI-style match as folder import: SQL NOCASE misses non-ASCII capitals (T-111).
        matchingTopLevelGroupId(groupDao.topLevelGroups(), name)?.let { return it }
        return groupDao.insertGroup(
            LibraryGroupEntity(
                id = 0L,
                name = name,
                parentId = null,
                sortOrder = groupDao.nextTopLevelSortOrder(),
                createdAt = now,
            ),
        )
    }

    private suspend fun createTag(name: String): Long {
        val existing = organisationDao.findTagByName(name)
        if (existing != null) return existing.id
        return organisationDao.insertTag(TagEntity(id = 0L, name = name))
    }

    private suspend fun createStatus(name: String): Long {
        val existing = organisationDao.findStatusByName(name)
        if (existing != null) return existing.id
        return organisationDao.insertStatus(
            StatusEntity(
                id = 0L,
                name = name,
                sortOrder = organisationDao.nextStatusSortOrder(),
            ),
        )
    }

    /** Opens the delete confirmation for the current selection (T-107). */
    fun requestDelete() {
        _state.update { it.requestDelete() }
    }

    fun cancelDelete() {
        _state.update { it.cancelDelete() }
    }

    /** Deletes the selected rows in one transaction, then Kouhi's own copies and covers only; originals stay (T-107). */
    fun confirmDelete() {
        val before = _state.value
        val confirm = before.deleteConfirm ?: return
        if (confirm.deleting) return
        val ids = before.selectedIds.toList()
        if (ids.isEmpty()) {
            _state.update { it.cancelDelete() }
            return
        }
        _state.update { it.deleteStarted() }
        viewModelScope.launch {
            try {
                val outcome = database.withWriteTransaction {
                    val wanted = ids.toHashSet()
                    val fresh = itemDao.getAll().filter { it.id in wanted }
                    val files = fresh.map { item ->
                        ownedItemFiles(
                            location = item.location,
                            coverPath = item.coverPath,
                            importsDir = importsDir,
                            coversDir = coversDir,
                        )
                    }
                    var deletedCount = 0
                    for (chunk in ids.chunked(SQLITE_ID_CHUNK)) {
                        deletedCount += itemDao.deleteByIds(chunk)
                    }
                    DeleteOutcome(wanted = wanted, deletedCount = deletedCount, files = files)
                }
                withContext(NonCancellable + Dispatchers.IO) { deleteOwnedItemFiles(outcome.files) }
                releaseUnusedFolderPermissions()
                _state.update { it.deleteSucceeded(outcome.wanted, outcome.deletedCount) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                Log.w("KouhiDelete", "Could not delete the selected titles", error)
                _state.update { it.deleteFailed(errorDetailOf(error.message)) }
            }
        }
    }

    private data class DeleteOutcome(
        val wanted: Set<Long>,
        val deletedCount: Int,
        val files: List<OwnedItemFiles>,
    )

    /** Plain-text body for sharing the selected titles; clears any earlier result line (T-107, T-110). */
    fun shareSelectedText(): String? {
        val before = _state.value
        if (!before.selectMode) return null
        val text = shareTitlesText(before.selectedItems.map { it.title })
        _state.update { it.shareAttempted() }
        return text
    }

    /** Records why the share sheet could not open; only the system's detail, never an invented cause (T-110). */
    fun reportShareFailure(detail: String?) {
        _state.update { it.reportShareFailure(detail) }
    }

    /** Opens the Manage sheet for renaming and deleting stored groups, tags and statuses (T-112). */
    fun openManage() {
        _state.update { it.openManage() }
    }

    fun closeManage() {
        _state.update { it.closeManage() }
    }

    fun selectManageTab(tab: ManageTab) {
        _state.update { it.selectManageTab(tab) }
    }

    fun startRename(row: ManageRowUi) {
        _state.update { it.startRename(row) }
    }

    fun updateRenameDraft(draft: String) {
        _state.update { it.updateRenameDraft(draft) }
    }

    fun cancelRename() {
        _state.update { it.cancelRename() }
    }

    /** Renames one stored value in a transaction after re-checking case-insensitive duplicates (T-112). */
    fun applyRename() {
        val before = _state.value
        val form = before.renameForm ?: return
        if (!before.renameCanSave) return
        val newName = organiseNameInput(form.draft).trim()
        _state.update { it.renameStarted() }
        viewModelScope.launch {
            try {
                val outcome = database.withWriteTransaction {
                    val others = when (form.kind) {
                        SelectOrganiseKind.GROUP -> groupDao.topLevelNamesExcluding(form.id)
                        SelectOrganiseKind.TAG -> organisationDao.tagNamesExcluding(form.id)
                        SelectOrganiseKind.STATUS -> organisationDao.statusNamesExcluding(form.id)
                    }
                    if (checkOrganiseName(newName, others) == OrganiseNameProblem.DUPLICATE) {
                        return@withWriteTransaction ManageFailureReason.DUPLICATE
                    }
                    val changed = when (form.kind) {
                        SelectOrganiseKind.GROUP -> groupDao.renameTopLevelGroup(form.id, newName) > 0
                        SelectOrganiseKind.TAG -> organisationDao.renameTag(form.id, newName) > 0
                        SelectOrganiseKind.STATUS -> organisationDao.renameStatus(form.id, newName) > 0
                    }
                    if (changed) null else ManageFailureReason.MISSING
                }
                _state.update { current ->
                    if (outcome == null) {
                        current.renameSucceeded(newName)
                    } else {
                        current.renameFailed(reason = outcome)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                Log.w("KouhiRename", "Could not rename the stored value", error)
                _state.update { it.renameFailed(errorDetailOf(error.message)) }
            }
        }
    }

    /** Opens the delete confirmation for one stored group, tag or status (T-112). */
    fun requestManageDelete(row: ManageRowUi) {
        _state.update { it.requestManageDelete(row) }
    }

    fun cancelManageDelete() {
        _state.update { it.cancelManageDelete() }
    }

    /** Deletes only the stored value; titles, files, covers, progress and other links stay (T-112). */
    fun confirmManageDelete() {
        val before = _state.value
        val target = before.manageDelete ?: return
        if (target.deleting) return
        _state.update { it.manageDeleteStarted() }
        viewModelScope.launch {
            try {
                val outcome = database.withWriteTransaction {
                    when (target.kind) {
                        SelectOrganiseKind.GROUP -> {
                            val count = groupDao.countItemsInGroup(target.id)
                            val changed = groupDao.deleteTopLevelGroup(target.id)
                            ManageDeleteOutcome(changed > 0, count)
                        }
                        SelectOrganiseKind.TAG -> {
                            val count = organisationDao.countItemsWithTag(target.id)
                            val changed = organisationDao.deleteTag(target.id)
                            ManageDeleteOutcome(changed > 0, count)
                        }
                        SelectOrganiseKind.STATUS -> {
                            val count = organisationDao.countItemsWithStatusId(target.id)
                            val changed = organisationDao.deleteStatus(target.id)
                            ManageDeleteOutcome(changed > 0, count)
                        }
                    }
                }
                _state.update { current ->
                    if (outcome.deleted) {
                        current.manageDeleteSucceeded(outcome.count)
                    } else {
                        current.manageDeleteFailed(reason = ManageFailureReason.MISSING)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                Log.w("KouhiManageDelete", "Could not delete the stored value", error)
                _state.update { it.manageDeleteFailed(errorDetailOf(error.message)) }
            }
        }
    }

    private data class ManageDeleteOutcome(
        val deleted: Boolean,
        val count: Int,
    )

    private val importsDir: File
        get() = File(appContext.filesDir, IMPORTS_DIR)

    private val coversDir: File
        get() = File(appContext.filesDir, CoverStore.COVERS_DIR)

    /** Imports while the queue runs one batch at a time, so a second pick waits instead of clobbering. */
    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val lease = workLock.tryBegin(LibraryWorkKind.IMPORT)
        if (lease == null) {
            if (workLock.owner.value == LibraryWorkKind.BACKUP) {
                _state.update { if (it.showPasteSheet || it.showFolderOptions) it else it.openAddSheet() }
            }
            return
        }
        val job = viewModelScope.launch {
            importQueue.withLock {
                _state.update { it.duplicateCheckStarted(uris.size) }
                val duplicates = try {
                    importer.findDuplicates(uris) { done, total ->
                        _state.update { it.duplicateCheckProgress(done, total) }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Without the check a second row could be made, so nothing is added.
                    val failed = importer.displayNames(uris)
                        .map { ImportFailureItem(it, ImportFailure.DuplicateCheckFailed) }
                    _state.update { it.importFinished(failed) }
                    return@withLock
                }
                _state.update { it.duplicateCheckFinished() }
                if (duplicates.isNotEmpty()) {
                    val choice = awaitDuplicateChoice(duplicates)
                    if (choice == DuplicateChoice.SKIP) {
                        val skipped = duplicates.map { it.pickedIndex }.toSet()
                        val remaining = uris.filterIndexed { index, _ -> index !in skipped }
                        if (remaining.isEmpty()) return@withLock
                        importBatch(remaining, emptyMap())
                    } else {
                        val updates = duplicates.associate { it.pickedIndex to it.existingId }
                        importBatch(uris, updates)
                    }
                } else {
                    importBatch(uris, emptyMap())
                }
            }
        }
        job.invokeOnCompletion { lease.release() }
    }

    private suspend fun awaitDuplicateChoice(duplicates: List<DuplicateImportItem>): DuplicateChoice {
        val decision = CompletableDeferred<DuplicateChoice>()
        pendingDuplicateChoice = decision
        _state.update { it.showDuplicates(duplicates) }
        return try {
            decision.await()
        } finally {
            pendingDuplicateChoice = null
            _state.update { it.clearDuplicates() }
        }
    }

    private suspend fun awaitFolderDuplicateChoice(duplicates: List<DuplicateImportItem>): DuplicateChoice {
        val decision = CompletableDeferred<DuplicateChoice>()
        pendingDuplicateChoice = decision
        _state.update { it.showFolderDuplicates(duplicates) }
        return try {
            decision.await()
        } finally {
            pendingDuplicateChoice = null
            _state.update { it.clearDuplicates() }
        }
    }

    private suspend fun importBatch(uris: List<Uri>, updates: Map<Int, Long>) {
        _state.update { it.importStarted(uris.size) }
        var failures: List<ImportFailureItem> = emptyList()
        try {
            val outcomes = importer.import(uris, updates) { done, total ->
                _state.update { it.withProgress(done, total) }
            }
            failures = failedImports(outcomes)
        } finally {
            _state.update { it.importFinished(failures) }
            releaseUnusedFolderPermissions()
        }
    }

    fun skipDuplicates() {
        pendingDuplicateChoice?.complete(DuplicateChoice.SKIP)
    }

    fun updateDuplicates() {
        pendingDuplicateChoice?.complete(DuplicateChoice.UPDATE)
    }

    fun dismissFailures() {
        _state.update { it.dismissFailures() }
    }

    fun dismissUngrouped() {
        _state.update { it.dismissUngrouped() }
    }

    fun openAddSheet() {
        _state.update { it.openAddSheet() }
    }

    fun closeAddSheet() {
        _state.update { it.closeAddSheet() }
    }

    /** Opens the clean Pasted text sheet from the Add sheet (FR-003), unless backup work holds the lock. */
    fun openPasteSheet() {
        if (workLock.owner.value == LibraryWorkKind.BACKUP) return
        _state.update { it.openPasteSheet() }
    }

    fun updatePasteTitle(title: String) {
        _state.update { it.withPasteTitle(title) }
    }

    fun updatePasteText(text: String) {
        _state.update { it.withPasteText(text) }
    }

    fun reportPasteClipboardProblem(problem: PasteClipboardProblem) {
        _state.update { it.withPasteClipboardProblem(problem) }
    }

    fun dismissPasteClipboardProblem() {
        _state.update { it.dismissPasteClipboardProblem() }
    }

    /** Cancel, close button, Back and scrim all go through the draft check. */
    fun requestClosePasteSheet() {
        _state.update { it.requestClosePaste() }
    }

    fun keepEditingPaste() {
        _state.update { it.keepEditingPaste() }
    }

    fun discardPaste() {
        _state.update { it.discardPaste() }
    }

    /** Saves the pasted draft as a Book/TXT item; identical bytes offer Skip/Update (FR-003). */
    fun importPastedText() {
        val before = _state.value
        if (before.pasteImporting || !before.pasteImportEnabled) return
        val lease = workLock.tryBegin(LibraryWorkKind.IMPORT) ?: return
        val job = viewModelScope.launch {
            importQueue.withLock {
                val draft = _state.value
                if (!draft.showPasteSheet || draft.pasteImporting || !draft.pasteImportEnabled) {
                    return@withLock
                }
                val text = draft.pasteText
                val title = pasteTitleFromDraft(draft.pasteTitle, text)
                if (title.isEmpty()) return@withLock
                _state.update { it.pasteImportStarted() }
                try {
                    val duplicate = try {
                        ensureActive()
                        importer.findPastedTextDuplicate(title, text)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        _state.update {
                            it.pasteImportFailed(
                                ImportFailureItem(title, ImportFailure.DuplicateCheckFailed),
                            )
                        }
                        return@withLock
                    }
                    ensureActive()
                    val updateId = if (duplicate != null) {
                        when (awaitPasteDuplicateChoice(duplicate)) {
                            DuplicateChoice.SKIP -> {
                                _state.update { it.pasteImportSkipped() }
                                return@withLock
                            }
                            DuplicateChoice.UPDATE -> duplicate.existingId
                        }
                    } else {
                        null
                    }
                    ensureActive()
                    try {
                        importer.importPastedText(title, text, updateId)
                        _state.update { it.pasteImportSucceeded() }
                        releaseUnusedFolderPermissions()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: OutOfMemoryError) {
                        _state.update {
                            it.pasteImportFailed(ImportFailureItem(title, ImportFailure.OutOfMemory))
                        }
                    } catch (error: Throwable) {
                        _state.update {
                            it.pasteImportFailed(ImportFailureItem(title, failureFor(error)))
                        }
                    }
                } finally {
                    _state.update { if (it.pasteImporting) it.pasteImportSkipped() else it }
                }
            }
        }
        job.invokeOnCompletion { lease.release() }
    }

    private suspend fun awaitPasteDuplicateChoice(duplicate: DuplicateImportItem): DuplicateChoice {
        val decision = CompletableDeferred<DuplicateChoice>()
        pendingDuplicateChoice = decision
        _state.update { it.showPasteDuplicates(listOf(duplicate)) }
        return try {
            decision.await()
        } finally {
            pendingDuplicateChoice = null
            _state.update { it.clearDuplicates() }
        }
    }

    fun openFolderOptions() {
        if (workLock.owner.value == LibraryWorkKind.BACKUP) return
        _state.update { it.openFolderOptions() }
    }

    fun closeFolderOptions() {
        _state.update { it.closeFolderOptions() }
    }

    fun toggleFolderKind(kind: LibraryKind) {
        _state.update { current ->
            current.withFolderOptions(current.folderOptions.withKindToggled(kind))
        }
    }

    fun stepFolderMinimum(delta: Int) {
        _state.update { current ->
            current.withFolderOptions(current.folderOptions.withMinimumStepped(delta))
        }
    }

    fun toggleFolderReadInPlace() {
        _state.update { current ->
            val options = current.folderOptions
            current.withFolderOptions(options.copy(readInPlace = !options.readInPlace))
        }
    }

    fun setFolderGroups(groupsFromSubfolders: Boolean) {
        _state.update { current ->
            current.withFolderOptions(
                current.folderOptions.copy(groupsFromSubfolders = groupsFromSubfolders),
            )
        }
    }

    /** Reads the chosen tree, asks about duplicates, then imports its matching files (FR-002). */
    fun startFolderImport(treeUri: Uri, accessKept: Boolean) {
        val options = _state.value.folderOptions
        val lease = workLock.tryBegin(LibraryWorkKind.IMPORT) ?: return
        val runId = ++folderRunId
        val treeText = treeUri.toString()
        synchronized(folderPermissionLock) {
            activeFolderRuns[runId] = treeText
            if (accessKept) trackedFolderPermissions += treeText
            folderPermissionEpoch++
        }
        folderJob?.cancel()
        val job = viewModelScope.launch {
            var failures: List<ImportFailureItem> = emptyList()
            var ungrouped: List<UngroupedItem> = emptyList()
            var skipped: List<FolderSkippedFile> = emptyList()
            var cancelled = false
            try {
                if (folderRunId == runId) _state.update { it.folderImportStarted() }
                importQueue.withLock {
                    try {
                        if (options.readInPlace && !accessKept) {
                            throw ImportProblemException(ImportFailure.PermissionDenied)
                        }
                        val scan = importer.scanFolder(treeUri)
                        ensureActive()
                        failures = scan.unreadable
                        val plan = planFolderImport(scan.entries, options)
                        skipped = plan.skipped
                        if (plan.files.isNotEmpty()) {
                            val duplicates = try {
                                importer.findFolderDuplicates(plan.files, options.readInPlace)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                throw ImportProblemException(ImportFailure.DuplicateCheckFailed)
                            }
                            ensureActive()
                            var remaining = plan.files
                            var updates: Map<Int, Long> = emptyMap()
                            if (duplicates.isNotEmpty()) {
                                when (awaitFolderDuplicateChoice(duplicates)) {
                                    DuplicateChoice.SKIP -> {
                                        val skipIndexes = duplicates.map { it.pickedIndex }.toSet()
                                        remaining = remaining.filterIndexed { index, _ -> index !in skipIndexes }
                                    }
                                    DuplicateChoice.UPDATE -> {
                                        updates = duplicates.associate { it.pickedIndex to it.existingId }
                                    }
                                }
                                ensureActive()
                            }
                            if (remaining.isNotEmpty()) {
                                if (folderRunId == runId) {
                                    _state.update { it.folderImporting(remaining.size) }
                                }
                                val runFailures = ArrayList(failures)
                                val runUngrouped = ArrayList<UngroupedItem>()
                                ungrouped = runUngrouped
                                val repeats = RepeatTracker(remaining.map { it.entry.sizeBytes })
                                failures = runFailures
                                for ((index, file) in remaining.withIndex()) {
                                    ensureActive()
                                    if (folderRunId == runId) {
                                        _state.update {
                                            it.folderProgressAt(index, remaining.size, file.entry.displayName)
                                        }
                                    }
                                    try {
                                        when (val result = importer.importFolderFile(file, updates[index], options, repeats)) {
                                            is FolderFileImportResult.Imported ->
                                                result.ungroupedFrom?.let { groupName ->
                                                    runUngrouped += UngroupedItem(file.entry.displayName, groupName)
                                                }
                                            is FolderFileImportResult.TooSmall ->
                                                skipped = skipped + result.skipped
                                        }
                                    } catch (error: CancellationException) {
                                        throw error
                                    } catch (error: Throwable) {
                                        runFailures += ImportFailureItem(
                                            file.entry.displayName,
                                            failureFor(error),
                                        )
                                    }
                                }
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        failures = failures + ImportFailureItem(folderLabel(treeUri), failureFor(error))
                    }
                }
            } catch (_: CancellationException) {
                cancelled = true
                // Cancel stops the rest of the folder; items already added stay in the library.
            } finally {
                synchronized(folderPermissionLock) {
                    if (activeFolderRuns.remove(runId) != null) folderPermissionEpoch++
                }
                if (folderRunId == runId) {
                    val report = finishedFolderSkippedReport(
                        cancelled = cancelled,
                        skipped = skipped,
                        minimumBytes = options.minimumBytes,
                    )
                    _state.update { it.folderImportFinished(failures, report, ungrouped) }
                    folderJob = null
                    releaseUnusedFolderPermissions()
                }
            }
        }
        folderJob = job
        job.invokeOnCompletion { lease.release() }
    }

    /** Stops reading or importing the rest of the current folder (FR-002). */
    fun cancelFolderImport() {
        val job = folderJob ?: return
        job.cancel()
        _state.update { it.folderProgressStopped() }
    }

    fun dismissSkipped() {
        _state.update { it.dismissSkipped() }
    }

    /**
     * Releases persisted folder-tree permissions once no library item reads from that tree (T-110).
     * Only permissions Kouhi holds are considered, trees used by a running folder import are left
     * alone, and failures never disturb the library action that triggered the check.
     */
    private suspend fun releaseUnusedFolderPermissions() {
        withContext(NonCancellable + Dispatchers.IO) {
            try {
                // Retries when a folder import starts or finishes while the item list is being read,
                // so a tree that is in flight or just gained an item is never released.
                repeat(3) {
                    val persisted = try {
                        appContext.contentResolver.persistedUriPermissions
                            .filter { it.isReadPermission }
                            .map { it.uri.toString() }
                    } catch (_: Exception) {
                        emptyList()
                    }
                    val (tracked, active, epoch) = synchronized(folderPermissionLock) {
                        Triple(
                            trackedFolderPermissions.toList(),
                            activeFolderRuns.values.toList(),
                            folderPermissionEpoch,
                        )
                    }
                    val held = LinkedHashSet<String>()
                    held.addAll(tracked)
                    held.addAll(persisted)
                    if (held.isEmpty()) return@withContext
                    val candidates = held.mapNotNull { folderTreeOf(it) }.distinct()
                    if (candidates.isEmpty()) return@withContext
                    val remaining = try {
                        itemDao.getAll().map { it.location }
                    } catch (_: Exception) {
                        return@withContext
                    }
                    var retry = false
                    synchronized(folderPermissionLock) {
                        if (folderPermissionEpoch != epoch) {
                            retry = true
                        } else {
                            val release = treePermissionsToRelease(
                                heldPermissionUris = held,
                                candidateTrees = candidates,
                                remainingItemLocations = remaining,
                                activeRunLocations = active,
                            )
                            for (raw in release) {
                                try {
                                    appContext.contentResolver.releasePersistableUriPermission(
                                        Uri.parse(raw),
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                    )
                                } catch (_: Exception) {
                                }
                                trackedFolderPermissions.remove(raw)
                            }
                            if (release.isNotEmpty()) folderPermissionEpoch++
                        }
                    }
                    if (!retry) return@withContext
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onCleared() {
        sortSubscription.close()
        super.onCleared()
    }

    private fun folderLabel(treeUri: Uri): String {
        val segment = try {
            treeUri.lastPathSegment
        } catch (_: Exception) {
            null
        }
        return segment
            ?.substringAfterLast('/')
            ?.substringAfter(':')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: treeUri.toString()
    }
}
