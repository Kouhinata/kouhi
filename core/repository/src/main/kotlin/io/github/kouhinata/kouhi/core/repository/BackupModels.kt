package io.github.kouhinata.kouhi.core.repository

import java.io.File

/** Current archive format version written by this build (FR-052, T-109). */
const val BACKUP_FORMAT_VERSION: Int = 1

/** The data file version inside a backup archive (FR-052, T-109). */
const val BACKUP_DATA_VERSION: Int = 1

/** One title as stored in Kouhi's main library database (FR-001, T-109). */
data class BackupItem(
    val id: Long,
    val title: String,
    val author: String?,
    val otherTitles: String?,
    val type: String,
    val format: String?,
    val location: String?,
    val coverPath: String?,
    val sizeBytes: Long?,
    val synopsis: String?,
    val statusId: Long?,
    val addedAt: Long,
    val updatedAt: Long,
)

/** One library group; [parentId] is null for a top-level group (FR-002, T-109). */
data class BackupGroup(
    val id: Long,
    val name: String,
    val parentId: Long?,
    val sortOrder: Int,
    val createdAt: Long,
)

/** One item-to-group link (FR-002, T-109). */
data class BackupItemGroup(
    val itemId: Long,
    val groupId: Long,
)

/** One tag (FR-004, T-109). */
data class BackupTag(
    val id: Long,
    val name: String,
)

/** One item-to-tag link (FR-004, T-109). */
data class BackupItemTag(
    val itemId: Long,
    val tagId: Long,
)

/** One reading status (FR-004, T-109). */
data class BackupStatus(
    val id: Long,
    val name: String,
    val sortOrder: Int,
)

/** One row of the `setting` table (FR-052, T-109). */
data class BackupSetting(
    val key: String,
    val value: String,
)

/**
 * Everything T-109 backs up from the main database and the saved Library sort order.
 * Sources and plugin links are deliberately absent; progress, bookmarks, highlights and
 * downloads wait for T-802.
 */
data class LibrarySnapshot(
    val items: List<BackupItem>,
    val groups: List<BackupGroup>,
    val itemGroups: List<BackupItemGroup>,
    val tags: List<BackupTag>,
    val itemTags: List<BackupItemTag>,
    val statuses: List<BackupStatus>,
    val settings: List<BackupSetting>,
    val librarySortOrder: String?,
)

/** One title inside an archive: owned paths point at `imports/…` or `covers/…` entries. */
data class ArchiveItem(
    val item: BackupItem,
    val locationEntry: String? = null,
    val coverEntry: String? = null,
)

/** The fully validated data file of an archive, before owned paths are mapped to this install. */
data class ArchiveSnapshot(
    val items: List<ArchiveItem>,
    val groups: List<BackupGroup>,
    val itemGroups: List<BackupItemGroup>,
    val tags: List<BackupTag>,
    val itemTags: List<BackupItemTag>,
    val statuses: List<BackupStatus>,
    val settings: List<BackupSetting>,
    val librarySortOrder: String?,
)

/** Counts shown on Saved, Restore confirmation and Restored (FR-052, T-109). */
data class BackupCounts(
    val titles: Int,
    val readInPlace: Int,
    val groups: Int,
    val tags: Int,
    val statuses: Int,
    val settings: Int,
    val covers: Int,
    val copiedFiles: Int,
)

/** One non-manifest archive entry and the checksum the manifest expects (T-109). */
data class BackupEntry(
    val path: String,
    val sizeBytes: Long,
    val sha256: String,
)

/** The manifest written into every `.kouhibak` archive (T-109). */
data class BackupManifest(
    val formatVersion: Int,
    val appVersion: String,
    val createdAtMs: Long,
    val counts: BackupCounts,
    val entries: List<BackupEntry>,
)

/** Result of planning/reading/writing an archive. */
data class BackupWriteResult(
    val manifest: BackupManifest,
    val fileSizeBytes: Long,
)

/** A validated archive: its data, manifest and staged owned files live in [stagingDirectory]. */
data class ValidatedBackup(
    val manifest: BackupManifest,
    val snapshot: ArchiveSnapshot,
    val stagedFiles: Map<String, File>,
    val stagingDirectory: File,
    val archiveSizeBytes: Long,
)

/** Why a chosen file is not a Kouhi backup at all. */
enum class NotBackupReason {
    NO_MANIFEST,
    NO_DATA,
}

/** Why an archive with a manifest was refused before anything changed. */
enum class InvalidReason {
    MALFORMED_MANIFEST,
    MALFORMED_DATA,
    DUPLICATE_MANIFEST_ENTRY,
    UNLISTED_ENTRY,
    UNREFERENCED_FILE,
    COUNT_MISMATCH,
    BROKEN_LINK,
    DUPLICATE_ROW,
    UNSUPPORTED_DATA_VERSION,
    OWNED_ENTRY_MISMATCH,
}

/** Archive validation failures; the UI maps each to its own resource string (K-09). */
sealed class BackupValidationException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class NotKouhiBackup(val reason: NotBackupReason) :
        BackupValidationException("Not a Kouhi backup: $reason")

    class UnsafePath(val path: String) :
        BackupValidationException("Unsafe archive path: $path")

    class UnknownEntry(val path: String) :
        BackupValidationException("Unknown archive entry: $path")

    class DuplicateEntry(val path: String) :
        BackupValidationException("Duplicate archive entry: $path")

    class MissingFile(val path: String) :
        BackupValidationException("Missing archive entry: $path")

    class ChecksumMismatch(val path: String) :
        BackupValidationException("Checksum mismatch: $path")

    class SizeMismatch(val path: String) :
        BackupValidationException("Size mismatch: $path")

    class NewerApp(val backupVersion: String, val currentVersion: String) :
        BackupValidationException("Backup was made by newer Kouhi $backupVersion (this build is $currentVersion)")

    class UnsupportedFormat(val formatVersion: Int) :
        BackupValidationException("Unsupported backup format $formatVersion")

    class Damaged(val systemDetail: String?, cause: Throwable? = null) :
        BackupValidationException("Damaged backup: $systemDetail", cause)

    class Invalid(val reason: InvalidReason, val path: String? = null) :
        BackupValidationException("Invalid backup: $reason ${path.orEmpty()}")

    class StagingFailed(val systemDetail: String?, cause: Throwable? = null) :
        BackupValidationException("Could not stage backup: $systemDetail", cause)
}

/** Which kind of Kouhi-owned file could not be backed up. */
enum class OwnedKind { COPIED_FILE, COVER }

/** Save failures; partial output handling happens in the settings layer. */
sealed class BackupSaveException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class MissingOwnedFile(val kind: OwnedKind, val name: String) :
        BackupSaveException("Missing $kind file: $name")

    class InvalidSnapshot(val detail: String) :
        BackupSaveException("Invalid snapshot: $detail")

    class OutputFailed(val systemDetail: String?, cause: Throwable? = null) :
        BackupSaveException("Could not write backup: $systemDetail", cause)
}

/** Which step failed while replacing the library; the old library stays whole. */
enum class RestoreStage {
    STAGING,
    PREPARE,
    COPY_COPIED_FILE,
    COPY_COVER,
    DATABASE,
}

/** Restore failures after [RestoreStage.PREPARE] leave the old library and files intact. */
class RestoreException(
    val stage: RestoreStage,
    val systemDetail: String?,
    cause: Throwable? = null,
) : Exception("Restore failed at $stage: $systemDetail", cause)

/** Successful restore, with the snapshot now stored and the counts shown on the done view. */
data class RestoreResult(
    val manifest: BackupManifest,
    val restored: LibrarySnapshot,
)
