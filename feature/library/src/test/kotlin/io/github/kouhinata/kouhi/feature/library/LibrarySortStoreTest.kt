package io.github.kouhinata.kouhi.feature.library

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LibrarySortStoreTest {
    @Test
    fun missingValueDefaultsToRecentlyAdded() {
        val fake = FakePreferences()
        val store = SharedPreferencesSortStore(fake.shared)

        assertEquals(LibrarySort.RECENTLY_ADDED, store.load())
        assertFalse(fake.values.containsKey(SharedPreferencesSortStore.KEY_SORT))
    }

    @Test
    fun chosenSortIsRememberedByANewStoreInstance() {
        val fake = FakePreferences()
        SharedPreferencesSortStore(fake.shared).save(LibrarySort.AUTHOR_ASC)
        assertEquals(
            LibrarySort.AUTHOR_ASC.storedValue,
            fake.values[SharedPreferencesSortStore.KEY_SORT],
        )

        val reopened = SharedPreferencesSortStore(fake.shared)
        assertEquals(LibrarySort.AUTHOR_ASC, reopened.load())

        reopened.save(LibrarySort.TITLE_DESC)
        assertEquals(
            LibrarySort.TITLE_DESC,
            SharedPreferencesSortStore(fake.shared).load(),
        )
    }

    @Test
    fun everySortRoundTripsThroughItsStoredValue() {
        for (sort in LibrarySort.entries) {
            assertEquals(sort, LibrarySort.fromStored(sort.storedValue))
        }
    }

    @Test
    fun unknownStoredValueFallsBackToRecentlyAdded() {
        assertEquals(LibrarySort.RECENTLY_ADDED, LibrarySort.fromStored(null))
        assertEquals(LibrarySort.RECENTLY_ADDED, LibrarySort.fromStored(""))
        assertEquals(LibrarySort.RECENTLY_ADDED, LibrarySort.fromStored("bogus"))

        val fake = FakePreferences()
        fake.values[SharedPreferencesSortStore.KEY_SORT] = "title_asc_v2"
        assertEquals(
            LibrarySort.RECENTLY_ADDED,
            SharedPreferencesSortStore(fake.shared).load(),
        )
    }

    @Test
    fun reopenedStateRestoresSortWhileSearchAndFiltersStartFresh() {
        val fake = FakePreferences()
        SharedPreferencesSortStore(fake.shared).save(LibrarySort.TITLE_ASC)

        val restored = LibraryUiState(sort = SharedPreferencesSortStore(fake.shared).load())

        assertEquals(LibrarySort.TITLE_ASC, restored.sort)
        assertEquals("", restored.searchQuery)
        assertEquals(LibraryFilter(), restored.filter)
        assertFalse(restored.showSortSheet)
        assertFalse(restored.showFilterSheet)
    }

    /** In-memory SharedPreferences backed by dynamic proxies so the real store can be unit-tested. */
    private class FakePreferences {
        val values = mutableMapOf<String, Any?>()

        val shared: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> values[args[0] as String] as String? ?: args[1]
                "contains" -> values.containsKey(args[0] as String)
                "edit" -> newEditor()
                "toString" -> "FakePreferences"
                else -> throw UnsupportedOperationException("SharedPreferences.${method.name}")
            }
        } as SharedPreferences

        private fun newEditor(): SharedPreferences.Editor {
            val pending = mutableMapOf<String, Any?>()
            val holder = arrayOfNulls<SharedPreferences.Editor>(1)
            val editor = Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "putString" -> {
                        pending[args[0] as String] = args[1]
                        holder[0]
                    }
                    "remove" -> {
                        values.remove(args[0] as String)
                        pending.remove(args[0] as String)
                        holder[0]
                    }
                    "apply" -> {
                        values.putAll(pending)
                        pending.clear()
                        null
                    }
                    "commit" -> {
                        values.putAll(pending)
                        pending.clear()
                        true
                    }
                    "toString" -> "FakeEditor"
                    else -> throw UnsupportedOperationException("SharedPreferences.Editor.${method.name}")
                }
            } as SharedPreferences.Editor
            holder[0] = editor
            return editor
        }
    }
}
