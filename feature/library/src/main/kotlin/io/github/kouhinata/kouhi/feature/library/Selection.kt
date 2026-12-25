package io.github.kouhinata.kouhi.feature.library

import java.util.Locale

/** The working actions Select mode offers; the rest of FR-004 waits for their features (K-08, T-107). */
enum class SelectAction {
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

/** The Group, Tag or Status sheet open over Select mode, including its draft (T-107). */
data class SelectOrganiseState(
    val kind: SelectOrganiseKind,
    val query: String = "",
    val selectedId: Long? = null,
    val saving: Boolean = false,
    val failed: Boolean = false,
)

/** The delete confirmation over Select mode, including its count and in-flight state (T-107). */
data class DeleteConfirmState(
    val count: Int,
    val deleting: Boolean = false,
    val failed: Boolean = false,
)

/** What a finished Select action reports in the hint line (T-107). */
enum class SelectNoticeKind {
    GROUP,
    TAG,
    STATUS,
    DELETED,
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
