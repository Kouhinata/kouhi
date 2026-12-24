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
 */
class LibraryImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val itemDao: ItemDao,
) {
    private val files = ImportFiles(context)
    private val covers = CoverStore(context)

    suspend fun import(
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<ImportOutcome<Long>> = withContext(Dispatchers.IO) {
        val picked = uris.map(::resolve)
        ImportBatchRunner { index, displayName -> importOne(picked[index], displayName) }
            .run(picked.map { it.displayName }, onProgress)
    }

    private data class Picked(
        val uri: Uri,
        val displayName: String,
        val mimeType: String?,
    )

    private class Inspected(
        val title: String? = null,
        val author: String? = null,
        val coverBytes: ByteArray? = null,
        val coverBitmap: Bitmap? = null,
    )

    private fun resolve(uri: Uri): Picked {
        var name: String? = null
        var mime: String? = null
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
        )
    }

    private fun importOne(picked: Picked, displayName: String): Long {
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
        } catch (error: Throwable) {
            cover?.delete()
            copied.delete()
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
