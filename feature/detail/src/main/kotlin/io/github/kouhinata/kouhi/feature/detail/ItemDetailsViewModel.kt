package io.github.kouhinata.kouhi.feature.detail

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.documents.importing.IMPORTS_DIR
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The Title details sheet state: closed, reading, showing one title or explaining a failure. */
sealed interface ItemDetailsUiState {
    data object Closed : ItemDetailsUiState
    data class Loading(val id: Long) : ItemDetailsUiState
    data class Loaded(val details: ItemDetailsUi) : ItemDetailsUiState
    data class Error(
        val id: Long,
        val detail: String? = null,
        val missing: Boolean = false,
    ) : ItemDetailsUiState
}

/**
 * Reads one title's stored details for the sheet (FR-006, T-108). It only reads through
 * [ItemDao]; opening or closing details never changes library rows, selection or groups.
 */
@HiltViewModel
class ItemDetailsViewModel @Inject constructor(
    itemDao: ItemDao,
    @ApplicationContext context: Context,
) : ViewModel() {
    private val reader = ItemDetailsReader(
        itemDao = itemDao,
        importsDirectory = File(context.filesDir, IMPORTS_DIR),
        displayName = { location -> providerDisplayName(context, location) },
    )
    private val _state = MutableStateFlow<ItemDetailsUiState>(ItemDetailsUiState.Closed)
    val state: StateFlow<ItemDetailsUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    /** Opens details for [id]; asking again while it is loading or shown for the same title is a no-op. */
    fun open(id: Long) {
        val current = _state.value
        if (current is ItemDetailsUiState.Loading && current.id == id) return
        if (current is ItemDetailsUiState.Loaded && current.details.id == id) return
        load(id)
    }

    /** Tries the same title again after a failed read. */
    fun retry() {
        val error = _state.value as? ItemDetailsUiState.Error ?: return
        load(error.id)
    }

    /** Closes the sheet and cancels any read still running; nothing in the library changes. */
    fun close() {
        loadJob?.cancel()
        loadJob = null
        _state.value = ItemDetailsUiState.Closed
    }

    private fun load(id: Long) {
        loadJob?.cancel()
        _state.value = ItemDetailsUiState.Loading(id)
        loadJob = viewModelScope.launch {
            val result = reader.load(id)
            if ((_state.value as? ItemDetailsUiState.Loading)?.id != id) return@launch
            _state.value = when (result) {
                is ItemDetailsReadResult.Found -> ItemDetailsUiState.Loaded(result.details)
                ItemDetailsReadResult.Missing -> ItemDetailsUiState.Error(id = id, missing = true)
                is ItemDetailsReadResult.Failed -> ItemDetailsUiState.Error(id = id, detail = result.detail)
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
