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

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: ItemEntity): Long
}
