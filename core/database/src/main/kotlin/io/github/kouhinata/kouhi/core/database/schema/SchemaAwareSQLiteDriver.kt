package io.github.kouhinata.kouhi.core.database.schema

import android.annotation.SuppressLint
import androidx.room3.RoomMasterTable
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.execSQL
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Opens SQLite connections through the canonical schema migrator, then records the generated
 * Room identity hash so Room skips its own (SQLite-form) table checks and opens the database.
 */
internal class SchemaAwareSQLiteDriver(
    private val delegate: SQLiteDriver,
    private val migrator: SchemaMigrator,
    private val identityHashProvider: () -> String,
) : SQLiteDriver {
    private val openLock = ReentrantLock()

    @Suppress("INAPPLICABLE_JVM_NAME")
    @get:JvmName("hasConnectionPool")
    override val hasConnectionPool: Boolean
        get() = delegate.hasConnectionPool

    override fun open(fileName: String): SQLiteConnection = openLock.withLock {
        val connection = delegate.open(fileName)
        try {
            connection.execSQL("PRAGMA foreign_keys = ON")
            migrator.migrate(connection)
            syncRoomIdentity(connection)
            connection
        } catch (failure: Exception) {
            runCatching { connection.close() }
            throw failure
        }
    }

    @SuppressLint("RestrictedApi")
    private fun syncRoomIdentity(connection: SQLiteConnection) {
        connection.execSQL(RoomMasterTable.CREATE_QUERY)
        val currentHash =
            connection.prepare(RoomMasterTable.READ_QUERY).use { statement ->
                if (statement.step()) statement.getText(0) else null
            }
        val expectedHash = identityHashProvider()
        if (currentHash != expectedHash) {
            connection.execSQL(RoomMasterTable.createInsertQuery(expectedHash))
        }
    }
}
