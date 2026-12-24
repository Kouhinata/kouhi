package io.github.kouhinata.kouhi.core.database.schema

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Thrown when a canonical schema file is missing, invalid or fails to apply. */
internal class SchemaMigrationException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)

internal fun interface SchemaScriptLoader {
    fun load(bucket: String, version: Int): String?
}

internal object ClasspathSchemaScriptLoader : SchemaScriptLoader {
    override fun load(bucket: String, version: Int): String? {
        val path = "$bucket/${version.toString().padStart(4, '0')}.sql"
        val classLoader = ClasspathSchemaScriptLoader::class.java.classLoader ?: return null
        return classLoader.getResourceAsStream(path)?.bufferedReader(Charsets.UTF_8)?.use {
            it.readText()
        }
    }
}

/**
 * Applies canonical SQL migration files from `schema/<bucket>/0001.sql`, `0002.sql`, ... to a
 * connection. Every file runs in its own transaction and raises `user_version` in that same
 * transaction.
 */
internal class SchemaMigrator(
    private val bucket: String,
    private val targetVersion: Int,
    private val loader: SchemaScriptLoader = ClasspathSchemaScriptLoader,
) {
    fun currentVersion(connection: SQLiteConnection): Int {
        val raw =
            connection.prepare("PRAGMA user_version").use { statement ->
                statement.step()
                statement.getLong(0)
            }
        if (raw < 0 || raw > Int.MAX_VALUE) {
            throw SchemaMigrationException("Unsupported $bucket schema version $raw")
        }
        return raw.toInt()
    }

    fun migrate(connection: SQLiteConnection): Int {
        val current = currentVersion(connection)
        if (current > targetVersion) {
            throw SchemaMigrationException(
                "$bucket schema is at version $current, newer than supported $targetVersion",
            )
        }
        if (current == targetVersion) {
            return 0
        }
        var applied = 0
        for (version in current + 1..targetVersion) {
            val name = "$bucket/${version.toString().padStart(4, '0')}.sql"
            val sql =
                loader.load(bucket, version)
                    ?: throw SchemaMigrationException("Missing migration $name")
            val statements =
                try {
                    SqlScriptSplitter.split(sql)
                } catch (failure: IllegalArgumentException) {
                    throw SchemaMigrationException("Invalid migration $name: ${failure.message}", failure)
                }
            applyMigration(connection, version, name, statements)
            applied += 1
        }
        return applied
    }

    private fun applyMigration(
        connection: SQLiteConnection,
        version: Int,
        name: String,
        statements: List<String>,
    ) {
        try {
            connection.execSQL("BEGIN IMMEDIATE")
            for (statement in statements) {
                connection.execSQL(statement)
            }
            connection.execSQL("PRAGMA user_version = $version")
            connection.execSQL("COMMIT")
        } catch (failure: Exception) {
            try {
                if (connection.inTransaction()) {
                    connection.execSQL("ROLLBACK")
                }
            } catch (rollbackFailure: Exception) {
                failure.addSuppressed(rollbackFailure)
            }
            throw SchemaMigrationException(
                "Migration $name failed: ${failure.message ?: failure::class.simpleName}",
                failure,
            )
        }
    }
}
