package io.github.kouhinata.kouhi.feature.reader

import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.reader.readerBlocks
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderProgressTest {
    private val document = Document(
        blocks = listOf(
            TextBlock(text = "aaaa"),
            TextBlock(text = "bbbb"),
        ),
    )
    private val blocks = readerBlocks(document)

    private fun percentAt(
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int = 0,
        firstVisibleItemHeight: Int = 100,
        canScrollForward: Boolean = true,
        measured: Boolean = true,
    ): Int = readerListProgressPercent(
        document = document,
        blocks = blocks,
        firstVisibleItemIndex = firstVisibleItemIndex,
        firstVisibleItemScrollOffset = firstVisibleItemScrollOffset,
        firstVisibleItemHeight = firstVisibleItemHeight,
        canScrollForward = canScrollForward,
        measured = measured,
    )

    @Test
    fun unmeasuredOrEmptyListStartsAtZero() {
        assertEquals(0, percentAt(firstVisibleItemIndex = 1, measured = false))
        assertEquals(
            0,
            readerListProgressPercent(
                document = Document(),
                blocks = emptyList(),
                firstVisibleItemIndex = 1,
                firstVisibleItemScrollOffset = 0,
                firstVisibleItemHeight = 100,
                canScrollForward = false,
                measured = true,
            ),
        )
    }

    @Test
    fun reachingTheBottomShowsOneHundred() {
        assertEquals(100, percentAt(firstVisibleItemIndex = 2, canScrollForward = false))
        assertEquals(100, percentAt(firstVisibleItemIndex = 0, canScrollForward = false))
    }

    @Test
    fun runHeadAtTheTopShowsZero() {
        assertEquals(0, percentAt(firstVisibleItemIndex = 0))
    }

    @Test
    fun scrollingThroughBlocksMapsToWholeDocumentProgress() {
        assertEquals(0, percentAt(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 0))
        assertEquals(25, percentAt(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 50))
        assertEquals(50, percentAt(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 100))
        assertEquals(63, percentAt(firstVisibleItemIndex = 2, firstVisibleItemScrollOffset = 25))
        assertEquals(0, percentAt(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = -40))
        assertEquals(50, percentAt(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 300))
    }

    @Test
    fun zeroHeightVisibleItemUsesBlockStart() {
        assertEquals(0, percentAt(firstVisibleItemIndex = 1, firstVisibleItemHeight = 0))
        assertEquals(50, percentAt(firstVisibleItemIndex = 2, firstVisibleItemHeight = 0))
    }

    @Test
    fun skippedEmptyBlocksUseTheirOriginalBlockIndex() {
        val sparse = Document(blocks = listOf(TextBlock(text = ""), TextBlock(text = "abcd")))
        val sparseBlocks = readerBlocks(sparse)
        assertEquals(1, sparseBlocks.size)
        val percent = readerListProgressPercent(
            document = sparse,
            blocks = sparseBlocks,
            firstVisibleItemIndex = 1,
            firstVisibleItemScrollOffset = 0,
            firstVisibleItemHeight = 100,
            canScrollForward = true,
            measured = true,
        )
        assertEquals(20, percent)
    }
}
