package io.github.kouhinata.kouhi.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectDetailsTest {
    private fun item(id: Long) = LibraryItemUi(
        id = id,
        title = "Title $id",
        author = null,
        kind = LibraryKind.BOOK,
        format = "EPUB",
        coverPath = null,
    )

    private fun LibraryUiState.withItems(vararg items: LibraryItemUi): LibraryUiState =
        withLibrary(items.toList(), emptyList())

    @Test
    fun stackedLayoutStartsAtFontScaleOneAndHalf() {
        assertFalse(selectUsesStackedLayout(1.0f))
        assertFalse(selectUsesStackedLayout(1.3f))
        assertFalse(selectUsesStackedLayout(1.49f))
        assertTrue(selectUsesStackedLayout(1.5f))
        assertTrue(selectUsesStackedLayout(2.0f))
    }

    @Test
    fun detailsTargetExistsOnlyWithExactlyOneSelectedTitle() {
        val base = LibraryUiState().withItems(item(1), item(2)).enterSelectMode()
        assertNull(selectDetailsId(base))

        val one = base.toggleSelected(2L)
        assertEquals(2L, selectDetailsId(one))
        assertEquals(setOf(2L), one.selectedIds)

        val two = one.toggleSelected(1L)
        assertNull(selectDetailsId(two))
        assertEquals(setOf(1L, 2L), two.selectedIds)

        val singleAgain = two.toggleSelected(1L)
        assertEquals(2L, selectDetailsId(singleAgain))

        val cleared = singleAgain.clearSelection()
        assertNull(selectDetailsId(cleared))

        val notSelecting = LibraryUiState().withItems(item(1)).copy(selectedIds = setOf(1L))
        assertFalse(notSelecting.selectMode)
        assertNull(selectDetailsId(notSelecting))
    }

    @Test
    fun detailsTargetDisappearsWhenTheSelectedTitleLeavesTheLibrary() {
        val selected = LibraryUiState().withItems(item(1), item(2)).enterSelectMode().toggleSelected(1L)
        assertEquals(1L, selectDetailsId(selected))

        val pruned = selected.withItems(item(2))
        assertTrue(pruned.selectMode)
        assertNull(selectDetailsId(pruned))
    }

    @Test
    fun openTargetSkipsASelectedTitleWhoseFormatCannotOpen() {
        val base = LibraryUiState().withItems(item(1), item(2).copy(format = "MOBI")).enterSelectMode()
        val picked = base.toggleSelected(2L)
        assertEquals(2L, selectDetailsId(picked))
        assertNull(selectOpenId(picked))

        val withOpenable = picked.toggleSelected(1L)
        assertEquals(1L, selectOpenId(withOpenable.toggleSelected(2L)))
    }

    @Test
    fun openTargetExistsOnlyWithExactlyOneSelectedTitle() {
        val base = LibraryUiState().withItems(item(1), item(2), item(3)).enterSelectMode()
        assertNull(selectOpenId(base))

        val one = base.toggleSelected(3L)
        assertEquals(3L, selectOpenId(one))

        val two = one.toggleSelected(1L)
        assertNull(selectOpenId(two))
        assertNull(selectOpenId(two.toggleSelected(2L)))

        val singleAgain = two.toggleSelected(1L)
        assertEquals(3L, selectOpenId(singleAgain))

        val cleared = singleAgain.clearSelection()
        assertNull(selectOpenId(cleared))

        val pruned = singleAgain.withItems(item(1), item(2))
        assertTrue(pruned.selectMode)
        assertNull(selectOpenId(pruned))

        val notSelecting = LibraryUiState().withItems(item(1)).copy(selectedIds = setOf(1L))
        assertFalse(notSelecting.selectMode)
        assertNull(selectOpenId(notSelecting))
    }
}
