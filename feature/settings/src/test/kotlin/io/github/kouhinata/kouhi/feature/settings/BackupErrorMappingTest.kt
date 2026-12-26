package io.github.kouhinata.kouhi.feature.settings

import io.github.kouhinata.kouhi.core.repository.BackupSaveException
import io.github.kouhinata.kouhi.core.repository.BackupValidationException
import io.github.kouhinata.kouhi.core.repository.InvalidReason
import io.github.kouhinata.kouhi.core.repository.NotBackupReason
import io.github.kouhinata.kouhi.core.repository.OwnedKind
import io.github.kouhinata.kouhi.core.repository.RestoreException
import io.github.kouhinata.kouhi.core.repository.RestoreStage
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupErrorMappingTest {
    private fun BackupText.res(): BackupText.Res = this as BackupText.Res

    private fun BackupText.Res.expect(id: Int, vararg args: BackupText) {
        assertEquals(id, this.id)
        assertEquals(args.toList(), this.args)
    }

    private fun plain(value: String): BackupText = BackupText.Plain(value)
    private fun unknown(): BackupText = BackupText.Res(R.string.backup_unknown_detail)

    @Test
    fun detailsFallBackWhenBlankAndPathDetailFallsBackToUnknown() {
        assertEquals(BackupText.Plain("File gone"), backupDetail("  File gone. "))
        assertEquals(unknown(), backupDetail(null))
        assertEquals(unknown(), backupDetail("   "))
        val rejected = mapValidationFailure(BackupValidationException.UnsafePath("   "))
        assertTrue(rejected is ValidationOutcome.Rejected)
        rejected as ValidationOutcome.Rejected
        assertEquals(RestoreRejectCategory.REJECTED, rejected.category)
        rejected.reason.res().expect(R.string.backup_rejected_unsafe_path, unknown())
    }

    @Test
    fun saveFailuresMapEachKind() {
        mapSaveFailure(BackupSaveException.MissingOwnedFile(OwnedKind.COPIED_FILE, "book.epub"))
            .res().expect(R.string.backup_save_missing_copied_file, plain("book.epub"))
        mapSaveFailure(BackupSaveException.MissingOwnedFile(OwnedKind.COVER, "cover.jpg"))
            .res().expect(R.string.backup_save_missing_cover, plain("cover.jpg"))
        mapSaveFailure(BackupSaveException.InvalidSnapshot("bad row."))
            .res().expect(R.string.backup_save_invalid_snapshot, plain("bad row"))
        mapSaveFailure(BackupSaveException.InvalidSnapshot("   "))
            .res().expect(R.string.backup_save_invalid_snapshot, unknown())
        mapSaveFailure(BackupSaveException.OutputFailed("No space left on device", IOException()))
            .res().expect(R.string.backup_save_reason_output, plain("No space left on device"))
        mapSaveFailure(BackupSaveException.OutputFailed(null))
            .res().expect(R.string.backup_save_reason_output, unknown())
        mapSaveFailure(IllegalStateException("boom"))
            .res().expect(R.string.backup_save_failed_generic, plain("boom"))
        mapSaveFailure(RuntimeException())
            .res().expect(R.string.backup_save_failed_generic, unknown())
        mapLibraryReadFailure(IOException("database locked"))
            .res().expect(R.string.backup_save_library_read, plain("database locked"))
    }

    private fun ValidationOutcome.rejected(category: RestoreRejectCategory, block: (BackupText.Res) -> Unit) {
        assertTrue(this is ValidationOutcome.Rejected)
        this as ValidationOutcome.Rejected
        assertEquals(category, this.category)
        block(reason.res())
    }

    @Test
    fun notBackupAndDamagedFailuresKeepTheirCategory() {
        mapValidationFailure(BackupValidationException.NotKouhiBackup(NotBackupReason.NO_MANIFEST))
            .rejected(RestoreRejectCategory.NOT_BACKUP) { it.expect(R.string.backup_not_backup_no_manifest) }
        mapValidationFailure(BackupValidationException.NotKouhiBackup(NotBackupReason.NO_DATA))
            .rejected(RestoreRejectCategory.NOT_BACKUP) { it.expect(R.string.backup_not_backup_no_data) }
        mapValidationFailure(BackupValidationException.Damaged("bad zip"))
            .rejected(RestoreRejectCategory.NOT_BACKUP) {
                it.expect(R.string.backup_not_backup_damaged, plain("bad zip"))
            }
        mapValidationFailure(BackupValidationException.Damaged("  "))
            .rejected(RestoreRejectCategory.NOT_BACKUP) {
                it.expect(R.string.backup_not_backup_damaged, unknown())
            }
    }

    @Test
    fun stagingFailureIsRetryableAndCarriesFreeSpaceHint() {
        val withoutSpace = mapValidationFailure(BackupValidationException.StagingFailed("Could not create"))
        assertTrue(withoutSpace is ValidationOutcome.Failed)
        withoutSpace as ValidationOutcome.Failed
        assertFalse(withoutSpace.freeSpaceHint)
        withoutSpace.reason.res().expect(
            R.string.backup_restore_failed_reason,
            BackupText.Res(R.string.backup_restore_stage_staging, listOf(plain("Could not create"))),
        )
        val withSpace = mapValidationFailure(
            BackupValidationException.StagingFailed("disk", IOException("No space left on device")),
        ) as ValidationOutcome.Failed
        assertTrue(withSpace.freeSpaceHint)
    }

    @Test
    fun rejectedArchivesMapEveryReasonWithCategory() {
        mapValidationFailure(BackupValidationException.UnknownEntry("notes.txt"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_unknown_entry, plain("notes.txt"))
            }
        mapValidationFailure(BackupValidationException.DuplicateEntry("data"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_duplicate_entry, plain("data"))
            }
        mapValidationFailure(BackupValidationException.MissingFile("imports/a.epub"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_missing_file, plain("imports/a.epub"))
            }
        mapValidationFailure(BackupValidationException.ChecksumMismatch("covers/a.jpg"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_checksum, plain("covers/a.jpg"))
            }
        mapValidationFailure(BackupValidationException.SizeMismatch("data"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_size, plain("data"))
            }
        mapValidationFailure(BackupValidationException.NewerApp("1.2.0", "0.0.1"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_newer_app, plain("1.2.0"), plain("0.0.1"))
            }
        mapValidationFailure(BackupValidationException.UnsupportedFormat(2))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_unsupported_format, plain("2"))
            }
    }

    @Test
    fun invalidReasonsMapMalformedToNotBackupAndLinksToRejected() {
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.MALFORMED_MANIFEST))
            .rejected(RestoreRejectCategory.NOT_BACKUP) {
                it.expect(
                    R.string.backup_not_backup_damaged,
                    BackupText.Res(R.string.backup_damage_detail_manifest),
                )
            }
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.MALFORMED_DATA))
            .rejected(RestoreRejectCategory.NOT_BACKUP) {
                it.expect(
                    R.string.backup_not_backup_damaged,
                    BackupText.Res(R.string.backup_damage_detail_data),
                )
            }
        mapValidationFailure(
            BackupValidationException.Invalid(InvalidReason.DUPLICATE_MANIFEST_ENTRY, "data"),
        ).rejected(RestoreRejectCategory.NOT_BACKUP) {
            it.expect(
                R.string.backup_not_backup_damaged,
                BackupText.Res(R.string.backup_damage_detail_duplicate_manifest),
            )
        }
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.UNLISTED_ENTRY, "notes.txt"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_unlisted, plain("notes.txt"))
            }
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.UNREFERENCED_FILE, "imports/a.epub"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_unreferenced, plain("imports/a.epub"))
            }
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.COUNT_MISMATCH))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_count_mismatch)
            }
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.BROKEN_LINK))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_broken_link)
            }
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.BROKEN_LINK, "item 7 -> group 9"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_broken_link_path, plain("item 7 -> group 9"))
            }
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_duplicate_row)
            }
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.UNSUPPORTED_DATA_VERSION))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_unsupported_data)
            }
        mapValidationFailure(BackupValidationException.Invalid(InvalidReason.OWNED_ENTRY_MISMATCH, "covers/a.jpg"))
            .rejected(RestoreRejectCategory.REJECTED) {
                it.expect(R.string.backup_rejected_owned_mismatch, plain("covers/a.jpg"))
            }
    }

    @Test
    fun openAndRestoreFailuresIncludeStageOrGenericReason() {
        mapRestoreOpenFailure(IOException("permission revoked"))
            .res().expect(R.string.backup_restore_source_open, plain("permission revoked"))
        val stages = mapOf(
            RestoreStage.STAGING to R.string.backup_restore_stage_staging,
            RestoreStage.PREPARE to R.string.backup_restore_stage_prepare,
            RestoreStage.COPY_COPIED_FILE to R.string.backup_restore_stage_copy_file,
            RestoreStage.COPY_COVER to R.string.backup_restore_stage_copy_cover,
            RestoreStage.DATABASE to R.string.backup_restore_stage_database,
        )
        for ((stage, stringId) in stages) {
            mapRestoreFailure(RestoreException(stage, "No space left on device"))
                .res().expect(
                    R.string.backup_restore_failed_reason,
                    BackupText.Res(stringId, listOf(plain("No space left on device"))),
                )
            mapRestoreFailure(RestoreException(stage, null))
                .res().expect(
                    R.string.backup_restore_failed_reason,
                    BackupText.Res(stringId, listOf(unknown())),
                )
        }
        mapRestoreFailure(IllegalStateException("unexpected"))
            .res().expect(R.string.backup_restore_failed_generic, plain("unexpected"))
        mapRestoreFailure(RuntimeException())
            .res().expect(R.string.backup_restore_failed_generic, unknown())
    }
}
