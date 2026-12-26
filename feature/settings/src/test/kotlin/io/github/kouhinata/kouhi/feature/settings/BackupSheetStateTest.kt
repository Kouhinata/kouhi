package io.github.kouhinata.kouhi.feature.settings

import io.github.kouhinata.kouhi.core.repository.BackupCounts
import io.github.kouhinata.kouhi.core.repository.BackupManifest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSheetStateTest {
    private val counts = BackupCounts(1, 0, 0, 0, 0, 0, 0, 0)
    private val manifest = BackupManifest(1, "0.0.1", 0L, counts, emptyList())

    @Test
    fun onlyCheckingSavingAndRestoringLockTheSheet() {
        val busy = listOf(
            BackupSheetState.Checking("backup.kouhibak"),
            BackupSheetState.Saving("backup.kouhibak", 1, 4),
            BackupSheetState.Restoring("backup.kouhibak", 2, 5),
        )
        val dismissible = listOf(
            BackupSheetState.Closed,
            BackupSheetState.Idle,
            BackupSheetState.Saved("backup.kouhibak", counts, 100L),
            BackupSheetState.Confirm("backup.kouhibak", manifest, 100L, 3),
            BackupSheetState.Restored("backup.kouhibak", counts),
            BackupSheetState.SaveFailed("backup.kouhibak", BackupText.Plain("why"), true),
            BackupSheetState.RestoreRejected(
                "backup.kouhibak",
                RestoreRejectCategory.NOT_BACKUP,
                BackupText.Plain("why"),
            ),
            BackupSheetState.RestoreFailed("backup.kouhibak", BackupText.Plain("why"), false, true),
        )
        for (state in busy) {
            assertTrue(state.toString(), state.isBusy)
        }
        for (state in dismissible) {
            assertFalse(state.toString(), state.isBusy)
        }
    }
}
