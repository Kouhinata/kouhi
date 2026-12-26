package io.github.kouhinata.kouhi.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import kotlinx.coroutines.flow.Flow

/** One title's stored details plus optional source name and progress fraction (FR-006, T-108). */
data class ItemDetailRow(
    val id: Long,
    val title: String,
    val author: String?,
    val format: String?,
    val location: String?,
    val sizeBytes: Long?,
    val addedAt: Long,
    val sourceName: String?,
    val progressPercent: Double?,
)

/** Reads and writes the `item` table for the library (T-102, FR-001, T-108). */
@Dao
interface ItemDao {
    @Query("SELECT * FROM item ORDER BY added_at DESC, id DESC")
    fun observeAll(): Flow<List<ItemEntity>>

    @Query("SELECT * FROM item ORDER BY added_at DESC, id DESC")
    suspend fun getAll(): List<ItemEntity>

    @Query("SELECT * FROM item WHERE id = :id")
    suspend fun findById(id: Long): ItemEntity?

    /**
     * Reads the Title details fields in one query (FR-006, T-108): missing source or
     * progress rows come back as null columns, while a stored 0.0 progress stays 0.0.
     */
    @Query(
        "SELECT i.id AS id, i.title AS title, i.author AS author, i.format AS format, " +
            "i.location AS location, i.size_bytes AS sizeBytes, i.added_at AS addedAt, " +
            "s.name AS sourceName, p.percent AS progressPercent " +
            "FROM item i " +
            "LEFT JOIN source s ON s.id = i.source_id " +
            "LEFT JOIN progress p ON p.item_id = i.id " +
            "WHERE i.id = :id",
    )
    suspend fun findDetailById(id: Long): ItemDetailRow?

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
