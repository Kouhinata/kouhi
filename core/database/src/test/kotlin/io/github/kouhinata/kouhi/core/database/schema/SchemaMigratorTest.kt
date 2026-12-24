package io.github.kouhinata.kouhi.core.database.schema

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import java.nio.file.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SchemaMigratorTest {
    private lateinit var tempDir: Path
    private val driver = BundledSQLiteDriver()

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("kouhi-migrator-test")
    }

    @After
    fun tearDown() {
        tempDir.toFile().deleteRecursively()
    }

    private fun file(name: String): String = tempDir.resolve(name).toString()

    private fun <T> withConnection(name: String, block: (SQLiteConnection) -> T): T {
        val connection = driver.open(file(name))
        try {
            return block(connection)
        } finally {
            connection.close()
        }
    }

    @Test
    fun freshCreationForEveryBucket() {
        val expectedTables =
            mapOf(
                "main" to 16,
                "mitsuki" to 16,
                "vault" to 1,
            )
        for ((bucket, tableCount) in expectedTables) {
            withConnection("$bucket.db") { connection ->
                val migrator = SchemaMigrator(bucket, 1)
                assertEquals(1, migrator.migrate(connection))
                assertEquals(1, connection.userVersion())
                assertEquals(tableCount, connection.tableNames().size)
                assertEquals("ok", connection.queryText("PRAGMA integrity_check"))
                assertTrue(connection.queryStrings("PRAGMA foreign_key_check").isEmpty())
                assertEquals(0, migrator.migrate(connection))
            }
        }
    }

    @Test
    fun mainAndMitsukiSchemasMatchAndVaultIsSeparate() {
        val mainSchema = schemaSignature("main", "main-sig.db")
        val mitsukiSchema = schemaSignature("mitsuki", "mitsuki-sig.db")
        val vaultSchema = schemaSignature("vault", "vault-sig.db")

        assertEquals(mainSchema, mitsukiSchema)
        assertFalse(mainSchema == vaultSchema)
        assertTrue(vaultSchema.containsKey("vault_state"))
        assertFalse(vaultSchema.containsKey("item"))
    }

    private fun schemaSignature(bucket: String, fileName: String): Map<String, Any> {
        return withConnection(fileName) { connection ->
            SchemaMigrator(bucket, 1).migrate(connection)
            val signature = mutableMapOf<String, Any>()
            for (table in connection.tableNames()) {
                signature[table] = connection.tableColumns(table)
            }
            signature
        }
    }

    @Test
    fun upgradeToVersionTwoKeepsRows() {
        for (bucket in listOf("main", "mitsuki")) {
            withConnection("upgrade-$bucket.db") { connection ->
                SchemaMigrator(bucket, 1).migrate(connection)
                connection.execSQL(
                    "INSERT INTO setting (key, value) VALUES ('theme', 'dark')",
                )
                connection.execSQL(
                    "INSERT INTO item (title, type, added_at, updated_at) " +
                        "VALUES ('Sample', 'book', 10, 10)",
                )

                val applied = SchemaMigrator(bucket, 2).migrate(connection)

                assertEquals(1, applied)
                assertEquals(2, connection.userVersion())
                assertTrue(connection.tableColumns("item").contains("test_migration_marker"))
                assertEquals(
                    "dark",
                    connection.queryText("SELECT value FROM setting WHERE key = 'theme'"),
                )
                assertEquals(
                    1L,
                    connection.queryLong(
                        "SELECT count(*) FROM item WHERE title = 'Sample' " +
                            "AND test_migration_marker IS NULL",
                    ),
                )
            }
        }
    }

    @Test
    fun vaultUpgradeToVersionTwoKeepsRow() {
        withConnection("upgrade-vault.db") { connection ->
            SchemaMigrator("vault", 1).migrate(connection)
            connection.execSQL(
                "INSERT INTO vault_state (id, kdf, pin_salt, pin_hash, pin_kdf_params, " +
                    "pin_wrapped_key, pin_wrap_nonce, recovery_salt, recovery_hash, " +
                    "recovery_kdf_params, recovery_wrapped_key, recovery_wrap_nonce, " +
                    "created_at, updated_at) " +
                    "VALUES (1, 'argon2id', X'00', X'01', '{}', X'02', X'03', X'04', " +
                    "X'05', '{}', X'06', X'07', 1, 1)",
            )

            val applied = SchemaMigrator("vault", 2).migrate(connection)

            assertEquals(1, applied)
            assertEquals(2, connection.userVersion())
            assertTrue(connection.tableColumns("vault_state").contains("test_migration_marker"))
            assertEquals(
                1L,
                connection.queryLong("SELECT count(*) FROM vault_state WHERE id = 1"),
            )
        }
    }

    @Test
    fun brokenMigrationRollsBackCompletely() {
        val brokenLoader =
            SchemaScriptLoader { bucket, version ->
                when (version) {
                    1 -> ClasspathSchemaScriptLoader.load(bucket, version)
                    2 ->
                        """
                        ALTER TABLE item ADD COLUMN should_roll_back TEXT;
                        INSERT INTO missing_table (value) VALUES ('nope');
                        """.trimIndent()
                    else -> null
                }
            }
        withConnection("broken.db") { connection ->
            SchemaMigrator("main", 1).migrate(connection)
            connection.execSQL(
                "INSERT INTO setting (key, value) VALUES ('kept', 'yes')",
            )

            val failure =
                expectThrows(SchemaMigrationException::class.java) {
                    SchemaMigrator("main", 2, brokenLoader).migrate(connection)
                }

            assertTrue(failure.message.orEmpty().contains("main/0002.sql"))
            assertNotNull(failure.cause)
            assertEquals(1, connection.userVersion())
            assertFalse(connection.tableColumns("item").contains("should_roll_back"))
            assertEquals(
                "yes",
                connection.queryText("SELECT value FROM setting WHERE key = 'kept'"),
            )
        }
    }

    @Test
    fun newerDatabaseVersionIsRefused() {
        withConnection("newer.db") { connection ->
            SchemaMigrator("main", 1).migrate(connection)
            connection.execSQL("PRAGMA user_version = 5")

            val failure =
                expectThrows(SchemaMigrationException::class.java) {
                    SchemaMigrator("main", 1).migrate(connection)
                }

            assertTrue(failure.message.orEmpty().contains("newer than supported"))
            assertEquals(5, connection.userVersion())
        }
    }

    @Test
    fun missingMigrationFileFailsWithoutTouchingDatabase() {
        val loader =
            SchemaScriptLoader { bucket, version ->
                if (version == 1) ClasspathSchemaScriptLoader.load(bucket, version) else null
            }
        withConnection("missing.db") { connection ->
            val failure =
                expectThrows(SchemaMigrationException::class.java) {
                    SchemaMigrator("main", 2, loader).migrate(connection)
                }

            assertTrue(failure.message.orEmpty().contains("main/0002.sql"))
            assertEquals(1, connection.userVersion())
        }
    }

    @Test
    fun migrationWithTriggerExecutesTriggerBody() {
        val triggerLoader =
            SchemaScriptLoader { bucket, version ->
                when (version) {
                    1 -> ClasspathSchemaScriptLoader.load(bucket, version)
                    2 ->
                        """
                        -- trigger with semicolons in its body
                        CREATE TRIGGER item_after_insert AFTER INSERT ON item
                        BEGIN
                            UPDATE item SET updated_at = updated_at + 1 WHERE id = NEW.id;
                            INSERT INTO setting (key, value) VALUES ('last_item', 'yes');
                        END;
                        CREATE INDEX item_author_idx ON item (author);
                        """.trimIndent()
                    else -> null
                }
            }
        withConnection("trigger.db") { connection ->
            SchemaMigrator("main", 2, triggerLoader).migrate(connection)
            connection.execSQL(
                "INSERT INTO item (title, type, added_at, updated_at) " +
                    "VALUES ('Triggered', 'book', 10, 10)",
            )

            assertEquals(
                1L,
                connection.queryLong("SELECT count(*) FROM item WHERE updated_at = 11"),
            )
            assertEquals(
                "yes",
                connection.queryText("SELECT value FROM setting WHERE key = 'last_item'"),
            )
            val indexes = connection.queryStrings("PRAGMA index_list(`item`)")
            assertEquals(true, indexes.isNotEmpty())
        }
    }
}
