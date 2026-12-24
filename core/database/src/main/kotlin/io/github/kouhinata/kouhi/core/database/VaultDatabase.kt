package io.github.kouhinata.kouhi.core.database

import androidx.room3.Database
import io.github.kouhinata.kouhi.core.database.entities.VaultStateEntity

@Database(
    entities = [VaultStateEntity::class],
    version = SchemaVersions.VAULT,
    exportSchema = true,
)
abstract class VaultDatabase : KouhiRoomDatabase()
