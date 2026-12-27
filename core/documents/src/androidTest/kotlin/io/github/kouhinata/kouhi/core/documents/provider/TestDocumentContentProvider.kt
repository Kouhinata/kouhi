package io.github.kouhinata.kouhi.core.documents.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** Serves fixed text bytes for read-in-place document source tests. */
class TestDocumentContentProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val columns = projection?.map { it }?.toTypedArray() ?: arrayOf(OpenableColumns.SIZE)
        val size: Long? = when (uri.lastPathSegment) {
            "known" -> BYTES.size.toLong()
            "zero" -> 0L
            else -> null
        }
        val cursor = MatrixCursor(columns)
        val row = arrayOfNulls<Any>(columns.size)
        for (index in columns.indices) {
            if (columns[index] == OpenableColumns.SIZE) row[index] = size
        }
        cursor.addRow(row)
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = when (uri.lastPathSegment) {
        "known", "unknown" -> ParcelFileDescriptor.open(writeTemp(BYTES), ParcelFileDescriptor.MODE_READ_ONLY)
        "zero" -> ParcelFileDescriptor.open(writeTemp(ByteArray(0)), ParcelFileDescriptor.MODE_READ_ONLY)
        "denied" -> throw SecurityException("No access to this document")
        else -> throw FileNotFoundException("No such document: ${uri.lastPathSegment}")
    }

    override fun getType(uri: Uri): String = "text/plain"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException()

    private fun writeTemp(bytes: ByteArray): File {
        val context = requireNotNull(context) { "Provider not attached" }
        val file = File(context.cacheDir, "document-provider-${bytes.size}.bin")
        file.writeBytes(bytes)
        return file
    }

    companion object {
        const val AUTHORITY = "io.github.kouhinata.kouhi.core.documents.testcontent"
        val BYTES: ByteArray = "Kouhi".toByteArray(Charsets.UTF_8)

        fun uri(segment: String): Uri = Uri.parse("content://$AUTHORITY/$segment")
    }
}
