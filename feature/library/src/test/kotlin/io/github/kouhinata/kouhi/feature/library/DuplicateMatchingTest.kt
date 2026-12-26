package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.documents.importing.StreamFingerprint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateMatchingTest {
    private fun item(
        id: Long,
        title: String,
        location: String?,
        sizeBytes: Long? = null,
    ) = ItemEntity(
        id = id,
        title = title,
        author = null,
        otherTitles = null,
        type = "book",
        format = "epub",
        sourceId = null,
        location = location,
        coverPath = null,
        sizeBytes = sizeBytes,
        synopsis = null,
        statusId = null,
        addedAt = 1L,
        updatedAt = 1L,
    )

    private class FakeLocator(
        private val sizes: Map<String, Long?> = emptyMap(),
        private val hashes: Map<String, String?> = emptyMap(),
    ) : StoredContentLocator {
        val sizeCalls = ArrayList<String>()
        val hashCalls = ArrayList<String>()

        override fun size(location: String): Long? {
            sizeCalls += location
            return sizes[location]
        }

        override fun sha256(location: String): String? {
            hashCalls += location
            return hashes[location]
        }
    }

    @Test
    fun readInPlaceContentUriMatchesByBytes() {
        val contentLocation = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FNovels%2Fone.epub"
        val existing = listOf(item(7L, "The Glass Orchard", contentLocation))
        val locator = FakeLocator(
            sizes = mapOf(contentLocation to 500L),
            hashes = mapOf(contentLocation to "abc123"),
        )
        val candidate = DuplicateCandidate(
            pickedIndex = 2,
            fileName = "one-copy.epub",
            knownSize = 500L,
            readFingerprint = { StreamFingerprint(500L, "abc123") },
        )

        val matches = findDuplicateMatches(existing, listOf(candidate), locator)

        assertEquals(
            listOf(DuplicateImportItem(2, "one-copy.epub", 7L, "The Glass Orchard")),
            matches,
        )
        assertEquals(listOf(contentLocation), locator.hashCalls)
    }

    @Test
    fun copiedFileLocationStillMatches() {
        val fileLocation = "/data/user/0/app/files/imports/stored.epub"
        val existing = listOf(item(3L, "Salt & Ember", fileLocation))
        val locator = FakeLocator(
            sizes = mapOf(fileLocation to 90L),
            hashes = mapOf(fileLocation to "hash-1"),
        )
        val candidate = DuplicateCandidate(0, "picked.epub", 90L) { StreamFingerprint(90L, "hash-1") }

        val matches = findDuplicateMatches(existing, listOf(candidate), locator)

        assertEquals(listOf(DuplicateImportItem(0, "picked.epub", 3L, "Salt & Ember")), matches)
    }

    @Test
    fun sameSizeDifferentBytesDoNotMatch() {
        val location = "content://docs/existing.pdf"
        val existing = listOf(item(1L, "Existing", location))
        val locator = FakeLocator(
            sizes = mapOf(location to 100L),
            hashes = mapOf(location to "other"),
        )
        val candidate = DuplicateCandidate(0, "new.pdf", 100L) { StreamFingerprint(100L, "mine") }

        assertTrue(findDuplicateMatches(existing, listOf(candidate), locator).isEmpty())
        assertEquals(listOf(location), locator.hashCalls)
    }

    @Test
    fun sizeMismatchDoesNotReadPickedFileOrExistingHash() {
        val location = "content://docs/existing.pdf"
        val existing = listOf(item(1L, "Existing", location))
        val locator = FakeLocator(
            sizes = mapOf(location to 100L),
            hashes = mapOf(location to "hash"),
        )
        var readFingerprint = false
        val candidate = DuplicateCandidate(0, "tiny.txt", 5L) {
            readFingerprint = true
            StreamFingerprint(5L, "hash")
        }

        assertTrue(findDuplicateMatches(existing, listOf(candidate), locator).isEmpty())
        assertFalse(readFingerprint)
        assertTrue(locator.hashCalls.isEmpty())
    }

    @Test
    fun unknownPickedSizeStillReadsFingerprintAndMatches() {
        val location = "content://docs/existing.pdf"
        val existing = listOf(item(1L, "Existing", location))
        val locator = FakeLocator(
            sizes = mapOf(location to 100L),
            hashes = mapOf(location to "hash"),
        )
        val candidate = DuplicateCandidate(0, "new.pdf", null) { StreamFingerprint(100L, "hash") }

        val matches = findDuplicateMatches(existing, listOf(candidate), locator)

        assertEquals(1, matches.size)
        assertEquals(1L, matches.single().existingId)
    }

    @Test
    fun itemSizeColumnIsFallbackWhenLocationSizeIsUnknown() {
        val location = "content://docs/locked.epub"
        val existing = listOf(item(4L, "Locked", location, sizeBytes = 250L))
        val locator = FakeLocator(
            sizes = mapOf(location to null),
            hashes = mapOf(location to "abc"),
        )
        val candidate = DuplicateCandidate(0, "picked.epub", 250L) { StreamFingerprint(250L, "abc") }

        val matches = findDuplicateMatches(existing, listOf(candidate), locator)

        assertEquals(listOf(DuplicateImportItem(0, "picked.epub", 4L, "Locked")), matches)
    }

    @Test
    fun emptyOrBrokenExistingItemsAreIgnored() {
        val content = "content://docs/content-id"
        val existing = listOf(
            item(1L, "No location", null, sizeBytes = 100L),
            item(2L, "Empty", "content://docs/empty", sizeBytes = 0L),
            item(3L, "Unreadable", content, sizeBytes = 100L),
        )
        val locator = FakeLocator(
            sizes = mapOf("content://docs/empty" to 0L, content to 100L),
            hashes = mapOf(content to null),
        )
        val candidate = DuplicateCandidate(0, "picked.epub", 100L) { StreamFingerprint(100L, "anything") }

        assertTrue(findDuplicateMatches(existing, listOf(candidate), locator).isEmpty())
    }

    @Test
    fun matchesFirstItemWithSameBytesAndKeepsPickOrder() {
        val first = "content://docs/first.epub"
        val second = "content://docs/second.epub"
        val existing = listOf(
            item(10L, "First", first),
            item(11L, "Second", second),
        )
        val locator = FakeLocator(
            sizes = mapOf(first to 50L, second to 50L),
            hashes = mapOf(first to "same", second to "same"),
        )
        val picks = listOf(
            DuplicateCandidate(2, "copy-b.epub", 50L) { StreamFingerprint(50L, "same") },
            DuplicateCandidate(0, "copy-a.epub", 50L) { StreamFingerprint(50L, "same") },
        )

        val matches = findDuplicateMatches(existing, picks, locator)

        assertEquals(listOf(2, 0), matches.map { it.pickedIndex })
        assertEquals(listOf(10L, 10L), matches.map { it.existingId })
        assertEquals(listOf("copy-b.epub", "copy-a.epub"), matches.map { it.fileName })
    }

    @Test
    fun fingerprintThatCannotBeReadIsSkipped() {
        val location = "content://docs/existing.epub"
        val existing = listOf(item(1L, "Existing", location))
        val locator = FakeLocator(sizes = mapOf(location to 50L), hashes = mapOf(location to "hash"))
        val candidate = DuplicateCandidate(0, "broken.epub", 50L) { null }

        assertTrue(findDuplicateMatches(existing, listOf(candidate), locator).isEmpty())
        assertTrue(locator.hashCalls.isEmpty())
    }

    @Test
    fun progressReportsEachPickedFileOnceEvenWhenItsSizeSkipsHashing() {
        val location = "content://docs/existing.png"
        val existing = listOf(item(1L, "Existing", location))
        val locator = FakeLocator(sizes = mapOf(location to 100L), hashes = mapOf(location to "same"))
        val picks = listOf(
            DuplicateCandidate(0, "copy.png", 100L) { StreamFingerprint(100L, "same") },
            DuplicateCandidate(1, "other.txt", 5L) { error("size mismatch must not hash") },
            DuplicateCandidate(2, "unknown.pdf", null) { null },
        )
        val progress = ArrayList<Int>()

        val matches = findDuplicateMatches(existing, picks, locator) { progress += it }

        assertEquals(listOf(1L), matches.map { it.existingId })
        assertEquals(listOf(1, 2, 3), progress)
    }

    @Test
    fun noExistingOrNoPickedReturnsEmpty() {
        val locator = FakeLocator()
        val candidate = DuplicateCandidate(0, "one.epub", 10L) { StreamFingerprint(10L, "h") }

        assertTrue(findDuplicateMatches(emptyList(), listOf(candidate), locator).isEmpty())
        assertTrue(findDuplicateMatches(listOf(item(1L, "One", "content://docs/one")), emptyList(), locator).isEmpty())
    }
}
