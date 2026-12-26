package io.github.kouhinata.kouhi.feature.settings

import io.github.kouhinata.kouhi.core.repository.BackupSaveException
import io.github.kouhinata.kouhi.core.repository.BackupValidationException
import io.github.kouhinata.kouhi.core.repository.InvalidReason
import io.github.kouhinata.kouhi.core.repository.NotBackupReason
import io.github.kouhinata.kouhi.core.repository.OwnedKind
import io.github.kouhinata.kouhi.core.repository.RestoreException
import io.github.kouhinata.kouhi.core.repository.RestoreStage

internal fun unknownBackupDetail(): BackupText = backupRes(R.string.backup_unknown_detail)

/** Detail text for a system or exception message; falls back to "the system gave no reason". */
internal fun backupDetail(raw: String?): BackupText =
    cleanBackupDetail(raw)?.let { BackupText.Plain(it) } ?: unknownBackupDetail()

private fun pathDetail(path: String?): BackupText =
    path?.trim()?.takeIf { it.isNotEmpty() }?.let { BackupText.Plain(it) } ?: unknownBackupDetail()

private fun rejected(
    category: RestoreRejectCategory,
    reason: BackupText,
): ValidationOutcome = ValidationOutcome.Rejected(category, reason)

/** Maps a save failure to the vermilion reason shown under "Could not save backup". */
internal fun mapSaveFailure(error: Throwable): BackupText = when (error) {
    is BackupSaveException.MissingOwnedFile -> when (error.kind) {
        OwnedKind.COPIED_FILE -> backupRes(
            R.string.backup_save_missing_copied_file,
            BackupText.Plain(error.name),
        )
        OwnedKind.COVER -> backupRes(
            R.string.backup_save_missing_cover,
            BackupText.Plain(error.name),
        )
    }
    is BackupSaveException.InvalidSnapshot -> backupRes(
        R.string.backup_save_invalid_snapshot,
        backupDetail(error.detail),
    )
    is BackupSaveException.OutputFailed -> backupRes(
        R.string.backup_save_reason_output,
        backupDetail(error.systemDetail),
    )
    else -> backupRes(
        R.string.backup_save_failed_generic,
        backupDetail(error.localizedMessage),
    )
}

/** A failure while reading the library snapshot before anything is written. */
internal fun mapLibraryReadFailure(error: Throwable): BackupText = backupRes(
    R.string.backup_save_library_read,
    backupDetail(error.localizedMessage),
)

/** Maps one validation exception to either a refused archive or a pre-change failure. */
internal fun mapValidationFailure(error: BackupValidationException): ValidationOutcome = when (error) {
    is BackupValidationException.NotKouhiBackup -> when (error.reason) {
        NotBackupReason.NO_MANIFEST -> rejected(
            RestoreRejectCategory.NOT_BACKUP,
            backupRes(R.string.backup_not_backup_no_manifest),
        )
        NotBackupReason.NO_DATA -> rejected(
            RestoreRejectCategory.NOT_BACKUP,
            backupRes(R.string.backup_not_backup_no_data),
        )
    }
    is BackupValidationException.Damaged -> rejected(
        RestoreRejectCategory.NOT_BACKUP,
        backupRes(R.string.backup_not_backup_damaged, backupDetail(error.systemDetail)),
    )
    is BackupValidationException.StagingFailed -> ValidationOutcome.Failed(
        reason = backupRes(
            R.string.backup_restore_failed_reason,
            backupRes(
                R.string.backup_restore_stage_staging,
                backupDetail(error.systemDetail),
            ),
        ),
        freeSpaceHint = isOutOfSpace(error),
    )
    is BackupValidationException.UnsafePath -> rejected(
        RestoreRejectCategory.REJECTED,
        backupRes(R.string.backup_rejected_unsafe_path, pathDetail(error.path)),
    )
    is BackupValidationException.UnknownEntry -> rejected(
        RestoreRejectCategory.REJECTED,
        backupRes(R.string.backup_rejected_unknown_entry, pathDetail(error.path)),
    )
    is BackupValidationException.DuplicateEntry -> rejected(
        RestoreRejectCategory.REJECTED,
        backupRes(R.string.backup_rejected_duplicate_entry, pathDetail(error.path)),
    )
    is BackupValidationException.MissingFile -> rejected(
        RestoreRejectCategory.REJECTED,
        backupRes(R.string.backup_rejected_missing_file, pathDetail(error.path)),
    )
    is BackupValidationException.ChecksumMismatch -> rejected(
        RestoreRejectCategory.REJECTED,
        backupRes(R.string.backup_rejected_checksum, pathDetail(error.path)),
    )
    is BackupValidationException.SizeMismatch -> rejected(
        RestoreRejectCategory.REJECTED,
        backupRes(R.string.backup_rejected_size, pathDetail(error.path)),
    )
    is BackupValidationException.NewerApp -> rejected(
        RestoreRejectCategory.REJECTED,
        backupRes(
            R.string.backup_rejected_newer_app,
            BackupText.Plain(error.backupVersion),
            BackupText.Plain(error.currentVersion),
        ),
    )
    is BackupValidationException.UnsupportedFormat -> rejected(
        RestoreRejectCategory.REJECTED,
        backupRes(
            R.string.backup_rejected_unsupported_format,
            BackupText.Plain(error.formatVersion.toString()),
        ),
    )
    is BackupValidationException.Invalid -> when (error.reason) {
        InvalidReason.MALFORMED_MANIFEST -> rejected(
            RestoreRejectCategory.NOT_BACKUP,
            backupRes(
                R.string.backup_not_backup_damaged,
                backupRes(R.string.backup_damage_detail_manifest),
            ),
        )
        InvalidReason.MALFORMED_DATA -> rejected(
            RestoreRejectCategory.NOT_BACKUP,
            backupRes(
                R.string.backup_not_backup_damaged,
                backupRes(R.string.backup_damage_detail_data),
            ),
        )
        InvalidReason.DUPLICATE_MANIFEST_ENTRY -> rejected(
            RestoreRejectCategory.NOT_BACKUP,
            backupRes(
                R.string.backup_not_backup_damaged,
                backupRes(R.string.backup_damage_detail_duplicate_manifest),
            ),
        )
        InvalidReason.UNLISTED_ENTRY -> rejected(
            RestoreRejectCategory.REJECTED,
            backupRes(R.string.backup_rejected_unlisted, pathDetail(error.path)),
        )
        InvalidReason.UNREFERENCED_FILE -> rejected(
            RestoreRejectCategory.REJECTED,
            backupRes(R.string.backup_rejected_unreferenced, pathDetail(error.path)),
        )
        InvalidReason.COUNT_MISMATCH -> rejected(
            RestoreRejectCategory.REJECTED,
            backupRes(R.string.backup_rejected_count_mismatch),
        )
        InvalidReason.BROKEN_LINK -> rejected(
            RestoreRejectCategory.REJECTED,
            if (error.path.isNullOrBlank()) {
                backupRes(R.string.backup_rejected_broken_link)
            } else {
                backupRes(R.string.backup_rejected_broken_link_path, pathDetail(error.path))
            },
        )
        InvalidReason.DUPLICATE_ROW -> rejected(
            RestoreRejectCategory.REJECTED,
            backupRes(R.string.backup_rejected_duplicate_row),
        )
        InvalidReason.UNSUPPORTED_DATA_VERSION -> rejected(
            RestoreRejectCategory.REJECTED,
            backupRes(R.string.backup_rejected_unsupported_data),
        )
        InvalidReason.OWNED_ENTRY_MISMATCH -> rejected(
            RestoreRejectCategory.REJECTED,
            backupRes(R.string.backup_rejected_owned_mismatch, pathDetail(error.path)),
        )
    }
}

/** A failure opening the chosen file before validation could read it. */
internal fun mapRestoreOpenFailure(error: Throwable): BackupText = backupRes(
    R.string.backup_restore_source_open,
    backupDetail(error.localizedMessage),
)

/** Maps a failed restore (engine stage or unexpected failure) to the vermilion reason. */
internal fun mapRestoreFailure(error: Throwable): BackupText = when (error) {
    is RestoreException -> backupRes(
        R.string.backup_restore_failed_reason,
        backupRes(
            restoreStageText(error.stage),
            backupDetail(error.systemDetail),
        ),
    )
    else -> backupRes(
        R.string.backup_restore_failed_generic,
        backupDetail(error.localizedMessage),
    )
}

private fun restoreStageText(stage: RestoreStage): Int = when (stage) {
    RestoreStage.STAGING -> R.string.backup_restore_stage_staging
    RestoreStage.PREPARE -> R.string.backup_restore_stage_prepare
    RestoreStage.COPY_COPIED_FILE -> R.string.backup_restore_stage_copy_file
    RestoreStage.COPY_COVER -> R.string.backup_restore_stage_copy_cover
    RestoreStage.DATABASE -> R.string.backup_restore_stage_database
}
