package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.documents.importing.DetectedFormat
import io.github.kouhinata.kouhi.core.documents.importing.FormatDetector
import io.github.kouhinata.kouhi.core.documents.importing.FormatInspector
import io.github.kouhinata.kouhi.core.documents.importing.ImportBatchRunner
import io.github.kouhinata.kouhi.core.documents.importing.ImportFailure
import io.github.kouhinata.kouhi.core.documents.importing.ImportFormat
import io.github.kouhinata.kouhi.core.documents.importing.ImportMetadata
import io.github.kouhinata.kouhi.core.documents.importing.ImportOutcome
import io.github.kouhinata.kouhi.core.documents.importing.ImportProblemException
import io.github.kouhinata.kouhi.core.documents.importing.StreamFingerprint
import io.github.kouhinata.kouhi.core.documents.importing.fingerprintStream
import io.github.kouhinata.kouhi.core.documents.importing.sha256Hex
import io.github.kouhinata.kouhi.core.documents.pdf.PdfOpenException
import io.github.kouhinata.kouhi.core.documents.pdf.PdfPages
import io.github.kouhinata.kouhi.core.documents.pdf.PdfProblem
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Copies picked documents into private storage, validates them, reads title, author and a
 * cover when one is available, and inserts each into the library (FR-001).
 * One bad file becomes a failure entry and never stops the rest of the batch.
 * Picked files whose bytes match an existing item are reported so the user can skip or update.
 */
class LibraryImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val itemDao: ItemDao,
) {
    private val files = ImportFiles(context)
    private val covers = CoverStore(context)

    /**
     * Finds picked files whose content matches an item already in the library, in pick order.
     * Only files whose size matches an existing item are read in full to compare hashes.
     */
    suspend fun findDuplicates(uris: List<Uri>): List<DuplicateImportItem> = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext emptyList()
        val existingItems = itemDao.getAll()
        if (existingItems.isEmpty()) return@withContext emptyList()
        val bySize = HashMap<Long, MutableList<Pair<ItemEntity, File>>>()
        for (item in existingItems) {
            val location = item.location ?: continue
            val file = File(location)
            if (!file.isFile) continue
            val size = file.length()
            if (size <= 0L) continue
            bySize.getOrPut(size) { ArrayList() }.add(item to file)
        }
        if (bySize.isEmpty()) return@withContext emptyList()
        val existingHashes = HashMap<String, String?>()
        val matches = ArrayList<DuplicateImportItem>()
        uris.forEachIndexed { index, uri ->
            val picked = resolve(uri)
            val knownSize = picked.size
            if (knownSize != null && !bySize.containsKey(knownSize)) return@forEachIndexed
            val fingerprint = fingerprintPicked(uri) ?: return@forEachIndexed
            val candidates = bySize[fingerprint.size] ?: return@forEachIndexed
            val match = candidates.firstOrNull { (_, file) ->
                existingHash(file, existingHashes) == fingerprint.sha256
            } ?: return@forEachIndexed
            matches += DuplicateImportItem(
                pickedIndex = index,
                fileName = picked.displayName,
                existingId = match.first.id,
                existingTitle = match.first.title,
            )
        }
        matches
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
        ImportBatchRunner { index, displayName ->
            importOne(picked[index], displayName, updates[index])
        }.run(picked.map { it.displayName }, onProgress)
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
        try {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                val column = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst() && column >= 0 && !cursor.isNull(column)) {
                    val value = cursor.getLong(column)
                    if (value >= 0L) size = value
                }
            }
        } catch (_: Exception) {
            // Size is only a shortcut for duplicate checks; the stream gives the real length.
        }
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

    private fun fingerprintPicked(uri: Uri): StreamFingerprint? = try {
        context.contentResolver.openInputStream(uri)?.use { input -> fingerprintStream(input) }
    } catch (_: Exception) {
        null
    }

    private fun existingHash(file: File, cache: MutableMap<String, String?>): String? {
        val key = file.absolutePath
        if (cache.containsKey(key)) return cache[key]
        val hash = try {
            file.inputStream().buffered().use { input -> sha256Hex(input) }
        } catch (_: Exception) {
            null
        }
        cache[key] = hash
        return hash
    }

    private fun importOne(picked: Picked, displayName: String, existingId: Long?): Long {
        val copied = files.copyFrom(picked.uri, displayName)
        var cover: File? = null
        try {
            if (copied.length() <= 0L) throw ImportProblemException(ImportFailure.EmptyFile)
            val detected = FormatDetector.detect(displayName, picked.mimeType)
            val format = when (detected) {
                is DetectedFormat.Supported -> detected.format
                else -> throw ImportProblemException(
                    detectedFailure(detected) ?: ImportFailure.UnsupportedFormat(null),
                )
            }
            val inspected = inspect(copied, displayName, picked.mimeType, format)
            val title = inspected.title?.trim()?.takeIf { it.isNotEmpty() }
                ?: FormatDetector.titleFromName(displayName)
            val author = inspected.author?.trim()?.takeIf { it.isNotEmpty() }
            cover = when {
                inspected.coverBytes != null -> covers.saveBytes(inspected.coverBytes)
                inspected.coverBitmap != null -> covers.saveBitmap(inspected.coverBitmap)
                else -> null
            }
            val now = System.currentTimeMillis()
            val existing = if (existingId != null) {
                runBlocking { itemDao.findById(existingId) }
            } else {
                null
            }
            if (existing == null) {
                val entity = ItemEntity(
                    id = 0L,
                    title = title,
                    author = author,
                    otherTitles = null,
                    type = format.type.value,
                    format = format.code,
                    sourceId = null,
                    location = copied.absolutePath,
                    coverPath = cover?.absolutePath,
                    sizeBytes = copied.length(),
                    synopsis = null,
                    statusId = null,
                    addedAt = now,
                    updatedAt = now,
                )
                return try {
                    runBlocking { itemDao.insert(entity) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    throw ImportProblemException(ImportFailure.LibrarySaveFailed)
                }
            }
            val updated = try {
                runBlocking {
                    itemDao.updateImported(
                        id = existing.id,
                        title = title,
                        author = author,
                        type = format.type.value,
                        format = format.code,
                        location = copied.absolutePath,
                        coverPath = cover?.absolutePath,
                        sizeBytes = copied.length(),
                        updatedAt = now,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                throw ImportProblemException(ImportFailure.LibrarySaveFailed)
            }
            if (updated <= 0) throw ImportProblemException(ImportFailure.LibrarySaveFailed)
            deleteReplacedFile(existing.location, copied)
            deleteReplacedFile(existing.coverPath, cover)
            return existing.id
        } catch (error: Throwable) {
            cover?.delete()
            copied.delete()
            throw error
        }
    }

    private fun deleteReplacedFile(path: String?, replacement: File?) {
        if (path.isNullOrBlank()) return
        val old = File(path)
        if (replacement != null && old.absolutePath == replacement.absolutePath) return
        try {
            if (old.isFile) old.delete()
        } catch (_: Exception) {
        }
    }

    private fun inspect(
        file: File,
        displayName: String,
        mimeType: String?,
        format: ImportFormat,
    ): Inspected = when (format) {
        ImportFormat.PDF -> inspectPdf(file)
        ImportFormat.MP4,
        ImportFormat.MKV,
        ImportFormat.WEBM,
        ImportFormat.MOV,
        ImportFormat.AVI,
        ImportFormat.TS,
        -> inspectVideo(file, format)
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

    private fun inspectVideo(file: File, format: ImportFormat): Inspected {
        val retriever = MediaMetadataRetriever()
        try {
            var hasVideo = false
            var title: String? = null
            var artist: String? = null
            try {
                retriever.setDataSource(file.absolutePath)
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
    }
}
