package io.github.kouhinata.kouhi.feature.settings

import io.github.kouhinata.kouhi.core.repository.BackupCounts
import io.github.kouhinata.kouhi.core.repository.BackupManifest

/** The state of the one T-109 Backup sheet. Busy states lock close, scrim and Back. */
sealed interface BackupSheetState {
    data object Closed : BackupSheetState

    data object Idle : BackupSheetState

    data class Checking(
        val fileName: String,
    ) : BackupSheetState

    data class Saving(
        val fileName: String,
        val done: Int,
        val total: Int?,
    ) : BackupSheetState

    data class Saved(
        val fileName: String,
        val counts: BackupCounts,
        val fileSizeBytes: Long,
    ) : BackupSheetState

    data class Confirm(
        val fileName: String,
        val manifest: BackupManifest,
        val archiveSizeBytes: Long,
        val currentTitleCount: Int,
    ) : BackupSheetState

    data class Restoring(
        val fileName: String,
        val done: Int,
        val total: Int?,
    ) : BackupSheetState

    data class Restored(
        val fileName: String,
        val counts: BackupCounts,
    ) : BackupSheetState

    data class SaveFailed(
        val fileName: String,
        val reason: BackupText,
        val fileRemoved: Boolean,
    ) : BackupSheetState

    data class RestoreRejected(
        val fileName: String,
        val category: RestoreRejectCategory,
        val reason: BackupText,
    ) : BackupSheetState

    data class RestoreFailed(
        val fileName: String,
        val reason: BackupText,
        val freeSpaceHint: Boolean,
        val canRetry: Boolean,
    ) : BackupSheetState
}

/** States in which the sheet blocks closing, the scrim and Back until the work ends. */
val BackupSheetState.isBusy: Boolean
    get() = when (this) {
        is BackupSheetState.Checking,
        is BackupSheetState.Saving,
        is BackupSheetState.Restoring,
        -> true
        else -> false
    }

/** Title and fine line shown when a chosen file is refused (T-109). */
enum class RestoreRejectCategory {
    NOT_BACKUP,
    REJECTED,
}

/** Result of mapping a validation failure: a refused file or a pre-change failure to retry. */
sealed interface ValidationOutcome {
    data class Rejected(
        val category: RestoreRejectCategory,
        val reason: BackupText,
    ) : ValidationOutcome

    data class Failed(
        val reason: BackupText,
        val freeSpaceHint: Boolean,
    ) : ValidationOutcome
}
