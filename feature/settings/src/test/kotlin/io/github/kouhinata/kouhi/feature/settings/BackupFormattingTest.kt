package io.github.kouhinata.kouhi.feature.settings

import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFormattingTest {
    @Test
    fun sizesUseBytesThenOneDecimalUnitAndOmitBadValues() {
        assertNull(formatBackupSize(null))
        assertNull(formatBackupSize(-1L))
        assertEquals("0 B", formatBackupSize(0L))
        assertEquals("512 B", formatBackupSize(512L))
        assertEquals("1023 B", formatBackupSize(1023L))
        assertEquals("1.0 KB", formatBackupSize(1024L))
        assertEquals("1.5 KB", formatBackupSize(1536L))
        assertEquals("10.0 KB", formatBackupSize(10_240L))
        assertEquals("1.0 MB", formatBackupSize(1_048_576L))
        assertEquals("4.2 MB", formatBackupSize(4_404_019L))
        assertEquals("1.0 GB", formatBackupSize(1024L * 1024L * 1024L))
        assertEquals("1.0 TB", formatBackupSize(1024L * 1024L * 1024L * 1024L))
    }

    @Test
    fun sizeRoundingCarriesIntoTheNextUnit() {
        assertEquals("1023.9 KB", formatBackupSize(1_048_524L))
        assertEquals("1.0 MB", formatBackupSize(1_048_525L))
    }

    @Test
    fun sizeStopsAtTerabytes() {
        val petabyte = 1024L * 1024L * 1024L * 1024L * 1024L
        assertEquals("1024.0 TB", formatBackupSize(petabyte))
    }

    @Test
    fun countsUseAsciiThousandsSeparators() {
        assertEquals("0", formatBackupCount(0))
        assertEquals("7", formatBackupCount(7))
        assertEquals("999", formatBackupCount(999))
        assertEquals("1,000", formatBackupCount(1_000))
        assertEquals("1,284", formatBackupCount(1_284))
        assertEquals("1,234,567", formatBackupCount(1_234_567))
    }

    @Test
    fun datesUseShortEnglishMonthAndTheGivenZone() {
        val instant = Instant.parse("2026-12-26T09:41:00Z")
        assertEquals(
            "26 Dec 2026, 09:41",
            formatBackupDate(instant.toEpochMilli(), ZoneOffset.UTC),
        )
        assertEquals(
            "26 Dec 2026, 15:11",
            formatBackupDate(instant.toEpochMilli(), ZoneId.of("Asia/Kolkata")),
        )
        assertEquals(
            "05 Jan 2026, 23:05",
            formatBackupDate(Instant.parse("2026-01-05T23:05:00Z").toEpochMilli(), ZoneOffset.UTC),
        )
    }

    @Test
    fun detailsTrimWhitespaceAndTrailingPeriodsButKeepInnerText() {
        assertNull(cleanBackupDetail(null))
        assertNull(cleanBackupDetail("   "))
        assertNull(cleanBackupDetail("..."))
        assertEquals("No space left on device", cleanBackupDetail("  No space left on device.  "))
        assertEquals("Error: bad. Try again", cleanBackupDetail("Error: bad. Try again..."))
        assertEquals("File missing", cleanBackupDetail("File missing"))
    }

    @Test
    fun outOfSpaceLooksThroughTheCauseChainIgnoringCase() {
        assertFalse(isOutOfSpace(RuntimeException("just a problem")))
        assertFalse(isOutOfSpace(RuntimeException()))
        assertTrue(isOutOfSpace(IOException("No space left on device")))
        assertTrue(isOutOfSpace(IOException("write failed: ENOSPC")))
        assertTrue(isOutOfSpace(IOException("Disk full while writing")))
        var nested: Throwable = IOException("no space left on device")
        repeat(4) { nested = RuntimeException("outer $it", nested) }
        assertTrue(isOutOfSpace(nested))
        assertFalse(isOutOfSpace(RuntimeException("wrapped", IOException("permission denied"))))
    }

    @Test
    fun outOfSpaceStopsAfterBoundedCauseWalk() {
        var chain: Throwable = IOException("no space left on device")
        repeat(20) { chain = RuntimeException("outer $it", chain) }
        assertFalse(isOutOfSpace(chain))
    }

    @Test
    fun backupTextResolvesNestedResourcesAndKeepsLiteralPercents() {
        val calls = ArrayList<Pair<Int, List<Any>>>()
        val template = mapOf(
            1 to "%1\$s and %2\$s",
            2 to "100% ready",
            3 to "plain",
        )
        val getString: (Int, Array<out Any>) -> String = { id, args ->
            calls += id to args.toList()
            val pattern = template.getValue(id)
            if (args.isEmpty()) pattern else pattern.format(*args.toTypedArray())
        }
        val nested = BackupText.Res(1, listOf(BackupText.Res(2), BackupText.Plain("done")))
        assertEquals("100% ready and done", nested.resolveText(getString))
        assertEquals(listOf<Any>("100% ready", "done"), calls.last().second)
        assertEquals("plain", BackupText.Res(3).resolveText(getString))
        assertEquals(emptyList<Any>(), calls.last().second)
        assertEquals("literal", BackupText.Plain("literal").resolveText(getString))
    }
}
