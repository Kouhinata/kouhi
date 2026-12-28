package io.github.kouhinata.kouhi.core.documents.pdf

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.SeekableCopies
import io.github.kouhinata.kouhi.core.model.ContentsEntry
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentContent
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withContext

/** The pages of one open PDF as encoded pictures. Blocking. */
interface PdfPageImages : AutoCloseable {
    val pageCount: Int
    fun encodedPage(index: Int, widthPx: Int): ByteArray
}

/** What a PDF needs from Android, kept apart so the provider can be tested without it. */
interface PdfEngine {
    /** Throws [PdfOpenException]. */
    fun openPages(file: File, password: String?): PdfPageImages
    fun contents(file: File, password: String?): List<ContentsEntry>
    fun textBackend(file: File): PdfTextBackend
}

/** Every PDF page becomes one image block of the one reading layout (FR-010, K-05, T-205). */
class PdfDocumentProvider(private val engine: PdfEngine) : DocumentProvider {
    override val format: String = "PDF"
    override val extensions: Set<String> = setOf("pdf")

    override fun open(source: DocumentSource, password: String?): Document {
        if (source.sizeBytes() == 0L) fail(DocumentFailure.EmptyFile(format))
        val file = SeekableCopies.fileFor(source, format)
        if (!file.isFile) fail(DocumentFailure.MissingFile)
        if (file.length() == 0L) fail(DocumentFailure.EmptyFile(format))
        val content = PdfDocumentContent(source, engine, password)
        val count = try {
            content.pageCount()
        } catch (error: PdfOpenException) {
            throw DocumentProblemException(failureFor(error), error)
        }
        if (count <= 0) fail(DocumentFailure.Damaged(format, "no pages inside"))
        return Document(
            blocks = List(count) { ImageBlock(ImageSource.Page(it)) },
            contents = outline(file, password),
            content = content,
        )
    }

    /** Contents are optional; a broken or oversized outline never stops the pages from opening. */
    private fun outline(file: File, password: String?): List<ContentsEntry> = try {
        engine.contents(file, password)
    } catch (_: Exception) {
        emptyList()
    } catch (_: OutOfMemoryError) {
        emptyList()
    }

    private fun failureFor(error: PdfOpenException): DocumentFailure = when (error.problem) {
        PdfProblem.PASSWORD_REQUIRED -> DocumentFailure.PasswordRequired(format)
        PdfProblem.WRONG_PASSWORD -> DocumentFailure.WrongPassword(format)
        PdfProblem.DAMAGED -> DocumentFailure.Damaged(format)
        PdfProblem.OUT_OF_MEMORY -> DocumentFailure.OutOfMemory(format)
    }

    private fun fail(failure: DocumentFailure): Nothing = throw DocumentProblemException(failure)
}

/** Draws pages on demand and reads their text. */
class PdfDocumentContent internal constructor(
    private val source: DocumentSource,
    private val engine: PdfEngine,
    private val password: String?,
) : DocumentContent {
    override fun openResource(id: String): InputStream = throw IOException("PDF has no stored resources")

    override fun renderPage(page: Int, widthPx: Int): ByteArray = try {
        synchronized(OpenPdf) { pages().encodedPage(page, widthPx) }
    } catch (error: PdfOpenException) {
        throw IOException("Cannot open the PDF", error)
    } catch (error: SecurityException) {
        throw IOException("Permission to read the PDF was lost", error)
    } catch (error: RuntimeException) {
        throw IOException("Cannot draw page ${page + 1}", error)
    }

    /**
     * Why this PDF cannot be searched in full, as [PdfTextEvent.Finished] or [PdfTextEvent.Failed];
     * null when it has text. Stops at the first page with text, so only image PDFs are read through.
     */
    suspend fun textProblem(): PdfTextEvent? = withContext(Dispatchers.IO) { findTextProblem() }

    private suspend fun findTextProblem(): PdfTextEvent? = try {
        val file = SeekableCopies.fileFor(source, "PDF")
        val last = PdfTextExtractor(engine.textBackend(file))
            .extract(file.length(), password)
            .transformWhile { event ->
                emit(event)
                !(event is PdfTextEvent.Page && event.text.text.isNotBlank())
            }
            .toList()
            .lastOrNull()
        last?.takeIf {
            it is PdfTextEvent.Failed || (it is PdfTextEvent.Finished && it.status != TextStatus.COMPLETE)
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        PdfTextEvent.Failed(PdfProblem.DAMAGED, error.message.orEmpty())
    }

    internal fun pageCount(): Int = synchronized(OpenPdf) { pages().pageCount }

    /** Call while holding [OpenPdf]. */
    private fun pages(): PdfPageImages {
        OpenPdf.pages?.takeIf { OpenPdf.owner === this }?.let { return it }
        OpenPdf.close()
        val opened = engine.openPages(SeekableCopies.fileFor(source, "PDF"), password)
        OpenPdf.owner = this
        OpenPdf.pages = opened
        return opened
    }
}

/** Only the PDF used last stays open, so earlier ones do not hold memory and file handles. */
private object OpenPdf {
    var owner: PdfDocumentContent? = null
    var pages: PdfPageImages? = null

    fun close() {
        val old = pages
        owner = null
        pages = null
        // A renderer that fails to close must not block the next title.
        runCatching { old?.close() }
    }
}
