package io.github.kouhinata.kouhi.feature.library

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun observeReportsExternalSortChangesUntilClosed() {
        val fake = FakePreferences()
        val store = SharedPreferencesSortStore(fake.shared)
        val seen = mutableListOf<LibrarySort>()
        val subscription = store.observe { seen += it }

        // Settings or a restore writes the same preferences through another instance.
        SharedPreferencesSortStore(fake.shared).save(LibrarySort.TITLE_DESC)
        assertEquals(listOf(LibrarySort.TITLE_DESC), seen)

        fake.shared.edit().putString("unrelated", "ignored").apply()
        fake.shared.edit().putString(SharedPreferencesSortStore.KEY_SORT, LibrarySort.TITLE_DESC.storedValue).apply()
        assertEquals(listOf(LibrarySort.TITLE_DESC), seen)

        fake.shared.edit().putString(SharedPreferencesSortStore.KEY_SORT, "bogus").apply()
        assertEquals(listOf(LibrarySort.TITLE_DESC, LibrarySort.RECENTLY_ADDED), seen)

        subscription.close()
        fake.shared.edit().putString(SharedPreferencesSortStore.KEY_SORT, LibrarySort.AUTHOR_ASC.storedValue).apply()
        assertEquals(listOf(LibrarySort.TITLE_DESC, LibrarySort.RECENTLY_ADDED), seen)
    }

    @Test
    fun storedSortUpdatesStateWithoutTouchingSearchFiltersOrAnOpenSortSheet() {
        val opened = LibraryUiState(sort = LibrarySort.TITLE_ASC)
            .withSearchQuery("glass")
            .copy(filter = LibraryFilter(kind = LibraryKind.BOOK), showSortSheet = true)

        assertTrue(opened.withStoredSort(LibrarySort.TITLE_ASC) === opened)
        val changed = opened.withStoredSort(LibrarySort.AUTHOR_ASC)
        assertEquals(LibrarySort.AUTHOR_ASC, changed.sort)
        assertEquals("glass", changed.searchQuery)
        assertEquals(LibraryFilter(kind = LibraryKind.BOOK), changed.filter)
        assertTrue(changed.showSortSheet)
    }

    /** In-memory SharedPreferences backed by dynamic proxies so the real store can be unit-tested. */
    private class FakePreferences {
        val values = mutableMapOf<String, Any?>()
        private val listeners = mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        val shared: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> values[args[0] as String] as String? ?: args[1]
                "contains" -> values.containsKey(args[0] as String)
                "edit" -> newEditor()
                "registerOnSharedPreferenceChangeListener" -> {
                    listeners += args[0] as SharedPreferences.OnSharedPreferenceChangeListener
                    Unit
                }
                "unregisterOnSharedPreferenceChangeListener" -> {
                    listeners -= args[0] as SharedPreferences.OnSharedPreferenceChangeListener
                    Unit
                }
                "toString" -> "FakePreferences"
                else -> throw UnsupportedOperationException("SharedPreferences.${method.name}")
            }
        } as SharedPreferences

        private fun applyPending(pending: Map<String, Any?>) {
            for ((key, value) in pending) {
                if (values[key] == value) continue
                if (value == null) values.remove(key) else values[key] = value
                for (listener in listeners.toList()) {
                    listener.onSharedPreferenceChanged(shared, key)
                }
            }
        }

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
                        pending[args[0] as String] = null
                        holder[0]
                    }
                    "apply" -> {
                        applyPending(pending)
                        null
                    }
                    "commit" -> {
                        applyPending(pending)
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
