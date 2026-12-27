package io.github.kouhinata.kouhi.feature.settings

import io.github.kouhinata.kouhi.core.database.LibraryWorkLock
import io.github.kouhinata.kouhi.core.repository.BackupArchiveWriter
import io.github.kouhinata.kouhi.core.repository.BackupCounts
import io.github.kouhinata.kouhi.core.repository.BackupGroup
import io.github.kouhinata.kouhi.core.repository.BackupItem
import io.github.kouhinata.kouhi.core.repository.BackupItemGroup
import io.github.kouhinata.kouhi.core.repository.BackupItemTag
import io.github.kouhinata.kouhi.core.repository.BackupSetting
import io.github.kouhinata.kouhi.core.repository.BackupStatus
import io.github.kouhinata.kouhi.core.repository.BackupTag
import io.github.kouhinata.kouhi.core.repository.LibrarySnapshot
import io.github.kouhinata.kouhi.core.repository.LibraryStore
import io.github.kouhinata.kouhi.core.repository.RestoreEngine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal const val READ_IN_PLACE_URI =
    "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FIn%20Place.epub"
internal const val BOOKS_TREE = "content://com.android.externalstorage.documents/tree/primary%3ABooks"
internal const val SD_TREE = "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AManga"
internal const val FILES_TREE = "content://com.android.externalstorage.documents/tree/primary%3ADownload"
internal const val NON_TREE_GRANT = "content://com.example.notes/note/42"
internal const val SAVE_URI =
    "content://com.android.externalstorage.documents/document/primary%3ABackups%2Fkouhi-backup.kouhibak"
internal const val OTHER_SAVE_URI =
    "content://com.android.externalstorage.documents/document/primary%3ADownload%2Fsecond.kouhibak"
internal const val OTHER_URI =
    "content://com.android.externalstorage.documents/document/primary%3ADownload%2Fother.kouhibak"
internal const val SAVE_NAME = "kouhi-backup-2026-12-26-0941.kouhibak"
internal const val SOURCE_NAME = "phone-backup.kouhibak"
internal val FIXED_NOW_MS: Long = Instant.parse("2026-12-26T09:41:00Z").toEpochMilli()
internal val EXPECTED_COUNTS = BackupCounts(
    titles = 3,
    readInPlace = 1,
    groups = 2,
    tags = 2,
    statuses = 2,
    settings = 2,
    covers = 2,
    copiedFiles = 2,
)

internal fun newTempDir(prefix: String): File = Files.createTempDirectory(prefix).toFile()

/** Runs queued coroutines only when the test drains them, so each step is observable. */
internal class QueuedDispatcher : CoroutineDispatcher() {
    private val tasks = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        tasks.addLast(block)
    }

    val pending: Int get() = tasks.size

    fun runAll() {
        while (tasks.isNotEmpty()) {
            tasks.removeFirst().run()
        }
    }
}

internal class TestInstall(root: File) {
    val filesDir: File = File(root, "files").apply { mkdirs() }
    val importsDir: File = File(filesDir, "imports").apply { mkdirs() }
    val coversDir: File = File(filesDir, "covers").apply { mkdirs() }
    val journalFile: File = File(filesDir, "restore-journal.txt")
    val stagingRoot: File = File(root, "cache/backup-staging")
    val folders: BackupFolders = BackupFolders(importsDir, coversDir, journalFile, stagingRoot)

    fun stagingSessions(): List<File> = stagingRoot.listFiles()?.toList().orEmpty()

    fun stagedFileCount(): Int = stagingSessions().sumOf { session ->
        session.walkTopDown().count { it.isFile }
    }
}

internal fun emptySnapshot(sortOrder: String? = null): LibrarySnapshot = LibrarySnapshot(
    items = emptyList(),
    groups = emptyList(),
    itemGroups = emptyList(),
    tags = emptyList(),
    itemTags = emptyList(),
    statuses = emptyList(),
    settings = emptyList(),
    librarySortOrder = sortOrder,
)

/** Writes the copied files and covers and returns a snapshot with paths inside [install]. */
internal fun populateLibrary(
    install: TestInstall,
    sortOrder: String? = "author_asc",
): LibrarySnapshot {
    File(install.importsDir, "book-one.epub").writeBytes("epub-bytes-one".toByteArray())
    File(install.importsDir, "text.txt").writeBytes("text-bytes".toByteArray())
    File(install.coversDir, "cover-one.jpg").writeBytes("cover-one".toByteArray())
    File(install.coversDir, "cover-two.jpg").writeBytes("cover-two".toByteArray())
    return LibrarySnapshot(
        items = listOf(
            BackupItem(
                id = 10L,
                title = "Book One",
                author = "Author A",
                otherTitles = "Other One",
                type = "book",
                format = "epub",
                location = File(install.importsDir, "book-one.epub").absolutePath,
                coverPath = File(install.coversDir, "cover-one.jpg").absolutePath,
                sizeBytes = 14L,
                synopsis = "A synopsis.",
                statusId = 1L,
                addedAt = 100L,
                updatedAt = 200L,
            ),
            BackupItem(
                id = 11L,
                title = "Read In Place",
                author = null,
                otherTitles = null,
                type = "book",
                format = "epub",
                location = READ_IN_PLACE_URI,
                coverPath = null,
                sizeBytes = 99L,
                synopsis = null,
                statusId = null,
                addedAt = 101L,
                updatedAt = 201L,
            ),
            BackupItem(
                id = 12L,
                title = "Pasted Text = 100%",
                author = "A\nNewline",
                otherTitles = "Ünïcode 書名",
                type = "book",
                format = "txt",
                location = File(install.importsDir, "text.txt").absolutePath,
                coverPath = File(install.coversDir, "cover-two.jpg").absolutePath,
                sizeBytes = 10L,
                synopsis = null,
                statusId = 2L,
                addedAt = 102L,
                updatedAt = 202L,
            ),
        ),
        groups = listOf(
            BackupGroup(id = 1L, name = "Fantasy", parentId = null, sortOrder = 0, createdAt = 10L),
            BackupGroup(id = 2L, name = "Sub Shelf", parentId = 1L, sortOrder = 1, createdAt = 11L),
        ),
        itemGroups = listOf(
            BackupItemGroup(itemId = 10L, groupId = 1L),
            BackupItemGroup(itemId = 11L, groupId = 1L),
            BackupItemGroup(itemId = 12L, groupId = 2L),
        ),
        tags = listOf(BackupTag(id = 1L, name = "favourite"), BackupTag(id = 2L, name = "クラシック")),
        itemTags = listOf(BackupItemTag(itemId = 10L, tagId = 1L), BackupItemTag(itemId = 11L, tagId = 2L)),
        statuses = listOf(
            BackupStatus(id = 1L, name = "Reading", sortOrder = 0),
            BackupStatus(id = 2L, name = "Finished", sortOrder = 1),
        ),
        settings = listOf(
            BackupSetting(key = "theme", value = "system"),
            BackupSetting(key = "font_scale", value = "1.2"),
        ),
        librarySortOrder = sortOrder,
    )
}

/** Writes one old copied file and cover into [install] and returns the old snapshot. */
internal fun writeOldLibrary(install: TestInstall): LibrarySnapshot {
    val oldImport = File(install.importsDir, "old-book.epub").apply { writeBytes("old-book".toByteArray()) }
    val oldCover = File(install.coversDir, "old-cover.jpg").apply { writeBytes("old-cover".toByteArray()) }
    return LibrarySnapshot(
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
}

/** Builds a real `.kouhibak` from a fresh source install with the standard populated library. */
internal fun sourceBackup(
    appVersion: String = "0.0.1",
    snapshot: LibrarySnapshot? = null,
    sortOrder: String? = "author_asc",
): ByteArray {
    val install = TestInstall(newTempDir("kouhi-backup-src"))
    val sourceSnapshot = snapshot ?: populateLibrary(install, sortOrder)
    return buildArchiveBytes(install, sourceSnapshot, appVersion = appVersion)
}

internal fun buildArchiveBytes(
    install: TestInstall,
    snapshot: LibrarySnapshot,
    appVersion: String = "0.0.1",
    createdAtMs: Long = FIXED_NOW_MS,
): ByteArray {
    val plan = BackupArchiveWriter.prepare(snapshot, install.importsDir, install.coversDir)
    val out = ByteArrayOutputStream()
    BackupArchiveWriter.write(plan, appVersion, createdAtMs, out)
    return out.toByteArray()
}

internal fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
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

internal class FakeLibraryStore(initial: LibrarySnapshot) : LibraryStore {
    var snapshot: LibrarySnapshot = initial
    var replaceCalls = 0
    val replaceSorts = ArrayList<String?>()
    var failNextReplace: Throwable? = null

    override suspend fun currentTitleCount(): Int = snapshot.items.size

    override suspend fun currentOwnedPaths(): List<String> =
        snapshot.items.flatMap { item -> listOfNotNull(item.location, item.coverPath) }

    override suspend fun replaceLibrary(snapshot: LibrarySnapshot, librarySortOrder: String?) {
        replaceCalls++
        val failure = failNextReplace
        if (failure != null) {
            failNextReplace = null
            throw failure
        }
        this.snapshot = snapshot
        replaceSorts += librarySortOrder
    }
}

internal class FakeGateway : BackupFileGateway {
    val names = HashMap<String, String>()
    val inputs = HashMap<String, ByteArray>()
    val written = LinkedHashMap<String, ByteArrayOutputStream>()
    val deleted = ArrayList<String>()
    val deleteResults = HashMap<String, Boolean>()
    val openInputUris = ArrayList<String>()
    val openOutputUris = ArrayList<String>()
    var defaultDeleteResult = true
    var displayNameError: Throwable? = null
    var deleteError: Throwable? = null
    var openInputOverride: ((String) -> InputStream)? = null
    var openOutputOverride: ((String) -> OutputStream)? = null

    override fun displayName(uri: String): String? {
        displayNameError?.let { throw it }
        return names[uri]
    }

    override fun openInput(uri: String): InputStream {
        openInputUris += uri
        openInputOverride?.let { return it(uri) }
        val data = inputs[uri] ?: throw FileNotFoundException("No test input for $uri")
        return ByteArrayInputStream(data)
    }

    override fun openOutput(uri: String): OutputStream {
        openOutputUris += uri
        openOutputOverride?.let { return it(uri) }
        val out = ByteArrayOutputStream()
        written[uri] = out
        return out
    }

    override fun delete(uri: String): Boolean {
        deleted += uri
        deleteError?.let { throw it }
        return deleteResults[uri] ?: defaultDeleteResult
    }
}

internal class FakePermissionStore(held: List<String> = emptyList()) : BackupPermissionStore {
    val held: MutableList<String> = held.toMutableList()
    val released = ArrayList<String>()
    var lookupCalls = 0
    var failLookup: Throwable? = null

    override fun persistedReadPermissions(): List<String> {
        lookupCalls++
        failLookup?.let { throw it }
        return held.toList()
    }

    override fun releaseReadPermission(raw: String) {
        released += raw
        held.remove(raw)
    }
}

/**
 * Wires a real restore engine over temp folders with fake gateway, permissions and files.
 * Controller work runs on [io] so tests call [drain] after each user action.
 */
internal class Harness(
    root: File,
    val initial: LibrarySnapshot = emptySnapshot(),
    copyFile: ((File, File) -> Unit)? = null,
) {
    val target = TestInstall(root)
    val store = FakeLibraryStore(initial)
    val gateway = FakeGateway()
    val permissions = FakePermissionStore()
    val engine: RestoreEngine = if (copyFile == null) {
        RestoreEngine(
            importsDir = target.importsDir,
            coversDir = target.coversDir,
            journalFile = target.journalFile,
            stagingRoot = target.stagingRoot,
            store = store,
        )
    } else {
        RestoreEngine(
            importsDir = target.importsDir,
            coversDir = target.coversDir,
            journalFile = target.journalFile,
            stagingRoot = target.stagingRoot,
            store = store,
            copyFile = copyFile,
        )
    }
    val cleanup = BackupStartupCleanup(engine)
    var snapshot: LibrarySnapshot = initial
    var readError: Throwable? = null
    var countError: Throwable? = null
    var countCalls = 0
    var nowMs = FIXED_NOW_MS
    val io = QueuedDispatcher()
    val workLock = LibraryWorkLock()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val states = ArrayList<BackupSheetState>()
    val controller = BackupController(
        readSnapshot = {
            readError?.let { throw it }
            snapshot
        },
        currentTitleCount = {
            countCalls++
            countError?.let { throw it }
            store.snapshot.items.size
        },
        restoreEngine = engine,
        folders = target.folders,
        gateway = gateway,
        permissionStore = permissions,
        cleanup = cleanup,
        clock = BackupClock { nowMs },
        appVersion = "0.0.1",
        unknownFileName = "Backup file",
        scope = scope,
        ioDispatcher = io,
        workLock = workLock,
    )
    private val collector = CoroutineScope(Dispatchers.Unconfined).launch {
        controller.state.collect { states += it }
    }

    /** Runs every queued controller task and pending state collection step. */
    fun drain() {
        io.runAll()
    }

    fun state(): BackupSheetState = controller.state.value

    fun dispose() {
        collector.cancel()
        scope.cancel()
    }
}
