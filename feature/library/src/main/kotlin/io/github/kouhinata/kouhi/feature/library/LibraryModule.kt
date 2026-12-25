package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.kouhinata.kouhi.core.database.GroupDao
import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.database.KouhiDatabase
import io.github.kouhinata.kouhi.core.database.KouhiDatabases
import io.github.kouhinata.kouhi.core.database.OrganisationDao
import javax.inject.Singleton

/** Wires the main database and its item, group and organisation DAOs into the library feature. */
@Module
@InstallIn(SingletonComponent::class)
object LibraryModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): KouhiDatabase =
        KouhiDatabases.openMain(context)

    @Provides
    fun provideItemDao(database: KouhiDatabase): ItemDao = database.itemDao()

    @Provides
    fun provideGroupDao(database: KouhiDatabase): GroupDao = database.groupDao()

    @Provides
    fun provideOrganisationDao(database: KouhiDatabase): OrganisationDao = database.organisationDao()

    @Provides
    @Singleton
    fun provideSortStore(@ApplicationContext context: Context): LibrarySortStore =
        SharedPreferencesSortStore(context)
}
