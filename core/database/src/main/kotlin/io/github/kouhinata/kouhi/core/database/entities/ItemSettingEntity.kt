package io.github.kouhinata.kouhi.core.database.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey

@Entity(
    tableName = "item_setting",
    primaryKeys = ["item_id", "key"],
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ItemSettingEntity(
    @ColumnInfo(name = "item_id") val itemId: Long,
    val key: String,
    val value: String,
)
