package io.github.kouhinata.kouhi.core.reader

import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.model.Document
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One opened title ready for the one reading layout (FR-010, K-05, T-202). */
data class ReaderContent(
    val id: Long,
    val title: String,
    val format: String?,
    val document: Document,
)

/** Outcome of opening a library title in the reader (T-202). */
sealed interface ReaderLoadResult {
    data class Loaded(val content: ReaderContent) : ReaderLoadResult
    data object Missing : ReaderLoadResult
    data class Failed(
        val failure: DocumentFailure? = null,
        val detail: String? = null,
        /** What to call the file that failed; null when nothing readable is known (PRD section 10). */
        val fileName: String? = null,
    ) : ReaderLoadResult
}

/** Opens the stored document through the shared provider path, off the main thread (K-05, T-202). */
fun interface ReaderOpener {
    fun open(location: String, displayName: String?, format: String?): Document
}

/**
 * Loads one library title and opens its document: reads the row through [ItemDao], resolves
 * the display name for opaque content locations, calls [opener] on [Dispatchers.IO] and
 * turns every failure into a plain reason for the reader (K-09, T-202). Kept outside the
 * ViewModel so every outcome is unit-testable without Android.
 */
class ReaderLoader(
    private val itemDao: ItemDao,
    private val opener: ReaderOpener,
    private val displayName: (String) -> String? = { null },
) {
    suspend fun load(id: Long): ReaderLoadResult {
        val row = try {
            itemDao.findById(id)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return ReaderLoadResult.Failed(detail = error.message?.trim()?.takeIf { it.isNotEmpty() })
        }
        if (row == null) return ReaderLoadResult.Missing
        // App copies are stored under random names, so the library title stands in for them.
        val storedName = row.title.trim().takeIf { it.isNotEmpty() }
        val location = row.location?.trim()?.takeIf { it.isNotEmpty() }
            ?: return ReaderLoadResult.Failed(DocumentFailure.MissingFile, fileName = storedName)
        val storedFormat = row.format?.trim()?.takeIf { it.isNotEmpty() }
        val formatLabel = readerFormatLabel(storedFormat, location)
        val contentLocation = location.startsWith("content://", ignoreCase = true)
        val locationName = location
            .substringBefore('#')
            .substringBefore('?')
            .substringAfterLast('/')
            .takeIf { it.isNotEmpty() }
        var failedName = storedName
        return try {
            withContext(Dispatchers.IO) {
                val providerName = if (contentLocation) {
                    displayName(location)?.trim()?.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                failedName = providerName ?: storedName
                val resolvedDisplayName = if (contentLocation) {
                    providerName
                        ?: row.title.trim().takeIf { it.isNotEmpty() }
                        ?: locationName
                } else {
                    null
                }
                val fallbackName = resolvedDisplayName
                    ?: locationName
                    ?: row.title.trim().takeIf { it.isNotEmpty() }
                    ?: location
                val document = opener.open(location, resolvedDisplayName, storedFormat)
                ReaderLoadResult.Loaded(
                    ReaderContent(
                        id = row.id,
                        title = readerTitle(row.title, document.metadata.title, fallbackName),
                        format = formatLabel,
                        document = document,
                    ),
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: DocumentProblemException) {
            ReaderLoadResult.Failed(failure = error.failure, fileName = failedName)
        } catch (error: Exception) {
            ReaderLoadResult.Failed(
                failure = DocumentFailure.Unreadable(error.message?.trim()?.takeIf { it.isNotEmpty() }),
                fileName = failedName,
            )
        }
    }
}

/** Keeps the library title first, then the document's own title, then the source name (T-202). */
internal fun readerTitle(storedTitle: String?, documentTitle: String?, fallbackName: String?): String =
    listOf(storedTitle, documentTitle, fallbackName)
        .firstOrNull { !it.isNullOrBlank() }
        ?.trim()
        .orEmpty()

/** Uppercases the stored format code, falling back to the location's extension when blank (T-202). */
internal fun readerFormatLabel(storedFormat: String?, location: String?): String? {
    val stored = storedFormat?.trim()?.takeIf { it.isNotEmpty() }
    if (stored != null) return stored.uppercase(Locale.ROOT)
    val path = location
        ?.substringBefore('#')
        ?.substringBefore('?')
        ?.substringAfterLast('/')
        ?.takeIf { it.isNotEmpty() }
        ?: return null
    val dot = path.lastIndexOf('.')
    if (dot <= 0 || dot == path.lastIndex) return null
    return path.substring(dot + 1).uppercase(Locale.ROOT)
}
