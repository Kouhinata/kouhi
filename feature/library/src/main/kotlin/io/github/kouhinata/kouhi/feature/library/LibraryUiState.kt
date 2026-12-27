package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.ItemGroupName
import io.github.kouhinata.kouhi.core.database.ItemProgress
import io.github.kouhinata.kouhi.core.database.ItemStatusName
import io.github.kouhinata.kouhi.core.database.ItemTagName
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.documents.importing.DetectedFormat
import io.github.kouhinata.kouhi.core.documents.importing.ImportFailure
import io.github.kouhinata.kouhi.core.documents.importing.ImportOutcome
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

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

/** The orders the Library list can be sorted in; the default keeps the DAO newest-first order (T-106). */
enum class LibrarySort(val storedValue: String) {
    RECENTLY_ADDED("recently_added"),
    TITLE_ASC("title_asc"),
    TITLE_DESC("title_desc"),
    AUTHOR_ASC("author_asc"),
    ;

    companion object {
        /** Reads the remembered order; a missing or unknown value falls back to Recently added (T-106). */
        fun fromStored(value: String?): LibrarySort =
            entries.firstOrNull { it.storedValue == value } ?: RECENTLY_ADDED
    }
}

/** One chosen kind, status and tag; the three narrow together with search and group (T-106). */
data class LibraryFilter(
    val kind: LibraryKind? = null,
    val status: String? = null,
    val tag: String? = null,
) {
    /** How many of the three filter categories are on, shown as the Filter button badge (0..3). */
    val activeCount: Int
        get() = (if (kind != null) 1 else 0) +
            (if (status != null) 1 else 0) +
            (if (tag != null) 1 else 0)

    val isActive: Boolean get() = activeCount > 0
}

/** Which no-results explanation the list shows when search and/or filters match nothing (T-106). */
enum class LibraryNoResults {
    SEARCH,
    FILTERS,
    SEARCH_AND_FILTERS,
}

/** One row of the library list: title, optional author, group, status, tags, progress, kind and format. */
data class LibraryItemUi(
    val id: Long,
    val title: String,
    val author: String?,
    val kind: LibraryKind,
    val format: String,
    val coverPath: String?,
    val groupName: String? = null,
    val groupIds: Set<Long> = emptySet(),
    val statusName: String? = null,
    val tags: List<String> = emptyList(),
    val progressPercent: Int? = null,
)

/** One group chip in the Library group strip with the number of titles in that group (T-105). */
data class LibraryGroupUi(
    val id: Long,
    val name: String,
    val itemCount: Int,
)

fun ItemEntity.toLibraryItem(
    groupName: String? = null,
    groupIds: Set<Long> = emptySet(),
    statusName: String? = null,
    tags: List<String> = emptyList(),
    progressPercent: Int? = null,
): LibraryItemUi = LibraryItemUi(
    id = id,
    title = title,
    author = author?.trim()?.takeIf { it.isNotEmpty() },
    kind = LibraryKind.fromType(type),
    format = format?.trim()?.uppercase(Locale.ROOT).orEmpty(),
    coverPath = coverPath?.takeIf { it.isNotBlank() },
    groupName = groupName?.trim()?.takeIf { it.isNotEmpty() },
    groupIds = groupIds,
    statusName = statusName?.trim()?.takeIf { it.isNotEmpty() },
    tags = tags.map { it.trim() }.filter { it.isNotEmpty() },
    progressPercent = progressPercent?.coerceIn(0, 100),
)

/** Turns a stored 0..1 progress fraction into a whole percent, or null when it is not known. */
internal fun progressPercentOf(percent: Double?): Int? {
    if (percent == null || !percent.isFinite()) return null
    return (percent.coerceIn(0.0, 1.0) * 100.0).roundToInt().coerceIn(0, 100)
}

/**
 * Folds case and accents for search and sort keys only (T-106).
 * Stored and shown text is never changed: "Benítez" and "Benitez" fold to the same key
 * so typing either one finds the title. Marks are removed only after a Latin base
 * letter; Japanese dakuten and other non-Latin marks stay, so "はは" never matches "ばば" (T-111).
 */
internal fun librarySearchKey(text: String): String {
    val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
    val folded = StringBuilder(decomposed.length)
    var lastBase = 0
    var index = 0
    while (index < decomposed.length) {
        val codePoint = decomposed.codePointAt(index)
        val isMark = Character.getType(codePoint) == Character.NON_SPACING_MARK.toInt()
        if (!isMark || lastBase == 0 || !isLatinLetter(lastBase)) {
            folded.appendCodePoint(codePoint)
        }
        if (!isMark) lastBase = codePoint
        index += Character.charCount(codePoint)
    }
    return folded.toString().lowercase(Locale.ROOT)
}

private fun isLatinLetter(codePoint: Int): Boolean =
    Character.isLetter(codePoint) && Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.LATIN

/** True when the trimmed query appears in the title or author, ignoring case and accents (FR-005, T-106). */
internal fun libraryItemMatchesQuery(item: LibraryItemUi, query: String): Boolean {
    val needle = librarySearchKey(query.trim())
    if (needle.isEmpty()) return true
    if (librarySearchKey(item.title).contains(needle)) return true
    return item.author?.let { librarySearchKey(it).contains(needle) } == true
}

private fun compareTitles(a: LibraryItemUi, b: LibraryItemUi): Int =
    librarySearchKey(a.title).compareTo(librarySearchKey(b.title))

private val titleComparator = Comparator<LibraryItemUi> { a, b -> compareTitles(a, b) }

private val authorComparator = Comparator<LibraryItemUi> { a, b ->
    val authorA = a.author?.trim().orEmpty()
    val authorB = b.author?.trim().orEmpty()
    when {
        authorA.isEmpty() && authorB.isEmpty() -> compareTitles(a, b)
        authorA.isEmpty() -> 1
        authorB.isEmpty() -> -1
        else -> {
            val byAuthor = librarySearchKey(authorA).compareTo(librarySearchKey(authorB))
            if (byAuthor != 0) byAuthor else compareTitles(a, b)
        }
    }
}

private val optionNameComparator = Comparator<String> { a, b ->
    val byKey = librarySearchKey(a).compareTo(librarySearchKey(b))
    if (byKey != 0) byKey else a.compareTo(b)
}

/**
 * Orders rows for the chosen sort: Recently added leaves the incoming order alone,
 * titles ignore case and accents, unknown authors come last and ties go by title (T-106).
 */
internal fun sortedLibraryItems(items: List<LibraryItemUi>, sort: LibrarySort): List<LibraryItemUi> = when (sort) {
    LibrarySort.RECENTLY_ADDED -> items
    LibrarySort.TITLE_ASC -> items.sortedWith(titleComparator)
    LibrarySort.TITLE_DESC -> items.sortedWith(titleComparator.reversed())
    LibrarySort.AUTHOR_ASC -> items.sortedWith(authorComparator)
}

/** Distinct status or tag names present in the library, sorted ignoring case and accents (T-106). */
internal fun sortedLibraryOptionNames(names: List<String>): List<String> =
    names.map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .sortedWith(optionNameComparator)

/**
 * Joins each item with its first group name, all its group ids, its reading status,
 * ordered tag names and progress percent for the library row (FR-002, US-02, T-105).
 */
fun libraryItemsWithGroups(
    items: List<ItemEntity>,
    groups: List<ItemGroupName>,
    statuses: List<ItemStatusName> = emptyList(),
    tags: List<ItemTagName> = emptyList(),
    progress: List<ItemProgress> = emptyList(),
): List<LibraryItemUi> {
    if (items.isEmpty()) return emptyList()
    val nameByItem = HashMap<Long, String>()
    val groupIdsByItem = HashMap<Long, MutableSet<Long>>()
    for (group in groups) {
        val name = group.name.trim()
        if (name.isEmpty()) continue
        if (!nameByItem.containsKey(group.itemId)) {
            nameByItem[group.itemId] = name
        }
        groupIdsByItem.getOrPut(group.itemId) { LinkedHashSet() }.add(group.groupId)
    }
    val statusByItem = HashMap<Long, String>()
    for (status in statuses) {
        val name = status.name.trim()
        if (name.isNotEmpty() && !statusByItem.containsKey(status.itemId)) {
            statusByItem[status.itemId] = name
        }
    }
    val tagsByItem = HashMap<Long, MutableList<String>>()
    for (tag in tags) {
        val name = tag.name.trim()
        if (name.isNotEmpty()) {
            tagsByItem.getOrPut(tag.itemId) { ArrayList() }.add(name)
        }
    }
    val progressByItem = HashMap<Long, Int>()
    for (entry in progress) {
        val percent = progressPercentOf(entry.percent) ?: continue
        if (!progressByItem.containsKey(entry.itemId)) {
            progressByItem[entry.itemId] = percent
        }
    }
    return items.map { item ->
        item.toLibraryItem(
            groupName = nameByItem[item.id],
            groupIds = groupIdsByItem[item.id]?.toSet().orEmpty(),
            statusName = statusByItem[item.id],
            tags = tagsByItem[item.id].orEmpty(),
            progressPercent = progressByItem[item.id],
        )
    }
}

/** Summarises the library groups that hold at least one item, in their group order (T-105). */
fun libraryGroupSummaries(
    groups: List<ItemGroupName>,
    items: List<ItemEntity>,
): List<LibraryGroupUi> {
    if (groups.isEmpty() || items.isEmpty()) return emptyList()
    val itemIds = items.mapTo(HashSet()) { it.id }
    val order = ArrayList<Long>()
    val names = HashMap<Long, String>()
    val members = HashMap<Long, MutableSet<Long>>()
    for (group in groups) {
        val name = group.name.trim()
        if (name.isEmpty()) continue
        val membersOfGroup = members.getOrPut(group.groupId) {
            order += group.groupId
            LinkedHashSet()
        }
        if (group.itemId in itemIds) {
            membersOfGroup.add(group.itemId)
        }
        if (!names.containsKey(group.groupId)) {
            names[group.groupId] = name
        }
    }
    return order.mapNotNull { groupId ->
        val count = members[groupId]?.size ?: 0
        if (count == 0) {
            null
        } else {
            LibraryGroupUi(groupId, names.getValue(groupId), count)
        }
    }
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

/** Why the Paste button could not insert clipboard text (FR-003). */
enum class PasteClipboardProblem {
    EMPTY,
    UNREADABLE,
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
    val groups: List<LibraryGroupUi> = emptyList(),
    val selectedGroupId: Long? = null,
    val searchQuery: String = "",
    val sort: LibrarySort = LibrarySort.RECENTLY_ADDED,
    val filter: LibraryFilter = LibraryFilter(),
    val showSortSheet: Boolean = false,
    val showFilterSheet: Boolean = false,
    val isImporting: Boolean = false,
    val isCheckingDuplicates: Boolean = false,
    val backupRunning: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val failures: List<ImportFailureItem> = emptyList(),
    val ungrouped: List<UngroupedItem> = emptyList(),
    val duplicates: List<DuplicateImportItem> = emptyList(),
    val showAddSheet: Boolean = false,
    val showPasteSheet: Boolean = false,
    val pasteTitle: String = "",
    val pasteText: String = "",
    val pasteDiscardOpen: Boolean = false,
    val pasteImporting: Boolean = false,
    val pasteClipboardProblem: PasteClipboardProblem? = null,
    val showFolderOptions: Boolean = false,
    val folderOptions: FolderImportOptions = FolderImportOptions(),
    val folderProgress: FolderProgressUi? = null,
    val skippedReport: FolderSkippedReport? = null,
    val allGroups: List<SelectOptionUi> = emptyList(),
    val allStatuses: List<SelectOptionUi> = emptyList(),
    val allTags: List<SelectOptionUi> = emptyList(),
    val selectMode: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val organise: SelectOrganiseState? = null,
    val deleteConfirm: DeleteConfirmState? = null,
    val selectNotice: SelectNotice? = null,
    val shareFailure: ShareFailure? = null,
    val manageOpen: Boolean = false,
    val manageTab: ManageTab = ManageTab.GROUPS,
    val renameForm: RenameFormState? = null,
    val manageDelete: ManageDeleteState? = null,
    val manageNotice: ManageNotice? = null,
) {
    /** Import text stays disabled while the text holds nothing but whitespace (FR-003). */
    val pasteImportEnabled: Boolean get() = pasteCanImport(pasteText)

    /** Any character in Title or Text means closing asks before dropping the draft. */
    val pasteDraftPresent: Boolean get() = pasteHasDraft(pasteTitle, pasteText)

    /** Whitespace-only search text does not count as an active search for matching or no-results copy. */
    val hasActiveSearch: Boolean get() = searchQuery.isNotBlank()

    /** Status names present in the library, sorted ignoring case and accents (T-106). */
    val statusOptions: List<String>
        get() = sortedLibraryOptionNames(items.mapNotNull { it.statusName })

    /** Tag names present in the library, sorted ignoring case and accents (T-106). */
    val tagOptions: List<String>
        get() = sortedLibraryOptionNames(items.flatMap { it.tags })

    /** True while the chosen sort is something other than Recently added; the masthead Sort button stays lit. */
    val isCustomSort: Boolean get() = sort != LibrarySort.RECENTLY_ADDED

    /** Select mode lists the rows the normal Library would show right now (T-107). */
    val selectableItems: List<LibraryItemUi> get() = visibleItems

    /** How many existing items are selected; ids pruned on refresh never count (T-107). */
    val selectedCount: Int get() = items.count { it.id in selectedIds }

    /** The selected items in library order, used by Share and action counts (T-107). */
    val selectedItems: List<LibraryItemUi> get() = items.filter { it.id in selectedIds }

    /** Share body for the current selection, or null when nothing is selected (T-107). */
    val selectedShareText: String? get() = shareTitlesText(selectedItems.map { it.title })

    /** Select all is available until every visible row is already picked (T-107). */
    val canSelectAll: Boolean
        get() = selectMode && selectableItems.isNotEmpty() && selectableItems.any { it.id !in selectedIds }

    /** Clear is available only while at least one row is picked (T-107). */
    val canClearSelection: Boolean get() = selectMode && selectedIds.isNotEmpty()

    /** True while search, a group or filters narrow the rows Select mode can pick (T-107). */
    val selectFiltered: Boolean
        get() = selectMode && (selectedGroupId != null || hasActiveSearch || filter.isActive)

    /** Action buttons work only with a selection and while no sheet action is in flight (T-107). */
    val canActOnSelection: Boolean
        get() = selectMode &&
            selectedCount > 0 &&
            organise?.saving != true &&
            deleteConfirm?.deleting != true

    /** Options listed by the open organisation sheet for its kind and mode (T-107, T-110). */
    val organiseOptions: List<SelectOptionUi>
        get() {
            val sheet = organise ?: return emptyList()
            if (sheet.remove) {
                return if (sheet.kind == SelectOrganiseKind.TAG) {
                    removableTags(allTags, selectedItems)
                } else {
                    emptyList()
                }
            }
            return when (sheet.kind) {
                SelectOrganiseKind.GROUP -> allGroups
                SelectOrganiseKind.TAG -> allTags
                SelectOrganiseKind.STATUS -> allStatuses
            }
        }

    /** The trimmed new name typed in the organisation sheet, empty when none (T-107). */
    val organiseTypedName: String
        get() = organiseNameInput(organise?.query.orEmpty()).trim()

    /** Live validation of the typed name, or null when blank, hidden in remove mode, or can be saved (T-107). */
    val organiseNameProblem: OrganiseNameProblem?
        get() {
            val sheet = organise ?: return null
            if (sheet.remove) return null
            val typed = organiseTypedName
            if (typed.isEmpty()) return null
            return checkOrganiseName(typed, organiseNames(sheet.kind))
        }

    /**
     * Apply works with a valid typed name or a picked existing option while titles are selected (T-107).
     * In remove mode Group and Status need no pick; Tag needs a tag present on the selection (T-110).
     */
    val organiseCanApply: Boolean
        get() {
            val sheet = organise ?: return false
            if (sheet.saving || selectedCount == 0) return false
            if (sheet.remove) {
                return when (sheet.kind) {
                    SelectOrganiseKind.GROUP, SelectOrganiseKind.STATUS -> true
                    SelectOrganiseKind.TAG -> sheet.selectedId?.let { picked ->
                        organiseOptions.any { it.id == picked }
                    } ?: false
                }
            }
            if (organiseTypedName.isNotEmpty()) return organiseNameProblem == null
            val selected = sheet.selectedId ?: return false
            return organiseOptions.any { it.id == selected }
        }

    private fun organiseNames(kind: SelectOrganiseKind): List<String> = when (kind) {
        SelectOrganiseKind.GROUP -> allGroups
        SelectOrganiseKind.TAG -> allTags
        SelectOrganiseKind.STATUS -> allStatuses
    }.map { it.name }

    /** True while any stored group, tag or status exists to rename or delete (T-112). */
    val canManageOrganisation: Boolean
        get() = allGroups.isNotEmpty() || allStatuses.isNotEmpty() || allTags.isNotEmpty()

    /** Stored values of [kind] in their stored order (T-112). */
    fun manageOptions(kind: SelectOrganiseKind): List<SelectOptionUi> = when (kind) {
        SelectOrganiseKind.GROUP -> allGroups
        SelectOrganiseKind.TAG -> allTags
        SelectOrganiseKind.STATUS -> allStatuses
    }

    /** How many stored values a Manage tab lists for its count badge (T-112). */
    fun manageTabCount(tab: ManageTab): Int = manageOptions(tab.kind).size

    /** Rows of the open Manage tab: stored value, its name and how many titles use it now (T-112). */
    val manageRows: List<ManageRowUi>
        get() = manageRowsFor(manageTab.kind, items, manageOptions(manageTab.kind))

    /** Validation of the rename draft against the same kind, leaving the item itself out (T-112). */
    val renameNameState: RenameNameState?
        get() {
            val form = renameForm ?: return null
            return checkRenameName(
                draft = form.draft,
                currentName = form.currentName,
                otherNames = manageOtherNames(manageOptions(form.kind), form.id),
            )
        }

    /** Rename can be tapped only while a valid new name is typed and nothing is in flight (T-112). */
    val renameCanSave: Boolean
        get() {
            val form = renameForm ?: return false
            return !form.saving && renameNameState?.canRename == true
        }

    /** Rows after group, search, kind/status/tag filters and the chosen sort (FR-005, T-106). */
    val visibleItems: List<LibraryItemUi>
        get() {
            val inGroup = selectedGroupId?.let { groupId -> items.filter { groupId in it.groupIds } } ?: items
            val filtered = inGroup.filter { item ->
                (filter.kind == null || item.kind == filter.kind) &&
                    (filter.status == null || item.statusName == filter.status) &&
                    (filter.tag == null || filter.tag in item.tags) &&
                    libraryItemMatchesQuery(item, searchQuery)
            }
            return sortedLibraryItems(filtered, sort)
        }

    /** Which no-results explanation the non-empty library shows, or null when rows are visible (T-106). */
    val noResults: LibraryNoResults?
        get() {
            if (items.isEmpty() || visibleItems.isNotEmpty()) return null
            val search = hasActiveSearch
            val filters = filter.isActive
            return when {
                search && filters -> LibraryNoResults.SEARCH_AND_FILTERS
                search -> LibraryNoResults.SEARCH
                filters -> LibraryNoResults.FILTERS
                else -> null
            }
        }

    /**
     * Stores the refreshed rows and groups; a selected group, status or tag that no longer
     * exists in the library clears so staleness never hides rows (T-105, T-106).
     */
    fun withLibrary(
        items: List<LibraryItemUi>,
        groups: List<LibraryGroupUi>,
        allGroups: List<SelectOptionUi> = emptyList(),
        allStatuses: List<SelectOptionUi> = emptyList(),
        allTags: List<SelectOptionUi> = emptyList(),
    ): LibraryUiState {
        if (items.isEmpty()) {
            // An empty library hides search, sort and filters, so their state resets with it (K-08, T-106).
            return copy(
                items = items,
                groups = groups,
                selectedGroupId = null,
                searchQuery = "",
                filter = LibraryFilter(),
                showSortSheet = false,
                showFilterSheet = false,
                allGroups = allGroups,
                allStatuses = allStatuses,
                allTags = allTags,
                selectMode = false,
                selectedIds = emptySet(),
                organise = null,
                deleteConfirm = null,
                selectNotice = null,
                shareFailure = null,
                // The Manage sheet stays open over an empty library so its empty tabs remain reachable (T-112).
                manageOpen = manageOpen,
                manageTab = manageTab,
                renameForm = renameForm?.takeIf { form ->
                    form.saving || allGroups.any { it.id == form.id && form.kind == SelectOrganiseKind.GROUP } ||
                        allTags.any { it.id == form.id && form.kind == SelectOrganiseKind.TAG } ||
                        allStatuses.any { it.id == form.id && form.kind == SelectOrganiseKind.STATUS }
                },
                manageDelete = manageDelete?.takeIf { target ->
                    target.deleting || allGroups.any { it.id == target.id && target.kind == SelectOrganiseKind.GROUP } ||
                        allTags.any { it.id == target.id && target.kind == SelectOrganiseKind.TAG } ||
                        allStatuses.any { it.id == target.id && target.kind == SelectOrganiseKind.STATUS }
                },
                manageNotice = manageNotice,
            )
        }
        val statusNames = sortedLibraryOptionNames(items.mapNotNull { it.statusName })
        val tagNames = sortedLibraryOptionNames(items.flatMap { it.tags })
        val existingIds = items.mapTo(HashSet()) { it.id }
        val remainingSelected = selectedIds.filterTo(LinkedHashSet()) { it in existingIds }
        val selectionPruned = remainingSelected.size != selectedIds.size
        return copy(
            items = items,
            groups = groups,
            selectedGroupId = selectedGroupId?.takeIf { selected -> groups.any { it.id == selected } },
            filter = filter.copy(
                status = filter.status?.takeIf { it in statusNames },
                tag = filter.tag?.takeIf { it in tagNames },
            ),
            allGroups = allGroups,
            allStatuses = allStatuses,
            allTags = allTags,
            selectedIds = remainingSelected,
            organise = organise?.takeIf { remainingSelected.isNotEmpty() },
            deleteConfirm = deleteConfirm?.takeIf { remainingSelected.isNotEmpty() },
            shareFailure = shareFailure.takeUnless { selectionPruned },
            // Prune against the refreshed stored values, not the old state's manageOptions (T-112).
            renameForm = renameForm?.takeIf { form ->
                when (form.kind) {
                    SelectOrganiseKind.GROUP -> allGroups.any { it.id == form.id }
                    SelectOrganiseKind.TAG -> allTags.any { it.id == form.id }
                    SelectOrganiseKind.STATUS -> allStatuses.any { it.id == form.id }
                }
            },
            manageDelete = manageDelete?.takeIf { target ->
                target.deleting || when (target.kind) {
                    SelectOrganiseKind.GROUP -> allGroups.any { it.id == target.id }
                    SelectOrganiseKind.TAG -> allTags.any { it.id == target.id }
                    SelectOrganiseKind.STATUS -> allStatuses.any { it.id == target.id }
                }
            },
        )
    }

    /** Entering Select mode starts with nothing picked and hides the normal library (T-107). */
    fun enterSelectMode(): LibraryUiState {
        if (items.isEmpty() || selectMode) return this
        return copy(
            selectMode = true,
            selectedIds = emptySet(),
            organise = null,
            deleteConfirm = null,
            selectNotice = null,
            shareFailure = null,
            showSortSheet = false,
            showFilterSheet = false,
        )
    }

    /** X, Back and an empty library leave Select mode and drop the selection (T-107). */
    fun exitSelectMode(): LibraryUiState = copy(
        selectMode = false,
        selectedIds = emptySet(),
        organise = null,
        deleteConfirm = null,
        selectNotice = null,
        shareFailure = null,
    )

    /** Tapping a visible row toggles it; rows hidden by the current view cannot be picked (T-107). */
    fun toggleSelected(id: Long): LibraryUiState {
        if (!selectMode || organise?.saving == true || deleteConfirm?.deleting == true) return this
        if (visibleItems.none { it.id == id }) return this
        val next = if (id in selectedIds) selectedIds - id else selectedIds + id
        return copy(selectedIds = next, selectNotice = null, shareFailure = null)
    }

    /** Select all picks every row the list currently shows (T-107). */
    fun selectAllVisible(): LibraryUiState {
        if (!selectMode || organise?.saving == true || deleteConfirm?.deleting == true) return this
        val all = visibleItems.mapTo(LinkedHashSet()) { it.id }
        if (all.isEmpty() || selectedIds.containsAll(all)) return this
        return copy(
            selectedIds = selectedIds + all,
            selectNotice = null,
            shareFailure = null,
        )
    }

    /** Clear empties the selection and leaves Select mode open (T-107). */
    fun clearSelection(): LibraryUiState {
        if (!selectMode || organise?.saving == true || deleteConfirm?.deleting == true) return this
        if (selectedIds.isEmpty()) return this
        return copy(selectedIds = emptySet(), selectNotice = null, shareFailure = null)
    }

    /** Clears search, group and filters from Select mode so every title can be picked; selection stays (T-107). */
    fun showAllInSelect(): LibraryUiState {
        if (!selectMode || organise?.saving == true || deleteConfirm?.deleting == true) return this
        if (selectedGroupId == null && !hasActiveSearch && !filter.isActive) return this
        return copy(
            selectedGroupId = null,
            searchQuery = "",
            filter = LibraryFilter(),
            shareFailure = null,
        )
    }

    /** Opening Group, Tag or Status needs at least one selected title (T-107). */
    fun openOrganise(kind: SelectOrganiseKind): LibraryUiState {
        if (!selectMode || selectedCount == 0 || organise?.saving == true || deleteConfirm?.deleting == true) return this
        return copy(
            organise = SelectOrganiseState(kind = kind),
            deleteConfirm = null,
            selectNotice = null,
            shareFailure = null,
        )
    }

    /** Closing the organisation sheet is ignored while a save is in flight (T-107). */
    fun closeOrganise(): LibraryUiState {
        val sheet = organise ?: return this
        if (sheet.saving) return this
        return copy(organise = null)
    }

    /** Switches the sheet between set and remove; any pick, typed name and failure clear (T-110). */
    fun withOrganiseRemove(remove: Boolean): LibraryUiState {
        val sheet = organise ?: return this
        if (sheet.saving || sheet.remove == remove) return this
        return copy(
            organise = sheet.copy(
                remove = remove,
                query = "",
                selectedId = null,
                failed = false,
                failedDetail = null,
            ),
        )
    }

    /** Typing a new name clears any picked chip and the old failure notice; hidden in remove mode (T-107, T-110). */
    fun withOrganiseQuery(query: String): LibraryUiState {
        val sheet = organise ?: return this
        if (sheet.saving || sheet.remove) return this
        return copy(
            organise = sheet.copy(
                query = organiseNameInput(query),
                selectedId = null,
                failed = false,
                failedDetail = null,
            ),
        )
    }

    /** Picking an existing option clears the new-name draft; tapping it again unpicks it (T-107, T-110). */
    fun selectOrganiseOption(id: Long): LibraryUiState {
        val sheet = organise ?: return this
        if (sheet.saving) return this
        if (organiseOptions.none { it.id == id }) return this
        if (sheet.remove) {
            return copy(
                organise = sheet.copy(
                    selectedId = if (sheet.selectedId == id) null else id,
                    query = "",
                    failed = false,
                    failedDetail = null,
                ),
            )
        }
        val wasPicked = sheet.selectedId == id && sheet.query.isEmpty()
        return copy(
            organise = sheet.copy(
                selectedId = if (wasPicked) null else id,
                query = "",
                failed = false,
                failedDetail = null,
            ),
        )
    }

    fun organiseStarted(): LibraryUiState {
        val sheet = organise ?: return this
        return copy(organise = sheet.copy(saving = true, failed = false, failedDetail = null))
    }

    fun organiseFailed(detail: String? = null): LibraryUiState {
        val sheet = organise ?: return this
        return copy(organise = sheet.copy(saving = false, failed = true, failedDetail = errorDetailOf(detail)))
    }

    fun organiseSucceeded(notice: SelectNotice): LibraryUiState =
        copy(organise = null, selectNotice = notice, shareFailure = null)

    /** Opening the delete confirmation needs a selection and clears any earlier result line (T-107). */
    fun requestDelete(): LibraryUiState {
        val count = selectedCount
        if (!selectMode || count == 0 || organise?.saving == true || deleteConfirm?.deleting == true) return this
        return copy(
            deleteConfirm = DeleteConfirmState(count = count),
            organise = null,
            selectNotice = null,
            shareFailure = null,
        )
    }

    /** Cancel and scrim are ignored while deletion is running (T-107). */
    fun cancelDelete(): LibraryUiState {
        val confirm = deleteConfirm ?: return this
        if (confirm.deleting) return this
        return copy(deleteConfirm = null)
    }

    fun deleteStarted(): LibraryUiState {
        val confirm = deleteConfirm ?: return this
        return copy(deleteConfirm = confirm.copy(deleting = true, failed = false, failedDetail = null))
    }

    fun deleteFailed(detail: String? = null): LibraryUiState {
        val confirm = deleteConfirm ?: return this
        return copy(
            deleteConfirm = confirm.copy(
                deleting = false,
                failed = true,
                failedDetail = errorDetailOf(detail),
            ),
        )
    }

    /** Deletion finished: drop the targeted ids, close the dialog and report the deleted count (T-107). */
    fun deleteSucceeded(targetedIds: Set<Long>, deletedCount: Int): LibraryUiState = copy(
        selectedIds = selectedIds - targetedIds,
        deleteConfirm = null,
        selectNotice = if (selectMode && deletedCount > 0) {
            SelectNotice(kind = SelectNoticeKind.DELETED, count = deletedCount)
        } else {
            null
        },
        shareFailure = null,
    )

    /** Clears any result line before a Share attempt and keeps the selection (T-110). */
    fun shareAttempted(): LibraryUiState =
        if (selectNotice == null && shareFailure == null) {
            this
        } else {
            copy(selectNotice = null, shareFailure = null)
        }

    /** Records why the share sheet could not open; the detail is kept only when the system gave one (T-110). */
    fun reportShareFailure(detail: String?): LibraryUiState =
        if (!selectMode) {
            this
        } else {
            copy(selectNotice = null, shareFailure = ShareFailure(shareErrorDetail(detail)))
        }

    /** Opens the Manage sheet on Groups with no notice; unavailable inside Select mode (T-112). */
    fun openManage(): LibraryUiState {
        if (selectMode || manageOpen) return this
        return copy(
            manageOpen = true,
            manageTab = ManageTab.GROUPS,
            renameForm = null,
            manageDelete = null,
            manageNotice = null,
        )
    }

    /** X, Done, Back and scrim close Manage; ignored while a rename or delete is running (T-112). */
    fun closeManage(): LibraryUiState {
        if (!manageOpen || renameForm?.saving == true || manageDelete?.deleting == true) return this
        return copy(
            manageOpen = false,
            renameForm = null,
            manageDelete = null,
            manageNotice = null,
        )
    }

    /** Switching a tab cancels an unsaved rename draft and clears the old tab's result line (T-112). */
    fun selectManageTab(tab: ManageTab): LibraryUiState {
        if (!manageOpen || renameForm?.saving == true || manageDelete?.deleting == true) return this
        if (manageTab == tab && renameForm == null) return this
        return copy(manageTab = tab, renameForm = null, manageNotice = null)
    }

    /** Opens the inline rename form prefilled with the row's current name (T-112). */
    fun startRename(row: ManageRowUi): LibraryUiState {
        if (!manageOpen || renameForm?.saving == true || manageDelete?.deleting == true) return this
        return copy(
            renameForm = RenameFormState(
                kind = manageTab.kind,
                id = row.id,
                currentName = row.name,
                draft = row.name,
            ),
            manageNotice = null,
        )
    }

    /** Typing in the rename field clears an old save failure; newlines fold to spaces (T-112). */
    fun updateRenameDraft(draft: String): LibraryUiState {
        val form = renameForm ?: return this
        if (form.saving) return this
        val folded = organiseNameInput(draft)
        if (folded == form.draft && !form.failed) return this
        return copy(
            renameForm = form.copy(draft = folded, failed = false, failedDetail = null, failedReason = null),
        )
    }

    /** Cancel, X and Back leave the Manage list as it was; ignored while saving (T-112). */
    fun cancelRename(): LibraryUiState {
        val form = renameForm ?: return this
        if (form.saving) return this
        return copy(renameForm = null)
    }

    fun renameStarted(): LibraryUiState {
        val form = renameForm ?: return this
        return copy(
            renameForm = form.copy(saving = true, failed = false, failedDetail = null, failedReason = null),
        )
    }

    fun renameFailed(detail: String? = null, reason: ManageFailureReason? = null): LibraryUiState {
        val form = renameForm ?: return this
        return copy(
            renameForm = form.copy(
                saving = false,
                failed = true,
                failedDetail = errorDetailOf(detail),
                failedReason = reason,
            ),
        )
    }

    /** Successful rename returns to the Manage list and reports the old and new names (T-112). */
    fun renameSucceeded(newName: String): LibraryUiState {
        val form = renameForm ?: return this
        return copy(
            renameForm = null,
            manageNotice = ManageNotice(kind = form.kind, name = form.currentName, renamedTo = newName),
        )
    }

    /** Opens the delete confirmation over Manage with the row's live count (T-112). */
    fun requestManageDelete(row: ManageRowUi): LibraryUiState {
        if (!manageOpen || renameForm?.saving == true || manageDelete?.deleting == true) return this
        return copy(
            manageDelete = ManageDeleteState(
                kind = manageTab.kind,
                id = row.id,
                name = row.name,
                count = row.count,
            ),
            manageNotice = null,
        )
    }

    /** Cancel, X, Back and scrim close the delete dialog; ignored while deleting (T-112). */
    fun cancelManageDelete(): LibraryUiState {
        val target = manageDelete ?: return this
        if (target.deleting) return this
        return copy(manageDelete = null)
    }

    fun manageDeleteStarted(): LibraryUiState {
        val target = manageDelete ?: return this
        return copy(
            manageDelete = target.copy(deleting = true, failed = false, failedDetail = null, failedReason = null),
        )
    }

    fun manageDeleteFailed(detail: String? = null, reason: ManageFailureReason? = null): LibraryUiState {
        val target = manageDelete ?: return this
        return copy(
            manageDelete = target.copy(
                deleting = false,
                failed = true,
                failedDetail = errorDetailOf(detail),
                failedReason = reason,
            ),
        )
    }

    /** Deleting closes the dialog and reports the stored value and how many titles it affected (T-112). */
    fun manageDeleteSucceeded(count: Int): LibraryUiState {
        val target = manageDelete ?: return this
        return copy(
            manageDelete = null,
            manageNotice = ManageNotice(kind = target.kind, name = target.name, count = count),
        )
    }

    /** All groups clears the filter; an unknown group id is ignored. */
    fun selectGroup(groupId: Long?): LibraryUiState = copy(
        selectedGroupId = groupId?.takeIf { selected -> groups.any { it.id == selected } },
    )

    /** Search text updates the list live as each character arrives (FR-005, T-106). */
    fun withSearchQuery(query: String): LibraryUiState = copy(searchQuery = query)

    /** × in the search field clears the query and leaves group, filters and sort as they are. */
    fun clearSearch(): LibraryUiState = copy(searchQuery = "")

    /** The no-results action when both search and filters are on clears both. */
    fun clearSearchAndFilters(): LibraryUiState = copy(searchQuery = "", filter = LibraryFilter())

    fun openSortSheet(): LibraryUiState = copy(showSortSheet = true, showFilterSheet = false)

    fun closeSortSheet(): LibraryUiState = copy(showSortSheet = false)

    /** Picking a sort applies it and closes the sheet (T-106). */
    fun selectSort(sort: LibrarySort): LibraryUiState = copy(sort = sort, showSortSheet = false)

    fun openFilterSheet(): LibraryUiState = copy(showFilterSheet = true, showSortSheet = false)

    fun closeFilterSheet(): LibraryUiState = copy(showFilterSheet = false)

    /** null selects All kinds; picking the active kind again clears it; filters apply live. */
    fun selectFilterKind(kind: LibraryKind?): LibraryUiState =
        copy(filter = filter.copy(kind = kind.takeUnless { it == filter.kind }))

    /** null or blank selects Any status; picking the active status again clears it; unknown values are ignored. */
    fun selectFilterStatus(status: String?): LibraryUiState {
        val value = status?.trim()?.takeIf { it.isNotEmpty() }
            ?: return copy(filter = filter.copy(status = null))
        if (value !in statusOptions) return this
        return copy(filter = filter.copy(status = value.takeUnless { it == filter.status }))
    }

    /** null or blank selects Any tag; picking the active tag again clears it; unknown values are ignored. */
    fun selectFilterTag(tag: String?): LibraryUiState {
        val value = tag?.trim()?.takeIf { it.isNotEmpty() }
            ?: return copy(filter = filter.copy(tag = null))
        if (value !in tagOptions) return this
        return copy(filter = filter.copy(tag = value.takeUnless { it == filter.tag }))
    }

    /** Clear filters resets kind, status and tag together; search and group stay put. */
    fun clearFilters(): LibraryUiState = copy(filter = LibraryFilter())

    fun showDuplicates(duplicates: List<DuplicateImportItem>): LibraryUiState =
        copy(duplicates = duplicates, showAddSheet = false)

    fun clearDuplicates(): LibraryUiState = copy(duplicates = emptyList())

    fun duplicateCheckStarted(total: Int): LibraryUiState =
        copy(
            isCheckingDuplicates = true,
            isImporting = false,
            progressDone = 0,
            progressTotal = total,
            failures = emptyList(),
            ungrouped = emptyList(),
            duplicates = emptyList(),
            skippedReport = null,
        )

    fun duplicateCheckProgress(done: Int, total: Int): LibraryUiState =
        copy(
            isCheckingDuplicates = true,
            progressDone = done,
            progressTotal = total,
        )

    fun duplicateCheckFinished(): LibraryUiState =
        copy(isCheckingDuplicates = false, progressDone = 0, progressTotal = 0)

    fun importStarted(total: Int): LibraryUiState =
        copy(
            isImporting = true,
            isCheckingDuplicates = false,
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
        copy(
            isImporting = false,
            isCheckingDuplicates = false,
            progressDone = 0,
            progressTotal = 0,
            failures = failures,
        )

    /** Reflects the shared lock so Add and Paste stay disabled with a visible reason while backup runs (F-02). */
    fun withBackupRunning(running: Boolean): LibraryUiState =
        if (backupRunning == running) this else copy(backupRunning = running)

    /** Applies a sort order changed elsewhere (such as a restore) without closing sheets or clearing search (F-04). */
    fun withStoredSort(sort: LibrarySort): LibraryUiState =
        if (this.sort == sort) this else copy(sort = sort)

    fun dismissFailures(): LibraryUiState = copy(failures = emptyList())

    fun dismissUngrouped(): LibraryUiState = copy(ungrouped = emptyList())

    fun openAddSheet(): LibraryUiState = copy(showAddSheet = true)

    fun closeAddSheet(): LibraryUiState = copy(showAddSheet = false)

    /** Opens the Pasted text sheet from the Add sheet with both fields clean (FR-003). */
    fun openPasteSheet(): LibraryUiState = copy(
        showAddSheet = false,
        showPasteSheet = true,
        pasteTitle = "",
        pasteText = "",
        pasteDiscardOpen = false,
        pasteImporting = false,
        pasteClipboardProblem = null,
        failures = emptyList(),
    )

    /** Keeps Title on one line; Text is never normalized so it saves byte-for-byte (K-04). */
    fun withPasteTitle(title: String): LibraryUiState = copy(pasteTitle = pasteTitleInput(title))

    fun withPasteText(text: String): LibraryUiState =
        copy(pasteText = text, pasteClipboardProblem = null)

    fun withPasteClipboardProblem(problem: PasteClipboardProblem): LibraryUiState =
        copy(pasteClipboardProblem = problem)

    fun dismissPasteClipboardProblem(): LibraryUiState = copy(pasteClipboardProblem = null)

    /**
     * Cancel, close, Back and scrim all use this check: an empty draft just closes,
     * any character in Title or Text asks first, and an import in flight is left to finish.
     */
    fun requestClosePaste(): LibraryUiState = when {
        !showPasteSheet || pasteImporting -> this
        pasteDraftPresent -> copy(pasteDiscardOpen = true)
        else -> closePasteSheet()
    }

    /** Closes the discard dialog and leaves the draft exactly as it was. */
    fun keepEditingPaste(): LibraryUiState = copy(pasteDiscardOpen = false)

    /** Discard clears the draft and closes the sheet. */
    fun discardPaste(): LibraryUiState = closePasteSheet()

    fun closePasteSheet(): LibraryUiState = copy(
        showPasteSheet = false,
        pasteTitle = "",
        pasteText = "",
        pasteDiscardOpen = false,
        pasteImporting = false,
        pasteClipboardProblem = null,
        failures = emptyList(),
    )

    /** A paste import starts: no second tap while it runs and earlier failure notices clear. */
    fun pasteImportStarted(): LibraryUiState = copy(
        pasteImporting = true,
        pasteClipboardProblem = null,
        failures = emptyList(),
    )

    /** Import text succeeded: close the sheet, clear the draft and show no failure. */
    fun pasteImportSucceeded(): LibraryUiState = copy(
        showPasteSheet = false,
        pasteTitle = "",
        pasteText = "",
        pasteDiscardOpen = false,
        pasteImporting = false,
        pasteClipboardProblem = null,
        failures = emptyList(),
    )

    /** Skip on the duplicate prompt adds nothing and leaves the draft in the sheet. */
    fun pasteImportSkipped(): LibraryUiState = copy(pasteImporting = false)

    /** Import failed: the typed title and text stay put and the title + reason are shown. */
    fun pasteImportFailed(failure: ImportFailureItem): LibraryUiState = copy(
        pasteImporting = false,
        failures = listOf(failure),
    )

    /** Shows the existing Skip/Update prompt over the Pasted text sheet without dropping it. */
    fun showPasteDuplicates(duplicates: List<DuplicateImportItem>): LibraryUiState =
        copy(duplicates = duplicates)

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
