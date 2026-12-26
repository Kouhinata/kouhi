package io.github.kouhinata.kouhi.core.database

import androidx.room3.Database
import io.github.kouhinata.kouhi.core.database.entities.BookmarkEntity
import io.github.kouhinata.kouhi.core.database.entities.ChapterEntity
import io.github.kouhinata.kouhi.core.database.entities.DownloadEntity
import io.github.kouhinata.kouhi.core.database.entities.HighlightEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemSettingEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemTagEntity
import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.PluginEntity
import io.github.kouhinata.kouhi.core.database.entities.PluginRepoEntity
import io.github.kouhinata.kouhi.core.database.entities.ProgressEntity
import io.github.kouhinata.kouhi.core.database.entities.SettingEntity
import io.github.kouhinata.kouhi.core.database.entities.SourceEntity
import io.github.kouhinata.kouhi.core.database.entities.StatusEntity
import io.github.kouhinata.kouhi.core.database.entities.TagEntity

@Database(
    entities = [
        SettingEntity::class,
        StatusEntity::class,
        TagEntity::class,
        LibraryGroupEntity::class,
        PluginRepoEntity::class,
        PluginEntity::class,
        SourceEntity::class,
        ItemEntity::class,
        ItemGroupEntity::class,
        ItemTagEntity::class,
        ChapterEntity::class,
        ProgressEntity::class,
        BookmarkEntity::class,
        HighlightEntity::class,
        DownloadEntity::class,
        ItemSettingEntity::class,
    ],
    version = SchemaVersions.MAIN,
    exportSchema = true,
)
abstract class KouhiDatabase : KouhiRoomDatabase() {
    abstract fun itemDao(): ItemDao
    abstract fun groupDao(): GroupDao
    abstract fun organisationDao(): OrganisationDao
    abstract fun libraryBackupDao(): LibraryBackupDao
}
