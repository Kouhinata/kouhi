package io.github.kouhinata.kouhi.core.database.schema

import androidx.sqlite.SQLiteConnection

internal fun SQLiteConnection.queryLong(sql: String): Long =
    prepare(sql).use { statement ->
        if (!statement.step()) {
            throw AssertionError("Query returned no rows: $sql")
        }
        statement.getLong(0)
    }

internal fun SQLiteConnection.queryText(sql: String): String? =
    prepare(sql).use { statement ->
        if (statement.step() && !statement.isNull(0)) statement.getText(0) else null
    }

internal fun SQLiteConnection.queryStrings(sql: String): List<String> =
    prepare(sql).use { statement ->
        val values = mutableListOf<String>()
        while (statement.step()) {
            values.add(statement.getText(0))
        }
        values
    }

internal fun SQLiteConnection.userVersion(): Int = queryLong("PRAGMA user_version").toInt()

internal fun SQLiteConnection.tableColumns(table: String): List<String> =
    prepare("PRAGMA table_info(`$table`)").use { statement ->
        val columns = mutableListOf<String>()
        while (statement.step()) {
            columns.add(statement.getText(1))
        }
        columns
    }

internal fun SQLiteConnection.tableNames(): List<String> =
    queryStrings(
        "SELECT name FROM sqlite_master " +
            "WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
    )

internal fun <T : Throwable> expectThrows(type: Class<T>, block: () -> Unit): T {
    try {
        block()
    } catch (failure: Throwable) {
        if (type.isInstance(failure)) {
            @Suppress("UNCHECKED_CAST")
            return failure as T
        }
        throw AssertionError(
            "Expected ${type.name} but got ${failure::class.java.name}",
            failure,
        )
    }
    throw AssertionError("Expected ${type.name} to be thrown")
}
