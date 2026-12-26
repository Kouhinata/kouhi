package io.github.kouhinata.kouhi.core.repository

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.UUID

/**
 * The database side the restore engine replaces in one transaction and reads back when
 * checking crash leftovers (FR-052, T-109).
 */
interface LibraryStore {
    suspend fun currentTitleCount(): Int

    /** Raw `location` and `cover_path` values of every current item. */
    suspend fun currentOwnedPaths(): List<String>

    /** Replaces all T-109 tables in one transaction and saves the Library sort order. */
    suspend fun replaceLibrary(snapshot: LibrarySnapshot, librarySortOrder: String?)
}

/**
 * Restores a validated backup atomically: copies staged owned files under fresh names,
 * journals old/new names, swaps rows in one transaction and then removes old files.
 * A killed process leaves the old library and files intact; [cleanupOnStartup] removes
 * leftover staged/new files or old files depending on what the database references.
 */
class RestoreEngine(
    private val importsDir: File,
    private val coversDir: File,
    private val journalFile: File,
    private val stagingRoot: File,
    private val store: LibraryStore,
    private val copyFile: (source: File, target: File) -> Unit = { source, target ->
        source.inputStream().buffered().use { input ->
            target.outputStream().buffered().use { output ->
                input.copyTo(output, DEFAULT_BUFFER_SIZE)
            }
        }
    },
    private val nameGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private data class RestoreJournal(
        val oldFiles: List<String>,
        val newFiles: List<String>,
    )

    /**
     * Applies [backup] over the current library. On failure the old library is unchanged,
     * new files and the journal are removed, and [backup]'s staged files stay for a retry.
     */
    suspend fun restore(
        backup: ValidatedBackup,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): RestoreResult {
        if (!cleanupJournalIfPresent()) {
            throw RestoreException(
                RestoreStage.PREPARE,
                "Could not clean up leftovers from an earlier restore.",
            )
        }
        val oldDisk = ownedFilesOnDisk()
        val oldReferenced = try {
            referencedOwnedKeys()
        } catch (error: Throwable) {
            throw RestoreException(
                RestoreStage.PREPARE,
                error.localizedMessage ?: error.javaClass.simpleName,
                error,
            )
        }
        val reserved = oldDisk + oldReferenced
        val newAssignments = LinkedHashMap<String, String>()
        val usedNew = HashSet<String>()
        for (entry in backup.stagedFiles.keys.sorted()) {
            val prefix = when (archiveEntryKind(entry)) {
                ArchiveEntryKind.IMPORT -> "imports"
                ArchiveEntryKind.COVER -> "covers"
                else -> throw RestoreException(RestoreStage.PREPARE, null)
            }
            var assigned: String? = null
            for (attempt in 0 until 64) {
                val candidate = freshOwnedName(entry, nameGenerator())
                val key = "$prefix/$candidate"
                if (key in reserved || key in usedNew) continue
                val dir = if (prefix == "imports") importsDir else coversDir
                if (File(dir, candidate).exists()) continue
                assigned = key
                break
            }
            val key = assigned ?: throw RestoreException(RestoreStage.PREPARE, null)
            usedNew += key
            newAssignments[entry] = key
        }
        val newKeys = newAssignments.values.toList()
        val journal = RestoreJournal(oldFiles = reserved.distinct().sorted(), newFiles = newKeys)
        try {
            writeJournal(journal)
        } catch (error: Exception) {
            throw RestoreException(
                RestoreStage.PREPARE,
                error.localizedMessage ?: error.javaClass.simpleName,
                error,
            )
        }
        val total = newAssignments.size + 1
        onProgress(0, total)
        var done = 0
        for ((entry, key) in newAssignments) {
            val staged = backup.stagedFiles.getValue(entry)
            val isImport = key.startsWith("imports/")
            val stage = if (isImport) RestoreStage.COPY_COPIED_FILE else RestoreStage.COPY_COVER
            val target = ownedFileFor(key)
            if (!staged.isFile) {
                val clean = rollbackNewFiles(newKeys)
                if (clean) removeJournal()
                throw RestoreException(stage, null)
            }
            try {
                val dir = target.parentFile
                if (dir != null && !dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
                    throw IOException("Could not create the folder for a restored file.")
                }
                copyFile(staged, target)
            } catch (error: Throwable) {
                val clean = rollbackNewFiles(newKeys)
                if (clean) removeJournal()
                throw RestoreException(
                    stage,
                    error.localizedMessage ?: error.javaClass.simpleName,
                    error,
                )
            }
            done++
            onProgress(done, total)
        }
        val restoredSnapshot = buildRestoredSnapshot(backup.snapshot, newAssignments)
        try {
            store.replaceLibrary(restoredSnapshot, backup.snapshot.librarySortOrder)
        } catch (error: Throwable) {
            val nowReferenced = try {
                referencedOwnedKeys()
            } catch (_: Throwable) {
                null
            }
            if (nowReferenced != null && newKeys.any { it in nowReferenced }) {
                finishCommitted(backup, journal, nowReferenced)
                return RestoreResult(backup.manifest, restoredSnapshot)
            }
            if (nowReferenced != null) {
                val clean = rollbackNewFiles(newKeys, nowReferenced)
                if (clean) removeJournal()
            }
            throw RestoreException(
                RestoreStage.DATABASE,
                error.localizedMessage ?: error.javaClass.simpleName,
                error,
            )
        }
        done++
        onProgress(done, total)
        val referenced = try {
            referencedOwnedKeys()
        } catch (_: Throwable) {
            newKeys.toSet()
        }
        finishCommitted(backup, journal, referenced)
        return RestoreResult(backup.manifest, restoredSnapshot)
    }

    /**
     * Runs at app start: finishes leftover journal work without ever deleting a file the
     * current library references, then removes every leftover staging session.
     */
    suspend fun cleanupOnStartup() {
        cleanupJournalIfPresent()
        BackupArchiveReader.clearStagingRoot(stagingRoot)
    }

    /** Finishes or rolls back a journal left by a killed restore; safe to call repeatedly. */
    suspend fun cleanupJournalIfPresent(): Boolean {
        if (!journalFile.isFile) return true
        val journal = readJournal() ?: run {
            removeJournal()
            return true
        }
        val referenced = try {
            referencedOwnedKeys()
        } catch (_: Throwable) {
            return false
        }
        val committed = journal.oldFiles.none { it in referenced } &&
            (journal.newFiles.isEmpty() || journal.newFiles.any { it in referenced })
        var allDeleted = true
        if (committed) {
            for (old in journal.oldFiles) {
                if (old in referenced) continue
                if (!deleteOwnedFileIfPresent(old)) allDeleted = false
            }
        } else {
            for (new in journal.newFiles) {
                if (new in referenced) continue
                if (!deleteOwnedFileIfPresent(new)) allDeleted = false
            }
        }
        if (allDeleted) removeJournal()
        return allDeleted
    }

    private suspend fun finishCommitted(
        backup: ValidatedBackup,
        journal: RestoreJournal,
        referenced: Set<String>,
    ) {
        var allDeleted = true
        for (old in journal.oldFiles) {
            if (old in referenced) continue
            if (!deleteOwnedFileIfPresent(old)) allDeleted = false
        }
        if (allDeleted) removeJournal()
        deleteTree(backup.stagingDirectory)
    }

    /** Deletes leftover new files that are not referenced; false when any deletion failed. */
    private suspend fun rollbackNewFiles(newKeys: List<String>, knownReferenced: Set<String>? = null): Boolean {
        val referenced = knownReferenced ?: try {
            referencedOwnedKeys()
        } catch (_: Throwable) {
            emptySet()
        }
        var allDeleted = true
        for (key in newKeys) {
            if (key in referenced) continue
            if (!deleteOwnedFileIfPresent(key)) allDeleted = false
        }
        return allDeleted
    }

    private fun buildRestoredSnapshot(
        snapshot: ArchiveSnapshot,
        assignments: Map<String, String>,
    ): LibrarySnapshot {
        val items = snapshot.items.map { archived ->
            val location = archived.locationEntry?.let { entry ->
                ownedFileFor(assignments.getValue(entry)).absolutePath
            } ?: archived.item.location
            val cover = archived.coverEntry?.let { entry ->
                ownedFileFor(assignments.getValue(entry)).absolutePath
            } ?: archived.item.coverPath
            archived.item.copy(location = location, coverPath = cover)
        }
        return LibrarySnapshot(
            items = items,
            groups = snapshot.groups,
            itemGroups = snapshot.itemGroups,
            tags = snapshot.tags,
            itemTags = snapshot.itemTags,
            statuses = snapshot.statuses,
            settings = snapshot.settings,
            librarySortOrder = snapshot.librarySortOrder,
        )
    }

    private suspend fun referencedOwnedKeys(): Set<String> {
        val keys = HashSet<String>()
        for (raw in store.currentOwnedPaths()) {
            ownedEntryFor(raw, importsDir, "imports")?.let { keys += it }
            ownedEntryFor(raw, coversDir, "covers")?.let { keys += it }
        }
        return keys
    }

    private fun ownedFilesOnDisk(): List<String> {
        val files = ArrayList<String>()
        listOwnedFiles(importsDir, "imports", files)
        listOwnedFiles(coversDir, "covers", files)
        return files
    }

    private fun listOwnedFiles(dir: File, prefix: String, into: MutableList<String>) {
        val children = try {
            dir.listFiles()
        } catch (_: Exception) {
            null
        }
        children?.forEach { file ->
            if (file.isFile) {
                try {
                    archiveEntryKind("$prefix/${file.name}")
                    into += "$prefix/${file.name}"
                } catch (_: BackupValidationException) {
                }
            }
        }
    }

    private fun ownedFileFor(key: String): File =
        if (key.startsWith("imports/")) {
            File(importsDir, key.substringAfter('/'))
        } else {
            File(coversDir, key.substringAfter('/'))
        }

    private fun deleteOwnedFileIfPresent(key: String): Boolean {
        val kind = try {
            archiveEntryKind(key)
        } catch (_: BackupValidationException) {
            return false
        }
        if (kind != ArchiveEntryKind.IMPORT && kind != ArchiveEntryKind.COVER) return false
        val dir = if (kind == ArchiveEntryKind.IMPORT) importsDir else coversDir
        val file = try {
            File(dir, key.substringAfter('/')).canonicalFile
        } catch (_: Exception) {
            return false
        }
        val canonicalDir = try {
            dir.canonicalFile
        } catch (_: Exception) {
            return false
        }
        if (file == canonicalDir || !file.path.startsWith(canonicalDir.path + File.separator)) {
            return false
        }
        return try {
            !file.exists() || file.delete()
        } catch (_: Exception) {
            false
        }
    }

    private fun writeJournal(journal: RestoreJournal) {
        val parent = journalFile.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Could not create restore journal folder.")
        }
        val text = buildString {
            append("KOUHI_RESTORE_JOURNAL\n")
            append("version=1\n")
            for (old in journal.oldFiles) {
                append("old=").append(encodeJournalPath(old)).append('\n')
            }
            for (new in journal.newFiles) {
                append("new=").append(encodeJournalPath(new)).append('\n')
            }
        }
        val temp = File(journalFile.parentFile, "${journalFile.name}.tmp")
        temp.writeText(text, Charsets.UTF_8)
        try {
            Files.move(
                temp.toPath(),
                journalFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                temp.toPath(),
                journalFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (error: Exception) {
            temp.delete()
            throw error
        }
    }

    private fun readJournal(): RestoreJournal? {
        val text = try {
            journalFile.readText(Charsets.UTF_8)
        } catch (_: Exception) {
            return null
        }
        val lines = text.split('\n').filter { it.isNotEmpty() }
        if (lines.firstOrNull() != "KOUHI_RESTORE_JOURNAL" || lines.getOrNull(1) != "version=1") {
            return null
        }
        val old = ArrayList<String>()
        val new = ArrayList<String>()
        try {
            for (index in 2 until lines.size) {
                val line = lines[index]
                when {
                    line.startsWith("old=") -> {
                        val path = decodeJournalPath(line.substring(4))
                        val kind = archiveEntryKind(path)
                        if (kind != ArchiveEntryKind.IMPORT && kind != ArchiveEntryKind.COVER) return null
                        old += path
                    }
                    line.startsWith("new=") -> {
                        val path = decodeJournalPath(line.substring(4))
                        val kind = archiveEntryKind(path)
                        if (kind != ArchiveEntryKind.IMPORT && kind != ArchiveEntryKind.COVER) return null
                        new += path
                    }
                    else -> return null
                }
            }
        } catch (_: Exception) {
            return null
        }
        return RestoreJournal(oldFiles = old, newFiles = new)
    }

    private fun encodeJournalPath(path: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(path.toByteArray(Charsets.UTF_8))

    private fun decodeJournalPath(raw: String): String =
        String(Base64.getUrlDecoder().decode(raw), Charsets.UTF_8)

    private fun removeJournal() {
        try {
            journalFile.delete()
        } catch (_: Exception) {
        }
    }

    private fun deleteTree(file: File) {
        try {
            if (file.isDirectory) file.listFiles()?.forEach(::deleteTree)
            file.delete()
        } catch (_: Exception) {
        }
    }
}
