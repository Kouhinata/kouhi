package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.documents.provider.DocumentProviders
import java.util.Locale

/** The working actions Select mode offers; the rest of FR-004 waits for their features (K-08, T-107). */
enum class SelectAction {
    OPEN,
    GROUP,
    TAG,
    STATUS,
    SHARE,
    DELETE,
}

/** The three organisation sheets Select mode can open (T-107). */
enum class SelectOrganiseKind {
    GROUP,
    TAG,
    STATUS,
}

/** One selectable group, status or tag in a Select-mode sheet. */
data class SelectOptionUi(
    val id: Long,
    val name: String,
)

/** Why a typed group, status or tag name cannot be saved (T-107). */
enum class OrganiseNameProblem {
    DUPLICATE,
    TOO_LONG,
}

/** Longest group, status or tag name Select mode accepts. */
const val ORGANISE_NAME_MAX_LENGTH = 60

/** Largest number of ids bound into one SQLite `IN (...)` list (stays under the 999 bind limit). */
const val SQLITE_ID_CHUNK = 500

/** The Group, Tag or Status sheet open over Select mode, including its mode and draft (T-107, T-110). */
data class SelectOrganiseState(
    val kind: SelectOrganiseKind,
    val remove: Boolean = false,
    val query: String = "",
    val selectedId: Long? = null,
    val saving: Boolean = false,
    val failed: Boolean = false,
    val failedDetail: String? = null,
)

/** A failed Share attempt: the system detail when the exception carried one (T-110). */
data class ShareFailure(
    val detail: String? = null,
)

/** The delete confirmation over Select mode, including its count and in-flight state (T-107). */
data class DeleteConfirmState(
    val count: Int,
    val deleting: Boolean = false,
    val failed: Boolean = false,
    val failedDetail: String? = null,
)

/** What a finished Select action reports in the hint line (T-107, T-110). */
enum class SelectNoticeKind {
    GROUP,
    TAG,
    STATUS,
    DELETED,
    GROUP_REMOVED,
    TAG_REMOVED,
    STATUS_CLEARED,
    GROUP_NONE,
    TAG_NONE,
    STATUS_NONE,
}

/** One structured result line so the UI can phrase it in the current locale (T-107). */
data class SelectNotice(
    val kind: SelectNoticeKind,
    val count: Int,
    val name: String? = null,
)

/** Keeps a group, status or tag name on one line, the same way pasted titles are kept (T-107). */
internal fun organiseNameInput(value: String): String =
    value.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ')

/**
 * Checks a typed name against the existing names ignoring case (T-107).
 * Blank input returns null because a blank field is simply "nothing typed yet".
 */
internal fun checkOrganiseName(name: String, existingNames: List<String>): OrganiseNameProblem? {
    val trimmed = organiseNameInput(name).trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.length > ORGANISE_NAME_MAX_LENGTH) return OrganiseNameProblem.TOO_LONG
    val key = trimmed.lowercase(Locale.ROOT)
    val duplicate = existingNames.any { existing ->
        organiseNameInput(existing).trim().lowercase(Locale.ROOT) == key
    }
    return if (duplicate) OrganiseNameProblem.DUPLICATE else null
}

/**
 * The second line of a Select row: author when known, then kind, then progress percent.
 * Example: "Ilse Marchetti, Novel, 62%" (T-107).
 */
internal fun selectRowSubtitle(
    author: String?,
    kindLabel: String,
    progressPercent: Int?,
): String = listOfNotNull(
    author?.trim()?.takeIf { it.isNotEmpty() },
    kindLabel.trim().takeIf { it.isNotEmpty() },
    progressPercent?.let { "$it%" },
).joinToString(", ")

/** Plain-text share body for the selected titles, one title per line, or null when none (T-107). */
internal fun shareTitlesText(titles: List<String>): String? =
    titles.mapNotNull { title -> title.trim().takeIf { it.isNotEmpty() } }
        .takeIf { it.isNotEmpty() }
        ?.joinToString("\n")

/** True when Select mode stacks its bars and Details action for large font sizes (T-108). */
internal fun selectUsesStackedLayout(fontScale: Float): Boolean = fontScale >= 1.5f

/** The single selected title whose details can open; null at 0 or 2+ selected (FR-006, T-108). */
internal fun selectDetailsId(state: LibraryUiState): Long? =
    if (state.selectMode && state.selectedCount == 1) state.selectedItems.singleOrNull()?.id else null

/** The single selected title that can open in the reader; null at 0 or 2+ selected (FR-004, FR-010, T-202). */
internal fun selectOpenId(state: LibraryUiState): Long? =
    if (state.selectMode && state.selectedCount == 1) {
        state.selectedItems.singleOrNull()?.takeIf { DocumentProviders.canOpen(it.format) }?.id
    } else {
        null
    }

/** Keeps a failure detail only when the system supplied one (T-110, T-111). */
internal fun errorDetailOf(message: String?): String? =
    message?.trim()?.takeIf { it.isNotEmpty() }

/** Keeps a share failure detail only when the system supplied one (T-110). */
internal fun shareErrorDetail(message: String?): String? = errorDetailOf(message)

/** Tags carried by at least one selected item, in the library's tag order (T-110). */
internal fun removableTags(
    allTags: List<SelectOptionUi>,
    selectedItems: List<LibraryItemUi>,
): List<SelectOptionUi> {
    val present = selectedItems.flatMapTo(HashSet()) { item -> item.tags.map { it.trim() } }
    return allTags.filter { it.name.trim() in present }
}

/** Builds the result notice for a remove action, using the changed count or the "none" line (T-110). */
internal fun removeNotice(
    kind: SelectOrganiseKind,
    changedCount: Int,
    selectedCount: Int,
    name: String? = null,
): SelectNotice = when (kind) {
    SelectOrganiseKind.GROUP -> if (changedCount > 0) {
        SelectNotice(kind = SelectNoticeKind.GROUP_REMOVED, count = changedCount)
    } else {
        SelectNotice(kind = SelectNoticeKind.GROUP_NONE, count = selectedCount)
    }
    SelectOrganiseKind.TAG -> if (changedCount > 0) {
        SelectNotice(kind = SelectNoticeKind.TAG_REMOVED, count = changedCount, name = name)
    } else {
        SelectNotice(kind = SelectNoticeKind.TAG_NONE, count = selectedCount)
    }
    SelectOrganiseKind.STATUS -> if (changedCount > 0) {
        SelectNotice(kind = SelectNoticeKind.STATUS_CLEARED, count = changedCount)
    } else {
        SelectNotice(kind = SelectNoticeKind.STATUS_NONE, count = selectedCount)
    }
}
