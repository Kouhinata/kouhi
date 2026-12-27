package io.github.kouhinata.kouhi.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.kouhinata.kouhi.core.database.LibraryWorkKind
import io.github.kouhinata.kouhi.core.database.LibraryWorkLock
import io.github.kouhinata.kouhi.core.repository.RestoreEngine
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Owns the one Backup sheet for the app (T-109); state and work live in [BackupController]. */
@HiltViewModel
class BackupViewModel @Inject constructor(
    store: LibraryBackupStore,
    restoreEngine: RestoreEngine,
    folders: BackupFolders,
    gateway: BackupFileGateway,
    permissionStore: BackupPermissionStore,
    cleanup: BackupStartupCleanup,
    clock: BackupClock,
    @AppVersion appVersion: String,
    @BackupIoDispatcher ioDispatcher: CoroutineDispatcher,
    @ApplicationContext context: Context,
    workLock: LibraryWorkLock,
) : ViewModel() {
    private val controller = BackupController(
        readSnapshot = store::readSnapshot,
        currentTitleCount = store::currentTitleCount,
        restoreEngine = restoreEngine,
        folders = folders,
        gateway = gateway,
        permissionStore = permissionStore,
        cleanup = cleanup,
        clock = clock,
        appVersion = appVersion,
        unknownFileName = context.getString(R.string.backup_unknown_file),
        scope = viewModelScope,
        ioDispatcher = ioDispatcher,
        workLock = workLock,
    )

    val state: StateFlow<BackupSheetState> = controller.state

    /** True while a Library import or paste holds the shared lock, so save/restore stay off (F-02). */
    val importRunning: StateFlow<Boolean> = workLock.owner
        .map { it == LibraryWorkKind.IMPORT }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = workLock.owner.value == LibraryWorkKind.IMPORT,
        )

    fun open() = controller.open()

    fun close() = controller.close()

    fun suggestedFileName(): String = controller.suggestedFileName()

    fun saveTo(uri: String) = controller.saveTo(uri)

    fun chooseRestoreFile(uri: String) = controller.chooseRestoreFile(uri)

    fun confirmRestore() = controller.confirmRestore()

    fun retryRestore() = controller.retryRestore()
}
