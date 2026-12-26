package io.github.kouhinata.kouhi.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import io.github.kouhinata.kouhi.core.database.entities.ItemGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import kotlinx.coroutines.flow.Flow

/** One item's group membership and name for the library row and group strip (FR-002, T-105). */
data class ItemGroupName(
    val itemId: Long,
    val groupId: Long,
    val name: String,
)

/** Reads and writes the existing `library_group` and `item_group` tables (FR-002, T-105, T-107, T-112). */
@Dao
interface GroupDao {
    /** Every top-level group in id order; matches names in code where SQLite NOCASE (ASCII only) misses (T-111). */
    @Query("SELECT * FROM library_group WHERE parent_id IS NULL ORDER BY id")
    suspend fun topLevelGroups(): List<LibraryGroupEntity>

    @Query("SELECT name FROM library_group WHERE parent_id IS NULL AND id != :excludeId")
    suspend fun topLevelNamesExcluding(excludeId: Long): List<String>

    @Query("SELECT * FROM library_group WHERE parent_id IS NULL ORDER BY sort_order, id")
    fun observeTopLevelGroups(): Flow<List<LibraryGroupEntity>>

    @Query("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM library_group WHERE parent_id IS NULL")
    suspend fun nextTopLevelSortOrder(): Int

    /** Renames one top-level group; returns how many rows changed (0 when it is gone). */
    @Query("UPDATE library_group SET name = :name WHERE id = :id AND parent_id IS NULL")
    suspend fun renameTopLevelGroup(id: Long, name: String): Int

    /** Deletes only the group row; item links cascade and titles, files and covers stay (T-112). */
    @Query("DELETE FROM library_group WHERE id = :id AND parent_id IS NULL")
    suspend fun deleteTopLevelGroup(id: Long): Int

    /** How many titles belong to this group (T-112). */
    @Query("SELECT COUNT(*) FROM item_group WHERE group_id = :groupId")
    suspend fun countItemsInGroup(groupId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGroup(group: LibraryGroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemGroup(itemGroup: ItemGroupEntity): Long

    /** Removes listed items from every group except [groupId], so grouping replaces old shelves (T-107). */
    @Query("DELETE FROM item_group WHERE item_id IN (:itemIds) AND group_id != :groupId")
    suspend fun deleteOtherItemGroups(itemIds: List<Long>, groupId: Long): Int

    /** Removes listed items from every group, leaving the group rows themselves (T-110). */
    @Query("DELETE FROM item_group WHERE item_id IN (:itemIds)")
    suspend fun deleteItemGroups(itemIds: List<Long>): Int

    /** How many listed items currently belong to at least one group (T-110). */
    @Query("SELECT COUNT(DISTINCT item_id) FROM item_group WHERE item_id IN (:itemIds)")
    suspend fun countGroupedItems(itemIds: List<Long>): Int

    @Query(
        "SELECT ig.item_id AS itemId, g.id AS groupId, g.name AS name " +
            "FROM item_group ig INNER JOIN library_group g ON g.id = ig.group_id " +
            "ORDER BY g.sort_order, g.id",
    )
    fun observeItemGroups(): Flow<List<ItemGroupName>>
}
