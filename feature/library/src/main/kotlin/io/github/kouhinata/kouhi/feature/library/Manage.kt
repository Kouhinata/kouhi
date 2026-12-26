package io.github.kouhinata.kouhi.feature.library

import java.util.Locale

/** The three tabs of the Manage sheet (FR-007, T-112). */
enum class ManageTab(val kind: SelectOrganiseKind) {
    GROUPS(SelectOrganiseKind.GROUP),
    TAGS(SelectOrganiseKind.TAG),
    STATUSES(SelectOrganiseKind.STATUS),
}

/** One stored group, tag or status with how many library titles currently use it (T-112). */
data class ManageRowUi(
    val id: Long,
    val name: String,
    val count: Int,
)

/** What the Manage sheet's rename form says about the typed name (T-112). */
enum class RenameNameState {
    EMPTY,
    UNCHANGED,
    TOO_LONG,
    DUPLICATE,
    VALID;

    /** Only over-60 and duplicate names are errors; blank and unchanged are neutral helper states. */
    val isError: Boolean get() = this == TOO_LONG || this == DUPLICATE

    val canRename: Boolean get() = this == VALID
}

/** Why a Manage save stopped without throwing: the name was taken meanwhile, or the row is gone (T-111). */
enum class ManageFailureReason {
    DUPLICATE,
    MISSING,
}

/** The inline rename form inside the Manage sheet (FR-007, T-112). */
data class RenameFormState(
    val kind: SelectOrganiseKind,
    val id: Long,
    val currentName: String,
    val draft: String = currentName,
    val saving: Boolean = false,
    val failed: Boolean = false,
    val failedDetail: String? = null,
    val failedReason: ManageFailureReason? = null,
)

/** The delete confirmation over the Manage sheet (FR-007, T-112). */
data class ManageDeleteState(
    val kind: SelectOrganiseKind,
    val id: Long,
    val name: String,
    val count: Int,
    val deleting: Boolean = false,
    val failed: Boolean = false,
    val failedDetail: String? = null,
    val failedReason: ManageFailureReason? = null,
)

/** The result line in the Manage footer: a rename when [renamedTo] is set, otherwise a delete (T-112). */
data class ManageNotice(
    val kind: SelectOrganiseKind,
    val name: String,
    val renamedTo: String? = null,
    val count: Int = 0,
) {
    val isRename: Boolean get() = renamedTo != null
}

private fun sameName(a: String, b: String): Boolean =
    organiseNameInput(a).trim().lowercase(Locale.ROOT) ==
        organiseNameInput(b).trim().lowercase(Locale.ROOT)

/**
 * Lists every stored value of [kind] in its stored order with the number of current library
 * titles using it; unused values still show so they can be renamed or deleted (T-112).
 */
internal fun manageRowsFor(
    kind: SelectOrganiseKind,
    items: List<LibraryItemUi>,
    options: List<SelectOptionUi>,
): List<ManageRowUi> = options.map { option ->
    val count = when (kind) {
        SelectOrganiseKind.GROUP -> items.count { option.id in it.groupIds }
        SelectOrganiseKind.TAG -> items.count { item -> item.tags.any { sameName(it, option.name) } }
        SelectOrganiseKind.STATUS -> items.count { item -> item.statusName?.let { sameName(it, option.name) } == true }
    }
    ManageRowUi(id = option.id, name = option.name, count = count)
}

/** Names of the same kind offered to the rename duplicate check, leaving the item itself out (T-112). */
internal fun manageOtherNames(options: List<SelectOptionUi>, excludingId: Long): List<String> =
    options.filter { it.id != excludingId }.map { it.name }

/**
 * Validates a rename draft with the same rules as Select mode (T-112): blank is neutral,
 * over-60 returns [RenameNameState.TOO_LONG] before anything else, the exact current name
 * is neutral, and another name of the same kind matching ignoring capitals is a duplicate.
 * A capitals-only change of the current name is allowed because it is left out of [otherNames].
 */
internal fun checkRenameName(
    draft: String,
    currentName: String,
    otherNames: List<String>,
): RenameNameState {
    val typed = organiseNameInput(draft).trim()
    if (typed.isEmpty()) return RenameNameState.EMPTY
    if (typed.length > ORGANISE_NAME_MAX_LENGTH) return RenameNameState.TOO_LONG
    if (typed == organiseNameInput(currentName).trim()) return RenameNameState.UNCHANGED
    return if (checkOrganiseName(typed, otherNames) == OrganiseNameProblem.DUPLICATE) {
        RenameNameState.DUPLICATE
    } else {
        RenameNameState.VALID
    }
}
