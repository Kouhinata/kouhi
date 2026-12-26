package io.github.kouhinata.kouhi

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.github.kouhinata.kouhi.feature.settings.BackupStartupCleanup
import javax.inject.Inject

@HiltAndroidApp
class KouhiApplication : Application() {
    @Inject
    lateinit var backupStartupCleanup: BackupStartupCleanup

    override fun onCreate() {
        super.onCreate()
        // Finishes or rolls back a restore killed mid-way and clears leftover staging.
        backupStartupCleanup.launch()
    }
}
