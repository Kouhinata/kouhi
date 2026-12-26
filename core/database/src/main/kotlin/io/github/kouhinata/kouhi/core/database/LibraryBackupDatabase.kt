package io.github.kouhinata.kouhi.core.database

import androidx.room3.withWriteTransaction
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemTagEntity
import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.SettingEntity
import io.github.kouhinata.kouhi.core.database.entities.StatusEntity
import io.github.kouhinata.kouhi.core.database.entities.TagEntity

/**
 * Orders groups so every parent is inserted before its children for the self-referencing
 * foreign key. A validated backup has no cycles or missing parents; anything odd is kept
 * at the end so SQLite rejects it instead of silently dropping rows.
 */
internal fun orderGroupsParentFirst(groups: List<LibraryGroupEntity>): List<LibraryGroupEntity> {
    if (groups.size <= 1) return groups
    val byParent = LinkedHashMap<Long?, MutableList<LibraryGroupEntity>>()
    for (group in groups) {
        byParent.getOrPut(group.parentId) { ArrayList() } += group
    }
    val ordered = ArrayList<LibraryGroupEntity>(groups.size)
    val pending = ArrayDeque<LibraryGroupEntity>()
    byParent.remove(null)?.sortedBy { it.id }?.let { pending.addAll(it) }
    while (pending.isNotEmpty()) {
        val group = pending.removeFirst()
        ordered += group
        byParent.remove(group.id)?.sortedBy { it.id }?.let { pending.addAll(it) }
    }
    if (ordered.size != groups.size) {
        val placed = ordered.mapTo(HashSet()) { it.id }
        ordered += groups.filter { it.id !in placed }
    }
    return ordered
}

/**
 * Replaces every T-109 table in one write transaction (FR-052). Deleting items first lets
 * SQLite foreign-key cascades clear progress, bookmarks and other child rows of the old
 * library before the restored rows are inserted; nothing outside these tables is touched.
 */
suspend fun KouhiDatabase.replaceLibraryBackup(
    items: List<ItemEntity>,
    groups: List<LibraryGroupEntity>,
    itemGroups: List<ItemGroupEntity>,
    tags: List<TagEntity>,
    itemTags: List<ItemTagEntity>,
    statuses: List<StatusEntity>,
    settings: List<SettingEntity>,
) {
    val dao = libraryBackupDao()
    withWriteTransaction {
        dao.deleteAllItems()
        dao.deleteAllGroups()
        dao.deleteAllTags()
        dao.deleteAllStatuses()
        dao.deleteAllSettings()
        if (statuses.isNotEmpty()) dao.insertStatuses(statuses.sortedBy { it.id })
        val orderedGroups = orderGroupsParentFirst(groups)
        if (orderedGroups.isNotEmpty()) dao.insertGroups(orderedGroups)
        if (tags.isNotEmpty()) dao.insertTags(tags.sortedBy { it.id })
        if (settings.isNotEmpty()) dao.insertSettings(settings.sortedBy { it.key })
        if (items.isNotEmpty()) dao.insertItems(items.sortedBy { it.id })
        if (itemGroups.isNotEmpty()) {
            dao.insertItemGroups(itemGroups.sortedWith(compareBy({ it.itemId }, { it.groupId })))
        }
        if (itemTags.isNotEmpty()) {
            dao.insertItemTags(itemTags.sortedWith(compareBy({ it.itemId }, { it.tagId })))
        }
    }
}
