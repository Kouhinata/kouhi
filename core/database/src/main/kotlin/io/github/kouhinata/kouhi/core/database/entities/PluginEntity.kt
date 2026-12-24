package io.github.kouhinata.kouhi.core.database.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "plugin",
    foreignKeys = [
        ForeignKey(
            entity = PluginRepoEntity::class,
            parentColumns = ["id"],
            childColumns = ["repo_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["repo_id"], name = "plugin_repo_idx")],
)
data class PluginEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    @ColumnInfo(name = "repo_id") val repoId: Long?,
    val type: String,
    val identifier: String,
    val name: String,
    val version: String?,
    val language: String?,
    val signature: String?,
    @ColumnInfo(defaultValue = "1") val enabled: Boolean,
    @ColumnInfo(name = "installed_at") val installedAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
