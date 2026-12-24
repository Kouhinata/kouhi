package io.github.kouhinata.kouhi.core.database.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "item",
    foreignKeys = [
        ForeignKey(
            entity = SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = StatusEntity::class,
            parentColumns = ["id"],
            childColumns = ["status_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["title"], name = "item_title_idx"),
        Index(value = ["source_id"], name = "item_source_idx"),
        Index(value = ["status_id"], name = "item_status_idx"),
        Index(value = ["added_at"], name = "item_added_idx"),
    ],
)
data class ItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val title: String,
    val author: String?,
    @ColumnInfo(name = "other_titles") val otherTitles: String?,
    val type: String,
    val format: String?,
    @ColumnInfo(name = "source_id") val sourceId: Long?,
    val location: String?,
    @ColumnInfo(name = "cover_path") val coverPath: String?,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long?,
    val synopsis: String?,
    @ColumnInfo(name = "status_id") val statusId: Long?,
    @ColumnInfo(name = "added_at") val addedAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
