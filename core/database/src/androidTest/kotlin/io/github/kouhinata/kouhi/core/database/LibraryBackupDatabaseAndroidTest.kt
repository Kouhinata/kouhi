package io.github.kouhinata.kouhi.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.ItemTagEntity
import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import io.github.kouhinata.kouhi.core.database.entities.SettingEntity
import io.github.kouhinata.kouhi.core.database.entities.StatusEntity
import io.github.kouhinata.kouhi.core.database.entities.TagEntity
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Proves restore replacement works and rolls back on a real Android database (T-109 F-06). */
@RunWith(AndroidJUnit4::class)
class LibraryBackupDatabaseAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun <T> withDatabase(block: suspend (KouhiDatabase) -> T): T {
        val name = "kouhi-backup-test-${UUID.randomUUID()}.db"
        val database = KouhiDatabases.openMain(context, name)
        try {
            return runBlocking { block(database) }
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(name)
        }
    }

    private fun item(id: Long, title: String, statusId: Long? = null) = ItemEntity(
        id = id,
        title = title,
        author = null,
        otherTitles = null,
        type = "book",
        format = "epub",
        sourceId = null,
        location = null,
        coverPath = null,
        sizeBytes = null,
        synopsis = null,
        statusId = statusId,
        addedAt = 100L + id,
        updatedAt = 200L + id,
    )

    private fun group(id: Long, name: String, parentId: Long? = null) = LibraryGroupEntity(
        id = id,
        name = name,
        parentId = parentId,
        sortOrder = 0,
        createdAt = 10L + id,
    )

    @Test
    fun replacesEveryBackupTableAndOrdersParentsBeforeChildren() = withDatabase { database ->
        val dao = database.libraryBackupDao()
        dao.insertStatuses(listOf(StatusEntity(1, "Old status", 0)))
        dao.insertTags(listOf(TagEntity(1, "Old tag")))
        dao.insertGroups(listOf(group(1, "Old group")))
        dao.insertSettings(listOf(SettingEntity("old", "value")))
        dao.insertItems(listOf(item(1, "Old title", statusId = 1)))
        dao.insertItemGroups(listOf(ItemGroupEntity(1, 1)))
        dao.insertItemTags(listOf(ItemTagEntity(1, 1)))

        val statuses = listOf(StatusEntity(7, "Finished", 2), StatusEntity(3, "Reading", 1))
        val tags = listOf(TagEntity(9, "Space"), TagEntity(4, "Classic"))
        val groups = listOf(
            group(30, "Grandchild", parentId = 20),
            group(20, "Child", parentId = 10),
            group(10, "Root"),
            group(5, "Other root"),
        )
        val items = listOf(item(8, "Later", statusId = 7), item(2, "Earlier", statusId = 3))
        val itemGroups = listOf(
            ItemGroupEntity(8, 30),
            ItemGroupEntity(2, 20),
            ItemGroupEntity(2, 10),
            ItemGroupEntity(8, 5),
        )
        val itemTags = listOf(ItemTagEntity(8, 9), ItemTagEntity(2, 4))
        val settings = listOf(SettingEntity("zeta", "z"), SettingEntity("alpha", "a"))

        database.replaceLibraryBackup(
            items = items,
            groups = groups,
            itemGroups = itemGroups,
            tags = tags,
            itemTags = itemTags,
            statuses = statuses,
            settings = settings,
        )

        assertEquals(statuses.sortedBy { it.id }, dao.statuses())
        assertEquals(groups.sortedBy { it.id }, dao.groups())
        assertEquals(tags.sortedBy { it.id }, dao.tags())
        assertEquals(items.sortedBy { it.id }, dao.items())
        assertEquals(itemGroups.sortedWith(compareBy({ it.itemId }, { it.groupId })), dao.itemGroups())
        assertEquals(itemTags.sortedWith(compareBy({ it.itemId }, { it.tagId })), dao.itemTags())
        assertEquals(settings.sortedBy { it.key }, dao.settings())
    }

    @Test
    fun failedReplacementRollsBackAndKeepsThePreviousLibrary() = withDatabase { database ->
        val dao = database.libraryBackupDao()
        val oldStatuses = listOf(StatusEntity(1, "Reading", 0))
        val oldTags = listOf(TagEntity(2, "Fantasy"))
        val oldGroups = listOf(group(3, "Series"))
        val oldItems = listOf(item(4, "Kept title", statusId = 1))
        val oldItemGroups = listOf(ItemGroupEntity(4, 3))
        val oldItemTags = listOf(ItemTagEntity(4, 2))
        val oldSettings = listOf(SettingEntity("theme", "dark"))
        database.replaceLibraryBackup(
            items = oldItems,
            groups = oldGroups,
            itemGroups = oldItemGroups,
            tags = oldTags,
            itemTags = oldItemTags,
            statuses = oldStatuses,
            settings = oldSettings,
        )

        val failure = runCatching {
            database.replaceLibraryBackup(
                items = listOf(item(50, "New title", statusId = 51)),
                // The orphan is placed last by parent-first ordering, so earlier inserts
                // (statuses, tags, the valid root group) must be rolled back with it.
                groups = listOf(group(52, "New root"), group(53, "Orphan", parentId = 999)),
                itemGroups = listOf(ItemGroupEntity(50, 52)),
                tags = listOf(TagEntity(54, "New tag")),
                itemTags = listOf(ItemTagEntity(50, 54)),
                statuses = listOf(StatusEntity(51, "New status", 0)),
                settings = listOf(SettingEntity("theme", "light")),
            )
        }.exceptionOrNull()

        assertNotNull(failure)
        assertEquals(oldStatuses, dao.statuses())
        assertEquals(oldTags, dao.tags())
        assertEquals(oldGroups, dao.groups())
        assertEquals(oldItems, dao.items())
        assertEquals(oldItemGroups, dao.itemGroups())
        assertEquals(oldItemTags, dao.itemTags())
        assertEquals(oldSettings, dao.settings())
    }
}
