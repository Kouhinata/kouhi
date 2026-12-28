package io.github.kouhinata.kouhi.core.documents.txt

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.model.Document
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/** Plain text (TXT): every character stays as the file stores it; only paragraphs become blocks (K-04). */
class TxtDocumentProvider(private val maxBytes: Long = MAX_BYTES) : DocumentProvider {
    override val format: String = "TXT"
    override val extensions: Set<String> = setOf("txt")

    override fun open(source: DocumentSource, password: String?): Document {
        try {
            val known = source.sizeBytes()
            if (known != null) {
                if (known > maxBytes) throw DocumentProblemException(DocumentFailure.TooLarge(format))
                if (known == 0L) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
            }
            val bytes = source.open().use { it.readAtMost(maxBytes) }
                ?: throw DocumentProblemException(DocumentFailure.TooLarge(format))
            if (bytes.isEmpty()) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
            val decoded = TxtText.decodeChecked(bytes)
            val text = decoded.text
            if (TxtText.hasBinaryControls(text)) throw DocumentProblemException(DocumentFailure.NotText(format))
            if (text.isEmpty()) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
            return Document(blocks = TxtText.blocks(text), damagedText = decoded.damaged)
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

    companion object {
        /** Upper bound for a TXT file read into memory; larger files stop with a plain reason. */
        const val MAX_BYTES: Long = 32L * 1024 * 1024
    }
}

/** Reads a stream up to [limit] bytes; null as soon as it grows past the limit. */
internal fun InputStream.readAtMost(limit: Long): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        total += read
        if (total > limit) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
