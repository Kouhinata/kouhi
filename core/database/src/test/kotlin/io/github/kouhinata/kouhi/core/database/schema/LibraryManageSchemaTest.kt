package io.github.kouhinata.kouhi.core.database.schema

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import java.nio.file.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Proves the T-112 manage SQL works on the canonical main schema: renaming and deleting
 * group, tag and status rows changes only those rows and their links, while titles,
 * locations, covers, progress and bookmarks stay.
 */
class LibraryManageSchemaTest {
    private lateinit var tempDir: Path
    private val driver = BundledSQLiteDriver()

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("kouhi-manage-schema-test")
    }

    @After
    fun tearDown() {
        tempDir.toFile().deleteRecursively()
    }

    private fun <T> withConnection(name: String, block: (SQLiteConnection) -> T): T {
        val connection = driver.open(tempDir.resolve(name).toString())
        try {
            connection.execSQL("PRAGMA foreign_keys = ON")
            assertEquals(1, SchemaMigrator("main", 1).migrate(connection))
            assertEquals(1L, connection.queryLong("PRAGMA foreign_keys"))
            return block(connection)
        } finally {
            connection.close()
        }
    }

    private fun SQLiteConnection.insert(sql: String, vararg args: Any?): Long {
        prepare(sql).use { statement ->
            args.forEachIndexed { index, arg ->
                val bindIndex = index + 1
                when (arg) {
                    null -> statement.bindNull(bindIndex)
                    is Long -> statement.bindLong(bindIndex, arg)
                    is Int -> statement.bindLong(bindIndex, arg.toLong())
                    is Double -> statement.bindDouble(bindIndex, arg)
                    is String -> statement.bindText(bindIndex, arg)
                    else -> throw IllegalArgumentException("Unsupported argument: $arg")
                }
            }
            statement.step()
        }
        return queryLong("SELECT last_insert_rowid()")
    }

    private fun SQLiteConnection.execute(sql: String, vararg args: Any?) {
        prepare(sql).use { statement ->
            args.forEachIndexed { index, arg ->
                val bindIndex = index + 1
                when (arg) {
                    null -> statement.bindNull(bindIndex)
                    is Long -> statement.bindLong(bindIndex, arg)
                    is Int -> statement.bindLong(bindIndex, arg.toLong())
                    is Double -> statement.bindDouble(bindIndex, arg)
                    is String -> statement.bindText(bindIndex, arg)
                    else -> throw IllegalArgumentException("Unsupported argument: $arg")
                }
            }
            statement.step()
        }
    }

    private fun SQLiteConnection.insertItem(title: String, statusId: Long? = null): Long = insert(
        "INSERT INTO item (title, type, format, location, cover_path, status_id, added_at, updated_at) " +
            "VALUES (?, 'book', 'EPUB', ?, ?, ?, 10, 10)",
        title,
        "/app/imports/$title.epub",
        "/app/covers/$title.jpg",
        statusId,
    )

    private fun SQLiteConnection.assertLibraryIntact(itemCount: Int) {
        assertEquals(itemCount.toLong(), queryLong("SELECT COUNT(*) FROM item"))
        val titles = listOf(
            "The Glass Orchard",
            "Salt & Ember",
            "Nine Tides of Sora",
            "Paper Lanterns",
            "The Longest Monsoon",
        )
        for (title in titles) {
            val item = queryLong("SELECT id FROM item WHERE title = '$title'")
            assertEquals("/app/imports/$title.epub", queryText("SELECT location FROM item WHERE id = $item"))
            assertEquals("/app/covers/$title.jpg", queryText("SELECT cover_path FROM item WHERE id = $item"))
            assertEquals(50L, queryLong("SELECT CAST(percent * 100 AS INTEGER) FROM progress WHERE item_id = $item"))
            assertEquals(1L, queryLong("SELECT COUNT(*) FROM bookmark WHERE item_id = $item"))
            assertEquals(1L, queryLong("SELECT COUNT(*) FROM highlight WHERE item_id = $item"))
            assertEquals(1L, queryLong("SELECT COUNT(*) FROM item_setting WHERE item_id = $item AND key = 'font'"))
        }
        assertEquals(itemCount.toLong(), queryLong("SELECT COUNT(*) FROM progress"))
        assertTrue(queryStrings("PRAGMA foreign_key_check").isEmpty())
        assertEquals("ok", queryText("PRAGMA integrity_check"))
    }

    private fun seed(connection: SQLiteConnection): Map<String, Long> {
        val reading = connection.insert("INSERT INTO status (name, sort_order) VALUES ('Reading', 0)")
        val finished = connection.insert("INSERT INTO status (name, sort_order) VALUES ('Finished', 1)")
        val onHold = connection.insert("INSERT INTO status (name, sort_order) VALUES ('On Hold', 2)")
        val fantasy = connection.insert("INSERT INTO tag (name) VALUES ('Fantasy')")
        val longTag = connection.insert(
            "INSERT INTO tag (name) VALUES ('Literary fantasy with a very long name')",
        )
        val slowBurn = connection.insert("INSERT INTO tag (name) VALUES ('Slow burn')")
        val unusedTag = connection.insert("INSERT INTO tag (name) VALUES ('To reread')")
        val novels = connection.insert(
            "INSERT INTO library_group (name, parent_id, sort_order, created_at) VALUES ('Novels', NULL, 0, 10)",
        )
        val manga = connection.insert(
            "INSERT INTO library_group (name, parent_id, sort_order, created_at) VALUES ('Manga', NULL, 1, 10)",
        )
        val longGroup = connection.insert(
            "INSERT INTO library_group (name, parent_id, sort_order, created_at) VALUES (?, NULL, 2, 10)",
            "Literary fantasy book club reading list for long autumn evenings",
        )
        val titles = listOf(
            Triple("The Glass Orchard", novels, reading),
            Triple("Salt & Ember", novels, reading),
            Triple("Nine Tides of Sora", manga, finished),
            Triple("Paper Lanterns", longGroup, onHold),
            Triple("The Longest Monsoon", manga, finished),
        )
        val ids = titles.map { (title, groupId, statusId) ->
            val itemId = connection.insertItem(title, statusId)
            connection.insert("INSERT INTO item_group (item_id, group_id) VALUES (?, ?)", itemId, groupId)
            connection.insert(
                "INSERT INTO progress (item_id, position, percent, updated_at) VALUES (?, 'p', 0.5, 10)",
                itemId,
            )
            connection.insert(
                "INSERT INTO bookmark (item_id, position, label, created_at) VALUES (?, 'p', 'mark', 10)",
                itemId,
            )
            connection.insert(
                "INSERT INTO highlight (item_id, position, text, created_at) VALUES (?, 'p', 'h', 10)",
                itemId,
            )
            connection.insert(
                "INSERT INTO item_setting (item_id, key, value) VALUES (?, 'font', 'serif')",
                itemId,
            )
            itemId
        }
        connection.insert("INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)", ids[0], longTag)
        connection.insert("INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)", ids[1], slowBurn)
        connection.insert("INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)", ids[2], fantasy)
        connection.insert("INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)", ids[3], longTag)
        connection.insert("INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)", ids[4], fantasy)
        return mapOf(
            "reading" to reading,
            "finished" to finished,
            "onHold" to onHold,
            "fantasy" to fantasy,
            "longTag" to longTag,
            "slowBurn" to slowBurn,
            "unusedTag" to unusedTag,
            "novels" to novels,
            "manga" to manga,
            "longGroup" to longGroup,
        )
    }

    @Test
    fun deletingGroupRemovesOnlyTheGroupAndItsLinks() {
        withConnection("delete-group.db") { connection ->
            val ids = seed(connection)
            val novels = ids.getValue("novels")
            assertEquals(2L, connection.queryLong("SELECT COUNT(*) FROM item_group WHERE group_id = $novels"))

            // Same statement as GroupDao.deleteTopLevelGroup.
            connection.execute("DELETE FROM library_group WHERE id = ? AND parent_id IS NULL", novels)

            assertEquals(0L, connection.queryLong("SELECT COUNT(*) FROM library_group WHERE id = $novels"))
            assertEquals(0L, connection.queryLong("SELECT COUNT(*) FROM item_group WHERE group_id = $novels"))
            assertEquals(2L, connection.queryLong("SELECT COUNT(*) FROM library_group"))
            assertEquals(3L, connection.queryLong("SELECT COUNT(*) FROM item_group"))
            assertEquals(
                2L,
                connection.queryLong(
                    "SELECT COUNT(*) FROM item i WHERE NOT EXISTS " +
                        "(SELECT 1 FROM item_group g WHERE g.item_id = i.id)",
                ),
            )
            connection.assertLibraryIntact(5)
        }
    }

    @Test
    fun deletingTagRemovesOnlyThatTagFromTitles() {
        withConnection("delete-tag.db") { connection ->
            val ids = seed(connection)
            val fantasy = ids.getValue("fantasy")
            val longTag = ids.getValue("longTag")
            val first = connection.insertItem("Extra")
            connection.insert("INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)", first, fantasy)
            connection.insert("INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)", first, longTag)
            assertEquals(3L, connection.queryLong("SELECT COUNT(*) FROM item_tag WHERE tag_id = $fantasy"))

            // Same statement as OrganisationDao.deleteTag.
            connection.execute("DELETE FROM tag WHERE id = ?", fantasy)

            assertEquals(0L, connection.queryLong("SELECT COUNT(*) FROM tag WHERE id = $fantasy"))
            assertEquals(0L, connection.queryLong("SELECT COUNT(*) FROM item_tag WHERE tag_id = $fantasy"))
            assertEquals(3L, connection.queryLong("SELECT COUNT(*) FROM tag"))
            assertEquals(1L, connection.queryLong("SELECT COUNT(*) FROM item_tag WHERE item_id = $first AND tag_id = $longTag"))
            assertEquals(3L, connection.queryLong("SELECT COUNT(*) FROM item_tag WHERE tag_id = $longTag"))
            // Removing the extra row leaves the five-title sample intact.
            connection.execute("DELETE FROM item WHERE id = ?", first)
            connection.assertLibraryIntact(5)
        }
    }

    @Test
    fun deletingStatusClearsItemStatusAndKeepsProgress() {
        withConnection("delete-status.db") { connection ->
            val ids = seed(connection)
            val reading = ids.getValue("reading")
            val finished = ids.getValue("finished")
            val onHold = ids.getValue("onHold")
            assertEquals(2L, connection.queryLong("SELECT COUNT(*) FROM item WHERE status_id = $reading"))

            // Same statement as OrganisationDao.deleteStatus; FK ON DELETE SET NULL clears status_id.
            connection.execute("DELETE FROM status WHERE id = ?", reading)

            assertEquals(0L, connection.queryLong("SELECT COUNT(*) FROM status WHERE id = $reading"))
            assertEquals(0L, connection.queryLong("SELECT COUNT(*) FROM item WHERE status_id = $reading"))
            assertEquals(2L, connection.queryLong("SELECT COUNT(*) FROM item WHERE status_id IS NULL"))
            assertEquals(2L, connection.queryLong("SELECT COUNT(*) FROM status"))
            assertEquals(2L, connection.queryLong("SELECT COUNT(*) FROM item WHERE status_id = $finished"))
            assertEquals(1L, connection.queryLong("SELECT COUNT(*) FROM item WHERE status_id = $onHold"))

            // Zero-title statuses delete cleanly too.
            connection.execute("DELETE FROM status WHERE id = ?", onHold)
            assertEquals(1L, connection.queryLong("SELECT COUNT(*) FROM status"))
            connection.execute("DELETE FROM status WHERE id = ?", finished)
            assertEquals(0L, connection.queryLong("SELECT COUNT(*) FROM status"))
            assertEquals(5L, connection.queryLong("SELECT COUNT(*) FROM item WHERE status_id IS NULL"))
            connection.assertLibraryIntact(5)
        }
    }

    @Test
    fun renamingWorksAndKeepsCaseOnlyAndUniqueRules() {
        withConnection("rename.db") { connection ->
            val ids = seed(connection)
            val reading = ids.getValue("reading")
            val longGroupName = "Literary fantasy book club reading list for long autumn evenings"
            val shortGroupName = "Autumn club"
            assertEquals(64, longGroupName.length)

            // Same statements as GroupDao.renameTopLevelGroup and names-excluding query.
            val otherGroups = connection.queryStrings(
                "SELECT name FROM library_group WHERE parent_id IS NULL AND id != " +
                    "${ids.getValue("longGroup")} ORDER BY sort_order, id",
            )
            assertEquals(listOf("Novels", "Manga"), otherGroups)
            connection.execute(
                "UPDATE library_group SET name = ? WHERE id = ? AND parent_id IS NULL",
                shortGroupName,
                ids.getValue("longGroup"),
            )
            assertEquals(
                shortGroupName,
                connection.queryText("SELECT name FROM library_group WHERE id = ${ids.getValue("longGroup")}"),
            )
            assertEquals(1L, connection.queryLong("SELECT COUNT(*) FROM item_group WHERE group_id = ${ids.getValue("longGroup")}"))

            // Top-level group names carry no UNIQUE constraint; the app check is what blocks duplicates.
            connection.insert(
                "INSERT INTO library_group (name, parent_id, sort_order, created_at) VALUES ('Novels', NULL, 3, 10)",
            )
            assertEquals(2L, connection.queryLong("SELECT COUNT(*) FROM library_group WHERE parent_id IS NULL AND name = 'Novels' COLLATE NOCASE"))
            connection.execute("DELETE FROM library_group WHERE sort_order = 3 AND parent_id IS NULL")

            // Same statement as OrganisationDao.renameTag; the UNIQUE COLLATE NOCASE column rejects another tag's name.
            val fantasy = ids.getValue("fantasy")
            connection.execute("UPDATE tag SET name = 'Classic' WHERE id = ?", fantasy)
            assertEquals("Classic", connection.queryText("SELECT name FROM tag WHERE id = $fantasy"))
            expectThrows(Throwable::class.java) {
                connection.execute("UPDATE tag SET name = 'slow burn' WHERE id = ?", fantasy)
            }
            assertEquals("Classic", connection.queryText("SELECT name FROM tag WHERE id = $fantasy"))

            // Same statement as OrganisationDao.renameStatus; changing only capitals on the same row is allowed.
            connection.execute("UPDATE status SET name = 'reading' WHERE id = ?", reading)
            assertEquals("reading", connection.queryText("SELECT name FROM status WHERE id = $reading"))
            expectThrows(Throwable::class.java) {
                connection.execute("UPDATE status SET name = 'FINISHED' WHERE id = ?", reading)
            }
            assertEquals("reading", connection.queryText("SELECT name FROM status WHERE id = $reading"))
            assertTrue(connection.queryStrings("PRAGMA foreign_key_check").isEmpty())
        }
    }

    @Test
    fun countsMatchTheGroupTagAndStatusQueries() {
        withConnection("counts.db") { connection ->
            val ids = seed(connection)
            assertEquals(
                2L,
                connection.queryLong("SELECT COUNT(*) FROM item_group WHERE group_id = ${ids.getValue("novels")}"),
            )
            assertEquals(
                0L,
                connection.queryLong("SELECT COUNT(*) FROM item_tag WHERE tag_id = ${ids.getValue("unusedTag")}"),
            )
            assertEquals(
                2L,
                connection.queryLong("SELECT COUNT(*) FROM item_tag WHERE tag_id = ${ids.getValue("fantasy")}"),
            )
            assertEquals(
                2L,
                connection.queryLong("SELECT COUNT(*) FROM item WHERE status_id = ${ids.getValue("reading")}"),
            )
            assertEquals(
                1L,
                connection.queryLong("SELECT COUNT(*) FROM item WHERE status_id = ${ids.getValue("onHold")}"),
            )
            assertNull(connection.queryText("SELECT name FROM library_group WHERE id = 9999"))
        }
    }
}
