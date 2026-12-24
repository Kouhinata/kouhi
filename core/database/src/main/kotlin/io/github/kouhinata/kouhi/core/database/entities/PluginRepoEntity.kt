package io.github.kouhinata.kouhi.core.database.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "plugin_repo")
data class PluginRepoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val url: String,
    val name: String?,
    @ColumnInfo(name = "added_at") val addedAt: Long,
    @ColumnInfo(name = "last_checked_at") val lastCheckedAt: Long?,
)
