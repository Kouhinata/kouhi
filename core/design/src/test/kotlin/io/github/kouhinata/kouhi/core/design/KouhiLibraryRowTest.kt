package io.github.kouhinata.kouhi.core.design

import org.junit.Assert.assertEquals
import org.junit.Test

class KouhiLibraryRowTest {
    @Test
    fun rowShowsTwoTagsThenCountsTheRest() {
        val chips = libraryRowTags(listOf("Adventure", "  Slow burn ", "", "Drama"))

        assertEquals(listOf("Adventure", "Slow burn"), chips.visible)
        assertEquals(1, chips.moreCount)
    }

    @Test
    fun rowHandlesShortEmptyAndZeroLimitTagLists() {
        val short = libraryRowTags(listOf("Adventure"))
        assertEquals(listOf("Adventure"), short.visible)
        assertEquals(0, short.moreCount)

        val blank = libraryRowTags(listOf(" ", ""))
        assertEquals(emptyList<String>(), blank.visible)
        assertEquals(0, blank.moreCount)

        val none = libraryRowTags(listOf("A", "B"), max = 0)
        assertEquals(emptyList<String>(), none.visible)
        assertEquals(2, none.moreCount)
    }
}
