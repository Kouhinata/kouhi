package io.github.kouhinata.kouhi.core.documents.provider

import android.content.Context
import io.github.kouhinata.kouhi.core.documents.importing.FormatDetector
import io.github.kouhinata.kouhi.core.documents.txt.TxtDocumentProvider
import io.github.kouhinata.kouhi.core.model.Document
import java.io.IOException
import java.util.Locale

/** Picks a provider by format code or file extension and wraps unexpected failures in plain reasons. */
class DocumentProviderRegistry(val providers: List<DocumentProvider>) {
    fun providerFor(displayName: String, format: String? = null): DocumentProvider? {
        val hint = format?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        if (hint != null) {
            providers.firstOrNull { it.format.equals(hint, ignoreCase = true) || it.extensions.contains(hint) }
                ?.let { return it }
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
        } catch (error: IOException) {
            throw DocumentProblemException(DocumentFailure.Unreadable(error.message), error)
        } catch (error: OutOfMemoryError) {
            throw DocumentProblemException(DocumentFailure.OutOfMemory(provider.format), error)
        }
    }

    fun open(
        context: Context,
        location: String,
        displayName: String? = null,
        format: String? = null,
        password: String? = null,
    ): Document = open(documentSource(context, location, displayName), format, password)

    private fun unmatchedExtension(name: String, format: String?): String? =
        FormatDetector.extensionOf(name) ?: format?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
}

/** The single way screens and repositories open a library item (T-202 uses this). */
object DocumentProviders {
    val registry: DocumentProviderRegistry = DocumentProviderRegistry(listOf(TxtDocumentProvider()))

    fun open(
        context: Context,
        location: String,
        displayName: String? = null,
        format: String? = null,
        password: String? = null,
    ): Document = registry.open(context, location, displayName, format, password)

    fun open(source: DocumentSource, format: String? = null, password: String? = null): Document =
        registry.open(source, format, password)
}
