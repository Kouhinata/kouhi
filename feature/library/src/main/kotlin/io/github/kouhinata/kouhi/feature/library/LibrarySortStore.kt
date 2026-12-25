package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import android.content.SharedPreferences

/** Remembers the chosen Library sort order across app restarts (T-106). */
interface LibrarySortStore {
    fun load(): LibrarySort

    fun save(sort: LibrarySort)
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

    internal companion object {
        const val PREFERENCES_NAME = "kouhi_library"
        const val KEY_SORT = "sort_order"
    }
}
