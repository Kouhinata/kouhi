package io.github.kouhinata.kouhi.feature.detail

import io.github.kouhinata.kouhi.core.database.ItemDao
import java.io.File
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Outcome of reading one title's details from the database (T-108). */
internal sealed interface ItemDetailsReadResult {
    data class Found(val details: ItemDetailsUi) : ItemDetailsReadResult
    data object Missing : ItemDetailsReadResult
    data class Failed(val detail: String?) : ItemDetailsReadResult
}

/**
 * Reads one title's row and turns it into the sheet model (FR-006, K-09, T-108).
 * Kept outside the ViewModel so missing titles and failure reasons are unit-testable.
 * Locale and time zone are read on every load, after configuration changes too; canonical
 * path checks run off the main thread.
 */
internal class ItemDetailsReader(
    private val itemDao: ItemDao,
    private val importsDirectory: File,
    private val locale: () -> Locale = { Locale.getDefault() },
    private val timeZone: () -> TimeZone = { TimeZone.getDefault() },
    private val displayName: (String) -> String? = { null },
) {
    suspend fun load(id: Long): ItemDetailsReadResult {
        val row = try {
            itemDao.findDetailById(id)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return ItemDetailsReadResult.Failed(error.message?.trim()?.takeIf { it.isNotEmpty() })
        }
        if (row == null) return ItemDetailsReadResult.Missing
        return try {
            val details = withContext(Dispatchers.IO) {
                buildItemDetails(
                    row = row,
                    importsDirectory = importsDirectory,
                    locale = locale(),
                    timeZone = timeZone(),
                    fallbackFileName = {
                        row.location
                            ?.takeIf { it.startsWith("content://", ignoreCase = true) }
                            ?.let(displayName)
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?: row.title
                    },
                )
            }
            ItemDetailsReadResult.Found(details)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            ItemDetailsReadResult.Failed(error.message?.trim()?.takeIf { it.isNotEmpty() })
        }
    }
}
