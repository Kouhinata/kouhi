package io.github.kouhinata.kouhi.core.documents.importing

import io.github.kouhinata.kouhi.core.documents.pdf.PdfOpenException
import java.io.IOException
import kotlinx.coroutines.CancellationException

/** What happened to one picked file. Failures stay inside the outcome; they never stop the batch. */
data class ImportOutcome<T>(
    val displayName: String,
    val result: T? = null,
    val failure: ImportFailure? = null,
) {
    val succeeded: Boolean get() = failure == null && result != null
}

/** Maps anything thrown while importing one file into a plain reason for the failure list (K-09). */
fun failureFor(error: Throwable): ImportFailure = when (error) {
    is ImportProblemException -> error.failure
    is PdfOpenException -> ImportFailure.Pdf(error.problem)
    is SecurityException -> ImportFailure.PermissionDenied
    is OutOfMemoryError -> ImportFailure.OutOfMemory
    is IOException -> ImportFailure.Unreadable(error.message)
    else -> ImportFailure.Unreadable(error.message ?: error.javaClass.simpleName)
}

/**
 * Runs one import per picked file, keeping going when a file fails (FR-001).
 * The Android layer plugs its copy, cover and database work into [process].
 */
class ImportBatchRunner<T>(
    private val process: (index: Int, displayName: String) -> T,
) {
    fun run(
        displayNames: List<String>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<ImportOutcome<T>> {
        val total = displayNames.size
        val outcomes = ArrayList<ImportOutcome<T>>(total)
        for ((index, displayName) in displayNames.withIndex()) {
            val outcome = try {
                ImportOutcome(displayName, result = process(index, displayName))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                ImportOutcome(displayName, failure = failureFor(error))
            } catch (error: OutOfMemoryError) {
                ImportOutcome(displayName, failure = ImportFailure.OutOfMemory)
            }
            outcomes += outcome
            onProgress(index + 1, total)
        }
        return outcomes
    }
}
