package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException

/**
 * Minimal document tree over a scratch folder for folder-import instrumented tests (T-111 F-03).
 *
 * Directory ids carry their path ("dir:SeriesA"); file ids carry only the file name
 * ("file:Notes.txt"), so moving a file between subfolders keeps its document URI and bytes
 * readable while the folder scan sees its new first-level folder.
 */
class TestDocumentsProvider : DocumentsProvider() {
    override fun onCreate(): Boolean = true

    /** Every document in this provider lives under the single test root. */
    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        if (parentDocumentId != ROOT_ID) return false
        val root = rootDir()
        return resolveDir(root, documentId) != null || resolveFile(root, documentId) != null
    }

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val columns = columns(projection, arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID))
        return MatrixCursor(columns)
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val root = rootDir()
        val file = resolveDir(root, documentId) ?: resolveFile(root, documentId)
            ?: throw FileNotFoundException(documentId)
        return cursor(projection, documentId, file)
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val root = rootDir()
        val dir = resolveDir(root, parentDocumentId) ?: throw FileNotFoundException(parentDocumentId)
        val columns = columns(projection, DEFAULT_CHILD_PROJECTION)
        val cursor = MatrixCursor(columns)
        for (child in dir.listFiles()?.sortedBy { it.name }.orEmpty()) {
            val id = docId(root, child)
            cursor.addRow(columns.map { column -> columnValue(column, id, child) }.toTypedArray())
        }
        return cursor
    }

    override fun openDocument(documentId: String, mode: String, signal: android.os.CancellationSignal?): ParcelFileDescriptor {
        val file = resolveFile(rootDir(), documentId) ?: throw FileNotFoundException(documentId)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun cursor(projection: Array<out String>?, documentId: String, file: File): Cursor {
        val columns = columns(projection, DEFAULT_DOCUMENT_PROJECTION)
        val cursor = MatrixCursor(columns)
        cursor.addRow(columns.map { column -> columnValue(column, documentId, file) }.toTypedArray())
        return cursor
    }

    private fun columns(projection: Array<out String>?, default: Array<String>): Array<String> =
        (projection ?: default).map { it }.toTypedArray()

    private fun columnValue(column: String, documentId: String, file: File): Any? = when (column) {
        DocumentsContract.Document.COLUMN_DOCUMENT_ID -> documentId
        DocumentsContract.Document.COLUMN_DISPLAY_NAME -> file.name
        DocumentsContract.Document.COLUMN_MIME_TYPE -> if (file.isDirectory) {
            DocumentsContract.Document.MIME_TYPE_DIR
        } else {
            mimeTypeOf(file.name)
        }
        DocumentsContract.Document.COLUMN_SIZE, OpenableColumns.SIZE -> if (file.isFile) file.length() else null
        DocumentsContract.Document.COLUMN_LAST_MODIFIED -> file.lastModified()
        DocumentsContract.Document.COLUMN_FLAGS -> 0
        else -> null
    }

    private fun rootDir(): File {
        val context = requireNotNull(context) { "Provider not attached" }
        return File(context.filesDir, ROOT_DIR)
    }

    private fun docId(root: File, file: File): String = if (file.isDirectory) {
        "dir:" + file.relativeTo(root).invariantSeparatorsPath
    } else {
        "file:" + file.name
    }

    private fun resolveDir(root: File, documentId: String): File? {
        if (documentId == ROOT_ID) return root
        if (!documentId.startsWith("dir:")) return null
        val dir = File(root, documentId.removePrefix("dir:"))
        return dir.takeIf { it.isDirectory && it.canonicalPath.startsWith(root.canonicalPath) }
    }

    private fun resolveFile(root: File, documentId: String): File? {
        if (!documentId.startsWith("file:")) return null
        val name = documentId.removePrefix("file:")
        if (name.isEmpty() || name.contains('/')) return null
        return root.walkTopDown().firstOrNull { it.isFile && it.name == name }
    }

    private fun mimeTypeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "txt" -> "text/plain"
        "epub" -> "application/epub+zip"
        else -> "application/octet-stream"
    }

    companion object {
        const val AUTHORITY = "io.github.kouhinata.kouhi.feature.library.testdocs"
        const val ROOT_ID = "root"
        const val ROOT_DIR = "test-documents"
        private const val FILE_DOC_PREFIX = "file:"
        private const val DIR_DOC_PREFIX = "dir:"

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS,
        )

        private val DEFAULT_CHILD_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        fun treeUri(): Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT_ID)

        fun root(context: Context): File = File(context.filesDir, ROOT_DIR)

        fun reset(context: Context): File {
            val dir = root(context)
            dir.deleteRecursively()
            dir.mkdirs()
            return dir
        }

        /** Document URI of a file whose id is its unique name (matching [TestDocumentsProvider]). */
        fun fileUri(fileName: String): String = DocumentsContract.buildDocumentUriUsingTree(
            treeUri(),
            FILE_DOC_PREFIX + fileName,
        ).toString()

        fun dirDocId(relativePath: String): String = DIR_DOC_PREFIX + relativePath
    }
}
