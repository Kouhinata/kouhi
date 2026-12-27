package io.github.kouhinata.kouhi.feature.settings

import io.github.kouhinata.kouhi.core.database.LibraryWorkKind
import io.github.kouhinata.kouhi.core.database.LibraryWorkLease
import io.github.kouhinata.kouhi.core.database.LibraryWorkLock
import io.github.kouhinata.kouhi.core.repository.BackupArchiveReader
import io.github.kouhinata.kouhi.core.repository.BackupArchiveWriter
import io.github.kouhinata.kouhi.core.repository.BackupNaming
import io.github.kouhinata.kouhi.core.repository.BackupValidationException
import io.github.kouhinata.kouhi.core.repository.LibrarySnapshot
import io.github.kouhinata.kouhi.core.repository.RestoreEngine
import io.github.kouhinata.kouhi.core.repository.ValidatedBackup
import io.github.kouhinata.kouhi.core.repository.folderPermissionsToReleaseAfterRestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs the T-109 Backup sheet state machine: saving, full validation, confirmation,
 * restore with the same staged copy on retry, cleanup and folder-permission release.
 * Pure Kotlin so CI JVM tests can drive every path with fake gateway, files and time.
 */
internal class BackupController(
    private val readSnapshot: suspend () -> LibrarySnapshot,
    private val currentTitleCount: suspend () -> Int,
    private val restoreEngine: RestoreEngine,
    private val folders: BackupFolders,
    private val gateway: BackupFileGateway,
    private val permissionStore: BackupPermissionStore,
    private val cleanup: BackupStartupCleanup,
    private val clock: BackupClock,
    private val appVersion: String,
    private val unknownFileName: String,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val workLock: LibraryWorkLock,
) {
    private enum class RestoreFailurePoint {
        VALIDATE,
        CONFIRM_READ,
        RESTORE,
    }

    private class PendingRestore(
        val sourceUri: String,
        val fileName: String,
    ) {
        var validated: ValidatedBackup? = null
        var failurePoint: RestoreFailurePoint? = null
    }

    private val _state = MutableStateFlow<BackupSheetState>(BackupSheetState.Closed)
    val state: StateFlow<BackupSheetState> = _state.asStateFlow()

    @Volatile
    private var pendingRestore: PendingRestore? = null

    fun open() {
        if (_state.value is BackupSheetState.Closed) {
            _state.value = BackupSheetState.Idle
        }
    }

    fun suggestedFileName(): String = BackupNaming.defaultFileName(clock.nowMs())

    fun close() {
        if (_state.value.isBusy) return
        releasePending()
        _state.value = BackupSheetState.Closed
    }

    fun saveTo(uri: String) {
        val current = _state.value
        if (current !is BackupSheetState.Idle && current !is BackupSheetState.SaveFailed) return
        val lease = workLock.tryBegin(LibraryWorkKind.BACKUP) ?: return
        try {
            releasePending()
            val fileName = displayName(uri)
            _state.value = BackupSheetState.Saving(fileName = fileName, done = 0, total = null)
            launchBackupWork(lease) {
                performSave(uri, fileName)
            }
        } catch (error: Throwable) {
            lease.release()
            throw error
        }
    }

    fun chooseRestoreFile(uri: String) {
        if (_state.value.isBusy) return
        val lease = workLock.tryBegin(LibraryWorkKind.BACKUP) ?: return
        try {
            releasePending()
            val pending = PendingRestore(sourceUri = uri, fileName = displayName(uri))
            startValidation(pending, lease)
        } catch (error: Throwable) {
            lease.release()
            throw error
        }
    }

    fun confirmRestore() {
        val current = _state.value as? BackupSheetState.Confirm ?: return
        val pending = pendingRestore ?: return
        val validated = pending.validated ?: return
        val lease = workLock.tryBegin(LibraryWorkKind.BACKUP) ?: return
        try {
            _state.value = BackupSheetState.Restoring(current.fileName, done = 0, total = null)
            launchBackupWork(lease) {
                runRestore(pending, validated)
            }
        } catch (error: Throwable) {
            lease.release()
            throw error
        }
    }

    fun retryRestore() {
        val current = _state.value as? BackupSheetState.RestoreFailed ?: return
        if (!current.canRetry) return
        val pending = pendingRestore ?: return
        when (pending.failurePoint) {
            RestoreFailurePoint.VALIDATE -> {
                val lease = workLock.tryBegin(LibraryWorkKind.BACKUP) ?: return
                try {
                    startValidation(pending, lease)
                } catch (error: Throwable) {
                    lease.release()
                    throw error
                }
            }
            RestoreFailurePoint.CONFIRM_READ -> {
                if (pending.validated == null) return
                val lease = workLock.tryBegin(LibraryWorkKind.BACKUP) ?: return
                try {
                    _state.value = BackupSheetState.Checking(pending.fileName)
                    launchBackupWork(lease) {
                        prepareConfirm(pending)
                    }
                } catch (error: Throwable) {
                    lease.release()
                    throw error
                }
            }
            RestoreFailurePoint.RESTORE -> {
                val validated = pending.validated ?: return
                val lease = workLock.tryBegin(LibraryWorkKind.BACKUP) ?: return
                try {
                    _state.value = BackupSheetState.Restoring(pending.fileName, done = 0, total = null)
                    launchBackupWork(lease) {
                        runRestore(pending, validated)
                    }
                } catch (error: Throwable) {
                    lease.release()
                    throw error
                }
            }
            null -> Unit
        }
    }

    /** Runs one backup task off the main thread and frees the shared lock when it settles. */
    private fun launchBackupWork(lease: LibraryWorkLease, block: suspend () -> Unit) {
        val job = scope.launch(ioDispatcher) { block() }
        job.invokeOnCompletion { lease.release() }
    }

    private fun displayName(uri: String): String {
        val raw = try {
            gateway.displayName(uri)
        } catch (_: Exception) {
            null
        }
        return raw?.trim()?.takeIf { it.isNotEmpty() } ?: unknownFileName
    }

    private fun releasePending() {
        val pending = pendingRestore ?: return
        pendingRestore = null
        val validated = pending.validated ?: return
        scope.launch(ioDispatcher) {
            discardValidated(validated)
        }
    }

    private fun discardValidated(validated: ValidatedBackup) {
        try {
            BackupArchiveReader.discard(validated)
        } catch (_: Exception) {
        }
    }

    private suspend fun performSave(uri: String, fileName: String) {
        val snapshot = try {
            cleanup.ensureReady()
            readSnapshot()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            failSave(uri, fileName, mapLibraryReadFailure(error), outputOpened = false)
            return
        }
        val plan = try {
            BackupArchiveWriter.prepare(snapshot, folders.importsDir, folders.coversDir)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            failSave(uri, fileName, mapSaveFailure(error), outputOpened = false)
            return
        }
        val output = try {
            gateway.openOutput(uri)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            failSave(
                uri = uri,
                fileName = fileName,
                reason = backupRes(
                    R.string.backup_save_reason_output,
                    backupDetail(error.localizedMessage),
                ),
                outputOpened = false,
            )
            return
        }
        val result = try {
            BackupArchiveWriter.write(
                plan = plan,
                appVersion = appVersion,
                createdAtMs = clock.nowMs(),
                output = output,
                onProgress = { done, total ->
                    _state.value = BackupSheetState.Saving(fileName, done, total)
                },
            )
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            failSave(uri, fileName, mapSaveFailure(error), outputOpened = true)
            return
        }
        _state.value = BackupSheetState.Saved(
            fileName = fileName,
            counts = result.manifest.counts,
            fileSizeBytes = result.fileSizeBytes,
        )
    }

    private fun failSave(
        uri: String,
        fileName: String,
        reason: BackupText,
        outputOpened: Boolean,
    ) {
        val removed = if (outputOpened) {
            try {
                gateway.delete(uri)
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
        _state.value = BackupSheetState.SaveFailed(
            fileName = fileName,
            reason = reason,
            fileRemoved = removed,
        )
    }

    private fun startValidation(pending: PendingRestore, lease: LibraryWorkLease) {
        pending.validated = null
        pending.failurePoint = null
        pendingRestore = pending
        _state.value = BackupSheetState.Checking(pending.fileName)
        launchBackupWork(lease) {
            validateAndPrepare(pending)
        }
    }

    private suspend fun validateAndPrepare(pending: PendingRestore) {
        try {
            cleanup.ensureReady()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            failRestoreBeforeChange(
                pending = pending,
                point = RestoreFailurePoint.VALIDATE,
                reason = mapRestoreFailure(error),
                freeSpaceHint = isOutOfSpace(error),
            )
            return
        }
        var validated: ValidatedBackup? = null
        try {
            gateway.openInput(pending.sourceUri).use { input ->
                validated = BackupArchiveReader.validate(input, folders.stagingRoot, appVersion)
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            validated?.let(::discardValidated)
            handleValidationError(pending, error)
            return
        }
        val ready = validated ?: return
        pending.validated = ready
        prepareConfirm(pending)
    }

    private fun handleValidationError(pending: PendingRestore, error: Throwable) {
        if (error is BackupValidationException) {
            when (val outcome = mapValidationFailure(error)) {
                is ValidationOutcome.Rejected -> {
                    if (pendingRestore === pending) pendingRestore = null
                    _state.value = BackupSheetState.RestoreRejected(
                        fileName = pending.fileName,
                        category = outcome.category,
                        reason = outcome.reason,
                    )
                }
                is ValidationOutcome.Failed -> failRestoreBeforeChange(
                    pending = pending,
                    point = RestoreFailurePoint.VALIDATE,
                    reason = outcome.reason,
                    freeSpaceHint = outcome.freeSpaceHint,
                )
            }
        } else {
            failRestoreBeforeChange(
                pending = pending,
                point = RestoreFailurePoint.VALIDATE,
                reason = mapRestoreOpenFailure(error),
                freeSpaceHint = isOutOfSpace(error),
            )
        }
    }

    private suspend fun prepareConfirm(pending: PendingRestore) {
        val validated = pending.validated ?: return
        val currentCount = try {
            currentTitleCount()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            failRestoreBeforeChange(
                pending = pending,
                point = RestoreFailurePoint.CONFIRM_READ,
                reason = mapRestoreFailure(error),
                freeSpaceHint = isOutOfSpace(error),
            )
            return
        }
        pending.failurePoint = null
        _state.value = BackupSheetState.Confirm(
            fileName = pending.fileName,
            manifest = validated.manifest,
            archiveSizeBytes = validated.archiveSizeBytes,
            currentTitleCount = currentCount,
        )
    }

    private fun failRestoreBeforeChange(
        pending: PendingRestore,
        point: RestoreFailurePoint,
        reason: BackupText,
        freeSpaceHint: Boolean,
    ) {
        pending.failurePoint = point
        _state.value = BackupSheetState.RestoreFailed(
            fileName = pending.fileName,
            reason = reason,
            freeSpaceHint = freeSpaceHint,
            canRetry = true,
        )
    }

    private suspend fun runRestore(pending: PendingRestore, validated: ValidatedBackup) {
        val result = try {
            restoreEngine.restore(validated) { done, total ->
                _state.value = BackupSheetState.Restoring(pending.fileName, done, total)
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            pending.validated = validated
            pending.failurePoint = RestoreFailurePoint.RESTORE
            _state.value = BackupSheetState.RestoreFailed(
                fileName = pending.fileName,
                reason = mapRestoreFailure(error),
                freeSpaceHint = isOutOfSpace(error),
                canRetry = true,
            )
            return
        }
        withContext(NonCancellable) {
            try {
                val held = permissionStore.persistedReadPermissions()
                val restoredLocations = result.restored.items.map { it.location }
                val release = folderPermissionsToReleaseAfterRestore(held, restoredLocations)
                for (raw in release) {
                    permissionStore.releaseReadPermission(raw)
                }
            } catch (_: Exception) {
            }
            discardValidated(validated)
        }
        if (pendingRestore === pending) pendingRestore = null
        _state.value = BackupSheetState.Restored(
            fileName = pending.fileName,
            counts = result.manifest.counts,
        )
    }
}
