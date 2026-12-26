package io.github.kouhinata.kouhi.feature.settings

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.kouhinata.kouhi.core.database.KouhiDatabase
import io.github.kouhinata.kouhi.core.database.LibraryBackupDao
import io.github.kouhinata.kouhi.core.database.replaceLibraryBackup
import io.github.kouhinata.kouhi.core.documents.importing.IMPORTS_DIR
import io.github.kouhinata.kouhi.core.repository.LibraryStore
import io.github.kouhinata.kouhi.core.repository.RestoreEngine
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** The app's version name, bound by the app module from BuildConfig (T-109). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppVersion

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class BackupIoDispatcher

/** Wires the backup store, restore engine, staging folders and system file access (T-109). */
@Module
@InstallIn(SingletonComponent::class)
object SettingsModule {
    internal const val COVERS_DIR = "covers"
    internal const val RESTORE_JOURNAL_FILE = "restore-journal.txt"
    internal const val STAGING_DIR = "backup-staging"

    @Provides
    @Singleton
    fun provideLibraryBackupDao(database: KouhiDatabase): LibraryBackupDao =
        database.libraryBackupDao()

    @Provides
    @Singleton
    fun provideSettingsSortStore(@ApplicationContext context: Context): SettingsSortStore =
        SharedPreferencesSettingsSortStore(context)

    @Provides
    @Singleton
    fun provideLibraryBackupStore(
        database: KouhiDatabase,
        dao: LibraryBackupDao,
        sortStore: SettingsSortStore,
    ): LibraryBackupStore = LibraryBackupStore(
        dao = dao,
        sortStore = sortStore,
        replacer = BackupDatabaseReplacer { items, groups, itemGroups, tags, itemTags, statuses, settings ->
            database.replaceLibraryBackup(
                items = items,
                groups = groups,
                itemGroups = itemGroups,
                tags = tags,
                itemTags = itemTags,
                statuses = statuses,
                settings = settings,
            )
        },
    )

    @Provides
    @Singleton
    fun provideLibraryStore(store: LibraryBackupStore): LibraryStore = store

    @Provides
    @Singleton
    fun provideBackupFolders(@ApplicationContext context: Context): BackupFolders = BackupFolders(
        importsDir = File(context.filesDir, IMPORTS_DIR),
        coversDir = File(context.filesDir, COVERS_DIR),
        journalFile = File(context.filesDir, RESTORE_JOURNAL_FILE),
        stagingRoot = File(context.cacheDir, STAGING_DIR),
    )

    @Provides
    @Singleton
    fun provideRestoreEngine(folders: BackupFolders, store: LibraryStore): RestoreEngine =
        RestoreEngine(
            importsDir = folders.importsDir,
            coversDir = folders.coversDir,
            journalFile = folders.journalFile,
            stagingRoot = folders.stagingRoot,
            store = store,
        )

    @Provides
    @Singleton
    fun provideBackupFileGateway(@ApplicationContext context: Context): BackupFileGateway =
        AndroidBackupFileGateway(context)

    @Provides
    @Singleton
    fun provideBackupPermissionStore(@ApplicationContext context: Context): BackupPermissionStore =
        AndroidBackupPermissionStore(context)

    @Provides
    @Singleton
    fun provideBackupClock(): BackupClock = BackupClock { System.currentTimeMillis() }

    @Provides
    @BackupIoDispatcher
    fun provideBackupIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}
