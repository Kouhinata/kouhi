package io.github.kouhinata.kouhi.core.documents.provider

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/**
 * The bytes of a document plus the name that tells its format.
 * Providers only open streams, so copied files and read-in-place locations open the same way.
 */
interface DocumentSource {
    /** Name used to recognise the format, usually with its extension, e.g. "story.txt". */
    val name: String

    /** Size in bytes when the source can tell without reading it; null otherwise. */
    fun sizeBytes(): Long?

    /**
     * Local file when the source already is one, so seekable formats (PDF, ZIP) can use it directly.
     * Null for read-in-place locations, which providers copy to a temporary file when they need one.
     */
    val fileOrNull: File? get() = null

    /** The files directly inside when this source is a folder; null when it is not one. Blocking. */
    @Throws(IOException::class)
    fun folderFiles(): List<FolderFile>? = null

    /** Opens a fresh stream of the whole document. Blocking; call off the main thread. */
    @Throws(IOException::class)
    fun open(): InputStream
}

/** One file directly inside a folder source. */
class FolderFile(val name: String, val open: () -> InputStream)

/** A document kept at a path on disk. */
class FileDocumentSource(private val file: File, override val name: String = file.name) : DocumentSource {
    override val fileOrNull: File? get() = file

    override fun sizeBytes(): Long? = if (file.isFile) file.length() else null

    override fun folderFiles(): List<FolderFile>? =
        if (!file.isDirectory) {
            null
        } else {
            val children = file.listFiles() ?: throw IOException("The folder cannot be listed.")
            children.filter { it.isFile }.map { child -> FolderFile(child.name) { FileInputStream(child) } }
        }

    override fun open(): InputStream {
        if (file.isDirectory) throw IOException("The location is a folder, not a file.")
        return FileInputStream(file)
    }
}

/** A document read in place through a content URI (SAF folder import, FR-002). */
internal class ContentUriDocumentSource(
    context: Context,
    private val uri: Uri,
    override val name: String,
) : DocumentSource {
    private val resolver = (context.applicationContext ?: context).contentResolver

    override fun sizeBytes(): Long? = try {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val column = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (column < 0 || cursor.isNull(column)) null else cursor.getLong(column)
        }
    } catch (_: Exception) {
        null
    }

    override fun folderFiles(): List<FolderFile>? {
        if (resolver.getType(uri) != DocumentsContract.Document.MIME_TYPE_DIR) return null
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getDocumentId(uri))
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val rows = resolver.query(children, columns, null, null, null)
            ?: throw IOException("The folder cannot be listed.")
        return rows.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val child = DocumentsContract.buildDocumentUriUsingTree(uri, id)
                    add(
                        FolderFile(name) {
                            resolver.openInputStream(child)
                                ?: throw FileNotFoundException("The page has no readable content.")
                        },
                    )
                }
            }
        }
    }

    override fun open(): InputStream =
        resolver.openInputStream(uri) ?: throw FileNotFoundException("The document has no readable content.")
}

/** Resolves a stored item location (absolute path, file URI or content URI) into a source. */
fun documentSource(context: Context, location: String, displayName: String? = null): DocumentSource {
    val name = sourceName(location, displayName)
    return when {
        location.startsWith("content://") ->
            ContentUriDocumentSource(context.applicationContext ?: context, Uri.parse(location), name)
        location.startsWith("file://") -> {
            val path = Uri.parse(location).path
            if (path != null) FileDocumentSource(File(path), name) else FileDocumentSource(File(location), name)
        }
        else -> FileDocumentSource(File(location), name)
    }
}

private fun sourceName(location: String, displayName: String?): String {
    displayName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    if (location.startsWith("content://") || location.startsWith("file://")) {
        Uri.parse(location).lastPathSegment?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return location.substringAfterLast('/').takeIf { it.isNotEmpty() } ?: location
}
