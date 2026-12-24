package io.github.kouhinata.kouhi.core.database.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "source",
    foreignKeys = [
        ForeignKey(
            entity = PluginEntity::class,
            parentColumns = ["id"],
            childColumns = ["plugin_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["plugin_id"], name = "source_plugin_idx")],
)
data class SourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    @ColumnInfo(name = "plugin_id") val pluginId: Long?,
    val type: String,
    val name: String,
    val language: String?,
    val url: String?,
    val version: String?,
    @ColumnInfo(defaultValue = "1") val enabled: Boolean,
    @ColumnInfo(defaultValue = "working") val health: String,
    @ColumnInfo(name = "last_error") val lastError: String?,
    @ColumnInfo(name = "last_checked_at") val lastCheckedAt: Long?,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)
