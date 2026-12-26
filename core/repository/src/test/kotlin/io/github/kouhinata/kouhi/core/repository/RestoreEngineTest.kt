package io.github.kouhinata.kouhi.core.repository

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RestoreEngineTest {
    private val roots = ArrayList<File>()

    private fun root(prefix: String): File = tempRoot(prefix).also { roots += it }

    @After
    fun cleanUp() {
        roots.forEach { it.deleteRecursively() }
    }

    private class FakeStore(
        var snapshot: LibrarySnapshot,
        var savedSort: String? = null,
    ) : LibraryStore {
        var failReplace: Exception? = null
        var commitThenThrow: Exception? = null
        var replaceCalls = 0

        override suspend fun currentTitleCount(): Int = snapshot.items.size

        override suspend fun currentOwnedPaths(): List<String> =
            snapshot.items.flatMap { item -> listOfNotNull(item.location, item.coverPath) }

        override suspend fun replaceLibrary(snapshot: LibrarySnapshot, librarySortOrder: String?) {
            replaceCalls++
            val commitError = commitThenThrow
            if (commitError != null) {
                commitThenThrow = null
                this.snapshot = snapshot
                savedSort = librarySortOrder
                throw commitError
            }
            val error = failReplace
            if (error != null) throw error
            this.snapshot = snapshot
            savedSort = librarySortOrder
        }
    }

    private class Target(val root: File) {
        val filesDir = File(root, "files").apply { mkdirs() }
        val importsDir = File(filesDir, "imports").apply { mkdirs() }
        val coversDir = File(filesDir, "covers").apply { mkdirs() }
        val journal = File(filesDir, "restore-journal.txt")
        val stagingRoot = File(root, "cache-staging")
        val oldImport = File(importsDir, "old-book.epub").apply { writeBytes("old-book".toByteArray()) }
        val oldCover = File(coversDir, "old-cover.jpg").apply { writeBytes("old-cover".toByteArray()) }
        val oldSnapshot = LibrarySnapshot(
            items = listOf(
                BackupItem(
                    id = 99L,
                    title = "Old Book",
                    author = null,
                    otherTitles = null,
                    type = "book",
                    format = "epub",
                    location = oldImport.absolutePath,
                    coverPath = oldCover.absolutePath,
                    sizeBytes = 8L,
                    synopsis = null,
                    statusId = null,
                    addedAt = 1L,
                    updatedAt = 1L,
                ),
            ),
            groups = emptyList(),
            itemGroups = emptyList(),
            tags = emptyList(),
            itemTags = emptyList(),
            statuses = emptyList(),
            settings = emptyList(),
            librarySortOrder = "title_asc",
        )
        val store = FakeStore(oldSnapshot)
    }

    private fun validateInto(bytes: ByteArray, stagingRoot: File): ValidatedBackup =
        BackupArchiveReader.validate(ByteArrayInputStream(bytes), stagingRoot, "0.0.1")

    private fun engineFor(
        target: Target,
        copyFile: ((File, File) -> Unit)? = null,
    ): RestoreEngine {
        val base = if (copyFile == null) {
            RestoreEngine(
                importsDir = target.importsDir,
                coversDir = target.coversDir,
                journalFile = target.journal,
                stagingRoot = target.stagingRoot,
                store = target.store,
            )
        } else {
            RestoreEngine(
                importsDir = target.importsDir,
                coversDir = target.coversDir,
                journalFile = target.journal,
                stagingRoot = target.stagingRoot,
                store = target.store,
                copyFile = copyFile,
            )
        }
        return base
    }

    @Test
    fun roundTripRestoresEveryTableReadInPlaceCountsAndFreshOwnedFiles() = runBlocking {
        val source = createFixture(root("restore-source"))
        val archive = buildArchiveBytes(source)
        val target = Target(root("restore-target"))
        val backup = validateInto(archive, target.stagingRoot)
        val engine = engineFor(target)
        val progress = ArrayList<Pair<Int, Int>>()
        val result = engine.restore(backup) { done, total -> progress += done to total }

        assertEquals(5, result.restored.items.size)
        assertEquals(
            BackupCounts(5, 2, 2, 4, 3, 1, 3, 3),
            result.manifest.counts,
        )
        assertEquals(1, target.store.replaceCalls)
        assertEquals("author_asc", target.store.savedSort)
        val restored = target.store.snapshot
        assertEquals(result.restored, restored)
        assertEquals(listOf(10L, 12L, 15L, 20L, 21L), restored.items.map { it.id })
        assertEquals(listOf(1L, 2L), restored.groups.map { it.id })
        assertEquals(2L, restored.groups.single { it.id == 2L }.parentId)
        assertEquals(setOf(10L to 1L, 12L to 1L, 15L to 2L), restored.itemGroups.map { it.itemId to it.groupId }.toSet())
        assertEquals(4, restored.tags.size)
        assertEquals(4, restored.itemTags.size)
        assertEquals(3, restored.statuses.size)
        assertEquals(listOf(BackupSetting("theme", "system")), restored.settings)

        val book = restored.items.single { it.id == 10L }
        assertEquals(target.importsDir.canonicalFile, File(book.location!!).parentFile.canonicalFile)
        assertNotEquals("book-one.epub", File(book.location!!).name)
        assertTrue(File(book.location!!).name.endsWith(".epub"))
        assertEquals("epub-bytes-one", File(book.location!!).readText())
        assertEquals(target.coversDir.canonicalFile, File(book.coverPath!!).parentFile.canonicalFile)
        assertNotEquals("cover-one.jpg", File(book.coverPath!!).name)
        assertTrue(File(book.coverPath!!).name.endsWith(".jpg"))
        assertEquals("cover-one", File(book.coverPath!!).readText())

        val readInPlace = restored.items.single { it.id == 12L }
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FIn%20Place.epub",
            readInPlace.location,
        )
        assertEquals(null, readInPlace.coverPath)
        val external = restored.items.single { it.id == 20L }
        assertEquals("/storage/emulated/0/Documents/Local.pdf", external.location)
        assertEquals(target.coversDir.canonicalFile, File(external.coverPath!!).parentFile.canonicalFile)
        assertEquals("cover-two-bytes", File(external.coverPath!!).readText())
        assertEquals("Ünïcode 書名", restored.items.single { it.id == 21L }.otherTitles)

        assertFalse(target.oldImport.exists())
        assertFalse(target.oldCover.exists())
        assertFalse(target.journal.exists())
        assertFalse(backup.stagingDirectory.exists())
        assertEquals(3, target.importsDir.listFiles()!!.count { it.isFile })
        assertEquals(3, target.coversDir.listFiles()!!.count { it.isFile })
        assertEquals(0 to 7, progress.first())
        assertEquals(7 to 7, progress.last())
        assertTrue(progress.zipWithNext().all { (a, b) -> b.first >= a.first })
    }

    @Test
    fun emptyBackupRestoresToAnEmptyLibrary() = runBlocking {
        val fixture = createFixture(root("restore-empty-source"))
        val empty = fixture.snapshot.copy(
            items = emptyList(),
            groups = emptyList(),
            itemGroups = emptyList(),
            tags = emptyList(),
            itemTags = emptyList(),
            statuses = emptyList(),
            settings = emptyList(),
            librarySortOrder = null,
        )
        val plan = BackupArchiveWriter.prepare(empty, fixture.importsDir, fixture.coversDir)
        val out = java.io.ByteArrayOutputStream()
        BackupArchiveWriter.write(plan, "0.0.1", 1L, out)
        val target = Target(root("restore-empty-target"))
        val backup = validateInto(out.toByteArray(), target.stagingRoot)
        val result = engineFor(target).restore(backup)
        assertTrue(result.restored.items.isEmpty())
        assertTrue(target.store.snapshot.items.isEmpty())
        assertEquals(null, target.store.savedSort)
        assertFalse(target.oldImport.exists())
        assertFalse(target.oldCover.exists())
        assertFalse(target.journal.exists())
        assertFalse(backup.stagingDirectory.exists())
    }

    @Test
    fun failedCopyRollsBackNewFilesKeepsOldFilesAndStagingForRetry() = runBlocking {
        val source = createFixture(root("restore-copy-fail-source"))
        val target = Target(root("restore-copy-fail-target"))
        val backup = validateInto(buildArchiveBytes(source), target.stagingRoot)
        var fail = true
        var calls = 0
        val engine = engineFor(target) { staged, destination ->
            calls++
            if (fail && calls == 2) {
                destination.writeBytes("partial-data".toByteArray())
                throw IOException("No space left on device")
            }
            staged.copyTo(destination, overwrite = true)
        }
        try {
            engine.restore(backup)
            fail("Expected restore to fail while copying")
        } catch (error: RestoreException) {
            assertTrue(error.stage == RestoreStage.COPY_COVER || error.stage == RestoreStage.COPY_COPIED_FILE)
            assertEquals("No space left on device", error.systemDetail)
        }
        assertEquals(listOf("old-book.epub"), target.importsDir.listFiles()!!.map { it.name }.sorted())
        assertEquals(listOf("old-cover.jpg"), target.coversDir.listFiles()!!.map { it.name }.sorted())
        assertEquals(8, target.oldImport.length().toInt())
        assertEquals("old-book", target.oldImport.readText())
        assertTrue(target.store.replaceCalls == 0)
        assertEquals(99L, target.store.snapshot.items.single().id)
        assertFalse(target.journal.exists())
        assertTrue(backup.stagingDirectory.isDirectory)
        assertTrue(backup.stagedFiles.values.all { it.isFile })

        fail = false
        val result = engine.restore(backup)
        assertEquals(5, result.restored.items.size)
        assertFalse(target.oldImport.exists())
        assertFalse(target.oldCover.exists())
        assertEquals(3, target.importsDir.listFiles()!!.size)
        assertEquals(3, target.coversDir.listFiles()!!.size)
        assertFalse(backup.stagingDirectory.exists())
        assertFalse(target.journal.exists())
    }

    @Test
    fun failedDatabaseTransactionRollsBackFilesAndRetryReusesTheSameStagedBackup() = runBlocking {
        val source = createFixture(root("restore-db-fail-source"))
        val target = Target(root("restore-db-fail-target"))
        val backup = validateInto(buildArchiveBytes(source), target.stagingRoot)
        val stagedContents = backup.stagedFiles.mapValues { it.value.readBytes() }
        target.store.failReplace = IOException("database is locked")
        val engine = engineFor(target)
        try {
            engine.restore(backup)
            fail("Expected database failure")
        } catch (error: RestoreException) {
            assertEquals(RestoreStage.DATABASE, error.stage)
            assertEquals("database is locked", error.systemDetail)
        }
        assertEquals(99L, target.store.snapshot.items.single().id)
        assertEquals("title_asc", target.store.snapshot.librarySortOrder)
        assertTrue(target.oldImport.isFile)
        assertTrue(target.oldCover.isFile)
        assertEquals(listOf("old-book.epub"), target.importsDir.listFiles()!!.map { it.name })
        assertEquals(listOf("old-cover.jpg"), target.coversDir.listFiles()!!.map { it.name })
        assertFalse(target.journal.exists())
        assertTrue(backup.stagingDirectory.isDirectory)
        for ((entry, bytes) in stagedContents) {
            assertTrue(backup.stagedFiles.getValue(entry).isFile)
            assertTrue(bytes.contentEquals(backup.stagedFiles.getValue(entry).readBytes()))
        }

        target.store.failReplace = null
        val result = engine.restore(backup)
        assertEquals(2, target.store.replaceCalls)
        assertEquals(5, result.restored.items.size)
        assertFalse(target.oldImport.exists())
        assertFalse(target.oldCover.exists())
        assertEquals(3, target.importsDir.listFiles()!!.size)
        assertEquals(3, target.coversDir.listFiles()!!.size)
        assertFalse(backup.stagingDirectory.exists())
    }

    @Test
    fun commitThatThrewAfterApplyingIsTreatedAsSuccess() = runBlocking {
        val source = createFixture(root("restore-ambiguous-source"))
        val target = Target(root("restore-ambiguous-target"))
        val backup = validateInto(buildArchiveBytes(source), target.stagingRoot)
        target.store.commitThenThrow = IOException("result could not be read")
        val result = engineFor(target).restore(backup)
        assertEquals(5, result.restored.items.size)
        assertEquals(5, target.store.snapshot.items.size)
        assertFalse(target.oldImport.exists())
        assertFalse(target.oldCover.exists())
        assertFalse(target.journal.exists())
        assertFalse(backup.stagingDirectory.exists())
    }

    private fun journalText(old: List<String>, new: List<String>): String {
        fun enc(value: String) =
            Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
        return buildString {
            append("KOUHI_RESTORE_JOURNAL\nversion=1\n")
            old.forEach { append("old=").append(enc(it)).append('\n') }
            new.forEach { append("new=").append(enc(it)).append('\n') }
        }
    }

    @Test
    fun startupCleanupRemovesUncommittedNewFilesAndStagingButKeepsOldLibrary() = runBlocking {
        val target = Target(root("crash-uncommitted"))
        val newImport = File(target.importsDir, "new-book.epub").apply { writeBytes("new".toByteArray()) }
        val newCover = File(target.coversDir, "new-cover.jpg").apply { writeBytes("new-cover".toByteArray()) }
        val session = File(target.stagingRoot, "session-leftover").apply { mkdirs() }
        File(session, "entry-0.bin").writeText("staged")
        target.journal.writeText(
            journalText(
                old = listOf("imports/old-book.epub", "covers/old-cover.jpg"),
                new = listOf("imports/new-book.epub", "covers/new-cover.jpg"),
            ),
        )
        engineFor(target).cleanupOnStartup()
        assertTrue(target.oldImport.isFile)
        assertTrue(target.oldCover.isFile)
        assertFalse(newImport.exists())
        assertFalse(newCover.exists())
        assertFalse(target.journal.exists())
        assertFalse(session.exists())
        assertEquals(99L, target.store.snapshot.items.single().id)
    }

    @Test
    fun startupCleanupRemovesOldFilesWhenTheDatabaseReferencesNewFiles() = runBlocking {
        val target = Target(root("crash-committed"))
        val newImport = File(target.importsDir, "new-book.epub").apply { writeBytes("new".toByteArray()) }
        val newCover = File(target.coversDir, "new-cover.jpg").apply { writeBytes("new-cover".toByteArray()) }
        val session = File(target.stagingRoot, "session-leftover").apply { mkdirs() }
        File(session, "archive.bin").writeText("staged")
        target.store.snapshot = target.store.snapshot.copy(
            items = listOf(
                target.store.snapshot.items.single().copy(
                    location = newImport.absolutePath,
                    coverPath = newCover.absolutePath,
                ),
            ),
        )
        target.journal.writeText(
            journalText(
                old = listOf("imports/old-book.epub", "covers/old-cover.jpg"),
                new = listOf("imports/new-book.epub", "covers/new-cover.jpg"),
            ),
        )
        engineFor(target).cleanupOnStartup()
        assertFalse(target.oldImport.exists())
        assertFalse(target.oldCover.exists())
        assertTrue(newImport.isFile)
        assertTrue(newCover.isFile)
        assertFalse(target.journal.exists())
        assertFalse(session.exists())
        assertFalse(target.stagingRoot.exists() && target.stagingRoot.listFiles()!!.isNotEmpty())
    }

    @Test
    fun startupCleanupNeverDeletesAFileTheLibraryStillReferences() = runBlocking {
        val target = Target(root("crash-referenced"))
        val newImport = File(target.importsDir, "new-book.epub").apply { writeBytes("new".toByteArray()) }
        val newCover = File(target.coversDir, "new-cover.jpg").apply { writeBytes("new-cover".toByteArray()) }
        target.store.snapshot = target.store.snapshot.copy(
            items = listOf(
                target.store.snapshot.items.single(),
                target.store.snapshot.items.single().copy(
                    id = 100L,
                    location = newImport.absolutePath,
                    coverPath = newCover.absolutePath,
                ),
            ),
        )
        target.journal.writeText(
            journalText(
                old = listOf("imports/old-book.epub", "covers/old-cover.jpg"),
                new = listOf("imports/new-book.epub", "covers/new-cover.jpg"),
            ),
        )
        engineFor(target).cleanupOnStartup()
        assertTrue("Referenced old file must stay", target.oldImport.isFile)
        assertTrue("Referenced old cover must stay", target.oldCover.isFile)
        assertTrue(newImport.isFile)
        assertTrue(newCover.isFile)
        assertFalse(target.journal.exists())
    }

    @Test
    fun startupCleanupWithNoJournalStillClearsLeftoverStaging() = runBlocking {
        val target = Target(root("crash-staging-only"))
        val session = File(target.stagingRoot, "session-abc").apply { mkdirs() }
        File(session, "entry-0.bin").writeText("leftover")
        engineFor(target).cleanupOnStartup()
        assertFalse(session.exists())
        assertTrue(target.oldImport.isFile)
        assertTrue(target.oldCover.isFile)
    }
}
