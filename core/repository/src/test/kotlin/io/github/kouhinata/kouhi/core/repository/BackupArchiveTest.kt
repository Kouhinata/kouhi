package io.github.kouhinata.kouhi.core.repository

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.ZipException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupArchiveTest {
    private val roots = ArrayList<File>()

    private fun root(prefix: String): File = tempRoot(prefix).also { roots += it }

    @After
    fun cleanUp() {
        roots.forEach { it.deleteRecursively() }
    }

    private fun assertRejected(
        bytes: ByteArray,
        stagingRoot: File,
        check: (BackupValidationException) -> Unit,
    ) {
        try {
            validateBytes(bytes, stagingRoot)
            fail("Expected backup validation to fail")
        } catch (error: BackupValidationException) {
            check(error)
        }
        val leftovers = stagingRoot.listFiles()?.toList().orEmpty()
        assertTrue("Staging must be cleaned after failure", leftovers.isEmpty())
    }

    @Test
    fun roundTripArchiveHoldsDataCountsChecksumsAndOwnedFiles() {
        val fixture = createFixture(root("archive-roundtrip"))
        val bytes = buildArchiveBytes(fixture)
        val stagingRoot = File(root("archive-staging"), "staging")
        val validated = validateBytes(bytes, stagingRoot)
        assertEquals(8, unzipEntries(bytes).size)
        assertEquals("0.0.1", validated.manifest.appVersion)
        assertEquals(1, validated.manifest.formatVersion)
        assertEquals(1, validated.snapshot.settings.size)
        assertEquals("system", validated.snapshot.settings.single().value)
        assertEquals("author_asc", validated.snapshot.librarySortOrder)
        val expectedCounts = BackupCounts(
            titles = 5,
            readInPlace = 2,
            groups = 2,
            tags = 4,
            statuses = 3,
            settings = 1,
            covers = 3,
            copiedFiles = 3,
        )
        assertEquals(expectedCounts, validated.manifest.counts)
        assertEquals(expectedCounts, BackupCodec.countsFor(validated.snapshot, validated.manifest.entries))
        assertEquals(bytes.size.toLong(), validated.archiveSizeBytes)
        assertEquals(6, validated.stagedFiles.size)
        assertArrayEqualsBytes(
            "epub-bytes-one".toByteArray(),
            validated.stagedFiles.getValue("imports/book-one.epub").readBytes(),
        )
        assertArrayEqualsBytes(
            "cover-three-data".toByteArray(),
            validated.stagedFiles.getValue("covers/cover-three.jpg").readBytes(),
        )
        val readInPlaceItem = validated.snapshot.items.single { it.item.id == 12L }
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FIn%20Place.epub",
            readInPlaceItem.item.location,
        )
        assertEquals(null, readInPlaceItem.locationEntry)
        val unicodeItem = validated.snapshot.items.single { it.item.id == 21L }.item
        assertEquals("Pasted Text = 100%", unicodeItem.title)
        assertEquals("A\nNewline", unicodeItem.author)
        assertEquals("Ünïcode 書名", unicodeItem.otherTitles)
        val tabItem = validated.snapshot.items.single { it.item.id == 20L }.item
        assertEquals("Notes with\ttab and = signs.", tabItem.synopsis)
        BackupArchiveReader.discard(validated)
        assertFalse(validated.stagingDirectory.exists())
    }

    @Test
    fun emptyLibraryStillWritesAndValidatesAnEmptyBackup() {
        val fixture = createFixture(root("archive-empty"))
        val emptyFiles = File(fixture.root, "empty-files").apply { mkdirs() }
        val imports = File(emptyFiles, "imports").apply { mkdirs() }
        val covers = File(emptyFiles, "covers").apply { mkdirs() }
        val empty = LibrarySnapshot(
            items = emptyList(),
            groups = emptyList(),
            itemGroups = emptyList(),
            tags = emptyList(),
            itemTags = emptyList(),
            statuses = emptyList(),
            settings = listOf(BackupSetting("theme", "dark")),
            librarySortOrder = null,
        )
        val plan = BackupArchiveWriter.prepare(empty, imports, covers)
        val out = ByteArrayOutputStream()
        val result = BackupArchiveWriter.write(plan, "0.0.1", 100L, out)
        assertEquals(0, result.manifest.counts.titles)
        assertEquals(0, result.manifest.counts.copiedFiles)
        assertEquals(0, result.manifest.counts.covers)
        assertEquals(1, result.manifest.counts.settings)
        val validated = validateBytes(out.toByteArray(), File(root("empty-staging"), "staging"))
        assertTrue(validated.snapshot.items.isEmpty())
        assertEquals(1, validated.snapshot.settings.size)
        assertEquals(null, validated.snapshot.librarySortOrder)
        assertTrue(validated.stagedFiles.isEmpty())
    }

    @Test
    fun writerFailsBeforeWritingWhenAnOwnedCopyIsMissingAndNamesTheTitle() {
        val fixture = createFixture(root("archive-missing-source"))
        val missingName = "123e4567-e89b-12d3-a456-426614174000.epub"
        val missing = File(fixture.importsDir, missingName)
        assertTrue(File(fixture.importsDir, "book-one.epub").renameTo(missing))
        assertTrue(missing.delete())
        val snapshot = fixture.snapshot.copy(
            items = fixture.snapshot.items.map { item ->
                if (item.id == 10L) item.copy(location = missing.absolutePath) else item
            },
        )
        try {
            BackupArchiveWriter.prepare(snapshot, fixture.importsDir, fixture.coversDir)
            fail("Expected missing owned file to fail")
        } catch (error: BackupSaveException.MissingOwnedFile) {
            assertEquals(OwnedKind.COPIED_FILE, error.kind)
            assertEquals("Book One", error.name)
            assertFalse(error.name.contains("123e4567-e89b-12d3-a456-426614174000"))
            assertFalse(error.message.orEmpty().contains("123e4567-e89b-12d3-a456-426614174000"))
        }
    }

    @Test
    fun writerSkipsAMissingCoverAndStillWritesAndValidatesTheBackup() {
        val fixture = createFixture(root("archive-missing-cover"))
        File(fixture.coversDir, "cover-two.jpg").delete()

        val plan = BackupArchiveWriter.prepare(fixture.snapshot, fixture.importsDir, fixture.coversDir)
        val out = ByteArrayOutputStream()
        val result = BackupArchiveWriter.write(plan, "0.0.1", 100L, out)

        assertEquals(5, plan.counts.titles)
        assertEquals(2, plan.counts.covers)
        assertEquals(3, plan.counts.copiedFiles)
        assertEquals(plan.counts, result.manifest.counts)
        val entries = unzipEntries(out.toByteArray())
        assertFalse(entries.containsKey("covers/cover-two.jpg"))
        assertTrue(entries.containsKey("covers/cover-one.jpg"))
        assertTrue(entries.containsKey("covers/cover-three.jpg"))

        val validated = validateBytes(out.toByteArray(), File(root("missing-cover-staging"), "staging"))
        val skipped = validated.snapshot.items.single { it.item.id == 20L }
        assertNull(skipped.coverEntry)
        assertNull(skipped.item.coverPath)
        val kept = validated.snapshot.items.single { it.item.id == 10L }
        assertEquals("covers/cover-one.jpg", kept.coverEntry)
        BackupArchiveReader.discard(validated)
    }

    @Test
    fun writerReportsOutputStreamFailure() {
        val fixture = createFixture(root("archive-output-fail"))
        val plan = BackupArchiveWriter.prepare(fixture.snapshot, fixture.importsDir, fixture.coversDir)
        val broken = object : OutputStream() {
            override fun write(b: Int) {
                throw IOException("No space left on device")
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                throw IOException("No space left on device")
            }
        }
        try {
            BackupArchiveWriter.write(plan, "0.0.1", 100L, broken)
            fail("Expected output failure")
        } catch (error: BackupSaveException.OutputFailed) {
            assertEquals("No space left on device", error.systemDetail)
        }
    }

    @Test
    fun randomBytesAreNotABackup() {
        val staging = File(root("bad-notzip"), "staging")
        assertRejected("not a zip at all".toByteArray(), staging) { error ->
            assertTrue(error is BackupValidationException.NotKouhiBackup)
            assertEquals(NotBackupReason.NO_MANIFEST, (error as BackupValidationException.NotKouhiBackup).reason)
        }
    }

    @Test
    fun missingManifestAndMissingDataAreNamed() {
        val fixture = createFixture(root("bad-missing"))
        val entries = sampleArchiveEntries(fixture)
        val noManifest = LinkedHashMap(entries)
        noManifest.remove("manifest")
        assertRejected(zipEntries(noManifest), File(root("b1"), "s")) { error ->
            assertEquals(
                NotBackupReason.NO_MANIFEST,
                (error as BackupValidationException.NotKouhiBackup).reason,
            )
        }
        val noData = LinkedHashMap(entries)
        noData.remove("data")
        assertRejected(zipEntries(noData), File(root("b2"), "s")) { error ->
            assertEquals(
                NotBackupReason.NO_DATA,
                (error as BackupValidationException.NotKouhiBackup).reason,
            )
        }
    }

    @Test
    fun damagedChecksumAndWrongOwnedHashAreRejected() {
        val fixture = createFixture(root("bad-checksum"))
        val entries = sampleArchiveEntries(fixture)
        val corruptData = entries.getValue("data").copyOf()
        corruptData[0] = 'X'.code.toByte()
        val badDataEntries = LinkedHashMap(entries)
        badDataEntries["data"] = corruptData
        assertRejected(zipEntries(badDataEntries), File(root("s1"), "s")) { error ->
            assertEquals("data", (error as BackupValidationException.ChecksumMismatch).path)
        }
        val badFile = entries.getValue("imports/book-one.epub").copyOf()
        badFile[0] = (badFile[0] + 1).toByte()
        val badFileEntries = LinkedHashMap(entries)
        badFileEntries["imports/book-one.epub"] = badFile
        assertRejected(zipEntries(badFileEntries), File(root("s2"), "s")) { error ->
            assertEquals(
                "imports/book-one.epub",
                (error as BackupValidationException.ChecksumMismatch).path,
            )
        }
        val shortData = entries.getValue("data").copyOf(entries.getValue("data").size - 1)
        val sizeEntries = LinkedHashMap(entries)
        sizeEntries["data"] = shortData
        assertRejected(zipEntries(sizeEntries), File(root("s3"), "s")) { error ->
            assertEquals("data", (error as BackupValidationException.SizeMismatch).path)
        }
    }

    @Test
    fun missingOwnedFileAndUnlistedOwnedFileAreRejected() {
        val fixture = createFixture(root("bad-owned"))
        val entries = sampleArchiveEntries(fixture)
        val missing = LinkedHashMap(entries)
        missing.remove("covers/cover-one.jpg")
        assertRejected(zipEntries(missing), File(root("s1"), "s")) { error ->
            assertEquals(
                "covers/cover-one.jpg",
                (error as BackupValidationException.MissingFile).path,
            )
        }
        val unlisted = LinkedHashMap(entries)
        unlisted["imports/extra.epub"] = "extra".toByteArray()
        assertRejected(zipEntries(unlisted), File(root("s2"), "s")) { error ->
            error as BackupValidationException.Invalid
            assertEquals(InvalidReason.UNLISTED_ENTRY, error.reason)
            assertEquals("imports/extra.epub", error.path)
        }
    }

    @Test
    fun unreferencedListedOwnedFileIsRejected() {
        val fixture = createFixture(root("bad-unreferenced"))
        val entries = sampleArchiveEntries(fixture)
        val extra = "unused".toByteArray()
        val withExtra = LinkedHashMap(entries)
        withExtra["covers/unused.jpg"] = extra
        val updated = replaceManifest(withExtra) { manifest ->
            manifest.copy(
                entries = manifest.entries + BackupEntry(
                    path = "covers/unused.jpg",
                    sizeBytes = extra.size.toLong(),
                    sha256 = sha256(extra),
                ),
                counts = manifest.counts.copy(covers = manifest.counts.covers + 1),
            )
        }
        assertRejected(zipEntries(updated), File(root("s"), "s")) { error ->
            error as BackupValidationException.Invalid
            assertEquals(InvalidReason.UNREFERENCED_FILE, error.reason)
            assertEquals("covers/unused.jpg", error.path)
        }
    }

    @Test
    fun unsafePathsAreRejectedForEveryEntry() {
        val fixture = createFixture(root("bad-paths"))
        val entries = sampleArchiveEntries(fixture)
        for (path in listOf("../library.db", "/data/local/tmp/library.db", "C:\\library.db", "imports\\evil.epub", "imports/../evil.epub")) {
            val bad = LinkedHashMap(entries)
            bad[path] = "bad".toByteArray()
            val staging = File(root("path-${path.hashCode()}"), "s")
            assertRejected(zipEntries(bad), staging) { error ->
                assertEquals(path, (error as BackupValidationException.UnsafePath).path)
            }
        }
    }

    @Test
    fun unknownEntryIsRejected() {
        val fixture = createFixture(root("bad-unknown"))
        val entries = sampleArchiveEntries(fixture)
        val bad = LinkedHashMap(entries)
        bad["notes.txt"] = "hello".toByteArray()
        assertRejected(zipEntries(bad), File(root("s"), "s")) { error ->
            assertEquals("notes.txt", (error as BackupValidationException.UnknownEntry).path)
        }
    }

    @Test
    fun zipOfUnrelatedFilesWithoutManifestIsNotABackup() {
        val entries = linkedMapOf("notes.txt" to "hello".toByteArray())
        assertRejected(zipEntries(entries), File(root("s1"), "s")) { error ->
            assertTrue(error is BackupValidationException.NotKouhiBackup)
            assertEquals(
                NotBackupReason.NO_MANIFEST,
                (error as BackupValidationException.NotKouhiBackup).reason,
            )
        }
        val mixed = linkedMapOf(
            "readme.md" to "intro".toByteArray(),
            "docs/" to ByteArray(0),
            "docs/notes.txt" to "hello".toByteArray(),
        )
        assertRejected(zipEntries(mixed), File(root("s2"), "s")) { error ->
            assertTrue(error is BackupValidationException.NotKouhiBackup)
            assertEquals(
                NotBackupReason.NO_MANIFEST,
                (error as BackupValidationException.NotKouhiBackup).reason,
            )
        }
    }

    @Test
    fun androidZipTraversalRejectionMapsToUnsafePath() {
        for (path in listOf("../library.db", "/data/evil", "C:\\evil.db")) {
            val mapped = zipReadFailure(ZipException("Invalid zip entry path: $path"))
            assertEquals(path, (mapped as BackupValidationException.UnsafePath).path)
        }
        val damaged = zipReadFailure(ZipException())
        assertEquals("the ZIP archive is damaged.", (damaged as BackupValidationException.Damaged).systemDetail)
        val io = zipReadFailure(IOException("stream broke"))
        assertEquals("stream broke", (io as BackupValidationException.Damaged).systemDetail)
    }

    @Test
    fun duplicateArchiveEntryIsRejected() {
        val fixture = createFixture(root("bad-duplicate"))
        val entries = sampleArchiveEntries(fixture)
        val list = entries.map { it.key to it.value } + ("data" to entries.getValue("data"))
        assertRejected(rawStoredZip(list), File(root("s"), "s")) { error ->
            assertEquals("data", (error as BackupValidationException.DuplicateEntry).path)
        }
        val duplicateOwned = entries.map { it.key to it.value } + (
            "imports/book-one.epub" to entries.getValue("imports/book-one.epub")
        )
        assertRejected(rawStoredZip(duplicateOwned), File(root("s2"), "s")) { error ->
            assertEquals(
                "imports/book-one.epub",
                (error as BackupValidationException.DuplicateEntry).path,
            )
        }
    }

    @Test
    fun duplicateManifestEntryIsRejected() {
        val fixture = createFixture(root("bad-dup-manifest"))
        val entries = sampleArchiveEntries(fixture)
        val updated = replaceManifest(entries) { manifest ->
            manifest.copy(entries = manifest.entries + manifest.entries.first())
        }
        assertRejected(zipEntries(updated), File(root("s"), "s")) { error ->
            error as BackupValidationException.Invalid
            assertEquals(InvalidReason.DUPLICATE_MANIFEST_ENTRY, error.reason)
        }
    }

    @Test
    fun newerAppVersionUnsupportedFormatAndMalformedManifestAreRejected() {
        val fixture = createFixture(root("bad-version"))
        val entries = sampleArchiveEntries(fixture)
        val newer = replaceManifest(entries) { it.copy(appVersion = "0.2.0") }
        assertRejected(zipEntries(newer), File(root("s1"), "s")) { error ->
            error as BackupValidationException.NewerApp
            assertEquals("0.2.0", error.backupVersion)
            assertEquals("0.0.1", error.currentVersion)
        }
        val newerFormat = LinkedHashMap(entries)
        newerFormat["manifest"] = String(entries.getValue("manifest"), Charsets.UTF_8)
            .replaceFirst("format=1", "format=2")
            .toByteArray()
        assertRejected(zipEntries(newerFormat), File(root("s2"), "s")) { error ->
            assertEquals(2, (error as BackupValidationException.UnsupportedFormat).formatVersion)
        }
        val malformed = LinkedHashMap(entries)
        malformed["manifest"] = "hello".toByteArray()
        assertRejected(zipEntries(malformed), File(root("s3"), "s")) { error ->
            error as BackupValidationException.Invalid
            assertEquals(InvalidReason.MALFORMED_MANIFEST, error.reason)
        }
    }

    @Test
    fun countsAndBrokenLinksAreRejected() {
        val fixture = createFixture(root("bad-data"))
        val entries = sampleArchiveEntries(fixture)
        val badCounts = replaceManifest(entries) { manifest ->
            manifest.copy(counts = manifest.counts.copy(titles = manifest.counts.titles + 1))
        }
        assertRejected(zipEntries(badCounts), File(root("s1"), "s")) { error ->
            error as BackupValidationException.Invalid
            assertEquals(InvalidReason.COUNT_MISMATCH, error.reason)
        }
        val snapshot = BackupCodec.decodeData(String(entries.getValue("data"), Charsets.UTF_8))
        val broken = snapshot.copy(
            items = snapshot.items.map { archived ->
                if (archived.item.id == 10L) {
                    archived.copy(item = archived.item.copy(statusId = 999L))
                } else {
                    archived
                }
            },
        )
        val brokenData = BackupCodec.encodeData(broken).toByteArray(Charsets.UTF_8)
        assertRejected(
            zipEntries(replaceDataAndManifest(entries, brokenData)),
            File(root("s2"), "s"),
        ) { error ->
            error as BackupValidationException.Invalid
            assertEquals(InvalidReason.BROKEN_LINK, error.reason)
        }
    }

    @Test
    fun invalidZipTailAndEmptyInputAreRejected() {
        val fixture = createFixture(root("bad-zip"))
        val bytes = buildArchiveBytes(fixture)
        val truncated = bytes.copyOf(bytes.size / 3)
        val staging = File(root("s"), "s")
        try {
            validateBytes(truncated, staging)
            fail("Expected truncated archive to fail")
        } catch (error: BackupValidationException) {
            assertTrue(
                error is BackupValidationException.Damaged ||
                    error is BackupValidationException.NotKouhiBackup ||
                    error is BackupValidationException.Invalid,
            )
        }
        assertTrue(staging.listFiles()?.toList().orEmpty().isEmpty())
        try {
            BackupArchiveReader.validate(ByteArrayInputStream(ByteArray(0)), staging, "0.0.1")
            fail("Expected empty file to fail")
        } catch (error: BackupValidationException.NotKouhiBackup) {
            assertEquals(NotBackupReason.NO_MANIFEST, error.reason)
        }
    }

    @Test
    fun fileNameAndVersionComparisonsFollowTheMockup() {
        val instant = Instant.parse("2026-12-26T09:41:00Z")
        assertEquals(
            "kouhi-backup-2026-12-26-0941.kouhibak",
            BackupNaming.defaultFileName(instant.toEpochMilli(), ZoneOffset.UTC),
        )
        assertTrue(BackupCodec.isVersionNewer("0.0.2", "0.0.1"))
        assertTrue(BackupCodec.isVersionNewer("0.10.0", "0.9.9"))
        assertTrue(BackupCodec.isVersionNewer("1.0", "0.9.9"))
        assertFalse(BackupCodec.isVersionNewer("0.0.1", "0.0.1"))
        assertFalse(BackupCodec.isVersionNewer("0.0.1", "0.0.2"))
        assertFalse(BackupCodec.isVersionNewer("not-a-version", "0.0.1"))
    }

    @Test
    fun readerNeverWritesOutsideStagingOnUnsafePath() {
        val fixture = createFixture(root("bad-escape"))
        val entries = sampleArchiveEntries(fixture)
        val bad = LinkedHashMap(entries)
        val escaped = File(fixture.root, "escaped.txt")
        bad["../escaped.txt"] = "owned".toByteArray()
        val staging = File(fixture.root, "staging").apply { mkdirs() }
        try {
            validateBytes(zipEntries(bad), staging)
            fail("Expected unsafe path rejection")
        } catch (_: BackupValidationException.UnsafePath) {
        }
        assertFalse(escaped.exists())
        assertNotNull(staging.listFiles())
        assertTrue(staging.listFiles()!!.isEmpty())
    }

    private fun assertArrayEqualsBytes(expected: ByteArray, actual: ByteArray) {
        assertTrue(expected.contentEquals(actual))
    }
}
