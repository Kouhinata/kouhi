package io.github.kouhinata.kouhi.core.repository

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A prepared archive: the data to write plus every owned source file it needs (T-109). */
class BackupWritePlan internal constructor(
    internal val archiveSnapshot: ArchiveSnapshot,
    internal val ownedSources: Map<String, File>,
    val counts: BackupCounts,
) {
    /** Data, one step per owned file, then manifest. */
    val totalSteps: Int get() = ownedSources.size + 2
}

/** Builds `.kouhibak` archives with JDK ZIP and SHA-256 (FR-052, T-109). */
object BackupArchiveWriter {
    private const val BUFFER_SIZE = 32 * 1024

    /**
     * Resolves owned files and validates the snapshot before any output stream is opened.
     * Read-in-place titles keep their location and are counted, never copied.
     */
    fun prepare(
        snapshot: LibrarySnapshot,
        importsDir: File,
        coversDir: File,
    ): BackupWritePlan {
        val ownedSources = LinkedHashMap<String, File>()
        val archivedItems = ArrayList<ArchiveItem>(snapshot.items.size)
        for (item in snapshot.items) {
            val importEntry = ownedEntryFor(item.location, importsDir, "imports")
            if (importEntry != null) {
                val source = ownedKouhiFileIn(item.location, importsDir)
                if (source == null || !source.isFile) {
                    throw BackupSaveException.MissingOwnedFile(OwnedKind.COPIED_FILE, item.title)
                }
                checkEntryName(importEntry)
                ownedSources[importEntry] = source
            }
            var archivedItem = item
            var archivedCoverEntry: String? = null
            val coverEntry = ownedEntryFor(item.coverPath, coversDir, "covers")
            if (coverEntry != null) {
                val source = ownedKouhiFileIn(item.coverPath, coversDir)
                if (source != null && source.isFile) {
                    checkEntryName(coverEntry)
                    ownedSources[coverEntry] = source
                    archivedCoverEntry = coverEntry
                } else {
                    // A missing cover is skipped instead of blocking the whole backup (F-03).
                    archivedItem = item.copy(coverPath = null)
                }
            }
            archivedItems += ArchiveItem(
                item = archivedItem,
                locationEntry = importEntry,
                coverEntry = archivedCoverEntry,
            )
        }
        val archiveSnapshot = ArchiveSnapshot(
            items = archivedItems,
            groups = snapshot.groups,
            itemGroups = snapshot.itemGroups,
            tags = snapshot.tags,
            itemTags = snapshot.itemTags,
            statuses = snapshot.statuses,
            settings = snapshot.settings,
            librarySortOrder = snapshot.librarySortOrder,
        )
        val placeholderEntries = ownedSources.keys.map { path ->
            BackupEntry(path = path, sizeBytes = 0L, sha256 = "0".repeat(64))
        } + BackupEntry(path = "data", sizeBytes = 0L, sha256 = "0".repeat(64))
        val counts = BackupCodec.countsFor(archiveSnapshot, placeholderEntries)
        val validationManifest = BackupManifest(
            formatVersion = BACKUP_FORMAT_VERSION,
            appVersion = "0",
            createdAtMs = 0L,
            counts = counts,
            entries = placeholderEntries,
        )
        try {
            BackupCodec.validateSnapshot(archiveSnapshot, validationManifest)
        } catch (error: BackupValidationException) {
            throw BackupSaveException.InvalidSnapshot(error.message ?: error.javaClass.simpleName)
        }
        return BackupWritePlan(
            archiveSnapshot = archiveSnapshot,
            ownedSources = ownedSources,
            counts = counts,
        )
    }

    private fun checkEntryName(entry: String) {
        try {
            archiveEntryKind(entry)
        } catch (error: BackupValidationException) {
            throw BackupSaveException.InvalidSnapshot(error.message ?: "Bad owned file name")
        }
    }

    /**
     * Streams `data`, every owned file and finally the manifest into [output], then closes it.
     * Any I/O failure surfaces as [BackupSaveException.OutputFailed]; the caller deletes the
     * partial file or tells the user it may be incomplete.
     */
    fun write(
        plan: BackupWritePlan,
        appVersion: String,
        createdAtMs: Long,
        output: OutputStream,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): BackupWriteResult {
        if (appVersion.isBlank()) {
            throw BackupSaveException.InvalidSnapshot("App version is missing")
        }
        val total = plan.totalSteps
        val counting = CountingOutputStream(output)
        onProgress(0, total)
        val entries = ArrayList<BackupEntry>()
        var done = 0
        try {
            var writtenManifest: BackupManifest? = null
            ZipOutputStream(counting).use { zip ->
                val dataBytes = BackupCodec.encodeData(plan.archiveSnapshot).toByteArray(Charsets.UTF_8)
                val dataEntry = writeBytesEntry(zip, "data", dataBytes)
                entries += dataEntry
                done++
                onProgress(done, total)

                for (path in plan.ownedSources.keys.sorted()) {
                    val source = plan.ownedSources.getValue(path)
                    val entry = try {
                        writeFileEntry(zip, path, source)
                    } catch (error: IOException) {
                        throw BackupSaveException.OutputFailed(
                            error.localizedMessage ?: error.javaClass.simpleName,
                            error,
                        )
                    }
                    entries += entry
                    done++
                    onProgress(done, total)
                }

                val manifest = BackupManifest(
                    formatVersion = BACKUP_FORMAT_VERSION,
                    appVersion = appVersion,
                    createdAtMs = createdAtMs,
                    counts = plan.counts,
                    entries = entries.sortedBy { it.path },
                )
                val manifestBytes = BackupCodec.encodeManifest(manifest).toByteArray(Charsets.UTF_8)
                writeBytesEntry(zip, "manifest", manifestBytes)
                zip.finish()
                writtenManifest = manifest
            }
            onProgress(total, total)
            val manifest = writtenManifest
                ?: throw BackupSaveException.InvalidSnapshot("Backup manifest was not written")
            return BackupWriteResult(manifest = manifest, fileSizeBytes = counting.count)
        } catch (error: BackupSaveException) {
            throw error
        } catch (error: IOException) {
            throw BackupSaveException.OutputFailed(
                error.localizedMessage ?: error.javaClass.simpleName,
                error,
            )
        } catch (error: RuntimeException) {
            throw BackupSaveException.OutputFailed(
                error.localizedMessage ?: error.javaClass.simpleName,
                error,
            )
        }
    }

    private fun writeBytesEntry(zip: ZipOutputStream, name: String, bytes: ByteArray): BackupEntry {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(bytes)
        val entry = ZipEntry(name)
        zip.putNextEntry(entry)
        zip.write(bytes)
        zip.closeEntry()
        return BackupEntry(
            path = name,
            sizeBytes = bytes.size.toLong(),
            sha256 = hex(digest.digest()),
        )
    }

    private fun writeFileEntry(zip: ZipOutputStream, path: String, source: File): BackupEntry {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val entry = ZipEntry(path)
        zip.putNextEntry(entry)
        FileInputStream(source).use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                zip.write(buffer, 0, read)
                digest.update(buffer, 0, read)
                size += read
            }
        }
        zip.closeEntry()
        return BackupEntry(
            path = path,
            sizeBytes = size,
            sha256 = hex(digest.digest()),
        )
    }
}

internal fun hex(bytes: ByteArray): String {
    val chars = CharArray(bytes.size * 2)
    val digits = "0123456789abcdef"
    for (index in bytes.indices) {
        val value = bytes[index].toInt() and 0xFF
        chars[index * 2] = digits[value ushr 4]
        chars[index * 2 + 1] = digits[value and 0x0F]
    }
    return String(chars)
}

internal fun sha256Hex(bytes: ByteArray): String =
    hex(MessageDigest.getInstance("SHA-256").digest(bytes))

internal fun digestStream(input: InputStream, sink: OutputStream?): Pair<Long, String> {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(32 * 1024)
    var size = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        sink?.write(buffer, 0, read)
        digest.update(buffer, 0, read)
        size += read
    }
    return size to hex(digest.digest())
}

internal class CountingOutputStream(private val out: OutputStream) : OutputStream() {
    var count: Long = 0L
        private set

    override fun write(b: Int) {
        out.write(b)
        count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len)
        count += len
    }

    override fun flush() = out.flush()

    override fun close() = out.close()
}
