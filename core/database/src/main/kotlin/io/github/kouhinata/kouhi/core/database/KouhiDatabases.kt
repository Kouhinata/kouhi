package io.github.kouhinata.kouhi.core.database

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver
import io.github.kouhinata.kouhi.core.database.schema.SchemaAwareSQLiteDriver
import io.github.kouhinata.kouhi.core.database.schema.SchemaMigrator

/** Opens each storage bucket with its own canonical schema and migration history. */
public object KouhiDatabases {
    public fun openMain(
        context: Context,
        fileName: String = "kouhi.db",
        delegate: SQLiteDriver = AndroidSQLiteDriver(),
    ): KouhiDatabase = open(context, KouhiDatabase::class.java, fileName, SchemaBucket.MAIN, delegate)

    public fun openMitsuki(
        context: Context,
        fileName: String,
        delegate: SQLiteDriver = AndroidSQLiteDriver(),
    ): MitsukiDatabase =
        open(context, MitsukiDatabase::class.java, fileName, SchemaBucket.MITSUKI, delegate)

    public fun openVaultState(
        context: Context,
        fileName: String,
        delegate: SQLiteDriver = AndroidSQLiteDriver(),
    ): VaultDatabase =
        open(context, VaultDatabase::class.java, fileName, SchemaBucket.VAULT, delegate)

    private fun <T : KouhiRoomDatabase> open(
        context: Context,
        databaseClass: Class<T>,
        fileName: String,
        bucket: SchemaBucket,
        delegate: SQLiteDriver,
    ): T {
        var database: T? = null
        val driver =
            SchemaAwareSQLiteDriver(
                delegate = delegate,
                migrator = SchemaMigrator(bucket.folder, bucket.version),
                identityHashProvider = {
                    checkNotNull(database) { "Database ${databaseClass.name} is not initialized" }
                        .roomIdentityHash()
                },
            )
        database =
            Room.databaseBuilder(context, databaseClass, fileName)
                .setDriver(driver)
                .build()
        return checkNotNull(database)
    }
}
