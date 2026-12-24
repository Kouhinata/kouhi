package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.documents.importing.DetectedFormat
import io.github.kouhinata.kouhi.core.documents.importing.ImportFailure
import io.github.kouhinata.kouhi.core.documents.importing.ImportOutcome
import java.util.Locale

/** The three kinds the canonical schema stores in `item.type`. */
enum class LibraryKind {
    BOOK,
    COMIC,
    VIDEO;

    companion object {
        fun fromType(type: String?): LibraryKind = when (type) {
            "comic" -> COMIC
            "video" -> VIDEO
            else -> BOOK
        }
    }
}

/** One row of the library list: title, optional author and cover, kind and format. */
data class LibraryItemUi(
    val id: Long,
    val title: String,
    val author: String?,
    val kind: LibraryKind,
    val format: String,
    val coverPath: String?,
)

fun ItemEntity.toLibraryItem(): LibraryItemUi = LibraryItemUi(
    id = id,
    title = title,
    author = author?.trim()?.takeIf { it.isNotEmpty() },
    kind = LibraryKind.fromType(type),
    format = format?.trim()?.uppercase(Locale.ROOT).orEmpty(),
    coverPath = coverPath?.takeIf { it.isNotBlank() },
)

/** A picked file that was left out of the library, kept with its plain reason until dismissed. */
data class ImportFailureItem(
    val fileName: String,
    val failure: ImportFailure,
)

/** A picked file that has the same bytes as an item already in the library. */
data class DuplicateImportItem(
    val pickedIndex: Int,
    val fileName: String,
    val existingId: Long,
    val existingTitle: String,
)

/** Number of item names shown in a notice before the rest are summarised by count. */
const val NOTICE_LINE_LIMIT = 3

/** The first lines of a notice plus how many are left out, so buttons stay reachable. */
data class NoticeSlice<T>(
    val visible: List<T>,
    val hiddenCount: Int,
)

fun <T> noticeSlice(items: List<T>, limit: Int = NOTICE_LINE_LIMIT): NoticeSlice<T> {
    val safeLimit = limit.coerceAtLeast(0)
    return NoticeSlice(
        visible = items.take(safeLimit),
        hiddenCount = (items.size - safeLimit).coerceAtLeast(0),
    )
}

/** Keeps failures in pick order; successful imports need no message. */
fun <T> failedImports(outcomes: List<ImportOutcome<T>>): List<ImportFailureItem> =
    outcomes.mapNotNull { outcome ->
        outcome.failure?.let { failure -> ImportFailureItem(outcome.displayName, failure) }
    }

/** The reason a picked file cannot be imported, when its name or type is not supported. */
fun detectedFailure(detected: DetectedFormat): ImportFailure? = when (detected) {
    is DetectedFormat.Supported -> null
    is DetectedFormat.Archive -> ImportFailure.ArchiveNotSupported(detected.displayName)
    is DetectedFormat.UnsupportedContainer -> ImportFailure.ContainerNotSupported(detected.displayName)
    is DetectedFormat.Unknown -> ImportFailure.UnsupportedFormat(detected.extension)
}

/** Everything the Library screen shows (FR-001). */
data class LibraryUiState(
    val items: List<LibraryItemUi> = emptyList(),
    val isImporting: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val failures: List<ImportFailureItem> = emptyList(),
    val duplicates: List<DuplicateImportItem> = emptyList(),
    val showAddSheet: Boolean = false,
) {
    fun withItems(items: List<LibraryItemUi>): LibraryUiState = copy(items = items)

    fun showDuplicates(duplicates: List<DuplicateImportItem>): LibraryUiState =
        copy(duplicates = duplicates, showAddSheet = false)

    fun clearDuplicates(): LibraryUiState = copy(duplicates = emptyList())

    fun importStarted(total: Int): LibraryUiState =
        copy(
            isImporting = true,
            progressDone = 0,
            progressTotal = total,
            failures = emptyList(),
            duplicates = emptyList(),
        )

    fun withProgress(done: Int, total: Int): LibraryUiState =
        copy(progressDone = done, progressTotal = total)

    fun importFinished(failures: List<ImportFailureItem>): LibraryUiState =
        copy(isImporting = false, progressDone = 0, progressTotal = 0, failures = failures)

    fun dismissFailures(): LibraryUiState = copy(failures = emptyList())

    fun openAddSheet(): LibraryUiState = copy(showAddSheet = true)

    fun closeAddSheet(): LibraryUiState = copy(showAddSheet = false)
}
