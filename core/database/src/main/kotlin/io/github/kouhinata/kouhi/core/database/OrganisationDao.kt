package io.github.kouhinata.kouhi.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import io.github.kouhinata.kouhi.core.database.entities.ItemTagEntity
import io.github.kouhinata.kouhi.core.database.entities.StatusEntity
import io.github.kouhinata.kouhi.core.database.entities.TagEntity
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

/** Reads and writes reading status, tags and progress (US-02, FR-004, T-105, T-107). */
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

    @Query("SELECT * FROM status ORDER BY sort_order, id")
    fun observeStatuses(): Flow<List<StatusEntity>>

    @Query("SELECT * FROM tag ORDER BY name COLLATE NOCASE, id")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM status WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findStatusByName(name: String): StatusEntity?

    @Query("SELECT * FROM tag WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findTagByName(name: String): TagEntity?

    @Query("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM status")
    suspend fun nextStatusSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStatus(status: StatusEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTag(tag: TagEntity): Long

    /** Sets or clears (`null`) the reading status on every listed item (T-107). */
    @Query("UPDATE item SET status_id = :statusId, updated_at = :updatedAt WHERE id IN (:itemIds)")
    suspend fun updateItemStatus(itemIds: List<Long>, statusId: Long?, updatedAt: Long): Int

    /** Adds one tag to one item; an item already carrying the tag is left alone (T-107). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemTag(itemTag: ItemTagEntity): Long

    /** Removes one tag from the listed items only; the tag row and their other tags stay (T-110). */
    @Query("DELETE FROM item_tag WHERE item_id IN (:itemIds) AND tag_id = :tagId")
    suspend fun deleteItemTag(itemIds: List<Long>, tagId: Long): Int

    /** How many listed items currently have a non-null reading status (T-110). */
    @Query("SELECT COUNT(*) FROM item WHERE id IN (:itemIds) AND status_id IS NOT NULL")
    suspend fun countItemsWithStatus(itemIds: List<Long>): Int
}
