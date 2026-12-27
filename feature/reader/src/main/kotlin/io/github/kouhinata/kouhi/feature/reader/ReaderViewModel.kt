package io.github.kouhinata.kouhi.feature.reader

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProviders
import io.github.kouhinata.kouhi.core.reader.ReaderContent
import io.github.kouhinata.kouhi.core.reader.ReaderLoadResult
import io.github.kouhinata.kouhi.core.reader.ReaderLoader
import io.github.kouhinata.kouhi.core.reader.ReaderOpener
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The reader state: closed, opening a title, showing it, or explaining why it cannot open (T-202). */
sealed interface ReaderUiState {
    data object Closed : ReaderUiState
    data class Loading(val id: Long) : ReaderUiState
    data class Loaded(val content: ReaderContent) : ReaderUiState
    data class Missing(val id: Long) : ReaderUiState
    data class Failed(
        val id: Long,
        val failure: DocumentFailure? = null,
        val detail: String? = null,
        val fileName: String? = null,
    ) : ReaderUiState
}

/**
 * Opens one library title in the reader (FR-010, T-202) through the shared document
 * providers. It only reads the title row and its file; closing never changes library rows,
 * selection or groups.
 */
@HiltViewModel
class ReaderViewModel @Inject constructor(
    itemDao: ItemDao,
    @ApplicationContext context: Context,
) : ViewModel() {
    private val loader = ReaderLoader(
        itemDao = itemDao,
        opener = ReaderOpener { location, displayName, format ->
            DocumentProviders.open(context, location, displayName, format)
        },
        displayName = { location -> providerDisplayName(context, location) },
    )
    private val _state = MutableStateFlow<ReaderUiState>(ReaderUiState.Closed)
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    /** Opens [id]; asking again while it is loading or already shown for the same title is a no-op. */
    fun open(id: Long) {
        val current = _state.value
        if (current is ReaderUiState.Loading && current.id == id) return
        if (current is ReaderUiState.Loaded && current.content.id == id) return
        load(id)
    }

    /** Tries the same title again after a failed open. */
    fun retry() {
        val failed = _state.value as? ReaderUiState.Failed ?: return
        load(failed.id)
    }

    /** Closes the reader and cancels any open still running; nothing in the library changes. */
    fun close() {
        loadJob?.cancel()
        loadJob = null
        _state.value = ReaderUiState.Closed
    }

    private fun load(id: Long) {
        loadJob?.cancel()
        _state.value = ReaderUiState.Loading(id)
        loadJob = viewModelScope.launch {
            val result = loader.load(id)
            if ((_state.value as? ReaderUiState.Loading)?.id != id) return@launch
            _state.value = when (result) {
                is ReaderLoadResult.Loaded -> ReaderUiState.Loaded(result.content)
                ReaderLoadResult.Missing -> ReaderUiState.Missing(id)
                is ReaderLoadResult.Failed -> ReaderUiState.Failed(
                    id = id,
                    failure = result.failure,
                    detail = result.detail,
                    fileName = result.fileName,
                )
            }
        }
    }
}

/** Reads the provider's display name for an opaque document id; failures fall back to the title (F-07). */
private fun providerDisplayName(context: Context, location: String): String? = try {
    val uri = Uri.parse(location)
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column)) {
            cursor.getString(column)?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
    }
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    null
}
