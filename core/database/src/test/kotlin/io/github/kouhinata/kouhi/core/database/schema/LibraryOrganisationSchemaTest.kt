package io.github.kouhinata.kouhi.core.database.schema

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import java.nio.file.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Proves the canonical main schema supports the T-107 Select-mode SQL:
 * item deletion cascades to every child table without leaving orphans and keeps
 * status, tag and group rows; status and tag names are unique ignoring case; membership
 * updates (status assignment, group replace, tag add) follow the DAO statements.
 */
class LibraryOrganisationSchemaTest {
    private lateinit var tempDir: Path
    private val driver = BundledSQLiteDriver()

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("kouhi-org-schema-test")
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

    private fun SQLiteConnection.insertItem(
        title: String,
        statusId: Long? = null,
    ): Long = insert(
        "INSERT INTO item (title, type, format, location, cover_path, status_id, added_at, updated_at) " +
            "VALUES (?, 'book', 'EPUB', ?, ?, ?, 10, 10)",
        title,
        "/app/imports/$title.epub",
        "/app/covers/$title.jpg",
        statusId,
    )

    private fun SQLiteConnection.lookupGroupId(name: String): Long? =
        prepare(
            "SELECT id FROM library_group WHERE parent_id IS NULL AND name = ? COLLATE NOCASE ORDER BY id LIMIT 1",
        ).use { statement ->
            statement.bindText(1, name)
            if (statement.step()) statement.getLong(0) else null
        }

    @Test
    fun deletingItemsCascadesEveryChildRowAndKeepsOrganisationRows() {
        withConnection("cascade.db") { connection ->
            val statusId = connection.insert(
                "INSERT INTO status (name, sort_order) VALUES (?, ?)",
                "Reading",
                0L,
            )
            val tagId = connection.insert("INSERT INTO tag (name) VALUES (?)", "Fantasy")
            val groupId = connection.insert(
                "INSERT INTO library_group (name, parent_id, sort_order, created_at) VALUES (?, NULL, 0, 10)",
                "Novels",
            )
            val doomed = connection.insertItem("Doomed", statusId = statusId)
            val kept = connection.insertItem("Kept", statusId = statusId)
            for (itemId in listOf(doomed, kept)) {
                connection.insert("INSERT INTO item_group (item_id, group_id) VALUES (?, ?)", itemId, groupId)
                connection.insert("INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)", itemId, tagId)
                connection.insert("INSERT INTO chapter (item_id, position, title) VALUES (?, 1, 'One')", itemId)
                connection.insert(
                    "INSERT INTO progress (item_id, position, percent, updated_at) VALUES (?, 'p', 0.5, 10)",
                    itemId,
                )
                connection.insert("INSERT INTO bookmark (item_id, position, created_at) VALUES (?, 'p', 10)", itemId)
                connection.insert(
                    "INSERT INTO highlight (item_id, position, text, created_at) VALUES (?, 'p', 't', 10)",
                    itemId,
                )
                connection.insert(
                    "INSERT INTO download (item_id, local_path, created_at, updated_at) VALUES (?, '/dl/x', 10, 10)",
                    itemId,
                )
                connection.insert(
                    "INSERT INTO item_setting (item_id, key, value) VALUES (?, 'font', 'serif')",
                    itemId,
                )
            }

            // Same statement as ItemDao.deleteByIds, including an id that is not in the table.
            connection.execute("DELETE FROM item WHERE id IN (?, ?)", doomed, 9999L)

            val childTables = listOf(
                "item_group",
                "item_tag",
                "chapter",
                "progress",
                "bookmark",
                "highlight",
                "download",
                "item_setting",
            )
            for (table in childTables) {
                assertEquals("$table rows for kept", 1L, connection.queryLong("SELECT count(*) FROM $table WHERE item_id = $kept"))
                assertEquals("$table rows for doomed", 0L, connection.queryLong("SELECT count(*) FROM $table WHERE item_id = $doomed"))
            }
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM item"))
            assertEquals(0L, connection.queryLong("SELECT count(*) FROM item WHERE id = $doomed"))
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM status WHERE id = $statusId AND name = 'Reading'"))
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM tag WHERE id = $tagId"))
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM library_group WHERE id = $groupId"))
            assertEquals(statusId, connection.queryLong("SELECT status_id FROM item WHERE id = $kept"))
            assertTrue(connection.queryStrings("PRAGMA foreign_key_check").isEmpty())
            assertEquals("ok", connection.queryText("PRAGMA integrity_check"))
        }
    }

    @Test
    fun statusAndTagNamesAreUniqueIgnoringCaseAndGroupLookupIgnoresCase() {
        withConnection("names.db") { connection ->
            connection.insert("INSERT INTO status (name, sort_order) VALUES ('Reading', 0)")
            connection.insert("INSERT INTO tag (name) VALUES ('Fantasy')")
            connection.insert(
                "INSERT INTO library_group (name, parent_id, sort_order, created_at) VALUES ('Novels', NULL, 0, 10)",
            )

            expectThrows(Throwable::class.java) {
                connection.execSQL("INSERT INTO status (name, sort_order) VALUES ('reading', 1)")
            }
            expectThrows(Throwable::class.java) {
                connection.execSQL("INSERT INTO tag (name) VALUES ('FANTASY')")
            }
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM status"))
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM tag"))

            assertNotNull(connection.lookupGroupId("nOvElS"))
            assertNull(connection.lookupGroupId("Manga"))
        }
    }

    @Test
    fun organisationUpdatesAssignClearTagsAndReplaceGroupsWithoutOrphans() {
        withConnection("updates.db") { connection ->
            val first = connection.insertItem("First")
            val second = connection.insertItem("Second")
            val third = connection.insertItem("Third")
            val reading = connection.insert(
                "INSERT INTO status (name, sort_order) VALUES (?, ?)",
                "Reading",
                0L,
            )
            val finished = connection.insert(
                "INSERT INTO status (name, sort_order) VALUES (?, ?)",
                "Finished",
                1L,
            )
            val novels = connection.insert(
                "INSERT INTO library_group (name, parent_id, sort_order, created_at) VALUES (?, NULL, 0, 10)",
                "Novels",
            )
            val manga = connection.insert(
                "INSERT INTO library_group (name, parent_id, sort_order, created_at) VALUES (?, NULL, 1, 10)",
                "Manga",
            )
            val fantasy = connection.insert("INSERT INTO tag (name) VALUES (?)", "Fantasy")
            val classic = connection.insert("INSERT INTO tag (name) VALUES (?)", "Classic")

            // Same statements as OrganisationDao.updateItemStatus / insertItemTag.
            connection.execute(
                "UPDATE item SET status_id = ?, updated_at = ? WHERE id IN (?, ?)",
                reading,
                20L,
                first,
                second,
            )
            assertEquals(reading, connection.queryLong("SELECT status_id FROM item WHERE id = $first"))
            assertEquals(reading, connection.queryLong("SELECT status_id FROM item WHERE id = $second"))
            assertEquals(0L, connection.queryLong("SELECT count(*) FROM item WHERE id = $third AND status_id IS NOT NULL"))
            connection.execute(
                "UPDATE item SET status_id = ?, updated_at = ? WHERE id IN (?)",
                null,
                21L,
                first,
            )
            assertEquals(0L, connection.queryLong("SELECT count(*) FROM item WHERE id = $first AND status_id IS NOT NULL"))
            assertEquals(reading, connection.queryLong("SELECT status_id FROM item WHERE id = $second"))
            connection.execute(
                "UPDATE item SET status_id = ?, updated_at = ? WHERE id IN (?)",
                finished,
                22L,
                first,
            )
            assertEquals(finished, connection.queryLong("SELECT status_id FROM item WHERE id = $first"))

            // Grouping replaces old shelves: add the new group first, then drop other groups.
            for (itemId in listOf(first, second)) {
                connection.insert(
                    "INSERT OR IGNORE INTO item_group (item_id, group_id) VALUES (?, ?)",
                    itemId,
                    novels,
                )
            }
            for (itemId in listOf(first, second)) {
                connection.insert(
                    "INSERT OR IGNORE INTO item_group (item_id, group_id) VALUES (?, ?)",
                    itemId,
                    manga,
                )
            }
            connection.execute(
                "DELETE FROM item_group WHERE item_id IN (?, ?) AND group_id != ?",
                first,
                second,
                manga,
            )
            assertEquals(2L, connection.queryLong("SELECT count(*) FROM item_group WHERE group_id = $manga"))
            assertEquals(0L, connection.queryLong("SELECT count(*) FROM item_group WHERE group_id = $novels"))

            // Tagging adds memberships and ignores a repeated add.
            connection.insert("INSERT OR IGNORE INTO item_tag (item_id, tag_id) VALUES (?, ?)", first, fantasy)
            connection.insert("INSERT OR IGNORE INTO item_tag (item_id, tag_id) VALUES (?, ?)", first, fantasy)
            connection.insert("INSERT OR IGNORE INTO item_tag (item_id, tag_id) VALUES (?, ?)", second, classic)
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM item_tag WHERE item_id = $first"))
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM item_tag WHERE item_id = $first AND tag_id = $fantasy"))

            connection.execute("DELETE FROM item WHERE id IN (?)", first)
            assertEquals(0L, connection.queryLong("SELECT count(*) FROM item_tag WHERE item_id = $first"))
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM item_tag WHERE item_id = $second AND tag_id = $classic"))
            assertEquals(0L, connection.queryLong("SELECT count(*) FROM item_group WHERE item_id = $first"))
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM item_group WHERE item_id = $second AND group_id = $manga"))
            assertEquals(2L, connection.queryLong("SELECT count(*) FROM status"))
            assertEquals(2L, connection.queryLong("SELECT count(*) FROM tag"))
            assertEquals(2L, connection.queryLong("SELECT count(*) FROM library_group"))
            assertTrue(connection.queryStrings("PRAGMA foreign_key_check").isEmpty())
            assertEquals("ok", connection.queryText("PRAGMA integrity_check"))
        }
    }

    @Test
    fun transactionsRollBackPartialChunkedDeletesAndOrganiseWrites() {
        withConnection("transactions.db") { connection ->
            val tagId = connection.insert("INSERT INTO tag (name) VALUES (?)", "Fantasy")
            val ids = (1..4).map { index -> connection.insertItem("Item $index") }
            connection.insert("INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)", ids[0], tagId)
            connection.execute(
                "CREATE TRIGGER fail_delete BEFORE DELETE ON item WHEN OLD.id = ? " +
                    "BEGIN SELECT RAISE(ABORT, 'blocked'); END",
                ids[2],
            )

            // Two chunks inside one transaction: the second fails, so the first chunk rolls back too.
            connection.execSQL("BEGIN IMMEDIATE")
            connection.execute("DELETE FROM item WHERE id IN (?, ?)", ids[0], ids[1])
            expectThrows(Throwable::class.java) {
                connection.execute("DELETE FROM item WHERE id IN (?, ?)", ids[2], ids[3])
            }
            connection.execSQL("ROLLBACK")
            assertEquals(4L, connection.queryLong("SELECT count(*) FROM item"))
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM item_tag WHERE item_id = ${ids[0]}"))
            connection.execSQL("DROP TRIGGER fail_delete")

            // Creating a group and adding two members rolls back together when the second add fails.
            connection.execute(
                "CREATE TRIGGER fail_membership BEFORE INSERT ON item_group WHEN NEW.item_id = ? " +
                    "BEGIN SELECT RAISE(ABORT, 'blocked'); END",
                ids[1],
            )
            connection.execSQL("BEGIN IMMEDIATE")
            val newGroup = connection.insert(
                "INSERT INTO library_group (name, parent_id, sort_order, created_at) " +
                    "VALUES ('New Shelf', NULL, 1, 11)",
            )
            connection.insert("INSERT INTO item_group (item_id, group_id) VALUES (?, ?)", ids[0], newGroup)
            expectThrows(Throwable::class.java) {
                connection.insert("INSERT INTO item_group (item_id, group_id) VALUES (?, ?)", ids[1], newGroup)
            }
            connection.execSQL("ROLLBACK")
            assertEquals(0L, connection.queryLong("SELECT count(*) FROM library_group"))
            assertEquals(0L, connection.queryLong("SELECT count(*) FROM item_group"))
            connection.execSQL("DROP TRIGGER fail_membership")

            // After the failure is gone, the same transaction commits cleanly.
            connection.execSQL("BEGIN IMMEDIATE")
            val committedGroup = connection.insert(
                "INSERT INTO library_group (name, parent_id, sort_order, created_at) " +
                    "VALUES ('New Shelf', NULL, 1, 11)",
            )
            for (itemId in listOf(ids[0], ids[1])) {
                connection.insert(
                    "INSERT OR IGNORE INTO item_group (item_id, group_id) VALUES (?, ?)",
                    itemId,
                    committedGroup,
                )
            }
            connection.execSQL("COMMIT")
            assertEquals(1L, connection.queryLong("SELECT count(*) FROM library_group"))
            assertEquals(2L, connection.queryLong("SELECT count(*) FROM item_group WHERE group_id = $committedGroup"))
            assertTrue(connection.queryStrings("PRAGMA foreign_key_check").isEmpty())
        }
    }
}
