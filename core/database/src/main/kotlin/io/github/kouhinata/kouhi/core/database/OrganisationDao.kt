package io.github.kouhinata.kouhi.core.database

import androidx.room3.Dao
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

/** One item's user-defined reading status name (T-105, owner decision 2026-12-25). */
data class ItemStatusName(
    val itemId: Long,
    val name: String,
)

/** One item's tag name, ordered by name then id (T-105). */
data class ItemTagName(
    val itemId: Long,
    val name: String,
)

/** One item's stored reading progress fraction from 0 to 1, or null when percent is unknown (T-105). */
data class ItemProgress(
    val itemId: Long,
    val percent: Double?,
)

/** Read-only queries for the status, tags and progress shown on library rows (US-02, FR-004, T-105). */
@Dao
interface OrganisationDao {
    @Query(
        "SELECT i.id AS itemId, s.name AS name " +
            "FROM item i INNER JOIN status s ON s.id = i.status_id " +
            "ORDER BY i.id",
    )
    fun observeItemStatuses(): Flow<List<ItemStatusName>>

    @Query(
        "SELECT it.item_id AS itemId, t.name AS name " +
            "FROM item_tag it INNER JOIN tag t ON t.id = it.tag_id " +
            "ORDER BY it.item_id, t.name COLLATE NOCASE, t.id",
    )
    fun observeItemTags(): Flow<List<ItemTagName>>

    @Query("SELECT item_id AS itemId, percent FROM progress ORDER BY item_id")
    fun observeProgress(): Flow<List<ItemProgress>>
}
