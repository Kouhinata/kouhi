package io.github.kouhinata.kouhi.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemTagEntity
import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.SettingEntity
import io.github.kouhinata.kouhi.core.database.entities.StatusEntity
import io.github.kouhinata.kouhi.core.database.entities.TagEntity

/**
 * Reads and replaces only the T-109 backup tables of the main database: item,
 * library_group, item_group, tag, item_tag, status and setting. Mitsuki tables and
 * other main tables (progress, sources, downloads) are never selected here.
 */
@Dao
interface LibraryBackupDao {
    @Query("SELECT * FROM item ORDER BY id")
    suspend fun items(): List<ItemEntity>

    @Query("SELECT * FROM library_group ORDER BY id")
    suspend fun groups(): List<LibraryGroupEntity>

    @Query("SELECT * FROM item_group ORDER BY item_id, group_id")
    suspend fun itemGroups(): List<ItemGroupEntity>

    @Query("SELECT * FROM tag ORDER BY id")
    suspend fun tags(): List<TagEntity>

    @Query("SELECT * FROM item_tag ORDER BY item_id, tag_id")
    suspend fun itemTags(): List<ItemTagEntity>

    @Query("SELECT * FROM status ORDER BY id")
    suspend fun statuses(): List<StatusEntity>

    @Query("SELECT * FROM setting ORDER BY key")
    suspend fun settings(): List<SettingEntity>

    @Query("SELECT COUNT(*) FROM item")
    suspend fun itemCount(): Int

    @Query("DELETE FROM item")
    suspend fun deleteAllItems(): Int

    @Query("DELETE FROM library_group")
    suspend fun deleteAllGroups(): Int

    @Query("DELETE FROM tag")
    suspend fun deleteAllTags(): Int

    @Query("DELETE FROM status")
    suspend fun deleteAllStatuses(): Int

    @Query("DELETE FROM setting")
    suspend fun deleteAllSettings(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStatuses(rows: List<StatusEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGroups(rows: List<LibraryGroupEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTags(rows: List<TagEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSettings(rows: List<SettingEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(rows: List<ItemEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItemGroups(rows: List<ItemGroupEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItemTags(rows: List<ItemTagEntity>)
}
