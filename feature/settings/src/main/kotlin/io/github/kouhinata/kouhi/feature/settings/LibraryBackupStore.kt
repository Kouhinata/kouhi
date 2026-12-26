package io.github.kouhinata.kouhi.feature.settings

import io.github.kouhinata.kouhi.core.database.LibraryBackupDao
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemTagEntity
import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.SettingEntity
import io.github.kouhinata.kouhi.core.database.entities.StatusEntity
import io.github.kouhinata.kouhi.core.database.entities.TagEntity
import io.github.kouhinata.kouhi.core.repository.BackupGroup
import io.github.kouhinata.kouhi.core.repository.BackupItem
import io.github.kouhinata.kouhi.core.repository.BackupItemGroup
import io.github.kouhinata.kouhi.core.repository.BackupItemTag
import io.github.kouhinata.kouhi.core.repository.BackupSetting
import io.github.kouhinata.kouhi.core.repository.BackupStatus
import io.github.kouhinata.kouhi.core.repository.BackupTag
import io.github.kouhinata.kouhi.core.repository.LibrarySnapshot
import io.github.kouhinata.kouhi.core.repository.LibraryStore

/** Performs the one-transaction swap of the T-109 tables in the main database. */
fun interface BackupDatabaseReplacer {
    suspend fun replace(
        items: List<ItemEntity>,
        groups: List<LibraryGroupEntity>,
        itemGroups: List<ItemGroupEntity>,
        tags: List<TagEntity>,
        itemTags: List<ItemTagEntity>,
        statuses: List<StatusEntity>,
        settings: List<SettingEntity>,
    )
}

/**
 * Reads the main library database and the saved Library sort order for backup, and swaps
 * them for restore. Only the T-109 tables are read or replaced; Mitsuki is never touched.
 */
class LibraryBackupStore(
    private val dao: LibraryBackupDao,
    private val sortStore: SettingsSortStore,
    private val replacer: BackupDatabaseReplacer,
) : LibraryStore {
    suspend fun readSnapshot(): LibrarySnapshot = LibrarySnapshot(
        items = dao.items().map { it.toBackup() },
        groups = dao.groups().map { it.toBackup() },
        itemGroups = dao.itemGroups().map { it.toBackup() },
        tags = dao.tags().map { it.toBackup() },
        itemTags = dao.itemTags().map { it.toBackup() },
        statuses = dao.statuses().map { it.toBackup() },
        settings = dao.settings().map { BackupSetting(key = it.key, value = it.value) },
        librarySortOrder = sortStore.loadRaw(),
    )

    override suspend fun currentTitleCount(): Int = dao.itemCount()

    override suspend fun currentOwnedPaths(): List<String> =
        dao.items().flatMap { item -> listOfNotNull(item.location, item.coverPath) }

    override suspend fun replaceLibrary(snapshot: LibrarySnapshot, librarySortOrder: String?) {
        val statuses = snapshot.statuses.map {
            StatusEntity(id = it.id, name = it.name, sortOrder = it.sortOrder)
        }
        val groups = snapshot.groups.map {
            LibraryGroupEntity(
                id = it.id,
                name = it.name,
                parentId = it.parentId,
                sortOrder = it.sortOrder,
                createdAt = it.createdAt,
            )
        }
        val tags = snapshot.tags.map { TagEntity(id = it.id, name = it.name) }
        val settings = snapshot.settings.map { SettingEntity(key = it.key, value = it.value) }
        val items = snapshot.items.map {
            ItemEntity(
                id = it.id,
                title = it.title,
                author = it.author,
                otherTitles = it.otherTitles,
                type = it.type,
                format = it.format,
                sourceId = null,
                location = it.location,
                coverPath = it.coverPath,
                sizeBytes = it.sizeBytes,
                synopsis = it.synopsis,
                statusId = it.statusId,
                addedAt = it.addedAt,
                updatedAt = it.updatedAt,
            )
        }
        val itemGroups = snapshot.itemGroups.map { ItemGroupEntity(itemId = it.itemId, groupId = it.groupId) }
        val itemTags = snapshot.itemTags.map { ItemTagEntity(itemId = it.itemId, tagId = it.tagId) }
        replacer.replace(
            items = items,
            groups = groups,
            itemGroups = itemGroups,
            tags = tags,
            itemTags = itemTags,
            statuses = statuses,
            settings = settings,
        )
        sortStore.saveRaw(librarySortOrder)
    }
}

internal fun ItemEntity.toBackup(): BackupItem = BackupItem(
    id = id,
    title = title,
    author = author,
    otherTitles = otherTitles,
    type = type,
    format = format,
    location = location,
    coverPath = coverPath,
    sizeBytes = sizeBytes,
    synopsis = synopsis,
    statusId = statusId,
    addedAt = addedAt,
    updatedAt = updatedAt,
)

internal fun LibraryGroupEntity.toBackup(): BackupGroup = BackupGroup(
    id = id,
    name = name,
    parentId = parentId,
    sortOrder = sortOrder,
    createdAt = createdAt,
)

internal fun ItemGroupEntity.toBackup(): BackupItemGroup = BackupItemGroup(
    itemId = itemId,
    groupId = groupId,
)

internal fun TagEntity.toBackup(): BackupTag = BackupTag(id = id, name = name)

internal fun ItemTagEntity.toBackup(): BackupItemTag = BackupItemTag(itemId = itemId, tagId = tagId)

internal fun StatusEntity.toBackup(): BackupStatus = BackupStatus(
    id = id,
    name = name,
    sortOrder = sortOrder,
)
