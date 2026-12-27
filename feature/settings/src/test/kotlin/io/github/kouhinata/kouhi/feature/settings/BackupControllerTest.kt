package io.github.kouhinata.kouhi.feature.settings

import io.github.kouhinata.kouhi.core.database.LibraryWorkKind
import io.github.kouhinata.kouhi.core.repository.BackupCounts
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupControllerTest {
    private fun plain(value: String): BackupText = BackupText.Plain(value)

    private fun BackupText.res(): BackupText.Res = this as BackupText.Res

    private fun BackupText.Res.expect(id: Int, vararg args: BackupText) {
        assertEquals(id, this.id)
        assertEquals(args.toList(), this.args)
    }

    private val zeroCounts = BackupCounts(0, 0, 0, 0, 0, 0, 0, 0)

    @Test
    fun openShowsIdleAndSuggestsADatedArchiveName() {
        val h = Harness(newTempDir("kouhi-open"))
        try {
            assertEquals(BackupSheetState.Closed, h.state())
            h.controller.open()
            assertEquals(BackupSheetState.Idle, h.state())
            h.controller.open()
            assertEquals(BackupSheetState.Idle, h.state())
            val suggested = h.controller.suggestedFileName()
            assertTrue(suggested, suggested.matches(Regex("""kouhi-backup-\d{4}-\d{2}-\d{2}-\d{4}\.kouhibak""")))
            h.controller.close()
            assertEquals(BackupSheetState.Closed, h.state())
            assertEquals(
                listOf(BackupSheetState.Closed, BackupSheetState.Idle, BackupSheetState.Closed),
                h.states,
            )
        } finally {
            h.dispose()
        }
    }

    @Test
    fun savingReportsRealStepsThenSavedCountsAndSizeAndCloses() {
        val h = Harness(newTempDir("kouhi-save"))
        try {
            h.snapshot = populateLibrary(h.target)
            h.gateway.names[SAVE_URI] = SAVE_NAME
            h.controller.open()
            h.controller.saveTo(SAVE_URI)
            assertEquals(BackupSheetState.Saving(SAVE_NAME, 0, null), h.state())
            assertEquals(1, h.io.pending)

            h.drain()

            val saved = h.state() as BackupSheetState.Saved
            assertEquals(SAVE_NAME, saved.fileName)
            assertEquals(EXPECTED_COUNTS, saved.counts)
            val bytes = h.gateway.written.getValue(SAVE_URI).toByteArray()
            assertTrue(bytes.isNotEmpty())
            assertEquals(bytes.size.toLong(), saved.fileSizeBytes)
            assertEquals(
                listOf(
                    BackupSheetState.Saving(SAVE_NAME, 0, null),
                    BackupSheetState.Saving(SAVE_NAME, 0, 6),
                    BackupSheetState.Saving(SAVE_NAME, 1, 6),
                    BackupSheetState.Saving(SAVE_NAME, 2, 6),
                    BackupSheetState.Saving(SAVE_NAME, 3, 6),
                    BackupSheetState.Saving(SAVE_NAME, 4, 6),
                    BackupSheetState.Saving(SAVE_NAME, 5, 6),
                    BackupSheetState.Saving(SAVE_NAME, 6, 6),
                ),
                h.states.filterIsInstance<BackupSheetState.Saving>(),
            )
            assertEquals(1, h.states.filterIsInstance<BackupSheetState.Saved>().size)
            assertTrue(h.gateway.deleted.isEmpty())

            h.controller.close()
            assertEquals(BackupSheetState.Closed, h.state())
        } finally {
            h.dispose()
        }
    }

    @Test
    fun savingAnEmptyLibraryKeepsSettingsInTheFileAndCountsZero() {
        val h = Harness(newTempDir("kouhi-empty-save"))
        try {
            h.snapshot = emptySnapshot(sortOrder = "title_asc")
            h.gateway.names[SAVE_URI] = "empty.kouhibak"
            h.controller.open()
            h.controller.saveTo(SAVE_URI)
            h.drain()

            val saved = h.state() as BackupSheetState.Saved
            assertEquals("empty.kouhibak", saved.fileName)
            assertEquals(zeroCounts, saved.counts)
            assertTrue(saved.fileSizeBytes > 0L)
            val steps = h.states.filterIsInstance<BackupSheetState.Saving>()
                .map { it.done to it.total }
            assertEquals(
                listOf(0 to null, 0 to 2, 1 to 2, 2 to 2),
                steps,
            )
        } finally {
            h.dispose()
        }
    }

    @Test
    fun fileNameFallsBackWhenDisplayNameFailsOrIsBlankAndIsTrimmed() {
        val h = Harness(newTempDir("kouhi-name"))
        try {
            h.snapshot = emptySnapshot()
            h.gateway.displayNameError = SecurityException("provider refused")
            h.controller.open()
            h.controller.saveTo(SAVE_URI)
            assertEquals(BackupSheetState.Saving("Backup file", 0, null), h.state())
            h.drain()
            assertEquals("Backup file", (h.state() as BackupSheetState.Saved).fileName)
            h.controller.close()
            h.controller.open()

            h.gateway.displayNameError = null
            h.gateway.names[OTHER_SAVE_URI] = "   "
            h.controller.saveTo(OTHER_SAVE_URI)
            assertEquals(BackupSheetState.Saving("Backup file", 0, null), h.state())
            h.drain()
            assertEquals("Backup file", (h.state() as BackupSheetState.Saved).fileName)
            h.controller.close()
            h.controller.open()

            h.gateway.names[SAVE_URI] = "  wallet.kouhibak  "
            h.controller.saveTo(SAVE_URI)
            assertEquals(BackupSheetState.Saving("wallet.kouhibak", 0, null), h.state())
            h.drain()
            assertEquals("wallet.kouhibak", (h.state() as BackupSheetState.Saved).fileName)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun saveWriteFailureDeletesPartialFileOrReportsPartialAndTryAgainPicksNewDestination() {
        val h = Harness(newTempDir("kouhi-save-fail"))
        try {
            h.snapshot = populateLibrary(h.target)
            h.gateway.names[SAVE_URI] = SAVE_NAME
            val failing: (String) -> OutputStream = {
                object : OutputStream() {
                    override fun write(b: Int) {
                        throw IOException("No space left on device")
                    }

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        throw IOException("No space left on device")
                    }
                }
            }
            h.gateway.openOutputOverride = failing
            h.controller.open()
            h.controller.saveTo(SAVE_URI)
            h.drain()

            val deleted = h.state() as BackupSheetState.SaveFailed
            assertEquals(SAVE_NAME, deleted.fileName)
            assertTrue(deleted.fileRemoved)
            deleted.reason.res().expect(
                R.string.backup_save_reason_output,
                plain("No space left on device"),
            )
            assertEquals(listOf(SAVE_URI), h.gateway.deleted)
            assertEquals(listOf(SAVE_URI), h.gateway.openOutputUris)

            h.gateway.names[OTHER_SAVE_URI] = "second.kouhibak"
            h.gateway.deleteResults[OTHER_SAVE_URI] = false
            h.controller.saveTo(OTHER_SAVE_URI)
            assertEquals(BackupSheetState.Saving("second.kouhibak", 0, null), h.state())
            h.drain()

            val partial = h.state() as BackupSheetState.SaveFailed
            assertEquals("second.kouhibak", partial.fileName)
            assertFalse(partial.fileRemoved)
            partial.reason.res().expect(
                R.string.backup_save_reason_output,
                plain("No space left on device"),
            )
            assertEquals(1, h.gateway.deleted.count { it == OTHER_SAVE_URI })

            h.gateway.openOutputOverride = null
            h.controller.saveTo(OTHER_SAVE_URI)
            h.drain()
            val saved = h.state() as BackupSheetState.Saved
            assertEquals("second.kouhibak", saved.fileName)
            assertEquals(EXPECTED_COUNTS, saved.counts)
            assertTrue(h.gateway.written.getValue(OTHER_SAVE_URI).size() > 0)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun saveFailuresBeforeOrDuringPrepareExplainWhyWithoutLeavingFilesBehind() {
        val h = Harness(newTempDir("kouhi-save-reasons"))
        try {
            h.controller.open()

            // Library read failure; nothing was opened in the chosen document, so it is kept.
            h.snapshot = emptySnapshot()
            h.readError = IOException("database locked")
            h.gateway.deleteError = SecurityException("delete refused")
            h.gateway.names[SAVE_URI] = SAVE_NAME
            h.controller.saveTo(SAVE_URI)
            h.drain()
            val readFailed = h.state() as BackupSheetState.SaveFailed
            assertFalse(readFailed.fileRemoved)
            readFailed.reason.res().expect(R.string.backup_save_library_read, plain("database locked"))
            assertTrue(h.gateway.deleted.isEmpty())
            assertTrue(h.gateway.openOutputUris.isEmpty())

            // Missing copied file and missing cover are found before opening the output.
            h.readError = null
            h.gateway.deleteError = null
            h.snapshot = populateLibrary(h.target)
            File(h.target.importsDir, "book-one.epub").delete()
            h.controller.saveTo(SAVE_URI)
            h.drain()
            val missingFile = h.state() as BackupSheetState.SaveFailed
            assertFalse(missingFile.fileRemoved)
            missingFile.reason.res().expect(R.string.backup_save_missing_copied_file, plain("Book One"))
            assertTrue(h.gateway.deleted.isEmpty())
            assertTrue(h.gateway.openOutputUris.isEmpty())

            // A missing cover is skipped: the backup succeeds without it and leaves its title in place.
            h.snapshot = populateLibrary(h.target)
            File(h.target.coversDir, "cover-two.jpg").delete()
            h.controller.saveTo(SAVE_URI)
            h.drain()
            val missingCover = h.state() as BackupSheetState.Saved
            assertEquals(EXPECTED_COUNTS.copy(covers = 1), missingCover.counts)
            assertEquals(listOf(SAVE_URI), h.gateway.openOutputUris)
            val savedArchive = String(h.gateway.written.getValue(SAVE_URI).toByteArray(), Charsets.ISO_8859_1)
            assertFalse(savedArchive.contains("covers/cover-two.jpg"))
            assertTrue(savedArchive.contains("covers/cover-one.jpg"))
            h.controller.close()
            h.controller.open()

            // Invalid snapshot (broken status link) is refused before writing.
            val base = populateLibrary(h.target)
            h.snapshot = base.copy(
                items = base.items.map { item ->
                    if (item.id == 10L) item.copy(statusId = 999L) else item
                },
            )
            h.controller.saveTo(SAVE_URI)
            h.drain()
            val invalid = h.state() as BackupSheetState.SaveFailed
            assertFalse(invalid.fileRemoved)
            val invalidReason = invalid.reason.res()
            assertEquals(R.string.backup_save_invalid_snapshot, invalidReason.id)
            assertTrue(invalidReason.args.single() is BackupText.Plain)
            assertEquals(listOf(SAVE_URI), h.gateway.openOutputUris)
            assertTrue(h.gateway.deleted.isEmpty())

            // Output that cannot be opened at all: the chosen document was never written.
            h.snapshot = populateLibrary(h.target)
            h.gateway.openOutputOverride = { throw IOException("Read-only file system") }
            h.controller.saveTo(SAVE_URI)
            h.drain()
            val openFailed = h.state() as BackupSheetState.SaveFailed
            assertFalse(openFailed.fileRemoved)
            openFailed.reason.res().expect(
                R.string.backup_save_reason_output,
                plain("Read-only file system"),
            )
            assertTrue(h.gateway.deleted.isEmpty())
        } finally {
            h.dispose()
        }
    }

    @Test
    fun restoreValidatedBackupReplacesLibraryAndReleasesOnlyUnusedTreePermissions() {
        val root = newTempDir("kouhi-restore")
        val oldInstall = TestInstall(root)
        val oldSnapshot = writeOldLibrary(oldInstall)
        val sourceInstall = TestInstall(newTempDir("kouhi-source"))
        val sourceSnapshot = populateLibrary(sourceInstall)
        val bytes = buildArchiveBytes(sourceInstall, sourceSnapshot)
        val h = Harness(root, initial = oldSnapshot)
        try {
            h.permissions.held += listOf(BOOKS_TREE, SD_TREE, FILES_TREE, NON_TREE_GRANT)
            h.gateway.inputs[OTHER_URI] = bytes
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            assertEquals(BackupSheetState.Checking(SOURCE_NAME), h.state())
            assertEquals(1, h.io.pending)

            h.drain()

            val confirm = h.state() as BackupSheetState.Confirm
            assertEquals(SOURCE_NAME, confirm.fileName)
            assertEquals(bytes.size.toLong(), confirm.archiveSizeBytes)
            assertEquals(1, confirm.currentTitleCount)
            assertEquals(sourceSnapshot.items.size, confirm.manifest.counts.titles)
            assertEquals(EXPECTED_COUNTS, confirm.manifest.counts)
            assertEquals("0.0.1", confirm.manifest.appVersion)
            assertEquals(FIXED_NOW_MS, confirm.manifest.createdAtMs)
            assertEquals(1, h.target.stagingSessions().size)
            assertEquals(1, h.countCalls)
            // Validation stages files only; the old library and files are still untouched.
            assertEquals(listOf("old-book.epub"), h.target.importsDir.list()!!.toList())
            assertEquals(listOf("old-cover.jpg"), h.target.coversDir.list()!!.toList())
            assertEquals(0, h.store.replaceCalls)
            assertEquals(0, h.permissions.lookupCalls)
            assertTrue(h.states.filterIsInstance<BackupSheetState.Checking>().isNotEmpty())
            assertFalse(h.states.any { it is BackupSheetState.Restoring })

            h.controller.confirmRestore()
            assertEquals(BackupSheetState.Restoring(SOURCE_NAME, 0, null), h.state())
            assertEquals(1, h.io.pending)

            h.drain()

            val restored = h.state() as BackupSheetState.Restored
            assertEquals(SOURCE_NAME, restored.fileName)
            assertEquals(EXPECTED_COUNTS, restored.counts)
            assertEquals(
                listOf(
                    BackupSheetState.Restoring(SOURCE_NAME, 0, null),
                    BackupSheetState.Restoring(SOURCE_NAME, 0, 5),
                    BackupSheetState.Restoring(SOURCE_NAME, 1, 5),
                    BackupSheetState.Restoring(SOURCE_NAME, 2, 5),
                    BackupSheetState.Restoring(SOURCE_NAME, 3, 5),
                    BackupSheetState.Restoring(SOURCE_NAME, 4, 5),
                    BackupSheetState.Restoring(SOURCE_NAME, 5, 5),
                ),
                h.states.filterIsInstance<BackupSheetState.Restoring>(),
            )

            assertEquals(1, h.store.replaceCalls)
            assertEquals(listOf("author_asc"), h.store.replaceSorts)
            val stored = h.store.snapshot
            assertEquals(sourceSnapshot.groups, stored.groups)
            assertEquals(sourceSnapshot.itemGroups, stored.itemGroups)
            assertEquals(sourceSnapshot.tags, stored.tags)
            assertEquals(sourceSnapshot.itemTags, stored.itemTags)
            assertEquals(sourceSnapshot.statuses, stored.statuses)
            assertEquals(sourceSnapshot.settings.sortedBy { it.key }, stored.settings)
            assertEquals("author_asc", stored.librarySortOrder)
            assertEquals(3, stored.items.size)

            val book = stored.items.first { it.id == 10L }
            assertEquals("Book One", book.title)
            assertEquals("Author A", book.author)
            assertEquals("Other One", book.otherTitles)
            assertEquals("book", book.type)
            assertEquals("epub", book.format)
            assertEquals(14L, book.sizeBytes)
            assertEquals("A synopsis.", book.synopsis)
            assertEquals(1L, book.statusId)
            assertEquals(100L, book.addedAt)
            assertEquals(200L, book.updatedAt)
            val bookLocation = File(book.location!!)
            assertEquals("epub", bookLocation.extension)
            assertEquals(h.target.importsDir.canonicalPath, bookLocation.parentFile.canonicalPath)
            assertEquals("epub-bytes-one", bookLocation.readText())
            val bookCover = File(book.coverPath!!)
            assertEquals("jpg", bookCover.extension)
            assertEquals(h.target.coversDir.canonicalPath, bookCover.parentFile.canonicalPath)
            assertEquals("cover-one", bookCover.readText())

            val inPlace = stored.items.first { it.id == 11L }
            assertEquals("Read In Place", inPlace.title)
            assertEquals(READ_IN_PLACE_URI, inPlace.location)
            assertNull(inPlace.coverPath)
            assertNull(inPlace.author)

            val pasted = stored.items.first { it.id == 12L }
            assertEquals("Pasted Text = 100%", pasted.title)
            assertEquals("A\nNewline", pasted.author)
            assertEquals("Ünïcode 書名", pasted.otherTitles)
            assertEquals("text-bytes", File(pasted.location!!).readText())
            assertEquals("cover-two", File(pasted.coverPath!!).readText())

            assertFalse(File(h.target.importsDir, "old-book.epub").exists())
            assertFalse(File(h.target.coversDir, "old-cover.jpg").exists())
            assertFalse(h.target.journalFile.exists())
            assertTrue(h.target.stagingSessions().isEmpty())
            assertEquals(1, h.permissions.lookupCalls)
            assertEquals(setOf(SD_TREE, FILES_TREE), h.permissions.released.toSet())
            assertEquals(listOf(BOOKS_TREE, NON_TREE_GRANT), h.permissions.held)

            h.controller.close()
            assertEquals(BackupSheetState.Closed, h.state())
            h.drain()
            assertEquals(1, h.gateway.openInputUris.size)
            assertEquals(1, h.store.replaceCalls)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun restoreDatabaseFailureKeepsStagedFilesAndRetryRestoresWithoutReopening() {
        val root = newTempDir("kouhi-restore-retry")
        val oldInstall = TestInstall(root)
        val oldSnapshot = writeOldLibrary(oldInstall)
        val h = Harness(root, initial = oldSnapshot)
        try {
            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()
            assertTrue(h.state() is BackupSheetState.Confirm)
            assertEquals(1, h.target.stagingSessions().size)

            h.store.failNextReplace = IllegalStateException("database is locked")
            h.controller.confirmRestore()
            h.drain()

            val failed = h.state() as BackupSheetState.RestoreFailed
            assertEquals(SOURCE_NAME, failed.fileName)
            assertTrue(failed.canRetry)
            assertFalse(failed.freeSpaceHint)
            failed.reason.res().expect(
                R.string.backup_restore_failed_reason,
                BackupText.Res(
                    R.string.backup_restore_stage_database,
                    listOf(plain("database is locked")),
                ),
            )
            assertEquals(1, h.store.replaceCalls)
            assertEquals(oldSnapshot, h.store.snapshot)
            assertTrue(File(h.target.importsDir, "old-book.epub").isFile)
            assertTrue(File(h.target.coversDir, "old-cover.jpg").isFile)
            assertEquals(listOf("old-book.epub"), h.target.importsDir.list()!!.toList())
            assertEquals(listOf("old-cover.jpg"), h.target.coversDir.list()!!.toList())
            assertFalse(h.target.journalFile.exists())
            assertEquals(1, h.target.stagingSessions().size)
            assertTrue(h.target.stagedFileCount() >= 4)
            assertEquals(0, h.permissions.lookupCalls)
            assertEquals(1, h.gateway.openInputUris.size)

            h.controller.retryRestore()
            assertEquals(BackupSheetState.Restoring(SOURCE_NAME, 0, null), h.state())
            assertEquals(1, h.io.pending)
            h.drain()

            val restored = h.state() as BackupSheetState.Restored
            assertEquals(SOURCE_NAME, restored.fileName)
            assertEquals(EXPECTED_COUNTS, restored.counts)
            assertEquals(2, h.store.replaceCalls)
            assertEquals(listOf("author_asc"), h.store.replaceSorts)
            assertEquals(1, h.gateway.openInputUris.size)
            assertFalse(h.target.journalFile.exists())
            assertTrue(h.target.stagingSessions().isEmpty())
            assertFalse(File(h.target.importsDir, "old-book.epub").exists())
            assertFalse(File(h.target.coversDir, "old-cover.jpg").exists())
            assertTrue(h.store.snapshot.items.any { it.title == "Book One" })
            assertEquals(13, h.states.filterIsInstance<BackupSheetState.Restoring>().size)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun restoreCopyFailureShowsFreeSpaceHintAndRetrySucceedsWithSameStagedFiles() {
        val root = newTempDir("kouhi-restore-space")
        var failCopies = true
        val h = Harness(
            root,
            copyFile = { source, target ->
                if (failCopies) throw IOException("No space left on device")
                source.inputStream().use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            },
        )
        try {
            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()
            assertTrue(h.state() is BackupSheetState.Confirm)

            h.controller.confirmRestore()
            h.drain()

            val failed = h.state() as BackupSheetState.RestoreFailed
            assertTrue(failed.canRetry)
            assertTrue(failed.freeSpaceHint)
            failed.reason.res().expect(
                R.string.backup_restore_failed_reason,
                BackupText.Res(
                    R.string.backup_restore_stage_copy_cover,
                    listOf(plain("No space left on device")),
                ),
            )
            assertTrue(h.store.snapshot.items.isEmpty())
            assertEquals(0, h.store.replaceCalls)
            assertEquals(1, h.target.stagingSessions().size)
            assertTrue(h.target.importsDir.list()!!.isEmpty())
            assertTrue(h.target.coversDir.list()!!.isEmpty())
            assertFalse(h.target.journalFile.exists())

            failCopies = false
            h.controller.retryRestore()
            assertEquals(BackupSheetState.Restoring(SOURCE_NAME, 0, null), h.state())
            h.drain()

            assertEquals(
                BackupSheetState.Restored(SOURCE_NAME, EXPECTED_COUNTS),
                h.state(),
            )
            assertEquals(1, h.gateway.openInputUris.size)
            assertTrue(h.target.stagingSessions().isEmpty())
            assertEquals(3, h.store.snapshot.items.size)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun confirmCountFailureRetriesThroughCheckingWithSameStagedBackupAndCloseDiscards() {
        val h = Harness(newTempDir("kouhi-count-fail"))
        try {
            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.countError = IllegalStateException("count failed")
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()

            val failed = h.state() as BackupSheetState.RestoreFailed
            assertEquals(SOURCE_NAME, failed.fileName)
            assertTrue(failed.canRetry)
            assertFalse(failed.freeSpaceHint)
            failed.reason.res().expect(R.string.backup_restore_failed_generic, plain("count failed"))
            assertEquals(1, h.countCalls)
            assertEquals(1, h.gateway.openInputUris.size)
            assertTrue(h.states.none { it is BackupSheetState.Confirm })
            val stagedDir = h.target.stagingSessions().single()

            h.countError = null
            h.controller.retryRestore()
            assertEquals(BackupSheetState.Checking(SOURCE_NAME), h.state())
            assertEquals(1, h.io.pending)
            h.drain()

            val confirm = h.state() as BackupSheetState.Confirm
            assertEquals(0, confirm.currentTitleCount)
            assertEquals(EXPECTED_COUNTS, confirm.manifest.counts)
            assertEquals(2, h.countCalls)
            assertEquals(1, h.gateway.openInputUris.size)
            assertEquals(listOf(stagedDir), h.target.stagingSessions())
            assertEquals(2, h.states.filterIsInstance<BackupSheetState.Checking>().size)

            h.controller.close()
            assertEquals(BackupSheetState.Closed, h.state())
            assertTrue(h.target.stagingSessions().isNotEmpty())
            h.drain()
            assertTrue(h.target.stagingSessions().isEmpty())
            h.controller.confirmRestore()
            h.controller.retryRestore()
            assertEquals(BackupSheetState.Closed, h.state())
            assertEquals(0, h.store.replaceCalls)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun validationOpenFailureRetriesAndChoosingAnotherFileReleasesOldStaging() {
        val h = Harness(newTempDir("kouhi-open-retry"))
        try {
            val gateway = h.gateway
            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            var failOpen = true
            gateway.openInputOverride = { uri ->
                if (failOpen) throw IOException("permission revoked")
                ByteArrayInputStream(gateway.inputs.getValue(uri))
            }
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            assertEquals(BackupSheetState.Checking(SOURCE_NAME), h.state())
            h.drain()

            val failed = h.state() as BackupSheetState.RestoreFailed
            assertTrue(failed.canRetry)
            assertFalse(failed.freeSpaceHint)
            failed.reason.res().expect(R.string.backup_restore_source_open, plain("permission revoked"))
            assertEquals(listOf(OTHER_URI), h.gateway.openInputUris)
            assertTrue(h.target.stagingSessions().isEmpty())

            failOpen = false
            h.controller.retryRestore()
            assertEquals(BackupSheetState.Checking(SOURCE_NAME), h.state())
            h.drain()
            assertTrue(h.state() is BackupSheetState.Confirm)
            assertEquals(2, h.gateway.openInputUris.size)
            val oldStaging = h.target.stagingSessions().single()

            h.gateway.inputs[OTHER_SAVE_URI] = sourceBackup(sortOrder = "title_asc")
            h.gateway.names[OTHER_SAVE_URI] = "second-backup.kouhibak"
            h.controller.chooseRestoreFile(OTHER_SAVE_URI)
            assertEquals(BackupSheetState.Checking("second-backup.kouhibak"), h.state())
            assertEquals(2, h.io.pending)
            h.drain()

            val confirm = h.state() as BackupSheetState.Confirm
            assertEquals("second-backup.kouhibak", confirm.fileName)
            assertFalse(oldStaging.exists())
            assertEquals(1, h.target.stagingSessions().size)
            assertFalse(h.target.stagingSessions().single().name == oldStaging.name)
            assertEquals(3, h.gateway.openInputUris.size)

            h.controller.close()
            h.drain()
            assertTrue(h.target.stagingSessions().isEmpty())
        } finally {
            h.dispose()
        }
    }

    @Test
    fun stagingFailureIsRetryableAndCloseFromConfirmDiscardsStaging() {
        val h = Harness(newTempDir("kouhi-staging-fail"))
        try {
            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.target.stagingRoot.parentFile.mkdirs()
            h.target.stagingRoot.writeText("not a directory")
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()

            val failed = h.state() as BackupSheetState.RestoreFailed
            assertTrue(failed.canRetry)
            assertFalse(failed.freeSpaceHint)
            failed.reason.res().expect(
                R.string.backup_restore_failed_reason,
                BackupText.Res(
                    R.string.backup_restore_stage_staging,
                    listOf(plain("Could not create backup staging storage")),
                ),
            )
            assertEquals(1, h.gateway.openInputUris.size)
            assertEquals(0, h.countCalls)

            h.target.stagingRoot.delete()
            h.controller.retryRestore()
            h.drain()
            assertTrue(h.state() is BackupSheetState.Confirm)
            assertEquals(2, h.gateway.openInputUris.size)
            assertEquals(1, h.countCalls)
            assertEquals(1, h.target.stagingSessions().size)

            h.controller.close()
            assertEquals(BackupSheetState.Closed, h.state())
            h.drain()
            assertTrue(h.target.stagingSessions().isEmpty())
        } finally {
            h.dispose()
        }
    }

    @Test
    fun closeFromRestoreFailedDiscardsStagingAndClearsPendingRetry() {
        val h = Harness(newTempDir("kouhi-close-failed"))
        try {
            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.countError = IllegalStateException("count failed")
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()
            assertTrue(h.state() is BackupSheetState.RestoreFailed)
            assertEquals(1, h.target.stagingSessions().size)

            h.controller.close()
            assertEquals(BackupSheetState.Closed, h.state())
            h.drain()
            assertTrue(h.target.stagingSessions().isEmpty())

            h.countError = null
            h.controller.retryRestore()
            h.controller.confirmRestore()
            h.drain()
            assertEquals(BackupSheetState.Closed, h.state())
            assertEquals(1, h.gateway.openInputUris.size)
            assertEquals(0, h.store.replaceCalls)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun rejectedArchivesExplainWhyClearPendingAndLeaveNothingStaged() {
        val h = Harness(newTempDir("kouhi-rejected"))
        try {
            h.controller.open()

            h.gateway.inputs[SAVE_URI] = zipOf("../evil" to byteArrayOf(1))
            h.gateway.names[SAVE_URI] = "unsafe.kouhibak"
            h.controller.chooseRestoreFile(SAVE_URI)
            h.drain()
            val unsafe = h.state() as BackupSheetState.RestoreRejected
            assertEquals("unsafe.kouhibak", unsafe.fileName)
            assertEquals(RestoreRejectCategory.REJECTED, unsafe.category)
            unsafe.reason.res().expect(R.string.backup_rejected_unsafe_path, plain("../evil"))
            assertTrue(h.target.stagingSessions().isEmpty())
            h.controller.confirmRestore()
            h.controller.retryRestore()
            assertEquals(unsafe, h.state())

            h.gateway.inputs[OTHER_URI] = zipOf(
                "manifest" to byteArrayOf(1),
                "notes.txt" to byteArrayOf(1),
            )
            h.gateway.names[OTHER_URI] = "notes.kouhibak"
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()
            val unknown = h.state() as BackupSheetState.RestoreRejected
            assertEquals("notes.kouhibak", unknown.fileName)
            assertEquals(RestoreRejectCategory.REJECTED, unknown.category)
            unknown.reason.res().expect(R.string.backup_rejected_unknown_entry, plain("notes.txt"))

            h.gateway.inputs[OTHER_URI] = zipOf("notes.txt" to byteArrayOf(1))
            h.gateway.names[OTHER_URI] = "notes-only.kouhibak"
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()
            val notKouhi = h.state() as BackupSheetState.RestoreRejected
            assertEquals("notes-only.kouhibak", notKouhi.fileName)
            assertEquals(RestoreRejectCategory.NOT_BACKUP, notKouhi.category)
            notKouhi.reason.res().expect(R.string.backup_not_backup_no_manifest)

            h.gateway.inputs[OTHER_SAVE_URI] = zipOf()
            h.gateway.names[OTHER_SAVE_URI] = "empty.kouhibak"
            h.controller.chooseRestoreFile(OTHER_SAVE_URI)
            h.drain()
            val empty = h.state() as BackupSheetState.RestoreRejected
            assertEquals(RestoreRejectCategory.NOT_BACKUP, empty.category)
            empty.reason.res().expect(R.string.backup_not_backup_no_manifest)

            h.gateway.inputs[OTHER_URI] = sourceBackup(appVersion = "2.0.0")
            h.gateway.names[OTHER_URI] = "newer.kouhibak"
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()
            val newer = h.state() as BackupSheetState.RestoreRejected
            assertEquals(RestoreRejectCategory.REJECTED, newer.category)
            newer.reason.res().expect(
                R.string.backup_rejected_newer_app,
                plain("2.0.0"),
                plain("0.0.1"),
            )
            assertTrue(h.target.stagingSessions().isEmpty())
            assertEquals(5, h.gateway.openInputUris.size)
            assertEquals(0, h.countCalls)

            h.controller.close()
            assertEquals(BackupSheetState.Closed, h.state())
        } finally {
            h.dispose()
        }
    }

    @Test
    fun emptyBackupRestoresToAnEmptyLibraryAndClearsOldFilesAndSort() {
        val root = newTempDir("kouhi-empty-restore")
        val oldInstall = TestInstall(root)
        val oldSnapshot = writeOldLibrary(oldInstall)
        val h = Harness(root, initial = oldSnapshot)
        try {
            h.gateway.inputs[OTHER_URI] = sourceBackup(snapshot = emptySnapshot(sortOrder = null))
            h.gateway.names[OTHER_URI] = "empty.kouhibak"
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()

            val confirm = h.state() as BackupSheetState.Confirm
            assertEquals(zeroCounts, confirm.manifest.counts)
            assertEquals(1, confirm.currentTitleCount)

            h.controller.confirmRestore()
            h.drain()

            val restored = h.state() as BackupSheetState.Restored
            assertEquals("empty.kouhibak", restored.fileName)
            assertEquals(zeroCounts, restored.counts)
            val stored = h.store.snapshot
            assertTrue(stored.items.isEmpty())
            assertTrue(stored.groups.isEmpty())
            assertTrue(stored.itemGroups.isEmpty())
            assertTrue(stored.tags.isEmpty())
            assertTrue(stored.itemTags.isEmpty())
            assertTrue(stored.statuses.isEmpty())
            assertTrue(stored.settings.isEmpty())
            assertNull(stored.librarySortOrder)
            assertEquals(listOf<String?>(null), h.store.replaceSorts)
            assertFalse(File(h.target.importsDir, "old-book.epub").exists())
            assertFalse(File(h.target.coversDir, "old-cover.jpg").exists())
            assertTrue(h.target.importsDir.list()!!.isEmpty())
            assertTrue(h.target.coversDir.list()!!.isEmpty())
            assertTrue(h.target.stagingSessions().isEmpty())
            assertFalse(h.target.journalFile.exists())
            assertEquals(1, h.permissions.lookupCalls)
            assertTrue(h.permissions.released.isEmpty())
        } finally {
            h.dispose()
        }
    }

    @Test
    fun importWorkBlocksSaveAndRestoreAndBackupWorkHoldsTheSameLockWhileBusy() {
        val h = Harness(newTempDir("kouhi-work-lock"))
        try {
            h.snapshot = populateLibrary(h.target)
            h.gateway.names[SAVE_URI] = SAVE_NAME
            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.controller.open()

            val import = h.workLock.tryBegin(LibraryWorkKind.IMPORT)!!
            h.controller.saveTo(SAVE_URI)
            assertEquals(BackupSheetState.Idle, h.state())
            assertTrue(h.gateway.openOutputUris.isEmpty())
            assertEquals(0, h.io.pending)
            h.controller.chooseRestoreFile(OTHER_URI)
            assertEquals(BackupSheetState.Idle, h.state())
            assertEquals(0, h.io.pending)
            assertEquals(LibraryWorkKind.IMPORT, h.workLock.owner.value)
            import.release()

            h.controller.saveTo(SAVE_URI)
            assertEquals(BackupSheetState.Saving(SAVE_NAME, 0, null), h.state())
            assertEquals(LibraryWorkKind.BACKUP, h.workLock.owner.value)
            assertNull(h.workLock.tryBegin(LibraryWorkKind.IMPORT))
            h.drain()
            assertTrue(h.state() is BackupSheetState.Saved)
            assertNull(h.workLock.owner.value)
            h.controller.close()

            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            assertEquals(BackupSheetState.Checking(SOURCE_NAME), h.state())
            assertEquals(LibraryWorkKind.BACKUP, h.workLock.owner.value)
            assertNull(h.workLock.tryBegin(LibraryWorkKind.IMPORT))
            h.drain()
            assertTrue(h.state() is BackupSheetState.Confirm)
            assertNull(h.workLock.owner.value)

            val duringConfirm = h.workLock.tryBegin(LibraryWorkKind.IMPORT)!!
            h.controller.confirmRestore()
            assertTrue(h.state() is BackupSheetState.Confirm)
            assertEquals(0, h.store.replaceCalls)
            duringConfirm.release()

            h.controller.confirmRestore()
            assertEquals(BackupSheetState.Restoring(SOURCE_NAME, 0, null), h.state())
            assertEquals(LibraryWorkKind.BACKUP, h.workLock.owner.value)
            h.drain()
            assertTrue(h.state() is BackupSheetState.Restored)
            assertNull(h.workLock.owner.value)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun importWorkBlocksRetrySaveAndRetryRestoreUntilItFinishes() {
        val root = newTempDir("kouhi-work-lock-retry")
        val oldInstall = TestInstall(root)
        val oldSnapshot = writeOldLibrary(oldInstall)
        val h = Harness(root, initial = oldSnapshot)
        try {
            h.snapshot = populateLibrary(h.target)
            h.gateway.names[SAVE_URI] = SAVE_NAME
            h.gateway.openOutputOverride = { throw IOException("Read-only file system") }
            h.controller.open()
            h.controller.saveTo(SAVE_URI)
            h.drain()
            assertTrue(h.state() is BackupSheetState.SaveFailed)
            assertNull(h.workLock.owner.value)

            val importBeforeRetry = h.workLock.tryBegin(LibraryWorkKind.IMPORT)!!
            h.controller.saveTo(OTHER_SAVE_URI)
            assertTrue(h.state() is BackupSheetState.SaveFailed)
            assertEquals(1, h.gateway.openOutputUris.size)
            assertEquals(0, h.io.pending)
            importBeforeRetry.release()

            h.gateway.openOutputOverride = null
            h.gateway.names[OTHER_SAVE_URI] = "second.kouhibak"
            h.controller.saveTo(OTHER_SAVE_URI)
            assertEquals(BackupSheetState.Saving("second.kouhibak", 0, null), h.state())
            h.drain()
            assertTrue(h.state() is BackupSheetState.Saved)
            assertNull(h.workLock.owner.value)

            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.controller.close()
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()
            assertTrue(h.state() is BackupSheetState.Confirm)
            h.store.failNextReplace = IllegalStateException("database is locked")
            h.controller.confirmRestore()
            h.drain()
            assertTrue(h.state() is BackupSheetState.RestoreFailed)
            assertNull(h.workLock.owner.value)

            val importBeforeRestoreRetry = h.workLock.tryBegin(LibraryWorkKind.IMPORT)!!
            h.controller.retryRestore()
            assertTrue(h.state() is BackupSheetState.RestoreFailed)
            assertEquals(1, h.store.replaceCalls)
            assertEquals(0, h.io.pending)
            importBeforeRestoreRetry.release()

            h.controller.retryRestore()
            assertEquals(BackupSheetState.Restoring(SOURCE_NAME, 0, null), h.state())
            assertEquals(LibraryWorkKind.BACKUP, h.workLock.owner.value)
            h.drain()
            assertTrue(h.state() is BackupSheetState.Restored)
            assertNull(h.workLock.owner.value)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun busyStatesIgnoreCloseBackScrimOtherActionsAndSecondLaunch() {
        val h = Harness(newTempDir("kouhi-busy"))
        try {
            h.gateway.names[SAVE_URI] = SAVE_NAME
            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.controller.open()

            h.controller.saveTo(SAVE_URI)
            assertEquals(BackupSheetState.Saving(SAVE_NAME, 0, null), h.state())
            assertTrue(h.controller.state.value.isBusy)
            h.controller.close()
            h.controller.chooseRestoreFile(OTHER_URI)
            h.controller.confirmRestore()
            h.controller.retryRestore()
            h.controller.saveTo(OTHER_SAVE_URI)
            assertEquals(BackupSheetState.Saving(SAVE_NAME, 0, null), h.state())
            assertEquals(1, h.io.pending)
            h.drain()
            assertTrue(h.state() is BackupSheetState.Saved)
            h.controller.close()
            assertEquals(BackupSheetState.Closed, h.state())

            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            assertEquals(BackupSheetState.Checking(SOURCE_NAME), h.state())
            assertTrue(h.controller.state.value.isBusy)
            h.controller.close()
            h.controller.chooseRestoreFile(OTHER_SAVE_URI)
            h.controller.saveTo(SAVE_URI)
            h.controller.confirmRestore()
            h.controller.retryRestore()
            assertEquals(BackupSheetState.Checking(SOURCE_NAME), h.state())
            assertEquals(1, h.io.pending)
            h.drain()
            assertTrue(h.state() is BackupSheetState.Confirm)

            h.controller.saveTo(SAVE_URI)
            assertEquals(1, h.gateway.openInputUris.size)
            assertEquals(listOf(SAVE_URI), h.gateway.openOutputUris)
            h.controller.confirmRestore()
            assertEquals(BackupSheetState.Restoring(SOURCE_NAME, 0, null), h.state())
            assertTrue(h.controller.state.value.isBusy)
            h.controller.close()
            h.controller.confirmRestore()
            h.controller.retryRestore()
            h.controller.chooseRestoreFile(OTHER_URI)
            assertEquals(BackupSheetState.Restoring(SOURCE_NAME, 0, null), h.state())
            assertEquals(1, h.io.pending)
            h.drain()
            assertTrue(h.state() is BackupSheetState.Restored)
            h.controller.close()
            assertEquals(BackupSheetState.Closed, h.state())
            assertEquals(1, h.store.replaceCalls)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun restoreStillFinishesWhenPermissionLookupFails() {
        val h = Harness(newTempDir("kouhi-permission-error"))
        try {
            h.gateway.inputs[OTHER_URI] = sourceBackup()
            h.gateway.names[OTHER_URI] = SOURCE_NAME
            h.permissions.failLookup = SecurityException("resolver unavailable")
            h.controller.open()
            h.controller.chooseRestoreFile(OTHER_URI)
            h.drain()
            h.controller.confirmRestore()
            h.drain()

            assertEquals(BackupSheetState.Restored(SOURCE_NAME, EXPECTED_COUNTS), h.state())
            assertEquals(1, h.permissions.lookupCalls)
            assertTrue(h.permissions.released.isEmpty())
            assertTrue(h.target.stagingSessions().isEmpty())
            assertEquals(3, h.store.snapshot.items.size)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun startupCleanupLaunchAndEnsureReadyRunOnceAndClearLeftoverFiles() {
        val h = Harness(newTempDir("kouhi-startup"))
        try {
            val newLeftover = File(h.target.importsDir, "new-leftover.epub")
                .apply { writeBytes("new".toByteArray()) }
            val oldKept = File(h.target.importsDir, "old-kept.epub")
                .apply { writeBytes("old".toByteArray()) }
            val session = File(h.target.stagingRoot, "session-crashed")
            session.mkdirs()
            File(session, "staged.bin").writeBytes("staged".toByteArray())

            fun encode(path: String): String =
                Base64.getUrlEncoder().withoutPadding().encodeToString(path.toByteArray(Charsets.UTF_8))

            h.target.journalFile.writeText(
                "KOUHI_RESTORE_JOURNAL\n" +
                    "version=1\n" +
                    "old=${encode("imports/old-kept.epub")}\n" +
                    "new=${encode("imports/new-leftover.epub")}\n",
            )

            h.cleanup.launch()
            runBlocking { h.cleanup.ensureReady() }

            assertFalse(newLeftover.exists())
            assertTrue(oldKept.isFile)
            assertFalse(h.target.journalFile.exists())
            assertTrue(h.target.stagingSessions().isEmpty())

            // Cleanup runs once; later leftovers are left for the next app start.
            val laterSession = File(h.target.stagingRoot, "session-later").apply { mkdirs() }
            val laterFile = File(laterSession, "staged.bin").apply { writeBytes("later".toByteArray()) }
            h.cleanup.launch()
            runBlocking { h.cleanup.ensureReady() }
            assertTrue(laterFile.isFile)
            assertTrue(laterSession.isDirectory)
        } finally {
            h.dispose()
        }
    }

    @Test
    fun startupCleanupClearsStagingEvenWithoutAJournal() {
        val h = Harness(newTempDir("kouhi-startup-staging"))
        try {
            val session = File(h.target.stagingRoot, "session-only")
            session.mkdirs()
            File(session, "entry-0.bin").writeBytes(byteArrayOf(1, 2, 3))
            runBlocking { h.cleanup.ensureReady() }
            assertTrue(h.target.stagingSessions().isEmpty())
            assertTrue(h.target.stagingRoot.listFiles()!!.isEmpty())
        } finally {
            h.dispose()
        }
    }
}
