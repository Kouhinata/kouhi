package io.github.kouhinata.kouhi.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentPositionTest {
    @Test fun positionEncodesAsBlockAndOffset() {
        assertEquals("0:0", DocumentPosition(0).encode())
        assertEquals("12:35", DocumentPosition(12, 35).encode())
        assertEquals(DocumentPosition(12, 35), DocumentPosition.parse("12:35"))
        assertEquals(DocumentPosition(12, 0), DocumentPosition.parse("12:0"))
        assertEquals(DocumentPosition(0, 0), DocumentPosition.parse("0:0"))
    }

    @Test fun positionRejectsMalformedStoredValues() {
        val broken: List<String?> = listOf(
            null, "", "12", "12:", ":3", "a:1", "1:b", "-1:0", "1:-2",
            "1:2:3", " 1:2", "1:2 ", "1.2:3", "99999999999:0", "1:99999999999",
        )
        for (bad in broken) assertNull("accepted $bad", DocumentPosition.parse(bad))
    }

    @Test fun positionsOrderByBlockThenOffset() {
        val sorted = listOf(
            DocumentPosition(1, 0),
            DocumentPosition(0, 5),
            DocumentPosition(1, 9),
            DocumentPosition(1, 2),
        ).sorted()
        assertEquals(
            listOf(DocumentPosition(0, 5), DocumentPosition(1, 0), DocumentPosition(1, 2), DocumentPosition(1, 9)),
            sorted,
        )
        assertTrue(DocumentPosition(0, 5) < DocumentPosition(1, 0))
    }

    @Test fun rangeRoundTripsAndRejectsBrokenValues() {
        val range = DocumentRange(DocumentPosition(2, 10), DocumentPosition(2, 25))
        assertEquals("2:10-2:25", range.encode())
        assertEquals(range, DocumentRange.parse("2:10-2:25"))
        val empty = DocumentRange(DocumentPosition(2, 10), DocumentPosition(2, 10))
        assertEquals(empty, DocumentRange.parse("2:10-2:10"))
        val across = DocumentRange(DocumentPosition(1, 4), DocumentPosition(3, 0))
        assertEquals(across, DocumentRange.parse(across.encode()))
        val broken: List<String?> = listOf(
            null, "", "2:10", "2:10-", "-2:10", "2:10-2:9", "2:10:2:25",
            "2:10-2:25-2:30", "x:1-2:3",
        )
        for (bad in broken) assertNull("accepted $bad", DocumentRange.parse(bad))
    }
}
