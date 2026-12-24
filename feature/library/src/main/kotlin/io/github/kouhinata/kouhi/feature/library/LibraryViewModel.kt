package io.github.kouhinata.kouhi.feature.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the user chose when picked files match items already in the library. */
private enum class DuplicateChoice { SKIP, UPDATE }

/** Holds the library list, import progress, failure reasons and Add sheet state (FR-001). */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val importer: LibraryImporter,
    itemDao: ItemDao,
) : ViewModel() {
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()
    private val importQueue = Mutex()
    private var pendingDuplicateChoice: CompletableDeferred<DuplicateChoice>? = null

    init {
        viewModelScope.launch {
            itemDao.observeAll().collect { items ->
                _state.update { current ->
                    current.withItems(items.map(ItemEntity::toLibraryItem))
                }
            }
        }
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
                    emptyList()
                }
                if (duplicates.isNotEmpty()) {
                    val decision = CompletableDeferred<DuplicateChoice>()
                    pendingDuplicateChoice = decision
                    _state.update { it.showDuplicates(duplicates) }
                    val choice = try {
                        decision.await()
                    } finally {
                        pendingDuplicateChoice = null
                    }
                    _state.update { it.clearDuplicates() }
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

    fun openAddSheet() {
        _state.update { it.openAddSheet() }
    }

    fun closeAddSheet() {
        _state.update { it.closeAddSheet() }
    }
}
