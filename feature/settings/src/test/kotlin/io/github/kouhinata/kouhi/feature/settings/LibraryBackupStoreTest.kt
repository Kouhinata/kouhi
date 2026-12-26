package io.github.kouhinata.kouhi.feature.settings

import android.content.SharedPreferences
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
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LibraryBackupStoreTest {
    private class FakeDao : LibraryBackupDao {
        var items = emptyList<ItemEntity>()
        var groups = emptyList<LibraryGroupEntity>()
        var itemGroups = emptyList<ItemGroupEntity>()
        var tags = emptyList<TagEntity>()
        var itemTags = emptyList<ItemTagEntity>()
        var statuses = emptyList<StatusEntity>()
        var settings = emptyList<SettingEntity>()
        var itemCountValue = 0
        var readCalls = 0

        override suspend fun items(): List<ItemEntity> {
            readCalls++
            return items
        }

        override suspend fun groups(): List<LibraryGroupEntity> = groups

        override suspend fun itemGroups(): List<ItemGroupEntity> = itemGroups

        override suspend fun tags(): List<TagEntity> = tags

        override suspend fun itemTags(): List<ItemTagEntity> = itemTags

        override suspend fun statuses(): List<StatusEntity> = statuses

        override suspend fun settings(): List<SettingEntity> = settings

        override suspend fun itemCount(): Int = itemCountValue

        override suspend fun deleteAllItems(): Int = 0

        override suspend fun deleteAllGroups(): Int = 0

        override suspend fun deleteAllTags(): Int = 0

        override suspend fun deleteAllStatuses(): Int = 0

        override suspend fun deleteAllSettings(): Int = 0

        override suspend fun insertStatuses(rows: List<StatusEntity>) = Unit

        override suspend fun insertGroups(rows: List<LibraryGroupEntity>) = Unit

        override suspend fun insertTags(rows: List<TagEntity>) = Unit

        override suspend fun insertSettings(rows: List<SettingEntity>) = Unit

        override suspend fun insertItems(rows: List<ItemEntity>) = Unit

        override suspend fun insertItemGroups(rows: List<ItemGroupEntity>) = Unit

        override suspend fun insertItemTags(rows: List<ItemTagEntity>) = Unit
    }

    private class FakeSortStore(var stored: String? = null) : SettingsSortStore {
        val saved = ArrayList<String?>()
        val events = ArrayList<String>()

        override fun loadRaw(): String? = stored

        override fun saveRaw(value: String?) {
            saved += value
            events += "sort"
            stored = value
        }
    }

    private class CaptureReplacer : BackupDatabaseReplacer {
        var items: List<ItemEntity>? = null
        var groups: List<LibraryGroupEntity>? = null
        var itemGroups: List<ItemGroupEntity>? = null
        var tags: List<TagEntity>? = null
        var itemTags: List<ItemTagEntity>? = null
        var statuses: List<StatusEntity>? = null
        var settings: List<SettingEntity>? = null
        var calls = 0

        override suspend fun replace(
            items: List<ItemEntity>,
            groups: List<LibraryGroupEntity>,
            itemGroups: List<ItemGroupEntity>,
            tags: List<TagEntity>,
            itemTags: List<ItemTagEntity>,
            statuses: List<StatusEntity>,
            settings: List<SettingEntity>,
        ) {
            calls++
            this.items = items
            this.groups = groups
            this.itemGroups = itemGroups
            this.tags = tags
            this.itemTags = itemTags
            this.statuses = statuses
            this.settings = settings
        }
    }

    private fun sampleEntities(): FakeDao = FakeDao().apply {
        items = listOf(
            ItemEntity(
                id = 4L,
                title = "Ünïcode 書名",
                author = "Author",
                otherTitles = "Alt",
                type = "book",
                format = "epub",
                sourceId = 9L,
                location = "/files/imports/a.epub",
                coverPath = "/files/covers/a.jpg",
                sizeBytes = 12L,
                synopsis = "Line\nTab\tEquals = 100%",
                statusId = 2L,
                addedAt = 100L,
                updatedAt = 200L,
            ),
            ItemEntity(
                id = 5L,
                title = "No paths",
                author = null,
                otherTitles = null,
                type = "video",
                format = null,
                sourceId = null,
                location = null,
                coverPath = null,
                sizeBytes = null,
                synopsis = null,
                statusId = null,
                addedAt = 101L,
                updatedAt = 201L,
            ),
        )
        groups = listOf(
            LibraryGroupEntity(id = 1L, name = "Parent", parentId = null, sortOrder = 0, createdAt = 10L),
            LibraryGroupEntity(id = 2L, name = "Child", parentId = 1L, sortOrder = 1, createdAt = 11L),
        )
        itemGroups = listOf(ItemGroupEntity(itemId = 4L, groupId = 2L))
        tags = listOf(TagEntity(id = 1L, name = "favourite"), TagEntity(id = 2L, name = "クラシック"))
        itemTags = listOf(ItemTagEntity(itemId = 4L, tagId = 2L))
        statuses = listOf(
            StatusEntity(id = 1L, name = "Reading", sortOrder = 0),
            StatusEntity(id = 2L, name = "Finished", sortOrder = 1),
        )
        settings = listOf(SettingEntity(key = "theme", value = "system"))
        itemCountValue = 2
    }

    private fun sampleSnapshot(): LibrarySnapshot = LibrarySnapshot(
        items = listOf(
            BackupItem(
                id = 7L,
                title = "Restored",
                author = "Writer",
                otherTitles = "Other",
                type = "book",
                format = "epub",
                location = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fa.epub",
                coverPath = null,
                sizeBytes = 44L,
                synopsis = "Text = 100%",
                statusId = 1L,
                addedAt = 300L,
                updatedAt = 400L,
            ),
        ),
        groups = listOf(BackupGroup(id = 3L, name = "Shelf", parentId = null, sortOrder = 2, createdAt = 20L)),
        itemGroups = listOf(BackupItemGroup(itemId = 7L, groupId = 3L)),
        tags = listOf(BackupTag(id = 5L, name = "tag")),
        itemTags = listOf(BackupItemTag(itemId = 7L, tagId = 5L)),
        statuses = listOf(BackupStatus(id = 1L, name = "Reading", sortOrder = 0)),
        settings = listOf(BackupSetting(key = "theme", value = "light")),
        librarySortOrder = "author_asc",
    )

    @Test
    fun readSnapshotMapsEveryBackupTableAndTheSavedSortOrder() = runBlocking {
        val dao = sampleEntities()
        val sort = FakeSortStore("title_desc")
        val store = LibraryBackupStore(dao, sort, CaptureReplacer())

        val snapshot = store.readSnapshot()

        assertEquals(2, snapshot.items.size)
        val first = snapshot.items.first()
        assertEquals(4L, first.id)
        assertEquals("Ünïcode 書名", first.title)
        assertEquals("Author", first.author)
        assertEquals("Alt", first.otherTitles)
        assertEquals("book", first.type)
        assertEquals("epub", first.format)
        assertEquals("/files/imports/a.epub", first.location)
        assertEquals("/files/covers/a.jpg", first.coverPath)
        assertEquals(12L, first.sizeBytes)
        assertEquals("Line\nTab\tEquals = 100%", first.synopsis)
        assertEquals(2L, first.statusId)
        assertEquals(100L, first.addedAt)
        assertEquals(200L, first.updatedAt)
        assertNull(snapshot.items[1].author)
        assertNull(snapshot.items[1].location)
        assertNull(snapshot.items[1].coverPath)
        assertEquals(listOf(BackupGroup(1L, "Parent", null, 0, 10L), BackupGroup(2L, "Child", 1L, 1, 11L)), snapshot.groups)
        assertEquals(listOf(BackupItemGroup(4L, 2L)), snapshot.itemGroups)
        assertEquals(listOf(BackupTag(1L, "favourite"), BackupTag(2L, "クラシック")), snapshot.tags)
        assertEquals(listOf(BackupItemTag(4L, 2L)), snapshot.itemTags)
        assertEquals(
            listOf(BackupStatus(1L, "Reading", 0), BackupStatus(2L, "Finished", 1)),
            snapshot.statuses,
        )
        assertEquals(listOf(BackupSetting("theme", "system")), snapshot.settings)
        assertEquals("title_desc", snapshot.librarySortOrder)
    }

    @Test
    fun currentCountAndOwnedPathsReadTheMainItems() = runBlocking {
        val store = LibraryBackupStore(sampleEntities(), FakeSortStore(), CaptureReplacer())
        assertEquals(2, store.currentTitleCount())
        assertEquals(listOf("/files/imports/a.epub", "/files/covers/a.jpg"), store.currentOwnedPaths())
    }

    @Test
    fun replaceLibraryBuildsEntitiesClearsSourceLinksAndSavesSortAfterReplace() = runBlocking {
        val dao = FakeDao()
        val sort = FakeSortStore("old_sort")
        val replacer = CaptureReplacer()
        val store = LibraryBackupStore(dao, sort, BackupDatabaseReplacer { i, g, ig, t, it, s, se ->
            sort.events += "replace"
            replacer.replace(i, g, ig, t, it, s, se)
        })

        store.replaceLibrary(sampleSnapshot(), "author_asc")

        assertEquals(1, replacer.calls)
        val item = replacer.items!!.single()
        assertEquals(7L, item.id)
        assertEquals("Restored", item.title)
        assertEquals("Writer", item.author)
        assertEquals("Other", item.otherTitles)
        assertEquals("book", item.type)
        assertEquals("epub", item.format)
        assertNull(item.sourceId)
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fa.epub",
            item.location,
        )
        assertNull(item.coverPath)
        assertEquals(44L, item.sizeBytes)
        assertEquals("Text = 100%", item.synopsis)
        assertEquals(1L, item.statusId)
        assertEquals(300L, item.addedAt)
        assertEquals(400L, item.updatedAt)
        assertEquals(listOf(LibraryGroupEntity(3L, "Shelf", null, 2, 20L)), replacer.groups)
        assertEquals(listOf(ItemGroupEntity(7L, 3L)), replacer.itemGroups)
        assertEquals(listOf(TagEntity(5L, "tag")), replacer.tags)
        assertEquals(listOf(ItemTagEntity(7L, 5L)), replacer.itemTags)
        assertEquals(listOf(StatusEntity(1L, "Reading", 0)), replacer.statuses)
        assertEquals(listOf(SettingEntity("theme", "light")), replacer.settings)
        assertEquals(listOf("replace", "sort"), sort.events)
        assertEquals("author_asc", sort.stored)
    }

    @Test
    fun replaceLibraryClearsSavedSortWhenBackupHasNone() = runBlocking {
        val sort = FakeSortStore("title_desc")
        val store = LibraryBackupStore(FakeDao(), sort, CaptureReplacer())
        store.replaceLibrary(sampleSnapshot().copy(librarySortOrder = null), null)
        assertEquals(listOf<String?>(null), sort.saved)
        assertNull(sort.stored)
    }

    @Test
    fun failedReplaceDoesNotSaveTheSortOrder() = runBlocking {
        val sort = FakeSortStore("title_desc")
        val store = LibraryBackupStore(
            FakeDao(),
            sort,
            BackupDatabaseReplacer { _, _, _, _, _, _, _ -> throw IllegalStateException("transaction failed") },
        )
        try {
            store.replaceLibrary(sampleSnapshot(), "author_asc")
            fail("Expected the database failure to surface")
        } catch (error: IllegalStateException) {
            assertEquals("transaction failed", error.message)
        }
        assertTrue(sort.saved.isEmpty())
        assertEquals("title_desc", sort.stored)
    }

    @Test
    fun entityMappersKeepAllBackupFields() {
        val item = ItemEntity(
            id = 1L,
            title = "T",
            author = "A",
            otherTitles = "O",
            type = "book",
            format = "pdf",
            sourceId = 3L,
            location = "L",
            coverPath = "C",
            sizeBytes = 5L,
            synopsis = "S",
            statusId = 2L,
            addedAt = 6L,
            updatedAt = 7L,
        ).toBackup()
        assertEquals(
            BackupItem(1L, "T", "A", "O", "book", "pdf", "L", "C", 5L, "S", 2L, 6L, 7L),
            item,
        )
        assertEquals(BackupGroup(2L, "G", 1L, 4, 8L), LibraryGroupEntity(2L, "G", 1L, 4, 8L).toBackup())
        assertEquals(BackupItemGroup(1L, 2L), ItemGroupEntity(1L, 2L).toBackup())
        assertEquals(BackupTag(3L, "tag"), TagEntity(3L, "tag").toBackup())
        assertEquals(BackupItemTag(1L, 3L), ItemTagEntity(1L, 3L).toBackup())
        assertEquals(BackupStatus(4L, "Paused", 2), StatusEntity(4L, "Paused", 2).toBackup())
    }

    private class FakePreferences {
        val values = mutableMapOf<String, Any?>()
        val removed = ArrayList<String>()

        val shared: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> values[args[0] as String] as String? ?: args[1]
                "contains" -> values.containsKey(args[0] as String)
                "edit" -> newEditor()
                "toString" -> "FakePreferences"
                else -> throw UnsupportedOperationException("SharedPreferences.${method.name}")
            }
        } as SharedPreferences

        private fun newEditor(): SharedPreferences.Editor {
            val pending = HashMap<String, Any?>()
            val pendingRemovals = HashSet<String>()
            val holder = arrayOfNulls<SharedPreferences.Editor>(1)
            val editor = Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "putString" -> {
                        pending[args[0] as String] = args[1]
                        pendingRemovals -= args[0] as String
                        holder[0]
                    }
                    "remove" -> {
                        pending.remove(args[0] as String)
                        pendingRemovals += args[0] as String
                        holder[0]
                    }
                    "apply", "commit" -> {
                        for (key in pendingRemovals) {
                            if (values.remove(key) != null) removed += key
                        }
                        values.putAll(pending)
                        pending.clear()
                        pendingRemovals.clear()
                        if (method.name == "commit") true else null
                    }
                    "toString" -> "FakeEditor"
                    else -> throw UnsupportedOperationException("SharedPreferences.Editor.${method.name}")
                }
            } as SharedPreferences.Editor
            holder[0] = editor
            return editor
        }
    }

    @Test
    fun settingsSortStoreUsesTheLibraryPreferencesAndClearsWithNull() {
        assertEquals("kouhi_library", SharedPreferencesSettingsSortStore.PREFERENCES_NAME)
        assertEquals("sort_order", SharedPreferencesSettingsSortStore.KEY_SORT)
        val fake = FakePreferences()
        val store = SharedPreferencesSettingsSortStore(fake.shared)
        assertNull(store.loadRaw())

        store.saveRaw("title_desc")
        assertEquals("title_desc", fake.values[SharedPreferencesSettingsSortStore.KEY_SORT])
        assertEquals("title_desc", SharedPreferencesSettingsSortStore(fake.shared).loadRaw())

        store.saveRaw(null)
        assertFalse(fake.values.containsKey(SharedPreferencesSettingsSortStore.KEY_SORT))
        assertNull(SharedPreferencesSettingsSortStore(fake.shared).loadRaw())
        assertTrue(fake.removed.contains(SharedPreferencesSettingsSortStore.KEY_SORT))
    }
}
