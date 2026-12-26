package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import android.net.Uri
import io.github.kouhinata.kouhi.core.documents.importing.FormatDetector
import io.github.kouhinata.kouhi.core.documents.importing.IMPORTS_DIR
import io.github.kouhinata.kouhi.core.documents.importing.ImportFailure
import io.github.kouhinata.kouhi.core.documents.importing.ImportProblemException
import java.io.File
import java.io.IOException
import java.util.UUID

/** Copies a picked document into app storage under a safe unique name. */
internal class ImportFiles(private val context: Context) {
    fun copyFrom(uri: Uri, displayName: String): File =
        copyInto(File(context.filesDir, IMPORTS_DIR), uri, displayName)

    /** Copies a read-in-place document into cache only long enough to validate and read metadata. */
    fun copyToTemp(uri: Uri, displayName: String): File =
        copyInto(File(context.cacheDir, TEMP_DIR), uri, displayName)

    private fun copyInto(directory: File, uri: Uri, displayName: String): File {
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw ImportProblemException(ImportFailure.CopyFailed(null))
        }
        val id = UUID.randomUUID().toString()
        val extension = FormatDetector.extensionOf(displayName)
        val target = File(directory, if (extension == null) id else "$id.$extension")
        val partial = File(directory, "$id.part")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw ImportProblemException(ImportFailure.CopyFailed(null))
            input.use { source ->
                partial.outputStream().buffered().use { output ->
                    source.copyTo(output, BUFFER_SIZE)
                }
            }
            if (!partial.renameTo(target)) {
                throw ImportProblemException(ImportFailure.CopyFailed(null))
            }
            return target
        } catch (error: ImportProblemException) {
            partial.delete()
            throw error
        } catch (error: SecurityException) {
            partial.delete()
            throw ImportProblemException(ImportFailure.PermissionDenied)
        } catch (error: IOException) {
            partial.delete()
            throw ImportProblemException(ImportFailure.CopyFailed(error.message))
        } catch (error: RuntimeException) {
            partial.delete()
            throw ImportProblemException(ImportFailure.CopyFailed(error.message))
        } catch (error: Throwable) {
            partial.delete()
            throw error
        }
    }

    internal companion object {
        private const val TEMP_DIR = "folder-import"
        const val BUFFER_SIZE = 64 * 1024
    }
}
