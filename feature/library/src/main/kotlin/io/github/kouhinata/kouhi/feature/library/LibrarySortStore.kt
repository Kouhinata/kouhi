package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import android.content.SharedPreferences
import java.io.Closeable

/** Remembers the chosen Library sort order across app restarts (T-106). */
interface LibrarySortStore {
    fun load(): LibrarySort

    fun save(sort: LibrarySort)

    /** Reports sort changes written by another store instance (restore or settings) until closed (F-04). */
    fun observe(onChange: (LibrarySort) -> Unit): Closeable
}

/** Keeps only the sort order in the app's private preferences; search and filters reset (T-106). */
class SharedPreferencesSortStore internal constructor(
    private val preferences: SharedPreferences,
) : LibrarySortStore {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
    )

    override fun load(): LibrarySort =
        LibrarySort.fromStored(preferences.getString(KEY_SORT, null))

    override fun save(sort: LibrarySort) {
        preferences.edit().putString(KEY_SORT, sort.storedValue).apply()
    }

    override fun observe(onChange: (LibrarySort) -> Unit): Closeable {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == KEY_SORT) onChange(LibrarySort.fromStored(prefs.getString(KEY_SORT, null)))
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        return Closeable { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    internal companion object {
        const val PREFERENCES_NAME = "kouhi_library"
        const val KEY_SORT = "sort_order"
    }
}
