package io.github.kouhinata.kouhi.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TextLayerTest {
    private val first = PageRect(0f, 0f, 0.5f, 0.1f)
    private val second = PageRect(0.5f, 0f, 1f, 0.1f)
    private val layer = TextLayer("one two", listOf(TextBox(0, 3, first), TextBox(4, 7, second)))

    @Test fun rectsFollowCharacterRanges() {
        assertEquals(listOf(first), layer.rectsFor(0, 3))
        assertEquals(listOf(first, second), layer.rectsFor(2, 5))
        assertEquals(listOf(second), layer.rectsFor(4, 7))
    }

    @Test fun emptyOrOutOfRangeSelectionHasNoRects() {
        assertEquals(emptyList<PageRect>(), layer.rectsFor(2, 2))
        assertEquals(emptyList<PageRect>(), layer.rectsFor(3, 2))
        assertEquals(emptyList<PageRect>(), layer.rectsFor(-5, -1))
        assertEquals(emptyList<PageRect>(), TextLayer("").rectsFor(0, 1))
        assertEquals(emptyList<PageRect>(), layer.copy(boxes = emptyList()).rectsFor(0, 7))
    }
}
