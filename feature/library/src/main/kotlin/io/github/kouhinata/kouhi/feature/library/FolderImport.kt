package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import io.github.kouhinata.kouhi.core.documents.importing.DetectedFormat
import io.github.kouhinata.kouhi.core.documents.importing.FormatDetector
import io.github.kouhinata.kouhi.core.documents.importing.ImportType
import io.github.kouhinata.kouhi.core.documents.importing.isComicImagePath
import io.github.kouhinata.kouhi.core.documents.importing.naturalCompare
import java.util.Locale

/** Presets for the Minimum file size stepper, in bytes (FR-002). Order is the stepper order. */
internal val FOLDER_MINIMUM_PRESETS: List<Long> = listOf(
    0L,
    10L * 1024L,
    20L * 1024L,
    50L * 1024L,
    100L * 1024L,
    250L * 1024L,
    500L * 1024L,
    1024L * 1024L,
    2L * 1024L * 1024L,
    5L * 1024L * 1024L,
    10L * 1024L * 1024L,
)

internal const val DEFAULT_MINIMUM_BYTES: Long = 20L * 1024L

/** What the user chose on the Import folder sheet (FR-002). */
data class FolderImportOptions(
    val kinds: Set<LibraryKind> = LibraryKind.entries.toSet(),
    val minimumBytes: Long = DEFAULT_MINIMUM_BYTES,
    val readInPlace: Boolean = true,
    val groupsFromSubfolders: Boolean = true,
) {
    val hasKinds: Boolean get() = kinds.isNotEmpty()
    val minimumIndex: Int get() = FOLDER_MINIMUM_PRESETS.indexOf(minimumBytes)
    val canDecreaseMinimum: Boolean get() = minimumIndex > 0
    val canIncreaseMinimum: Boolean get() = minimumIndex in 0 until FOLDER_MINIMUM_PRESETS.lastIndex
}

/** Ticks or unticks one format kind; any number of kinds may be ticked (FR-002). */
fun FolderImportOptions.withKindToggled(kind: LibraryKind): FolderImportOptions = copy(
    kinds = if (kind in kinds) kinds - kind else kinds + kind,
)

/** Moves the minimum size along the preset steps, staying inside the approved range. */
fun FolderImportOptions.withMinimumStepped(delta: Int): FolderImportOptions {
    val current = minimumIndex
    if (current < 0) return this
    val next = (current + delta).coerceIn(0, FOLDER_MINIMUM_PRESETS.lastIndex)
    return copy(minimumBytes = FOLDER_MINIMUM_PRESETS[next])
}

/** One file found under the chosen folder, with its first-level subfolder when it has one. */
data class FolderEntry(
    val location: String,
    val displayName: String,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val firstLevelFolder: String? = null,
    val folder: FolderRef? = null,
)

/** The folder a file sits in directly; [depth] is 0 for the chosen folder itself. */
data class FolderRef(
    val location: String,
    val name: String,
    val depth: Int,
    val hasSubfolders: Boolean = false,
)

/** A file that passed the format and size rules, with the group it joins in groups mode. */
data class FolderPlannedFile(
    val entry: FolderEntry,
    val groupName: String?,
    /** Page pictures in reading order when [entry] stands for a whole image folder; else empty. */
    val pages: List<FolderEntry> = emptyList(),
)

/**
 * How persisting an imported file changes its group membership (T-110):
 * [clearGroups] drops every old membership first (folder import Update, including flat mode),
 * and [attachGroup] is the trimmed group the item should join, or null for none.
 */
internal data class GroupPersistPlan(
    val clearGroups: Boolean,
    val attachGroup: String?,
)

/**
 * Folder import Update replaces the old group (or clears it in flat mode / when the file sits
 * outside a group), while a plain file-pick Update keeps whatever group the item already had (T-110).
 */
internal fun groupPersistPlan(
    existing: Boolean,
    replaceGroups: Boolean,
    groupName: String?,
): GroupPersistPlan = GroupPersistPlan(
    clearGroups = existing && replaceGroups,
    attachGroup = groupName?.trim()?.takeIf { it.isNotEmpty() },
)

/** The honest "added without a group" name: only when a group was wanted and linking it failed (T-110). */
internal fun ungroupedGroupName(wantedGroup: String?, attachFailed: Boolean): String? =
    wantedGroup?.takeIf { attachFailed }

/**
 * Id of the first group in [groups] (id order) whose name matches [groupName] the way the
 * organisation UI matches names: trimmed and lowercased with Locale.ROOT (T-111).
 * SQLite COLLATE NOCASE folds ASCII only, so "Éclair" missed an existing "éclair" there.
 */
internal fun matchingTopLevelGroupId(groups: List<LibraryGroupEntity>, groupName: String): Long? {
    val key = organiseNameInput(groupName).trim().lowercase(Locale.ROOT)
    if (key.isEmpty()) return null
    return groups.firstOrNull {
        organiseNameInput(it.name).trim().lowercase(Locale.ROOT) == key
    }?.id
}

/** Why a file found in the folder was left out (FR-002). */
enum class FolderSkipReason {
    TOO_SMALL,
    FORMAT_NOT_TICKED,
    UNSUPPORTED_FORMAT,
}

data class FolderSkippedFile(
    val displayName: String,
    val reason: FolderSkipReason,
    val minimumBytes: Long? = null,
)

data class FolderImportPlan(
    val files: List<FolderPlannedFile>,
    val skipped: List<FolderSkippedFile>,
)

private sealed interface FolderVerdict {
    data object Included : FolderVerdict
    data class Skipped(val reason: FolderSkipReason, val minimumBytes: Long? = null) : FolderVerdict
}

private fun kindOf(type: ImportType): LibraryKind = when (type) {
    ImportType.BOOK -> LibraryKind.BOOK
    ImportType.COMIC -> LibraryKind.COMIC
    ImportType.VIDEO -> LibraryKind.VIDEO
}

private fun classifyFolderEntry(entry: FolderEntry, options: FolderImportOptions): FolderVerdict {
    val format = when (val detected = FormatDetector.detect(entry.displayName, entry.mimeType)) {
        is DetectedFormat.Supported -> detected.format
        else -> return FolderVerdict.Skipped(FolderSkipReason.UNSUPPORTED_FORMAT)
    }
    if (kindOf(format.type) !in options.kinds) {
        return FolderVerdict.Skipped(FolderSkipReason.FORMAT_NOT_TICKED)
    }
    val size = entry.sizeBytes
    if (options.minimumBytes > 0L && size != null && size >= 0L && size < options.minimumBytes) {
        return FolderVerdict.Skipped(FolderSkipReason.TOO_SMALL, options.minimumBytes)
    }
    return FolderVerdict.Included
}

/** Fewer pictures than this is treated as a stray cover, not a comic. */
private const val MINIMUM_FOLDER_PAGES = 2

private fun isPagePicture(entry: FolderEntry): Boolean = isComicImagePath(entry.displayName)

/** Thumbnail and system folders (dot-folders, macOS `__MACOSX`) are not user folders. */
internal fun isIgnoredFolderName(name: String): Boolean =
    name.startsWith(".") || name.equals("__MACOSX", ignoreCase = true)

/** A last-level folder with pictures and nothing Kouhi opens on its own is one comic (FORMATS.md). */
private fun isImageFolder(files: List<FolderEntry>): Boolean {
    val folder = files.first().folder ?: return false
    if (folder.hasSubfolders || isIgnoredFolderName(folder.name)) return false
    if (files.any { FormatDetector.detect(it.displayName, it.mimeType) is DetectedFormat.Supported }) return false
    return files.count(::isPagePicture) >= MINIMUM_FOLDER_PAGES
}

private fun FolderImportPlanner.planImageFolder(files: List<FolderEntry>) {
    val folder = files.first().folder ?: return
    val pages = files.filter(::isPagePicture)
        .sortedWith { left, right -> naturalCompare(left.displayName, right.displayName) }
    val size = if (pages.all { it.sizeBytes != null }) pages.sumOf { it.sizeBytes ?: 0L } else null
    val entry = FolderEntry(
        location = folder.location,
        displayName = folder.name,
        sizeBytes = size,
        firstLevelFolder = pages.first().firstLevelFolder,
    )
    when {
        LibraryKind.COMIC !in options.kinds ->
            skipped += FolderSkippedFile(folder.name, FolderSkipReason.FORMAT_NOT_TICKED)
        options.minimumBytes > 0L && size != null && size < options.minimumBytes ->
            skipped += FolderSkippedFile(folder.name, FolderSkipReason.TOO_SMALL, options.minimumBytes)
        // A first-level folder that is itself the comic needs no group of its own.
        else -> this.files += FolderPlannedFile(entry, groupFor(entry).takeIf { folder.depth >= 2 }, pages)
    }
    files.filterNot(::isPagePicture).forEach(::planFile)
}

private class FolderImportPlanner(val options: FolderImportOptions) {
    val files = ArrayList<FolderPlannedFile>()
    val skipped = ArrayList<FolderSkippedFile>()

    fun groupFor(entry: FolderEntry): String? =
        if (options.groupsFromSubfolders) entry.firstLevelFolder?.takeIf { it.isNotBlank() } else null

    fun planFile(entry: FolderEntry) {
        when (val verdict = classifyFolderEntry(entry, options)) {
            FolderVerdict.Included -> files += FolderPlannedFile(entry = entry, groupName = groupFor(entry))
            is FolderVerdict.Skipped -> skipped += FolderSkippedFile(
                displayName = entry.displayName,
                reason = verdict.reason,
                minimumBytes = verdict.minimumBytes,
            )
        }
    }
}

/** Applies the chosen format, size and subfolder rules to every file found in the folder. */
fun planFolderImport(entries: List<FolderEntry>, options: FolderImportOptions): FolderImportPlan {
    val planner = FolderImportPlanner(options)
    for (inFolder in entries.groupBy { it.folder?.location }.values) {
        if (isImageFolder(inFolder)) {
            planner.planImageFolder(inFolder)
        } else {
            inFolder.forEach(planner::planFile)
        }
    }
    return FolderImportPlan(files = planner.files, skipped = planner.skipped)
}

/** One reason's skipped file names, in the order they were found. */
data class FolderSkippedGroup(
    val reason: FolderSkipReason,
    val files: List<String>,
    val minimumBytes: Long? = null,
)

/** Everything the Files skipped sheet shows after a folder import. */
data class FolderSkippedReport(
    val groups: List<FolderSkippedGroup>,
    val minimumBytes: Long? = null,
) {
    val total: Int get() = groups.sumOf { it.files.size }
    val isEmpty: Boolean get() = groups.isEmpty()
}

/** Groups skipped files by reason: Too small, Format not ticked, Unsupported format. */
fun folderSkippedReport(
    skipped: List<FolderSkippedFile>,
    minimumBytes: Long? = null,
): FolderSkippedReport {
    val groups = FolderSkipReason.entries.mapNotNull { reason ->
        val matching = skipped.filter { it.reason == reason }
        if (matching.isEmpty()) {
            null
        } else {
            FolderSkippedGroup(
                reason = reason,
                files = matching.map { it.displayName },
                minimumBytes = if (reason == FolderSkipReason.TOO_SMALL) {
                    matching.first().minimumBytes ?: minimumBytes
                } else {
                    null
                },
            )
        }
    }
    return FolderSkippedReport(groups = groups, minimumBytes = minimumBytes)
}

/** Keeps the Files skipped sheet for a finished import; a cancelled import returns to the library. */
fun finishedFolderSkippedReport(
    cancelled: Boolean,
    skipped: List<FolderSkippedFile>,
    minimumBytes: Long,
): FolderSkippedReport? = if (cancelled) {
    null
} else {
    folderSkippedReport(skipped, minimumBytes).takeIf { !it.isEmpty }
}
