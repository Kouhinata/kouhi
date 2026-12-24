package io.github.kouhinata.kouhi.core.database.schema

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Files
import java.nio.file.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SchemaAwareSQLiteDriverTest {
    private lateinit var tempDir: Path
    private val delegate = BundledSQLiteDriver()

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("kouhi-driver-test")
    }

    @After
    fun tearDown() {
        tempDir.toFile().deleteRecursively()
    }

    private fun file(name: String): String = tempDir.resolve(name).toString()

    @Test
    fun openAppliesCanonicalSchemaAndSeedsIdentityHash() {
        val fileName = file("main.db")
        val driver =
            SchemaAwareSQLiteDriver(
                delegate = delegate,
                migrator = SchemaMigrator("main", 1),
                identityHashProvider = { "test-identity-hash" },
            )

        val first = driver.open(fileName)
        try {
            assertEquals(1, first.userVersion())
            val tables = first.tableNames()
            assertEquals(17, tables.size)
            assertTrue(tables.contains("room_master_table"))
            assertEquals(1L, first.queryLong("PRAGMA foreign_keys"))
            assertEquals("ok", first.queryText("PRAGMA integrity_check"))
            assertEquals(
                "test-identity-hash",
                first.queryText(
                    "SELECT identity_hash FROM room_master_table WHERE id = 42",
                ),
            )
            assertEquals(0, SchemaMigrator("main", 1).migrate(first))
        } finally {
            first.close()
        }

        val second = driver.open(fileName)
        try {
            assertEquals(1, second.userVersion())
            assertEquals(
                1L,
                second.queryLong("SELECT count(*) FROM room_master_table WHERE id = 42"),
            )
            assertFalse(second.tableNames().isEmpty())
        } finally {
            second.close()
        }
    }

    @Test
    fun openUpdatesMasterIdentityWhenGeneratedHashChanges() {
        val fileName = file("main.db")
        val firstDriver =
            SchemaAwareSQLiteDriver(
                delegate = delegate,
                migrator = SchemaMigrator("main", 1),
                identityHashProvider = { "old-hash" },
            )
        firstDriver.open(fileName).close()

        val secondDriver =
            SchemaAwareSQLiteDriver(
                delegate = delegate,
                migrator = SchemaMigrator("main", 1),
                identityHashProvider = { "new-hash" },
            )
        val connection = secondDriver.open(fileName)
        try {
            assertEquals(
                "new-hash",
                connection.queryText(
                    "SELECT identity_hash FROM room_master_table WHERE id = 42",
                ),
            )
            assertEquals(1, connection.userVersion())
        } finally {
            connection.close()
        }
    }

    @Test
    fun failedMigrationLeavesExistingDatabaseUntouched() {
        val fileName = file("main.db")
        val connection = delegate.open(fileName)
        try {
            SchemaMigrator("main", 1).migrate(connection)
        } finally {
            connection.close()
        }
        val brokenLoader =
            SchemaScriptLoader { bucket, version ->
                when (version) {
                    1 -> ClasspathSchemaScriptLoader.load(bucket, version)
                    2 ->
                        """
                        ALTER TABLE setting ADD COLUMN partial TEXT;
                        INSERT INTO absent_table (value) VALUES ('fail');
                        """.trimIndent()
                    else -> null
                }
            }
        val failingDriver =
            SchemaAwareSQLiteDriver(
                delegate = delegate,
                migrator = SchemaMigrator("main", 2, brokenLoader),
                identityHashProvider = { "should-not-be-written" },
            )

        expectThrows(SchemaMigrationException::class.java) {
            failingDriver.open(fileName).close()
        }

        val verification = delegate.open(fileName)
        try {
            assertEquals(1, verification.userVersion())
            assertFalse(verification.tableColumns("setting").contains("partial"))
            assertEquals(
                0L,
                verification.queryLong(
                    "SELECT count(*) FROM sqlite_master WHERE name = 'room_master_table'",
                ),
            )
        } finally {
            verification.close()
        }
    }

    @Test
    fun reportsDelegateConnectionPoolFlag() {
        val driver =
            SchemaAwareSQLiteDriver(
                delegate = delegate,
                migrator = SchemaMigrator("main", 1),
                identityHashProvider = { "hash" },
            )

        assertEquals(delegate.hasConnectionPool, driver.hasConnectionPool)
        assertFalse(driver.hasConnectionPool)
    }
}
