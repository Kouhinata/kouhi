package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.ItemGroupName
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

/** One row of the library list: title, optional author, group and cover, kind and format. */
data class LibraryItemUi(
    val id: Long,
    val title: String,
    val author: String?,
    val kind: LibraryKind,
    val format: String,
    val coverPath: String?,
    val groupName: String? = null,
)

fun ItemEntity.toLibraryItem(groupName: String? = null): LibraryItemUi = LibraryItemUi(
    id = id,
    title = title,
    author = author?.trim()?.takeIf { it.isNotEmpty() },
    kind = LibraryKind.fromType(type),
    format = format?.trim()?.uppercase(Locale.ROOT).orEmpty(),
    coverPath = coverPath?.takeIf { it.isNotBlank() },
    groupName = groupName?.trim()?.takeIf { it.isNotEmpty() },
)

/** Attaches each item's first group name to its library row (FR-002). */
fun libraryItemsWithGroups(items: List<ItemEntity>, groups: List<ItemGroupName>): List<LibraryItemUi> {
    if (items.isEmpty()) return emptyList()
    val nameByItem = HashMap<Long, String>()
    for (group in groups) {
        val name = group.name.trim()
        if (name.isNotEmpty() && !nameByItem.containsKey(group.itemId)) {
            nameByItem[group.itemId] = name
        }
    }
    return items.map { item -> item.toLibraryItem(nameByItem[item.id]) }
}

/** A picked file that was left out of the library, kept with its plain reason until dismissed. */
data class ImportFailureItem(
    val fileName: String,
    val failure: ImportFailure,
)

/** A file that was added to the library but could not be put in its folder group (FR-002, K-09). */
data class UngroupedItem(
    val fileName: String,
    val groupName: String,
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

/** What the Importing folder sheet shows while reading the folder or importing its files (FR-002). */
data class FolderProgressUi(
    val reading: Boolean = true,
    val done: Int = 0,
    val total: Int = 0,
    val currentFile: String? = null,
) {
    /** Progress percentage while importing; null while the folder is still being read. */
    val percent: Int?
        get() = if (!reading && total > 0) {
            ((done.toLong() * 100L) / total.toLong()).toInt().coerceIn(0, 100)
        } else {
            null
        }
}

/** Everything the Library screen and its sheets show (FR-001, FR-002). */
data class LibraryUiState(
    val items: List<LibraryItemUi> = emptyList(),
    val isImporting: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val failures: List<ImportFailureItem> = emptyList(),
    val ungrouped: List<UngroupedItem> = emptyList(),
    val duplicates: List<DuplicateImportItem> = emptyList(),
    val showAddSheet: Boolean = false,
    val showFolderOptions: Boolean = false,
    val folderOptions: FolderImportOptions = FolderImportOptions(),
    val folderProgress: FolderProgressUi? = null,
    val skippedReport: FolderSkippedReport? = null,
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
            ungrouped = emptyList(),
            duplicates = emptyList(),
            skippedReport = null,
        )

    fun withProgress(done: Int, total: Int): LibraryUiState =
        copy(progressDone = done, progressTotal = total)

    fun importFinished(failures: List<ImportFailureItem>): LibraryUiState =
        copy(isImporting = false, progressDone = 0, progressTotal = 0, failures = failures)

    fun dismissFailures(): LibraryUiState = copy(failures = emptyList())

    fun dismissUngrouped(): LibraryUiState = copy(ungrouped = emptyList())

    fun openAddSheet(): LibraryUiState = copy(showAddSheet = true)

    fun closeAddSheet(): LibraryUiState = copy(showAddSheet = false)

    /** Opens the Import folder sheet with the approved defaults and closes the Add sheet. */
    fun openFolderOptions(): LibraryUiState = copy(
        showAddSheet = false,
        showFolderOptions = true,
        folderOptions = FolderImportOptions(),
    )

    fun closeFolderOptions(): LibraryUiState = copy(showFolderOptions = false)

    fun withFolderOptions(options: FolderImportOptions): LibraryUiState =
        copy(folderOptions = options)

    /** Starts reading the chosen tree: progress sheet in its indeterminate reading state. */
    fun folderImportStarted(): LibraryUiState = copy(
        showAddSheet = false,
        showFolderOptions = false,
        failures = emptyList(),
        ungrouped = emptyList(),
        duplicates = emptyList(),
        skippedReport = null,
        folderProgress = FolderProgressUi(reading = true),
    )

    /** Hides the folder progress while the duplicate prompt asks Skip or Update. */
    fun showFolderDuplicates(duplicates: List<DuplicateImportItem>): LibraryUiState =
        copy(folderProgress = null, duplicates = duplicates)

    /** Takes the progress sheet away at once when Cancel is tapped. */
    fun folderProgressStopped(): LibraryUiState = copy(folderProgress = null)

    /** Shows determinate progress for the files that will be imported. */
    fun folderImporting(total: Int): LibraryUiState =
        copy(
            duplicates = emptyList(),
            folderProgress = FolderProgressUi(reading = false, done = 0, total = total),
        )

    fun folderProgressAt(done: Int, total: Int, currentFile: String?): LibraryUiState =
        copy(
            folderProgress = FolderProgressUi(
                reading = false,
                done = done.coerceAtMost(total),
                total = total,
                currentFile = currentFile,
            ),
        )

    fun folderImportFinished(
        failures: List<ImportFailureItem>,
        skipped: FolderSkippedReport?,
        ungrouped: List<UngroupedItem> = emptyList(),
    ): LibraryUiState = copy(
        folderProgress = null,
        failures = failures,
        ungrouped = ungrouped,
        skippedReport = skipped,
        duplicates = emptyList(),
    )

    fun dismissSkipped(): LibraryUiState = copy(skippedReport = null)
}
