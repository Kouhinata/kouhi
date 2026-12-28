package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.room3.withWriteTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.kouhinata.kouhi.core.database.GroupDao
import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.database.KouhiDatabase
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import io.github.kouhinata.kouhi.core.documents.importing.DetectedFormat
import io.github.kouhinata.kouhi.core.documents.importing.FormatDetector
import io.github.kouhinata.kouhi.core.documents.importing.FormatInspector
import io.github.kouhinata.kouhi.core.documents.importing.IMPORTS_DIR
import io.github.kouhinata.kouhi.core.documents.importing.ImportBatchRunner
import io.github.kouhinata.kouhi.core.documents.importing.ImportFailure
import io.github.kouhinata.kouhi.core.documents.importing.ImportFormat
import io.github.kouhinata.kouhi.core.documents.importing.ImportMetadata
import io.github.kouhinata.kouhi.core.documents.importing.ImportOutcome
import io.github.kouhinata.kouhi.core.documents.importing.ImportProblemException
import io.github.kouhinata.kouhi.core.documents.importing.ImportType
import io.github.kouhinata.kouhi.core.documents.importing.RepeatTracker
import io.github.kouhinata.kouhi.core.documents.importing.StreamFingerprint
import io.github.kouhinata.kouhi.core.documents.importing.failureFor
import io.github.kouhinata.kouhi.core.documents.importing.fingerprintStream
import io.github.kouhinata.kouhi.core.documents.importing.sha256Hex
import io.github.kouhinata.kouhi.core.documents.importing.sniffImage
import io.github.kouhinata.kouhi.core.documents.pdf.PdfOpenException
import io.github.kouhinata.kouhi.core.documents.pdf.PdfPages
import io.github.kouhinata.kouhi.core.documents.pdf.PdfProblem
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

private const val MAX_FOLDER_COVER_BYTES = 12 * 1024 * 1024
private const val FIXED_ENTRY_TIME = 315_619_200_000L

/** What importing one planned folder file produced (FR-002). */
sealed interface FolderFileImportResult {
    /** [ungroupedFrom] is the group the file should have joined when that link could not be written. */
    data class Imported(val itemId: Long, val ungroupedFrom: String? = null) : FolderFileImportResult
    data class TooSmall(val skipped: FolderSkippedFile) : FolderFileImportResult
}

/** Files found in a chosen folder, and the subfolders that could not be read. */
data class FolderScan(
    val entries: List<FolderEntry>,
    val unreadable: List<ImportFailureItem>,
)

/**
 * Copies or links picked documents, validates them, reads title, author and a
 * cover when one is available, and inserts each into the library (FR-001, FR-002).
 * One bad file becomes a failure entry and never stops the rest of the batch.
 * Picked files whose bytes match an existing item are reported so the user can skip or update.
 * Updates only delete Kouhi's own old copies and covers, never a user's original files.
 */
class LibraryImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val itemDao: ItemDao,
    private val groupDao: GroupDao,
    private val database: KouhiDatabase,
) {
    private val files = ImportFiles(context)
    private val covers = CoverStore(context)
    private val ownedImportsDir = File(context.filesDir, IMPORTS_DIR)
    private val ownedCoversDir = File(context.filesDir, CoverStore.COVERS_DIR)

    /**
     * Finds picked files whose content matches an item already in the library, in pick order.
     * Only files whose size matches an existing item are read in full to compare hashes.
     * Existing items are read from local files or content URIs alike (read in place, FR-002).
     */
    suspend fun findDuplicates(
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<DuplicateImportItem> = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext emptyList()
        val total = uris.size
        onProgress(0, total)
        val existingItems = itemDao.getAll()
        if (existingItems.isEmpty()) {
            onProgress(total, total)
            return@withContext emptyList()
        }
        val picked = uris.map(::resolve)
        val candidates = picked.mapIndexed { index, item ->
            DuplicateCandidate(
                pickedIndex = index,
                fileName = item.displayName,
                knownSize = item.size,
                readFingerprint = { fingerprintUri(item.uri) },
            )
        }
        findDuplicateMatches(existingItems, candidates, storedLocator) { done ->
            onProgress(done, total)
        }
    }

    /**
     * Imports picked files in order. [updates] maps a picked index to the existing item it should
     * replace instead of adding a new row.
     */
    suspend fun import(
        uris: List<Uri>,
        updates: Map<Int, Long> = emptyMap(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<ImportOutcome<Long>> = withContext(Dispatchers.IO) {
        val picked = uris.map(::resolve)
        val repeats = RepeatTracker(picked.map { it.size })
        ImportBatchRunner { index, displayName ->
            val item = picked[index]
            val fingerprint = repeats.fingerprint(item.size) { fingerprintUri(item.uri) }
            repeats.earlierName(fingerprint)?.let {
                throw ImportProblemException(ImportFailure.SameAsPicked(it))
            }
            importOne(item, displayName, updates[index])
                .also { repeats.record(fingerprint, displayName) }
        }.run(picked.map { it.displayName }, onProgress)
    }

    suspend fun displayNames(uris: List<Uri>): List<String> = withContext(Dispatchers.IO) {
        uris.map { resolve(it).displayName }
    }

    /**
     * Lists every file under the chosen folder tree, remembering the first-level subfolder
     * of each file so groups mode can group them later (FR-002).
     */
    suspend fun scanFolder(treeUri: Uri): FolderScan = withContext(Dispatchers.IO) {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val pending = ArrayDeque<Triple<String, String?, String>>()
        val rootName = resolve(DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)).displayName
        pending.add(Triple(rootId, null, rootName))
        val depths = HashMap<String, Int>().apply { put(rootId, 0) }
        val withSubfolders = HashSet<String>()
        val visited = HashSet<String>()
        visited.add(rootId)
        val entries = ArrayList<FolderEntry>()
        val unreadable = ArrayList<ImportFailureItem>()
        while (pending.isNotEmpty()) {
            ensureActive()
            val (parentId, firstLevelFolder, parentName) = pending.removeFirst()
            try {
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
                val cursor = try {
                    context.contentResolver.query(childrenUri, FOLDER_PROJECTION, null, null, null)
                } catch (_: SecurityException) {
                    throw ImportProblemException(ImportFailure.PermissionDenied)
                } catch (error: Exception) {
                    throw ImportProblemException(ImportFailure.Unreadable(error.message))
                }
                if (cursor == null) throw ImportProblemException(ImportFailure.Unreadable(null))
                cursor.use { rows ->
                    val idColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    if (idColumn < 0) throw ImportProblemException(ImportFailure.Unreadable(null))
                    while (rows.moveToNext()) {
                        ensureActive()
                        if (rows.isNull(idColumn)) continue
                        val docId = rows.getString(idColumn)?.takeIf { it.isNotEmpty() } ?: continue
                        val listedName = if (nameColumn >= 0 && !rows.isNull(nameColumn)) {
                            rows.getString(nameColumn)?.trim().orEmpty()
                        } else {
                            ""
                        }
                        val mime = if (mimeColumn >= 0 && !rows.isNull(mimeColumn)) {
                            rows.getString(mimeColumn)
                        } else {
                            null
                        }
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            // Thumbnail and system folders are not user folders and do not stop a folder
                            // of pictures from being one comic, so they are neither counted nor read.
                            if (isIgnoredFolderName(listedName)) continue
                            withSubfolders.add(
                                DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId).toString(),
                            )
                            if (visited.add(docId)) {
                                depths[docId] = (depths[parentId] ?: 0) + 1
                                val childFirst = firstLevelFolder ?: listedName.takeIf { it.isNotEmpty() }
                                pending.add(Triple(docId, childFirst, listedName.ifEmpty { docId }))
                            }
                            continue
                        }
                        val fallbackName = docId.substringAfterLast('/').substringAfterLast(':').trim()
                            .ifEmpty { docId }
                        val displayName = listedName.ifEmpty { fallbackName }
                        val size = if (sizeColumn >= 0 && !rows.isNull(sizeColumn)) {
                            rows.getLong(sizeColumn).takeIf { it >= 0L }
                        } else {
                            null
                        }
                        entries.add(
                            FolderEntry(
                                location = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString(),
                                displayName = displayName,
                                mimeType = mime,
                                sizeBytes = size,
                                firstLevelFolder = firstLevelFolder,
                                folder = FolderRef(
                                    location = DocumentsContract
                                        .buildDocumentUriUsingTree(treeUri, parentId).toString(),
                                    name = parentName,
                                    depth = depths[parentId] ?: 0,
                                ),
                            )
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Only the chosen folder itself stops the import; a bad subfolder is reported.
                if (parentId == rootId) throw error
                unreadable.add(ImportFailureItem(parentName, failureFor(error)))
            }
        }
        val complete = entries.map { entry ->
            val folder = entry.folder
            if (folder != null && folder.location in withSubfolders) {
                entry.copy(folder = folder.copy(hasSubfolders = true))
            } else {
                entry
            }
        }
        FolderScan(complete, unreadable)
    }

    /** Finds planned folder files whose bytes match items already in the library (FR-001, FR-002). */
    suspend fun findFolderDuplicates(
        planned: List<FolderPlannedFile>,
    ): List<DuplicateImportItem> =
        withContext(Dispatchers.IO) {
            if (planned.isEmpty()) return@withContext emptyList()
            val existingItems = itemDao.getAll()
            if (existingItems.isEmpty()) return@withContext emptyList()
            // A folder kept in place is matched by its location, and by content as the CBZ it would become.
            val sameFolders = planned.mapIndexedNotNull { index, file ->
                if (file.pages.isEmpty()) return@mapIndexedNotNull null
                val match = existingItems.firstOrNull { it.location == file.entry.location }
                    ?: return@mapIndexedNotNull null
                DuplicateImportItem(index, file.entry.displayName, match.id, match.title)
            }
            val candidates = planned.mapIndexedNotNull { index, file ->
                val isFolder = file.pages.isNotEmpty()
                DuplicateCandidate(
                    pickedIndex = index,
                    fileName = file.entry.displayName,
                    // A folder is compared as the CBZ it would become.
                    knownSize = if (isFolder) null else file.entry.sizeBytes,
                    readFingerprint = {
                        if (isFolder) fingerprintPacked(file.pages) else fingerprintUri(Uri.parse(file.entry.location))
                    },
                )
            }
            (sameFolders + findDuplicateMatches(existingItems, candidates, storedLocator))
                .distinctBy { it.pickedIndex }
                .sortedBy { it.pickedIndex }
        }

    /**
     * Finds an item already in the library whose bytes are exactly the UTF-8 bytes [text] will
     * be saved as (FR-003). Only items whose size matches are read in full to compare hashes.
     */
    suspend fun findPastedTextDuplicate(title: String, text: String): DuplicateImportItem? =
        withContext(Dispatchers.IO) {
            val existingItems = itemDao.getAll()
            if (existingItems.isEmpty()) return@withContext null
            findDuplicateMatches(
                existingItems,
                listOf(pastedTextCandidate(title, text)),
                storedLocator,
            ).firstOrNull()
        }

    /**
     * Saves [text] byte-for-byte as UTF-8 in Kouhi's imports storage and adds it as a Book/TXT
     * item, or replaces the item [updateId] when the user chose Update for identical text
     * (FR-003). Replaced Kouhi-owned files and covers are cleaned up; originals are never touched.
     */
    suspend fun importPastedText(
        title: String,
        text: String,
        updateId: Long? = null,
    ): Long = withContext(Dispatchers.IO) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty()) throw ImportProblemException(ImportFailure.EmptyFile)
        val saved = savePastedFile(bytes)
        try {
            ensureActive()
            withContext(NonCancellable) {
                persistPastedText(title, saved, updateId)
            }
        } catch (error: Throwable) {
            saved.deleteQuietly()
            throw error
        }
    }

    private fun savePastedFile(bytes: ByteArray): File = try {
        writePastedTextFile(ownedImportsDir, bytes)
    } catch (error: SecurityException) {
        throw ImportProblemException(ImportFailure.PermissionDenied)
    } catch (error: IOException) {
        throw ImportProblemException(ImportFailure.CopyFailed(error.message))
    } catch (error: RuntimeException) {
        throw ImportProblemException(ImportFailure.CopyFailed(error.message))
    }

    private suspend fun persistPastedText(title: String, saved: File, updateId: Long?): Long {
        val now = System.currentTimeMillis()
        val existing = if (updateId != null) itemDao.findById(updateId) else null
        if (existing == null) {
            return try {
                itemDao.insert(pastedTextItem(title, saved, now))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                throw ImportProblemException(ImportFailure.LibrarySaveFailed)
            }
        }
        val updated = try {
            itemDao.updateImported(
                id = existing.id,
                title = title,
                author = null,
                type = ImportType.BOOK.value,
                format = ImportFormat.TXT.code,
                location = saved.absolutePath,
                coverPath = null,
                sizeBytes = saved.length(),
                updatedAt = now,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            throw ImportProblemException(ImportFailure.LibrarySaveFailed)
        }
        if (updated <= 0) throw ImportProblemException(ImportFailure.LibrarySaveFailed)
        deleteReplacedKouhiFile(existing.location, saved.absolutePath, ownedImportsDir)
        deleteReplacedKouhiFile(existing.coverPath, null, ownedCoversDir)
        return existing.id
    }

    /**
     * Imports one planned folder file. Read-in-place files keep their original location and are
     * only copied into cache long enough to validate and read metadata; copied files land in
     * Kouhi's imports storage like File import. Replaced Kouhi copies are cleaned up, originals never.
     */
    suspend fun importFolderFile(
        file: FolderPlannedFile,
        updateId: Long?,
        options: FolderImportOptions,
        repeats: RepeatTracker,
    ): FolderFileImportResult = withContext(Dispatchers.IO) {
        val entry = file.entry
        if (file.pages.isNotEmpty()) {
            val folderPrint = repeats.fingerprint(entry.sizeBytes) { fingerprintPacked(file.pages) }
            repeats.earlierName(folderPrint)?.let {
                throw ImportProblemException(ImportFailure.SameAsPicked(it))
            }
            return@withContext importImageFolder(file, updateId, options)
                .also { repeats.record(folderPrint, entry.displayName) }
        }
        val uri = Uri.parse(entry.location)
        val fingerprint = repeats.fingerprint(entry.sizeBytes) { fingerprintUri(uri) }
        repeats.earlierName(fingerprint)?.let {
            throw ImportProblemException(ImportFailure.SameAsPicked(it))
        }
        val format = (FormatDetector.detect(entry.displayName, entry.mimeType) as? DetectedFormat.Supported)?.format
        val listedSize = entry.sizeBytes ?: querySize(uri)
        // A video is read straight from its folder, so read in place never copies it.
        if (options.readInPlace && format?.type == ImportType.VIDEO && listedSize != null && listedSize > 0L) {
            if (options.minimumBytes > 0L && listedSize < options.minimumBytes) {
                return@withContext FolderFileImportResult.TooSmall(
                    FolderSkippedFile(entry.displayName, FolderSkipReason.TOO_SMALL, options.minimumBytes),
                )
            }
            val inspected = inspectVideo(format) { it.setDataSource(context, uri) }
            val prepared = prepared(format, entry.displayName, inspected, listedSize, entry.location)
            val persisted = try {
                ensureActive()
                withContext(NonCancellable) {
                    val now = System.currentTimeMillis()
                    persistPrepared(prepared, updateId, now, file.groupName, replaceGroups = true)
                }
            } catch (error: Throwable) {
                prepared.cover?.deleteQuietly()
                throw error
            }
            repeats.record(fingerprint, entry.displayName)
            return@withContext FolderFileImportResult.Imported(persisted.itemId, persisted.ungroupedFrom)
        }
        val temp = if (options.readInPlace) files.copyToTemp(uri, entry.displayName) else null
        val copied = if (options.readInPlace) null else files.copyFrom(uri, entry.displayName)
        val source = temp ?: copied
            ?: throw ImportProblemException(ImportFailure.CopyFailed(null))
        var keptCopy: File? = copied
        var cover: File? = null
        try {
            val length = source.length()
            if (length <= 0L) throw ImportProblemException(ImportFailure.EmptyFile)
            if (options.minimumBytes > 0L && length < options.minimumBytes) {
                keptCopy?.deleteQuietly()
                keptCopy = null
                return@withContext FolderFileImportResult.TooSmall(
                    FolderSkippedFile(entry.displayName, FolderSkipReason.TOO_SMALL, options.minimumBytes),
                )
            }
            val location = if (options.readInPlace) entry.location else source.absolutePath
            val prepared = prepareDocument(source, entry.displayName, entry.mimeType, location)
            cover = prepared.cover
            ensureActive()
            val persisted = withContext(NonCancellable) {
                val now = System.currentTimeMillis()
                persistPrepared(prepared, updateId, now, file.groupName, replaceGroups = true)
            }
            keptCopy = null
            repeats.record(fingerprint, entry.displayName)
            FolderFileImportResult.Imported(persisted.itemId, persisted.ungroupedFrom)
        } catch (error: Throwable) {
            keptCopy?.deleteQuietly()
            cover?.deleteQuietly()
            throw error
        } finally {
            temp?.deleteQuietly()
        }
    }

    /** Read in place keeps the folder; otherwise its pictures are packed into one CBZ Kouhi owns. */
    private suspend fun importImageFolder(
        file: FolderPlannedFile,
        updateId: Long?,
        options: FolderImportOptions,
    ): FolderFileImportResult {
        val entry = file.entry
        val coverBytes = readCover(file.pages)
        var packed: File? = null
        var cover: File? = null
        try {
            val size: Long
            val location: String
            val format: ImportFormat
            if (options.readInPlace) {
                size = entry.sizeBytes ?: file.pages.sumOf { querySize(Uri.parse(it.location)) ?: 0L }
                location = entry.location
                format = ImportFormat.IMAGE_FOLDER
            } else {
                val target = File(ownedImportsDir, "${UUID.randomUUID()}.cbz")
                packed = target
                packPages(file.pages, target)
                size = target.length()
                location = target.absolutePath
                format = ImportFormat.CBZ
            }
            // The folder name is the title as written; a dot in it is not a file extension.
            val inspected = Inspected(title = entry.displayName, coverBytes = coverBytes)
            val prepared = prepared(format, entry.displayName, inspected, size, location)
            cover = prepared.cover
            currentCoroutineContext().ensureActive()
            val persisted = withContext(NonCancellable) {
                persistPrepared(prepared, updateId, System.currentTimeMillis(), file.groupName, replaceGroups = true)
            }
            return FolderFileImportResult.Imported(persisted.itemId, persisted.ungroupedFrom)
        } catch (error: Throwable) {
            packed?.deleteQuietly()
            cover?.deleteQuietly()
            throw error
        }
    }

    /** The first page that is a real picture and small enough to keep as the cover. */
    private fun readCover(pages: List<FolderEntry>): ByteArray? {
        for (page in pages) {
            if ((page.sizeBytes ?: 0L) > MAX_FOLDER_COVER_BYTES) continue
            val bytes = openPage(page).use { it.readBytes() }
            if (bytes.size <= MAX_FOLDER_COVER_BYTES && sniffImage(bytes) != null) return bytes
        }
        return null
    }

    private fun openPage(page: FolderEntry): InputStream =
        context.contentResolver.openInputStream(Uri.parse(page.location))
            ?: throw ImportProblemException(ImportFailure.CopyFailed(null))

    /** Writes the same bytes for the same pages, so a second import of a folder is recognised. */
    private fun packPages(pages: List<FolderEntry>, target: File) {
        val directory = target.parentFile
        if (directory != null && !directory.isDirectory && !directory.mkdirs()) {
            throw ImportProblemException(ImportFailure.CopyFailed(null))
        }
        try {
            ZipOutputStream(target.outputStream().buffered()).use { zip ->
                for (page in pages) {
                    zip.putNextEntry(ZipEntry(page.displayName).apply { time = FIXED_ENTRY_TIME })
                    openPage(page).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        } catch (error: IOException) {
            throw ImportProblemException(ImportFailure.CopyFailed(error.message))
        }
    }

    private fun fingerprintPacked(pages: List<FolderEntry>): StreamFingerprint? {
        val temp = File(context.cacheDir, "pack-${UUID.randomUUID()}.cbz")
        return try {
            packPages(pages, temp)
            temp.inputStream().buffered().use { fingerprintStream(it) }
        } catch (_: ImportProblemException) {
            null
        } catch (_: IOException) {
            null
        } finally {
            temp.deleteQuietly()
        }
    }

    private data class Picked(
        val uri: Uri,
        val displayName: String,
        val mimeType: String?,
        val size: Long?,
    )

    private class Inspected(
        val title: String? = null,
        val author: String? = null,
        val coverBytes: ByteArray? = null,
        val coverBitmap: Bitmap? = null,
    )

    private class PreparedDocument(
        val format: ImportFormat,
        val title: String,
        val author: String?,
        val cover: File?,
        val sizeBytes: Long,
        val location: String,
    )

    private val storedLocator = object : StoredContentLocator {
        override fun size(location: String): Long? = when {
            location.startsWith("content://") -> querySize(Uri.parse(location))
            else -> fileForLocation(location)?.takeIf { it.isFile }?.length()
        }

        override fun sha256(location: String): String? = try {
            val stream = if (location.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(location))
            } else {
                fileForLocation(location)?.takeIf { it.isFile }?.inputStream()
            }
            stream?.buffered()?.use { input -> sha256Hex(input) }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun fileForLocation(location: String): File? {
        if (location.startsWith("content://")) return null
        if (location.startsWith("file://")) {
            return try {
                Uri.parse(location).path?.let(::File)
            } catch (_: Exception) {
                null
            }
        }
        return File(location)
    }

    private fun querySize(uri: Uri): Long? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column)) {
                cursor.getLong(column).takeIf { it >= 0L }
            } else {
                null
            }
        }
    } catch (_: Exception) {
        null
    }

    private fun resolve(uri: Uri): Picked {
        var name: String? = null
        var size: Long? = null
        val resolver = context.contentResolver
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && column >= 0 && !cursor.isNull(column)) {
                    name = cursor.getString(column)
                }
            }
        } catch (_: Exception) {
            // The provider may refuse a name query; copying reports the real failure.
        }
        size = querySize(uri)
        var mime: String? = null
        try {
            mime = resolver.getType(uri)
        } catch (_: Exception) {
            mime = null
        }
        val fallback = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: uri.toString()
        return Picked(
            uri = uri,
            displayName = name?.trim()?.takeIf { it.isNotEmpty() } ?: fallback,
            mimeType = mime,
            size = size,
        )
    }

    private fun fingerprintUri(uri: Uri): StreamFingerprint? = try {
        context.contentResolver.openInputStream(uri)?.buffered()?.use { input -> fingerprintStream(input) }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun prepareDocument(
        source: File,
        displayName: String,
        mimeType: String?,
        location: String,
    ): PreparedDocument {
        if (source.length() <= 0L) throw ImportProblemException(ImportFailure.EmptyFile)
        val detected = FormatDetector.detect(displayName, mimeType)
        val format = when (detected) {
            is DetectedFormat.Supported -> detected.format
            else -> throw ImportProblemException(
                detectedFailure(detected) ?: ImportFailure.UnsupportedFormat(null),
            )
        }
        val inspected = inspect(source, displayName, mimeType, format)
        return prepared(format, displayName, inspected, source.length(), location)
    }

    private fun prepared(
        format: ImportFormat,
        displayName: String,
        inspected: Inspected,
        sizeBytes: Long,
        location: String,
    ): PreparedDocument {
        val title = inspected.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: FormatDetector.titleFromName(displayName)
        val author = inspected.author?.trim()?.takeIf { it.isNotEmpty() }
        val cover = when {
            inspected.coverBytes != null -> covers.saveBytes(inspected.coverBytes)
            inspected.coverBitmap != null -> covers.saveBitmap(inspected.coverBitmap)
            else -> null
        }
        return PreparedDocument(
            format = format,
            title = title,
            author = author,
            cover = cover,
            sizeBytes = sizeBytes,
            location = location,
        )
    }

    /** The saved item, plus the group it should have joined when that link could not be written. */
    private data class Persisted(val itemId: Long, val ungroupedFrom: String?)

    private suspend fun persistPrepared(
        prepared: PreparedDocument,
        existingId: Long?,
        now: Long,
        groupName: String?,
        replaceGroups: Boolean = false,
    ): Persisted {
        val existing = if (existingId != null) itemDao.findById(existingId) else null
        val plan = groupPersistPlan(
            existing = existing != null,
            replaceGroups = replaceGroups,
            groupName = groupName,
        )
        val wantedGroup = plan.attachGroup
        if (existing == null) {
            val groupId = resolveGroupId(wantedGroup, now)
            val entity = ItemEntity(
                id = 0L,
                title = prepared.title,
                author = prepared.author,
                otherTitles = null,
                type = prepared.format.type.value,
                format = prepared.format.code,
                sourceId = null,
                location = prepared.location,
                coverPath = prepared.cover?.absolutePath,
                sizeBytes = prepared.sizeBytes,
                synopsis = null,
                statusId = null,
                addedAt = now,
                updatedAt = now,
            )
            val id = try {
                itemDao.insert(entity)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                throw ImportProblemException(ImportFailure.LibrarySaveFailed)
            }
            val groupFailed = wantedGroup != null && (groupId == null || !attachGroup(id, groupId))
            return Persisted(id, ungroupedGroupName(wantedGroup, groupFailed))
        }
        // Clearing old groups, updating the row and attaching its new group happen in one
        // write transaction (T-111 F-06). If any step throws, Room rolls everything back,
        // so the row still points at its old copy and cover and the caller's cleanup of the
        // new files can never delete what the library item uses.
        var groupFailed = false
        var updated = 0
        try {
            updated = database.withWriteTransaction {
                val groupId = resolveGroupId(wantedGroup, now)
                if (plan.clearGroups && !clearItemGroups(existing.id)) {
                    throw ImportProblemException(ImportFailure.LibrarySaveFailed)
                }
                val changed = try {
                    itemDao.updateImported(
                        id = existing.id,
                        title = prepared.title,
                        author = prepared.author,
                        type = prepared.format.type.value,
                        format = prepared.format.code,
                        location = prepared.location,
                        coverPath = prepared.cover?.absolutePath,
                        sizeBytes = prepared.sizeBytes,
                        updatedAt = now,
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    throw ImportProblemException(ImportFailure.LibrarySaveFailed)
                }
                if (changed <= 0) throw ImportProblemException(ImportFailure.LibrarySaveFailed)
                groupFailed = wantedGroup != null && (groupId == null || !attachGroup(existing.id, groupId))
                changed
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: ImportProblemException) {
            throw error
        } catch (_: Exception) {
            throw ImportProblemException(ImportFailure.LibrarySaveFailed)
        }
        if (updated <= 0) throw ImportProblemException(ImportFailure.LibrarySaveFailed)
        deleteReplacedKouhiFile(existing.location, prepared.location, ownedImportsDir)
        deleteReplacedKouhiFile(existing.coverPath, prepared.cover?.absolutePath, ownedCoversDir)
        return Persisted(existing.id, ungroupedGroupName(wantedGroup, groupFailed))
    }

    /** Drops every old group membership of one item before folder Update re-links it (T-110). */
    private suspend fun clearItemGroups(itemId: Long): Boolean = try {
        groupDao.deleteItemGroups(listOf(itemId))
        true
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        false
    }

    private suspend fun resolveGroupId(groupName: String?, now: Long): Long? {
        val name = groupName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // Match in code like the organisation UI does: SQL NOCASE is ASCII-only and
        // missed "Éclair" against an existing "éclair" (T-111).
        try {
            matchingTopLevelGroupId(groupDao.topLevelGroups(), name)?.let { return it }
            val order = groupDao.nextTopLevelSortOrder()
            return groupDao.insertGroup(
                LibraryGroupEntity(
                    id = 0L,
                    name = name,
                    parentId = null,
                    sortOrder = order,
                    createdAt = now,
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return try {
                matchingTopLevelGroupId(groupDao.topLevelGroups(), name)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        }
    }

    /**
     * Links a saved item to its group after the row is saved: never roll back or delete a stored
     * file for a group link. Returns false when the link could not be written, so the caller can
     * tell the user the item was added without its group (K-09).
     */
    private suspend fun attachGroup(itemId: Long, groupId: Long?): Boolean {
        if (groupId == null) return true
        return try {
            groupDao.insertItemGroup(ItemGroupEntity(itemId = itemId, groupId = groupId))
            true
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
    }

    private fun importOne(picked: Picked, displayName: String, existingId: Long?): Long {
        val copied = files.copyFrom(picked.uri, displayName)
        var cover: File? = null
        try {
            val prepared = prepareDocument(copied, displayName, picked.mimeType, copied.absolutePath)
            cover = prepared.cover
            val now = System.currentTimeMillis()
            return runBlocking { persistPrepared(prepared, existingId, now, groupName = null).itemId }
        } catch (error: Throwable) {
            cover?.deleteQuietly()
            copied.deleteQuietly()
            throw error
        }
    }

    private fun inspect(
        file: File,
        displayName: String,
        mimeType: String?,
        format: ImportFormat,
    ): Inspected = when (format) {
        ImportFormat.PDF -> inspectPdf(file)
        ImportFormat.IMAGE_FOLDER -> throw ImportProblemException(ImportFailure.UnsupportedFormat(null))
        ImportFormat.MP4,
        ImportFormat.MKV,
        ImportFormat.WEBM,
        ImportFormat.MOV,
        ImportFormat.AVI,
        ImportFormat.TS,
        -> inspectVideo(format) { it.setDataSource(file.absolutePath) }
        else -> {
            val metadata: ImportMetadata = FormatInspector.inspect(file, displayName, mimeType)
            Inspected(
                title = metadata.title,
                author = metadata.author,
                coverBytes = metadata.coverBytes,
            )
        }
    }

    private fun inspectPdf(file: File): Inspected {
        try {
            PdfPages.open(context, file).use { pages ->
                if (pages.pageCount <= 0) {
                    throw ImportProblemException(ImportFailure.Pdf(PdfProblem.DAMAGED))
                }
                return Inspected(coverBitmap = pages.render(0, PDF_COVER_WIDTH))
            }
        } catch (error: PdfOpenException) {
            throw ImportProblemException(ImportFailure.Pdf(error.problem))
        } catch (error: OutOfMemoryError) {
            throw ImportProblemException(ImportFailure.Pdf(PdfProblem.OUT_OF_MEMORY))
        } catch (error: ImportProblemException) {
            throw error
        } catch (_: Exception) {
            throw ImportProblemException(ImportFailure.Pdf(PdfProblem.DAMAGED))
        }
    }

    private fun inspectVideo(format: ImportFormat, open: (MediaMetadataRetriever) -> Unit): Inspected {
        val retriever = MediaMetadataRetriever()
        try {
            var hasVideo = false
            var title: String? = null
            var artist: String? = null
            try {
                open(retriever)
                val flag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
                hasVideo = flag == "yes" && width > 0 && height > 0
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            } catch (_: Exception) {
                throw ImportProblemException(ImportFailure.VideoUnreadable(format.displayName))
            }
            if (!hasVideo) {
                throw ImportProblemException(ImportFailure.NoVideoTrack(format.displayName))
            }
            val frame = try {
                retriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            return Inspected(title = title, author = artist, coverBitmap = frame)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private companion object {
        const val PDF_COVER_WIDTH = 320
        val FOLDER_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
    }
}

private fun File.deleteQuietly() {
    try {
        if (isFile) delete()
    } catch (_: Exception) {
    }
}
