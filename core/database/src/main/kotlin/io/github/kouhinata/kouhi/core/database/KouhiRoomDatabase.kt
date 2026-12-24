package io.github.kouhinata.kouhi.core.database

import android.annotation.SuppressLint
import androidx.room3.RoomDatabase
import androidx.room3.RoomOpenDelegate

/** Base class for Kouhi's Room databases. */
public abstract class KouhiRoomDatabase : RoomDatabase() {
    private val identityHash: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        readGeneratedIdentityHash()
    }

    internal fun roomIdentityHash(): String = identityHash

    @SuppressLint("RestrictedApi")
    private fun readGeneratedIdentityHash(): String {
        val delegate = createOpenDelegate() as RoomOpenDelegate
        return delegate.identityHash
    }
}
