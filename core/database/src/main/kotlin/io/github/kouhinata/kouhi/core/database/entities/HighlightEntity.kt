package io.github.kouhinata.kouhi.core.database.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "highlight",
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapter_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["item_id", "position"], name = "highlight_item_idx")],
)
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    @ColumnInfo(name = "item_id") val itemId: Long,
    @ColumnInfo(name = "chapter_id") val chapterId: Long?,
    val position: String,
    val text: String,
    val note: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
