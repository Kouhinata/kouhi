package io.github.kouhinata.kouhi.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderImageSizeTest {
    @Test fun pagesShrinkOnlyWhileTheyStayAtLeastAsWideAsTheScreen() {
        assertEquals(1, pageSampleSize(800, 1200, 1000))
        assertEquals(1, pageSampleSize(1999, 3000, 1000))
        assertEquals(2, pageSampleSize(2000, 3000, 1000))
    }

    @Test fun hugeStripsShrinkToFitTheMemoryBudget() {
        assertEquals(2, pageSampleSize(1000, 30_000, 1000))
    }

    @Test fun tallPagesAreSlicedWithoutGapsOrOverlap() {
        assertEquals(listOf(0 to 2048, 2048 to 2048, 4096 to 4), pageSlices(4100))
        assertEquals(listOf(0 to 100), pageSlices(100))
    }
}
