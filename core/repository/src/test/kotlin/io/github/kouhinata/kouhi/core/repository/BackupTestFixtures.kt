package io.github.kouhinata.kouhi.core.repository

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal data class FixtureLibrary(
    val root: File,
    val filesDir: File,
    val importsDir: File,
    val coversDir: File,
    val snapshot: LibrarySnapshot,
)

internal fun tempRoot(prefix: String): File =
    Files.createTempDirectory(prefix).toFile()

internal fun FixtureLibrary.writeOwnedCopies() {
    importsDir.mkdirs()
    coversDir.mkdirs()
}

internal fun createFixture(root: File = tempRoot("kouhi-backup-fixture")): FixtureLibrary {
    val filesDir = File(root, "files").apply { mkdirs() }
    val imports = File(filesDir, "imports").apply { mkdirs() }
    val covers = File(filesDir, "covers").apply { mkdirs() }
    File(imports, "book-one.epub").writeBytes("epub-bytes-one".toByteArray())
    File(imports, "video.mp4").writeBytes("video-bytes-15".toByteArray())
    File(imports, "text.txt").writeBytes("text-bytes-21".toByteArray())
    File(covers, "cover-one.jpg").writeBytes("cover-one".toByteArray())
    File(covers, "cover-two.jpg").writeBytes("cover-two-bytes".toByteArray())
    File(covers, "cover-three.jpg").writeBytes("cover-three-data".toByteArray())
    val snapshot = LibrarySnapshot(
        items = listOf(
            BackupItem(
                id = 10L,
                title = "Book One",
                author = "Author A",
                otherTitles = "Other One",
                type = "book",
                format = "epub",
                location = File(imports, "book-one.epub").absolutePath,
                coverPath = File(covers, "cover-one.jpg").absolutePath,
                sizeBytes = 14L,
                synopsis = "A synopsis.",
                statusId = 2L,
                addedAt = 1_000L,
                updatedAt = 2_000L,
            ),
            BackupItem(
                id = 12L,
                title = "Read In Place",
                author = null,
                otherTitles = null,
                type = "book",
                format = "epub",
                location = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FIn%20Place.epub",
                coverPath = null,
                sizeBytes = 99L,
                synopsis = null,
                statusId = null,
                addedAt = 1_001L,
                updatedAt = 2_001L,
            ),
            BackupItem(
                id = 15L,
                title = "A Video",
                author = "Studio",
                otherTitles = null,
                type = "video",
                format = "mp4",
                location = File(imports, "video.mp4").absolutePath,
                coverPath = null,
                sizeBytes = 14L,
                synopsis = null,
                statusId = 1L,
                addedAt = 1_002L,
                updatedAt = 2_002L,
            ),
            BackupItem(
                id = 20L,
                title = "Local PDF",
                author = null,
                otherTitles = null,
                type = "book",
                format = "pdf",
                location = "/storage/emulated/0/Documents/Local.pdf",
                coverPath = File(covers, "cover-two.jpg").absolutePath,
                sizeBytes = null,
                synopsis = "Notes with\ttab and = signs.",
                statusId = 3L,
                addedAt = 1_003L,
                updatedAt = 2_003L,
            ),
            BackupItem(
                id = 21L,
                title = "Pasted Text = 100%",
                author = "A\nNewline",
                otherTitles = "Ünïcode 書名",
                type = "book",
                format = "txt",
                location = File(imports, "text.txt").absolutePath,
                coverPath = File(covers, "cover-three.jpg").absolutePath,
                sizeBytes = 14L,
                synopsis = null,
                statusId = 2L,
                addedAt = 1_004L,
                updatedAt = 2_004L,
            ),
        ),
        groups = listOf(
            BackupGroup(id = 1L, name = "Fantasy", parentId = null, sortOrder = 0, createdAt = 100L),
            BackupGroup(id = 2L, name = "Sub Shelf", parentId = 1L, sortOrder = 1, createdAt = 101L),
        ),
        itemGroups = listOf(
            BackupItemGroup(itemId = 10L, groupId = 1L),
            BackupItemGroup(itemId = 12L, groupId = 1L),
            BackupItemGroup(itemId = 15L, groupId = 2L),
        ),
        tags = listOf(
            BackupTag(id = 1L, name = "favourite"),
            BackupTag(id = 2L, name = "long"),
            BackupTag(id = 3L, name = "sci-fi"),
            BackupTag(id = 4L, name = "クラシック"),
        ),
        itemTags = listOf(
            BackupItemTag(itemId = 10L, tagId = 1L),
            BackupItemTag(itemId = 10L, tagId = 2L),
            BackupItemTag(itemId = 12L, tagId = 3L),
            BackupItemTag(itemId = 21L, tagId = 4L),
        ),
        statuses = listOf(
            BackupStatus(id = 1L, name = "Reading", sortOrder = 0),
            BackupStatus(id = 2L, name = "Finished", sortOrder = 1),
            BackupStatus(id = 3L, name = "Paused", sortOrder = 2),
        ),
        settings = listOf(BackupSetting(key = "theme", value = "system")),
        librarySortOrder = "author_asc",
    )
    return FixtureLibrary(root, filesDir, imports, covers, snapshot)
}

internal fun buildArchiveBytes(
    fixture: FixtureLibrary,
    appVersion: String = "0.0.1",
    createdAtMs: Long = 1_800_000_000_000L,
): ByteArray {
    val plan = BackupArchiveWriter.prepare(fixture.snapshot, fixture.importsDir, fixture.coversDir)
    val out = ByteArrayOutputStream()
    BackupArchiveWriter.write(plan, appVersion, createdAtMs, out)
    return out.toByteArray()
}

internal fun unzipEntries(bytes: ByteArray): LinkedHashMap<String, ByteArray> {
    val result = LinkedHashMap<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            result[entry.name] = zip.readBytes()
            zip.closeEntry()
        }
    }
    return result
}

internal fun zipEntries(entries: Map<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        for ((name, data) in entries) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(data)
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

private data class CentralRecord(
    val name: ByteArray,
    val crc: Long,
    val size: Long,
    val offset: Long,
)

/** Builds a STORED ZIP by hand so tests can add duplicate names, which ZipOutputStream refuses. */
internal fun rawStoredZip(entries: List<Pair<String, ByteArray>>): ByteArray {
    val out = ByteArrayOutputStream()
    val central = ByteArrayOutputStream()
    val centralEntries = ArrayList<CentralRecord>()
    for ((name, data) in entries) {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val crc = CRC32().apply { update(data) }.value
        val offset = out.size().toLong()
        out.le32(0x04034b50L)
        out.le16(20)
        out.le16(0x0800)
        out.le16(0)
        out.le16(0)
        out.le16(0)
        out.le32(crc)
        out.le32(data.size.toLong())
        out.le32(data.size.toLong())
        out.le16(nameBytes.size)
        out.le16(0)
        out.write(nameBytes)
        out.write(data)
        centralEntries += CentralRecord(nameBytes, crc, data.size.toLong(), offset)
    }
    val centralOffset = out.size().toLong()
    for (entry in centralEntries) {
        central.le32(0x02014b50L)
        central.le16(20)
        central.le16(20)
        central.le16(0x0800)
        central.le16(0)
        central.le16(0)
        central.le16(0)
        central.le32(entry.crc)
        central.le32(entry.size)
        central.le32(entry.size)
        central.le16(entry.name.size)
        central.le16(0)
        central.le16(0)
        central.le16(0)
        central.le16(0)
        central.le32(0)
        central.le32(entry.offset)
        central.write(entry.name)
    }
    val centralBytes = central.toByteArray()
    out.write(centralBytes)
    out.le32(0x06054b50L)
    out.le16(0)
    out.le16(0)
    out.le16(centralEntries.size)
    out.le16(centralEntries.size)
    out.le32(centralBytes.size.toLong())
    out.le32(centralOffset)
    out.le16(0)
    return out.toByteArray()
}

private fun ByteArrayOutputStream.le16(value: Int) {
    write(value and 0xFF)
    write((value ushr 8) and 0xFF)
}

private fun ByteArrayOutputStream.le32(value: Long) {
    write((value and 0xFF).toInt())
    write(((value ushr 8) and 0xFF).toInt())
    write(((value ushr 16) and 0xFF).toInt())
    write(((value ushr 24) and 0xFF).toInt())
}

internal fun sha256(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
}

internal fun replaceDataAndManifest(
    entries: Map<String, ByteArray>,
    newData: ByteArray,
): LinkedHashMap<String, ByteArray> {
    val manifest = BackupCodec.decodeManifest(String(entries.getValue("manifest"), Charsets.UTF_8))
    val newEntries = manifest.entries.map { entry ->
        if (entry.path == "data") {
            BackupEntry(path = "data", sizeBytes = newData.size.toLong(), sha256 = sha256(newData))
        } else {
            entry
        }
    }
    val updatedManifest = manifest.copy(entries = newEntries)
    val result = LinkedHashMap(entries)
    result["data"] = newData
    result["manifest"] = BackupCodec.encodeManifest(updatedManifest).toByteArray(Charsets.UTF_8)
    return result
}

internal fun replaceManifest(
    entries: Map<String, ByteArray>,
    transform: (BackupManifest) -> BackupManifest,
): LinkedHashMap<String, ByteArray> {
    val manifest = BackupCodec.decodeManifest(String(entries.getValue("manifest"), Charsets.UTF_8))
    val result = LinkedHashMap(entries)
    result["manifest"] = BackupCodec.encodeManifest(transform(manifest)).toByteArray(Charsets.UTF_8)
    return result
}

internal fun validateBytes(
    bytes: ByteArray,
    stagingRoot: File,
    currentVersion: String = "0.0.1",
): ValidatedBackup = BackupArchiveReader.validate(
    ByteArrayInputStream(bytes),
    stagingRoot,
    currentVersion,
)

internal fun sampleArchiveEntries(fixture: FixtureLibrary = createFixture()): LinkedHashMap<String, ByteArray> =
    unzipEntries(buildArchiveBytes(fixture))
