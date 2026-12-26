package io.github.kouhinata.kouhi.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import io.github.kouhinata.kouhi.core.repository.RestoreEngine
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Folders and files used by the backup engine across saving, validation and restoring. */
data class BackupFolders(
    val importsDir: File,
    val coversDir: File,
    val journalFile: File,
    val stagingRoot: File,
)

/** Wall clock for backup file names and manifest timestamps; injectable for tests. */
fun interface BackupClock {
    fun nowMs(): Long
}

/** System document operations for the files picked through the save and open pickers. */
interface BackupFileGateway {
    /** Display name of [uri]; null when the provider cannot supply one. */
    fun displayName(uri: String): String?

    fun openInput(uri: String): InputStream

    fun openOutput(uri: String): OutputStream

    /** Deletes the chosen output document; false when deletion failed or was refused. */
    fun delete(uri: String): Boolean
}

class AndroidBackupFileGateway(context: Context) : BackupFileGateway {
    private val resolver = context.applicationContext.contentResolver

    override fun displayName(uri: String): String? {
        val parsed = Uri.parse(uri)
        val queried = try {
            resolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) {
                    null
                } else {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                }
            }
        } catch (_: Exception) {
            null
        }
        if (!queried.isNullOrBlank()) return queried
        return try {
            parsed.lastPathSegment?.let { Uri.decode(it) }?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    override fun openInput(uri: String): InputStream {
        val parsed = Uri.parse(uri)
        return resolver.openInputStream(parsed)
            ?: throw FileNotFoundException("The system did not return a reader for the chosen file.")
    }

    override fun openOutput(uri: String): OutputStream {
        val parsed = Uri.parse(uri)
        val stream = try {
            resolver.openOutputStream(parsed, "rwt")
        } catch (_: IllegalArgumentException) {
            resolver.openOutputStream(parsed, "w")
        } catch (_: FileNotFoundException) {
            resolver.openOutputStream(parsed, "w")
        } catch (_: UnsupportedOperationException) {
            resolver.openOutputStream(parsed, "w")
        }
        return stream
            ?: throw FileNotFoundException("The system did not return a writer for the chosen file.")
    }

    override fun delete(uri: String): Boolean {
        val parsed = Uri.parse(uri)
        val documentDeleted = try {
            DocumentsContract.deleteDocument(resolver, parsed)
        } catch (_: Exception) {
            false
        }
        if (documentDeleted) return true
        return try {
            resolver.delete(parsed, null, null) > 0
        } catch (_: Exception) {
            false
        }
    }
}

/** Persisted read permissions held for folders imported by the Library (T-110). */
interface BackupPermissionStore {
    fun persistedReadPermissions(): List<String>

    /** Releases one persisted read permission; failures are ignored. */
    fun releaseReadPermission(raw: String)
}

class AndroidBackupPermissionStore(context: Context) : BackupPermissionStore {
    private val resolver = context.applicationContext.contentResolver

    override fun persistedReadPermissions(): List<String> = try {
        resolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri.toString() }
    } catch (_: Exception) {
        emptyList()
    }

    override fun releaseReadPermission(raw: String) {
        try {
            resolver.releasePersistableUriPermission(
                Uri.parse(raw),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: Exception) {
        }
    }
}

/**
 * Finishes or rolls back a killed restore and clears leftover staging at app start.
 * Backup operations wait for [ensureReady] so a launch never races the cleanup.
 */
@Singleton
class BackupStartupCleanup @Inject constructor(
    private val restoreEngine: RestoreEngine,
) {
    private val mutex = Mutex()
    private var completed = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Runs the crash cleanup in the background as soon as the app starts. */
    fun launch() {
        scope.launch {
            runCatching { ensureReady() }
        }
    }

    /** Runs the startup cleanup once before any backup work touches staging or owned files. */
    suspend fun ensureReady() {
        mutex.withLock {
            if (completed) return
            restoreEngine.cleanupOnStartup()
            completed = true
        }
    }
}
