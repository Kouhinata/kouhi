package io.github.kouhinata.kouhi

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.kouhinata.kouhi.core.database.LibraryWorkLock
import io.github.kouhinata.kouhi.feature.settings.AppVersion
import javax.inject.Singleton

/** App-level bindings for feature modules (T-109). */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @AppVersion
    fun provideAppVersion(): String = BuildConfig.VERSION_NAME

    /** One shared lock between Library imports/paste and Backup save/restore (T-109 F-02). */
    @Provides
    @Singleton
    fun provideLibraryWorkLock(): LibraryWorkLock = LibraryWorkLock()
}
