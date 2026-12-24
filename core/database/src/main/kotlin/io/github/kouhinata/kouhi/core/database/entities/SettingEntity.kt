package io.github.kouhinata.kouhi.core.database.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "setting")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)
