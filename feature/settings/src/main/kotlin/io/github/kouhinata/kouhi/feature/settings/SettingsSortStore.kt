package io.github.kouhinata.kouhi.feature.settings

import android.content.Context
import android.content.SharedPreferences

/**
 * Reads and writes the raw saved Library sort order kept in the library preferences
 * (T-106/T-109). Kept separate from the Library feature so backup never depends on it.
 */
interface SettingsSortStore {
    fun loadRaw(): String?

    fun saveRaw(value: String?)
}

/** Uses the same `kouhi_library` / `sort_order` entry as the Library sort control. */
class SharedPreferencesSettingsSortStore internal constructor(
    private val preferences: SharedPreferences,
) : SettingsSortStore {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
    )

    override fun loadRaw(): String? = preferences.getString(KEY_SORT, null)

    override fun saveRaw(value: String?) {
        val editor = preferences.edit()
        if (value == null) {
            editor.remove(KEY_SORT)
        } else {
            editor.putString(KEY_SORT, value)
        }
        editor.apply()
    }

    internal companion object {
        const val PREFERENCES_NAME = "kouhi_library"
        const val KEY_SORT = "sort_order"
    }
}
