package io.github.kouhinata.kouhi.core.repository

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Copies a picked backup into private staging, validates the whole archive and only then
 * returns the parsed data and staged owned files (FR-052, T-109). Nothing outside the
 * staging directory is ever written or deleted here.
 */
object BackupArchiveReader {
    const val MAX_MANIFEST_BYTES: Long = 4L * 1024L * 1024L
    const val MAX_DATA_BYTES: Long = 64L * 1024L * 1024L
    const val MAX_ENTRIES: Int = 100_000
    private const val BUFFER_SIZE = 32 * 1024

    private class RawEntry(
        val path: String,
        val file: File,
        val sizeBytes: Long,
        val sha256: String,
        val kind: ArchiveEntryKind,
    )

    fun validate(
        input: InputStream,
        stagingRoot: File,
        currentAppVersion: String,
    ): ValidatedBackup {
        if (!stagingRoot.isDirectory && !stagingRoot.mkdirs() && !stagingRoot.isDirectory) {
            throw BackupValidationException.StagingFailed("Could not create backup staging storage.")
        }
        val session = File(stagingRoot, "session-${UUID.randomUUID()}")
        if (!session.mkdirs() && !session.isDirectory) {
            throw BackupValidationException.StagingFailed("Could not create backup staging storage.")
        }
        return try {
            readValidated(input, session, currentAppVersion)
        } catch (error: Throwable) {
            deleteTree(session)
            throw error
        }
    }

    /** Removes one validated backup's staging directory once the user dismisses it or restore ends. */
    fun discard(backup: ValidatedBackup) {
        deleteTree(backup.stagingDirectory)
    }

    /** Removes every leftover staging session; called at app start after crash-safe journal cleanup. */
    fun clearStagingRoot(stagingRoot: File) {
        val children = try {
            stagingRoot.listFiles()
        } catch (_: Exception) {
            null
        }
        children?.forEach { deleteTree(it) }
    }

    private fun readValidated(
        input: InputStream,
        session: File,
        currentAppVersion: String,
    ): ValidatedBackup {
        val counting = CountingInputStream(input)
        val rawEntries = LinkedHashMap<String, RawEntry>()
        val seen = HashSet<String>()
        var firstEntryRejection: BackupValidationException? = null
        var entryCount = 0
        var index = 0
        val zip = ZipInputStream(counting)
        try {
            while (true) {
                val entry = try {
                    zip.nextEntry
                } catch (error: IOException) {
                    throw zipReadFailure(error)
                } ?: break
                entryCount++
                if (entryCount > MAX_ENTRIES) {
                    throw BackupValidationException.Damaged("the archive has too many entries.")
                }
                val path = entry.name ?: ""
                // A ZIP that is not a Kouhi backup often holds arbitrary files. Read on
                // so a missing manifest is reported before any refused entry name, and
                // never write a refused entry to staging.
                val kind = try {
                    archiveEntryKind(path)
                } catch (error: BackupValidationException) {
                    if (firstEntryRejection == null) firstEntryRejection = error
                    drainEntry(zip)
                    continue
                }
                if (entry.isDirectory) {
                    if (firstEntryRejection == null) {
                        firstEntryRejection = BackupValidationException.UnsafePath(path)
                    }
                    drainEntry(zip)
                    continue
                }
                if (!seen.add(path)) {
                    if (firstEntryRejection == null) {
                        firstEntryRejection = BackupValidationException.DuplicateEntry(path)
                    }
                    drainEntry(zip)
                    continue
                }
                val maxBytes = when (kind) {
                    ArchiveEntryKind.MANIFEST -> MAX_MANIFEST_BYTES
                    ArchiveEntryKind.DATA -> MAX_DATA_BYTES
                    ArchiveEntryKind.IMPORT, ArchiveEntryKind.COVER -> Long.MAX_VALUE
                }
                val rawFile = File(session, "entry-$index.bin")
                index++
                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                val output = try {
                    FileOutputStream(rawFile)
                } catch (error: IOException) {
                    throw BackupValidationException.StagingFailed(
                        error.localizedMessage ?: error.javaClass.simpleName,
                        error,
                    )
                }
                try {
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = try {
                            zip.read(buffer)
                        } catch (error: IOException) {
                            throw zipReadFailure(error)
                        }
                        if (read < 0) break
                        if (read == 0) continue
                        size += read
                        if (size > maxBytes) {
                            throw BackupValidationException.Damaged(
                                "an archive entry is larger than allowed.",
                            )
                        }
                        try {
                            output.write(buffer, 0, read)
                        } catch (error: IOException) {
                            throw BackupValidationException.StagingFailed(
                                error.localizedMessage ?: error.javaClass.simpleName,
                                error,
                            )
                        }
                        digest.update(buffer, 0, read)
                    }
                    try {
                        zip.closeEntry()
                    } catch (error: IOException) {
                        throw zipReadFailure(error)
                    }
                    try {
                        output.close()
                    } catch (error: IOException) {
                        throw BackupValidationException.StagingFailed(
                            error.localizedMessage ?: error.javaClass.simpleName,
                            error,
                        )
                    }
                } catch (error: Throwable) {
                    try {
                        output.close()
                    } catch (_: IOException) {
                    }
                    throw error
                }
                rawEntries[path] = RawEntry(
                    path = path,
                    file = rawFile,
                    sizeBytes = size,
                    sha256 = hex(digest.digest()),
                    kind = kind,
                )
            }
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = try {
                    counting.read(buffer)
                } catch (error: IOException) {
                    throw BackupValidationException.Damaged(
                        error.localizedMessage ?: error.javaClass.simpleName,
                        error,
                    )
                }
                if (read < 0) break
            }
        } finally {
            try {
                zip.close()
            } catch (_: IOException) {
            }
        }
        val archiveSize = counting.count
        val manifestRaw = rawEntries["manifest"]
            ?: throw BackupValidationException.NotKouhiBackup(NotBackupReason.NO_MANIFEST)
        firstEntryRejection?.let { throw it }
        rawEntries["data"]
            ?: throw BackupValidationException.NotKouhiBackup(NotBackupReason.NO_DATA)
        val manifestText = decodeUtf8Strict(
            manifestRaw.file,
            BackupValidationException.Invalid(InvalidReason.MALFORMED_MANIFEST),
        )
        val manifest = BackupCodec.decodeManifest(manifestText)
        if (BackupCodec.isVersionNewer(manifest.appVersion, currentAppVersion)) {
            throw BackupValidationException.NewerApp(manifest.appVersion, currentAppVersion)
        }
        val listed = LinkedHashMap<String, BackupEntry>()
        for (entry in manifest.entries) {
            listed[entry.path] = entry
        }
        for (entry in manifest.entries) {
            val raw = rawEntries[entry.path]
                ?: throw BackupValidationException.MissingFile(entry.path)
            if (raw.sizeBytes != entry.sizeBytes) {
                throw BackupValidationException.SizeMismatch(entry.path)
            }
            if (!raw.sha256.equals(entry.sha256, ignoreCase = true)) {
                throw BackupValidationException.ChecksumMismatch(entry.path)
            }
        }
        for ((path, raw) in rawEntries) {
            if (raw.kind == ArchiveEntryKind.MANIFEST) continue
            if (path !in listed) {
                if (raw.kind == ArchiveEntryKind.DATA) {
                    throw BackupValidationException.Invalid(InvalidReason.MALFORMED_MANIFEST)
                }
                throw BackupValidationException.Invalid(InvalidReason.UNLISTED_ENTRY, path)
            }
        }
        val dataRaw = rawEntries.getValue("data")
        val dataText = decodeUtf8Strict(
            dataRaw.file,
            BackupValidationException.Invalid(InvalidReason.MALFORMED_DATA),
        )
        val snapshot = BackupCodec.decodeData(dataText)
        BackupCodec.validateSnapshot(snapshot, manifest)
        val staged = LinkedHashMap<String, File>()
        for (entry in manifest.entries) {
            if (entry.path.startsWith("imports/") || entry.path.startsWith("covers/")) {
                val raw = rawEntries.getValue(entry.path)
                staged[entry.path] = raw.file
            }
        }
        return ValidatedBackup(
            manifest = manifest,
            snapshot = snapshot,
            stagedFiles = staged,
            stagingDirectory = session,
            archiveSizeBytes = archiveSize,
        )
    }

    private fun drainEntry(zip: ZipInputStream) {
        val buffer = ByteArray(BUFFER_SIZE)
        try {
            while (true) {
                val read = zip.read(buffer)
                if (read < 0) break
            }
            zip.closeEntry()
        } catch (error: IOException) {
            throw zipReadFailure(error)
        }
    }

    private fun decodeUtf8Strict(file: File, failure: BackupValidationException): String {
        val bytes = try {
            file.readBytes()
        } catch (error: IOException) {
            throw BackupValidationException.StagingFailed(
                error.localizedMessage ?: error.javaClass.simpleName,
                error,
            )
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            throw failure
        }
    }

    private fun deleteTree(file: File) {
        try {
            if (file.isDirectory) {
                file.listFiles()?.forEach { deleteTree(it) }
            }
            file.delete()
        } catch (_: Exception) {
        }
    }
}

/**
 * Android 16's ZipInputStream rejects traversal names with a ZipException before we
 * see the entry; map that to the same unsafe-path refusal as our own check (T-109).
 */
private const val INVALID_ZIP_ENTRY_PATH_PREFIX = "Invalid zip entry path: "

internal fun zipReadFailure(error: IOException): BackupValidationException {
    val detail = error.localizedMessage
    if (detail != null && detail.startsWith(INVALID_ZIP_ENTRY_PATH_PREFIX)) {
        return BackupValidationException.UnsafePath(
            detail.removePrefix(INVALID_ZIP_ENTRY_PATH_PREFIX),
        )
    }
    return BackupValidationException.Damaged(
        detail ?: if (error is ZipException) "the ZIP archive is damaged." else error.javaClass.simpleName,
        error,
    )
}

internal class CountingInputStream(private val input: InputStream) : InputStream() {
    var count: Long = 0L
        private set

    override fun read(): Int {
        val value = input.read()
        if (value >= 0) count++
        return value
    }

    override fun read(b: ByteArray): Int = read(b, 0, b.size)

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val read = input.read(b, off, len)
        if (read > 0) count += read
        return read
    }

    override fun close() = input.close()
}
