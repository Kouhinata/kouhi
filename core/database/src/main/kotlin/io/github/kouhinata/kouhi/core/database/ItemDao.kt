package io.github.kouhinata.kouhi.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import kotlinx.coroutines.flow.Flow

/** Reads and writes the `item` table for the library (T-102, FR-001). */
@Dao
interface ItemDao {
    @Query("SELECT * FROM item ORDER BY added_at DESC, id DESC")
    fun observeAll(): Flow<List<ItemEntity>>

    @Query("SELECT * FROM item ORDER BY added_at DESC, id DESC")
    suspend fun getAll(): List<ItemEntity>

    @Query("SELECT * FROM item WHERE id = :id")
    suspend fun findById(id: Long): ItemEntity?

    /** Deletes the listed items; foreign-key cascades clear their progress, chapters, groups, tags and downloads (T-107). */
    @Query("DELETE FROM item WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: ItemEntity): Long

    @Query("UPDATE item SET title = :title, author = :author, type = :type, format = :format, location = :location, cover_path = :coverPath, size_bytes = :sizeBytes, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateImported(
        id: Long,
        title: String,
        author: String?,
        type: String,
        format: String,
        location: String,
        coverPath: String?,
        sizeBytes: Long,
        updatedAt: Long,
    ): Int
}
