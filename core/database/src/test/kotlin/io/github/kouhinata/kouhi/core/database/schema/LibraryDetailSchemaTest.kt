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
import org.junit.Before
import org.junit.Test

/**
 * Proves the T-108 Title details read query works on the canonical main schema:
 * source names and progress come from LEFT JOINs so missing rows stay null,
 * a stored 0.0 progress is kept as data, and deleting a source clears only the name.
 */
class LibraryDetailSchemaTest {
    private lateinit var tempDir: Path
    private val driver = BundledSQLiteDriver()

    // Kept identical to ItemDao.findDetailById.
    private val detailQuery =
        "SELECT i.id AS id, i.title AS title, i.author AS author, i.format AS format, " +
            "i.location AS location, i.size_bytes AS sizeBytes, i.added_at AS addedAt, " +
            "s.name AS sourceName, p.percent AS progressPercent " +
            "FROM item i " +
            "LEFT JOIN source s ON s.id = i.source_id " +
            "LEFT JOIN progress p ON p.item_id = i.id " +
            "WHERE i.id = ?"

    private data class DetailRow(
        val id: Long,
        val title: String,
        val author: String?,
        val format: String?,
        val location: String?,
        val sizeBytes: Long?,
        val addedAt: Long,
        val sourceName: String?,
        val progressPercent: Double?,
    )

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("kouhi-detail-schema-test")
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
                    is Double -> statement.bindDouble(bindIndex, arg)
                    is String -> statement.bindText(bindIndex, arg)
                    else -> throw IllegalArgumentException("Unsupported argument: $arg")
                }
            }
            statement.step()
        }
        return queryLong("SELECT last_insert_rowid()")
    }

    private fun SQLiteConnection.detailOf(id: Long): DetailRow? =
        prepare(detailQuery).use { statement ->
            statement.bindLong(1, id)
            if (!statement.step()) return null
            DetailRow(
                id = statement.getLong(0),
                title = statement.getText(1),
                author = if (statement.isNull(2)) null else statement.getText(2),
                format = if (statement.isNull(3)) null else statement.getText(3),
                location = if (statement.isNull(4)) null else statement.getText(4),
                sizeBytes = if (statement.isNull(5)) null else statement.getLong(5),
                addedAt = statement.getLong(6),
                sourceName = if (statement.isNull(7)) null else statement.getText(7),
                progressPercent = if (statement.isNull(8)) null else statement.getDouble(8),
            )
        }

    @Test
    fun fullRowJoinsSourceAndProgress() {
        withConnection("full.db") { connection ->
            val sourceId = connection.insert(
                "INSERT INTO source (type, name, added_at) VALUES ('local', 'Golden Grove Books', 5)",
            )
            val itemId = connection.insert(
                "INSERT INTO item (title, author, type, format, source_id, location, size_bytes, added_at, updated_at) " +
                    "VALUES ('The Glass Orchard', 'Ilse Marchetti', 'book', 'epub', ?, " +
                    "'/app/files/imports/glass.epub', 1887436, 1797241260000, 1797241260000)",
                sourceId,
            )
            connection.insert(
                "INSERT INTO progress (item_id, position, percent, updated_at) VALUES (?, 'p', 0.62, 10)",
                itemId,
            )

            val row = connection.detailOf(itemId)
            assertNotNull(row)
            row!!
            assertEquals("The Glass Orchard", row.title)
            assertEquals("Ilse Marchetti", row.author)
            assertEquals("epub", row.format)
            assertEquals("/app/files/imports/glass.epub", row.location)
            assertEquals(1887436L, row.sizeBytes)
            assertEquals(1797241260000L, row.addedAt)
            assertEquals("Golden Grove Books", row.sourceName)
            assertEquals(0.62, row.progressPercent!!, 0.0)
        }
    }

    @Test
    fun missingSourceAndProgressComeBackAsNull() {
        withConnection("missing.db") { connection ->
            val itemId = connection.insert(
                "INSERT INTO item (title, type, format, location, size_bytes, added_at, updated_at) " +
                    "VALUES ('Harbor Notes', 'book', 'txt', '/app/files/imports/harbor.txt', 1228, 100, 100)",
            )

            val row = connection.detailOf(itemId)
            assertNotNull(row)
            row!!
            assertNull(row.author)
            assertEquals("txt", row.format)
            assertEquals(1228L, row.sizeBytes)
            assertEquals(100L, row.addedAt)
            assertNull(row.sourceName)
            assertNull(row.progressPercent)
        }
    }

    @Test
    fun zeroProgressAndNullPercentHaveDifferentMeanings() {
        withConnection("progress.db") { connection ->
            val zero = connection.insert(
                "INSERT INTO item (title, type, added_at, updated_at) VALUES ('Zero', 'book', 10, 10)",
            )
            val unknown = connection.insert(
                "INSERT INTO item (title, type, added_at, updated_at) VALUES ('Unknown', 'book', 10, 10)",
            )
            connection.insert(
                "INSERT INTO progress (item_id, position, percent, updated_at) VALUES (?, 'p', 0.0, 10)",
                zero,
            )
            connection.insert(
                "INSERT INTO progress (item_id, position, percent, updated_at) VALUES (?, 'p', NULL, 10)",
                unknown,
            )

            val zeroRow = connection.detailOf(zero)
            assertNotNull(zeroRow)
            assertEquals(0.0, zeroRow!!.progressPercent!!, 0.0)

            val unknownRow = connection.detailOf(unknown)
            assertNotNull(unknownRow)
            assertNull(unknownRow!!.progressPercent)
        }
    }

    @Test
    fun missingItemReturnsNoRowAndDeletedSourceOnlyClearsName() {
        withConnection("cascade.db") { connection ->
            val sourceId = connection.insert(
                "INSERT INTO source (type, name, added_at) VALUES ('plugin', 'Library Source', 5)",
            )
            val itemId = connection.insert(
                "INSERT INTO item (title, type, source_id, added_at, updated_at) VALUES ('Kept', 'book', ?, 10, 10)",
                sourceId,
            )
            val removedSource = connection.insert(
                "INSERT INTO source (type, name, added_at) VALUES ('plugin', 'Gone Source', 5)",
            )
            val keptItem = connection.insert(
                "INSERT INTO item (title, type, source_id, added_at, updated_at) VALUES ('Stays', 'book', ?, 10, 10)",
                removedSource,
            )
            connection.insert(
                "INSERT INTO progress (item_id, position, percent, updated_at) VALUES (?, 'p', 0.5, 10)",
                keptItem,
            )

            assertNull(connection.detailOf(9999L))

            connection.execSQL("DELETE FROM source WHERE id = $removedSource")
            val row = connection.detailOf(keptItem)
            assertNotNull(row)
            assertNull(row!!.sourceName)
            assertEquals(0.5, row.progressPercent!!, 0.0)
            assertEquals("Kept", connection.detailOf(itemId)!!.title)
        }
    }
}
