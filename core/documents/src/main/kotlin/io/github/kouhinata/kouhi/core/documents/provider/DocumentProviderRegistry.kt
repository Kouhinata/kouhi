package io.github.kouhinata.kouhi.core.documents.provider

import android.content.Context
import io.github.kouhinata.kouhi.core.documents.comic.ComicDocumentProvider
import io.github.kouhinata.kouhi.core.documents.comic.ImageFolderDocumentProvider
import io.github.kouhinata.kouhi.core.documents.epub.EpubDocumentProvider
import io.github.kouhinata.kouhi.core.documents.html.HtmlDocumentProvider
import io.github.kouhinata.kouhi.core.documents.html.MhtmlDocumentProvider
import io.github.kouhinata.kouhi.core.documents.importing.FormatDetector
import io.github.kouhinata.kouhi.core.documents.markdown.MarkdownDocumentProvider
import io.github.kouhinata.kouhi.core.documents.pdf.AndroidPdfEngine
import io.github.kouhinata.kouhi.core.documents.pdf.PdfDocumentProvider
import io.github.kouhinata.kouhi.core.documents.txt.TxtDocumentProvider
import io.github.kouhinata.kouhi.core.model.Document
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Locale

/** Picks a provider by format code or file extension and wraps unexpected failures in plain reasons. */
class DocumentProviderRegistry(val providers: List<DocumentProvider>) {
    /**
     * An explicit [format] (the stored format code, e.g. `txt`) is matched on its own;
     * [displayName] is only used to read the extension when no format is given.
     */
    fun providerFor(displayName: String, format: String? = null): DocumentProvider? {
        val hint = format?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        if (hint != null) {
            return providers.firstOrNull { it.format.equals(hint, ignoreCase = true) || it.extensions.contains(hint) }
        }
        val extension = FormatDetector.extensionOf(displayName) ?: return null
        return providers.firstOrNull { it.extensions.contains(extension) }
    }

    fun open(source: DocumentSource, format: String? = null, password: String? = null): Document {
        val provider = providerFor(source.name, format)
            ?: throw DocumentProblemException(DocumentFailure.UnsupportedFormat(unmatchedExtension(source.name, format)))
        return try {
            provider.open(source, password)
        } catch (error: DocumentProblemException) {
            throw error
        } catch (error: SecurityException) {
            throw DocumentProblemException(DocumentFailure.PermissionDenied, error)
        } catch (error: FileNotFoundException) {
            throw DocumentProblemException(DocumentFailure.MissingFile, error)
        } catch (error: IOException) {
            throw DocumentProblemException(DocumentFailure.Unreadable(error.message), error)
        } catch (error: OutOfMemoryError) {
            throw DocumentProblemException(DocumentFailure.OutOfMemory(provider.format), error)
        } catch (error: RuntimeException) {
            throw DocumentProblemException(DocumentFailure.Damaged(provider.format, error.message), error)
        }
    }

    fun open(
        context: Context,
        location: String,
        displayName: String? = null,
        format: String? = null,
        password: String? = null,
    ): Document = open(documentSource(context, location, displayName), format, password)

    private fun unmatchedExtension(name: String, format: String?): String? {
        val hint = format?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        return hint ?: FormatDetector.extensionOf(name)
    }
}

/** The single way screens and repositories open a library item (T-202 uses this). */
object DocumentProviders {
    /** Format matching only needs no Android; opening a PDF does, so [open] passes the context. */
    val registry: DocumentProviderRegistry = registry { error("Opening a PDF needs a Context") }

    private fun registry(context: () -> Context): DocumentProviderRegistry = DocumentProviderRegistry(
        listOf(
            EpubDocumentProvider(),
            TxtDocumentProvider(),
            MarkdownDocumentProvider(),
            HtmlDocumentProvider(),
            MhtmlDocumentProvider(),
            PdfDocumentProvider(AndroidPdfEngine(context)),
            ComicDocumentProvider.cbz(),
            ComicDocumentProvider.cbt(),
            ImageFolderDocumentProvider(),
        ),
    )

    fun open(
        context: Context,
        location: String,
        displayName: String? = null,
        format: String? = null,
        password: String? = null,
    ): Document {
        val application = context.applicationContext ?: context
        return registry { application }.open(context, location, displayName, format, password)
    }

    /** False only for a stored format that has no provider yet, so no Open is offered for it (K-08). */
    fun canOpen(format: String?): Boolean =
        format.isNullOrBlank() || registry.providerFor("", format) != null

    fun open(source: DocumentSource, format: String? = null, password: String? = null): Document =
        registry.open(source, format, password)
}
