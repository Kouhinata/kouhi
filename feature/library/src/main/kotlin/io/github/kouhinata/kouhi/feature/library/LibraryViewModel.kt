package io.github.kouhinata.kouhi.feature.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.kouhinata.kouhi.core.database.GroupDao
import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.database.OrganisationDao
import io.github.kouhinata.kouhi.core.documents.importing.ImportFailure
import io.github.kouhinata.kouhi.core.documents.importing.ImportProblemException
import io.github.kouhinata.kouhi.core.documents.importing.RepeatTracker
import io.github.kouhinata.kouhi.core.documents.importing.failureFor
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the user chose when picked files match items already in the library. */
private enum class DuplicateChoice { SKIP, UPDATE }

/** Holds the library list, import progress, failure reasons and sheets (FR-001, FR-002). */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val importer: LibraryImporter,
    itemDao: ItemDao,
    groupDao: GroupDao,
    organisationDao: OrganisationDao,
    private val sortStore: LibrarySortStore,
) : ViewModel() {
    private val _state = MutableStateFlow(LibraryUiState(sort = sortStore.load()))
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()
    private val importQueue = Mutex()
    private var pendingDuplicateChoice: CompletableDeferred<DuplicateChoice>? = null
    private var folderJob: Job? = null
    private var folderRunId = 0

    init {
        viewModelScope.launch {
            combine(
                itemDao.observeAll(),
                groupDao.observeItemGroups(),
                organisationDao.observeItemStatuses(),
                organisationDao.observeItemTags(),
                organisationDao.observeProgress(),
            ) { items, groups, statuses, tags, progress ->
                LibraryListData(
                    items = libraryItemsWithGroups(items, groups, statuses, tags, progress),
                    groups = libraryGroupSummaries(groups, items),
                )
            }.collect { data ->
                _state.update { current -> current.withLibrary(data.items, data.groups) }
            }
        }
    }

    private data class LibraryListData(
        val items: List<LibraryItemUi>,
        val groups: List<LibraryGroupUi>,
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

    /** Imports while the queue runs one batch at a time, so a second pick waits instead of clobbering. */
    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            importQueue.withLock {
                val duplicates = try {
                    importer.findDuplicates(uris)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Without the check a second row could be made, so nothing is added.
                    val failed = importer.displayNames(uris)
                        .map { ImportFailureItem(it, ImportFailure.DuplicateCheckFailed) }
                    _state.update { it.importFinished(failed) }
                    return@withLock
                }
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

    /** Opens the clean Pasted text sheet from the Add sheet (FR-003). */
    fun openPasteSheet() {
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
        viewModelScope.launch {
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
        val runId = ++folderRunId
        folderJob?.cancel()
        folderJob = viewModelScope.launch {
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
                                importer.findFolderDuplicates(plan.files)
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
                if (folderRunId == runId) {
                    val report = finishedFolderSkippedReport(
                        cancelled = cancelled,
                        skipped = skipped,
                        minimumBytes = options.minimumBytes,
                    )
                    _state.update { it.folderImportFinished(failures, report, ungrouped) }
                    folderJob = null
                }
            }
        }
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
