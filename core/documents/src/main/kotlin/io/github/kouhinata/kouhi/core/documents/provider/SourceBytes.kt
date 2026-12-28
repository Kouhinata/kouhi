package io.github.kouhinata.kouhi.core.documents.provider

import io.github.kouhinata.kouhi.core.documents.txt.readAtMost
import java.io.FileNotFoundException
import java.io.IOException

/** Reads one whole text-like source within [maxBytes], naming the plain reason it cannot. */
internal fun readSourceBytes(source: DocumentSource, format: String, maxBytes: Long): ByteArray {
    val known = source.sizeBytes()
    if (known != null) {
        if (known > maxBytes) throw DocumentProblemException(DocumentFailure.TooLarge(format))
        if (known == 0L) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
    }
    val local = source.fileOrNull
    if (local != null) {
        if (!local.exists()) throw DocumentProblemException(DocumentFailure.MissingFile)
        if (local.isDirectory) {
            throw DocumentProblemException(DocumentFailure.Unreadable("The location is a folder, not a file."))
        }
        if (!local.isFile) throw DocumentProblemException(DocumentFailure.MissingFile)
        val length = local.length()
        if (length > maxBytes) throw DocumentProblemException(DocumentFailure.TooLarge(format))
        if (length == 0L) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
    }
    val bytes = source.open().use { it.readAtMost(maxBytes) }
        ?: throw DocumentProblemException(DocumentFailure.TooLarge(format))
    if (bytes.isEmpty()) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
    return bytes
}

/** Runs an open, turning source and memory failures into the shared plain reasons (K-09). */
internal inline fun <T> mapOpenFailures(format: String, block: () -> T): T {
    try {
        return block()
    } catch (error: DocumentProblemException) {
        throw error
    } catch (error: SecurityException) {
        throw DocumentProblemException(DocumentFailure.PermissionDenied, error)
    } catch (error: FileNotFoundException) {
        throw DocumentProblemException(DocumentFailure.MissingFile, error)
    } catch (error: IOException) {
        throw DocumentProblemException(DocumentFailure.Unreadable(error.message), error)
    } catch (error: OutOfMemoryError) {
        throw DocumentProblemException(DocumentFailure.OutOfMemory(format), error)
    }
}
