package io.github.kouhinata.kouhi.core.documents.pdf

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** One way of reading text out of an open PDF. Calls are never concurrent. */
interface PdfTextSession : AutoCloseable {
    val pageCount: Int
    fun readPage(index: Int): PageText
}

fun interface PdfTextBackend {
    /** Throws [PdfOpenException]. */
    fun open(password: String?): PdfTextSession
}

enum class PdfProblem { PASSWORD_REQUIRED, WRONG_PASSWORD, DAMAGED, OUT_OF_MEMORY }

class PdfOpenException(val problem: PdfProblem, detail: String? = null, cause: Throwable? = null) :
    Exception(detail ?: problem.name, cause)

/** Why text ends where it does. Anything but [COMPLETE] is told to the reader (K-09). */
enum class TextStatus { COMPLETE, NO_SEARCHABLE_TEXT, FILE_TOO_LARGE, TIME_LIMIT }

sealed interface PdfTextEvent {
    data class Opened(val pageCount: Int) : PdfTextEvent
    data class Page(val text: PageText) : PdfTextEvent
    data class PageFailed(val page: Int, val detail: String) : PdfTextEvent
    data class Finished(val status: TextStatus) : PdfTextEvent
    data class Failed(val problem: PdfProblem, val detail: String = "", val page: Int? = null) : PdfTextEvent
}

data class TextLimits(val maxBytes: Long = 200L * 1024 * 1024, val maxMillis: Long = 120_000)

/**
 * Fills the text layer page by page off the main thread. Pages can be shown before this finishes,
 * and cancelling the collection stops it.
 */
class PdfTextExtractor(
    private val backend: PdfTextBackend,
    private val limits: TextLimits = TextLimits(),
    private val dispatcher: CoroutineContext = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun extract(fileBytes: Long, password: String? = null, firstPage: Int = 0): Flow<PdfTextEvent> = flow {
        if (fileBytes > limits.maxBytes) {
            emit(PdfTextEvent.Finished(TextStatus.FILE_TOO_LARGE))
            return@flow
        }
        val session = try {
            backend.open(password)
        } catch (error: PdfOpenException) {
            emit(PdfTextEvent.Failed(error.problem, error.message.orEmpty()))
            return@flow
        }
        session.use {
            val count = it.pageCount
            emit(PdfTextEvent.Opened(count))
            val started = clock()
            var hasText = false
            var failed = false
            // The page being read comes first, then the rest.
            val first = firstPage.coerceIn(0, maxOf(0, count - 1))
            for (index in (first until count) + (0 until first)) {
                currentCoroutineContext().ensureActive()
                if (clock() - started > limits.maxMillis) {
                    emit(PdfTextEvent.Finished(TextStatus.TIME_LIMIT))
                    return@flow
                }
                val event = try {
                    val page = it.readPage(index)
                    if (page.text.isNotBlank()) hasText = true
                    PdfTextEvent.Page(page)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: OutOfMemoryError) {
                    emit(PdfTextEvent.Failed(PdfProblem.OUT_OF_MEMORY, page = index))
                    return@flow
                } catch (error: Exception) {
                    failed = true
                    PdfTextEvent.PageFailed(index, error.message ?: error.javaClass.simpleName)
                }
                emit(event)
            }
            val status = if (hasText || failed) TextStatus.COMPLETE else TextStatus.NO_SEARCHABLE_TEXT
            emit(PdfTextEvent.Finished(status))
        }
    }.flowOn(dispatcher)
}
