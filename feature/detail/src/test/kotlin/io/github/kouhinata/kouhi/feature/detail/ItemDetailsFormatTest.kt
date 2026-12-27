package io.github.kouhinata.kouhi.feature.detail

import io.github.kouhinata.kouhi.core.database.ItemDetailRow
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemDetailsFormatTest {
    private val root: File = Files.createTempDirectory("kouhi-detail-test").toFile()
    private val filesDir = File(root, "app-files").apply { mkdirs() }
    private val importsDir = File(filesDir, "imports").apply { mkdirs() }
    private val coversDir = File(filesDir, "covers").apply { mkdirs() }
    private val addedAt = Instant.parse("2026-12-14T09:41:00Z").toEpochMilli()
    private val utc = TimeZone.getTimeZone("UTC")

    @After
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun row(
        id: Long = 7L,
        title: String = "The Glass Orchard",
        author: String? = "Ilse Marchetti",
        format: String? = "epub",
        location: String? = File(importsDir, "copy.epub").absolutePath,
        sizeBytes: Long? = 1_887_437L,
        addedAt: Long = this.addedAt,
        sourceName: String? = "Golden Grove Books",
        progressPercent: Double? = 0.62,
    ) = ItemDetailRow(
        id = id,
        title = title,
        author = author,
        format = format,
        location = location,
        sizeBytes = sizeBytes,
        addedAt = addedAt,
        sourceName = sourceName,
        progressPercent = progressPercent,
    )

    private fun ItemDetailsUi.fact(label: DetailFactLabel): ItemDetailsFact? =
        facts.firstOrNull { it.label == label }

    @Test
    fun formatUppercasesAndTrimsStoredCodeAndOmitsBlank() {
        assertEquals("EPUB", formatDetailFormat("epub"))
        assertEquals("CBZ", formatDetailFormat("  cbz  "))
        assertEquals("TXT", formatDetailFormat("Txt"))
        assertNull(formatDetailFormat(null))
        assertNull(formatDetailFormat(""))
        assertNull(formatDetailFormat("   "))
    }

    @Test
    fun sizeUses1024StepsWithOneDecimalAboveBytes() {
        assertNull(formatDetailSize(null))
        assertNull(formatDetailSize(-1L))
        assertEquals("0 B", formatDetailSize(0L))
        assertEquals("640 B", formatDetailSize(640L))
        assertEquals("1023 B", formatDetailSize(1023L))
        assertEquals("1.0 KB", formatDetailSize(1024L))
        assertEquals("1.2 KB", formatDetailSize(1229L))
        assertEquals("1023.9 KB", formatDetailSize(1_048_524L))
        assertEquals("1.0 MB", formatDetailSize(1_048_575L))
        assertEquals("1.0 MB", formatDetailSize(1_048_576L))
        assertEquals("1.8 MB", formatDetailSize(1_887_437L))
        assertEquals("12.4 MB", formatDetailSize(13_002_342L))
        assertEquals("1.0 GB", formatDetailSize(1_073_741_824L))
    }

    @Test
    fun progressRoundsToWholePercentAndKeepsZeroVisible() {
        assertNull(formatDetailProgress(null))
        assertNull(formatDetailProgress(Double.NaN))
        assertNull(formatDetailProgress(Double.POSITIVE_INFINITY))
        assertNull(formatDetailProgress(Double.NEGATIVE_INFINITY))
        assertEquals(0, formatDetailProgress(0.0))
        assertEquals(0, formatDetailProgress(-0.2))
        assertEquals(0, formatDetailProgress(0.004))
        assertEquals(1, formatDetailProgress(0.006))
        assertEquals(62, formatDetailProgress(0.62))
        assertEquals(63, formatDetailProgress(0.625))
        assertEquals(99, formatDetailProgress(0.994))
        assertEquals(100, formatDetailProgress(1.0))
        assertEquals(100, formatDetailProgress(1.3))
    }

    @Test
    fun addedUsesDeviceLocaleAndTimeZone() {
        val london = formatDetailAdded(addedAt, Locale.UK, utc)
        assertTrue(london.contains("2026"))
        assertTrue(london.contains("14"))
        assertTrue(london.contains("09:41"))

        val plusTwo = formatDetailAdded(addedAt, Locale.UK, TimeZone.getTimeZone("GMT+02:00"))
        assertTrue(plusTwo.contains("11:41"))
        assertNotEquals(london, plusTwo)

        val us = formatDetailAdded(addedAt, Locale.US, utc)
        assertNotEquals(london, us)
    }

    @Test
    fun copiedOrPastedFilesReadInsideKouhi() {
        val copy = File(importsDir, "book.epub")
        copy.writeText("x")
        assertEquals(ItemLocation.InsideKouhi, resolveDetailLocation(copy.absolutePath, importsDir))
        assertEquals(
            ItemLocation.InsideKouhi,
            resolveDetailLocation(File(importsDir, "pasted.txt").absolutePath, importsDir),
        )
        assertEquals(
            ItemLocation.InsideKouhi,
            resolveDetailLocation("file://${copy.absolutePath}", importsDir),
        )
    }

    @Test
    fun ownedCheckRejectsEscapesSiblingsAndUris() {
        val sibling = File(filesDir, "imports2/copy.epub")
        assertNull(resolveDetailLocation(sibling.absolutePath, importsDir))
        assertNull(resolveDetailLocation("${importsDir.absolutePath}/../covers/x.epub", importsDir))
        assertNull(resolveDetailLocation(importsDir.absolutePath, importsDir))
        assertNull(resolveDetailLocation(coversDir.absolutePath, importsDir))
        assertNull(resolveDetailLocation("imports/copy.epub", importsDir))
        assertNull(resolveDetailLocation(null, importsDir))
        assertNull(resolveDetailLocation("  ", importsDir))
        assertNull(resolveDetailLocation("https://example.com/book.epub", importsDir))
    }

    @Test
    fun readInPlaceContentUriShowsDecodedPathWithoutVolumePrefix() {
        val primary =
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/" +
                "primary%3ABooks%2FSub%2FFile.epub"
        assertEquals(
            ItemLocation.ReadablePath("Books/Sub/File.epub"),
            resolveDetailLocation(primary, importsDir),
        )

        val sdCard =
            "content://com.android.externalstorage.documents/tree/1234-5678%3ABooks/document/" +
                "1234-5678%3ABooks%2FComics%2FCaf%C3%A9%20Vol.%201.cbz"
        assertEquals(
            ItemLocation.ReadablePath("Books/Comics/Café Vol. 1.cbz"),
            resolveDetailLocation(sdCard, importsDir),
        )

        val raw =
            "content://com.android.providers.downloads.documents/document/" +
                "raw%3A%2Fstorage%2Femulated%2F0%2FDownload%2FMy%20Book.pdf"
        assertEquals(
            ItemLocation.ReadablePath("Download/My Book.pdf"),
            resolveDetailLocation(raw, importsDir),
        )

        val noVolume = "content://docs/document/Books%2FPlain.epub"
        assertEquals(
            ItemLocation.ReadablePath("Books/Plain.epub"),
            resolveDetailLocation(noVolume, importsDir),
        )
    }

    @Test
    fun contentUriNeverShowsInternalAppPathsOrUndecodableValues() {
        val ownedCopy = File(importsDir, "copy.epub").apply { writeText("x") }
        val encodedOwned = encodePath(ownedCopy.absolutePath)
        val ownedUri = "content://docs/tree/primary%3ABooks/document/$encodedOwned"
        assertEquals(ItemLocation.InsideKouhi, resolveDetailLocation(ownedUri, importsDir))

        val coverUri = "content://docs/document/" + encodePath(File(coversDir, "c.epub").absolutePath)
        assertNull(resolveDetailLocation(coverUri, importsDir))

        val appData = "/data/user/0/io.github.kouhinata.kouhi/files/imports/x.epub"
        assertNull(resolveDetailLocation(appData, importsDir))
        assertNull(resolveDetailLocation("/home/someone/private/book.epub", importsDir))
        assertNull(resolveDetailLocation("content://docs/", importsDir))
        assertNull(resolveDetailLocation("content://docs/document/", importsDir))
        assertNull(resolveDetailLocation("content://docs/document/%20", importsDir))
        assertNull(resolveDetailLocation("content://docs/tree/primary%3ABooks", importsDir))
    }

    @Test
    fun providerDocumentIdsFallBackToTheFileNameInsteadOfShowingTheId() {
        val ids = listOf(
            "content://com.android.providers.downloads.documents/document/msf%3A123",
            "content://com.android.providers.downloads.documents/document/123",
            "content://com.android.externalstorage.documents/document/primary%3A123",
            "content://com.android.providers.downloads.documents/document/raw%3A123",
        )
        for (id in ids) {
            assertNull(id, resolveDetailLocation(id, importsDir))
            assertEquals(
                id,
                ItemLocation.ReadablePath("My Book.epub"),
                resolveDetailLocation(id, importsDir) { "My Book.epub" },
            )
        }
        assertNull(resolveDetailLocation(ids.first(), importsDir) { "   " })
    }

    @Test
    fun readableContentPathsNeverAskForTheFileNameFallback() {
        var asked = 0
        val readable = "content://com.android.externalstorage.documents/document/primary%3ABooks%2FFile.epub"
        assertEquals(
            ItemLocation.ReadablePath("Books/File.epub"),
            resolveDetailLocation(readable, importsDir) {
                asked++
                "Fallback"
            },
        )
        val rootFile = "content://com.android.externalstorage.documents/document/primary%3AFile.epub"
        assertEquals(
            ItemLocation.ReadablePath("File.epub"),
            resolveDetailLocation(rootFile, importsDir) {
                asked++
                "Fallback"
            },
        )
        val internal = "content://docs/document/" + encodePath("/data/user/0/io.github.kouhinata.kouhi/files/x.epub")
        assertNull(
            resolveDetailLocation(internal, importsDir) {
                asked++
                "Fallback"
            },
        )
        assertEquals(0, asked)
    }

    @Test
    fun opaqueContentRowShowsTheFileNameLocation() {
        val details = buildItemDetails(
            row(
                location = "content://com.android.providers.downloads.documents/document/msf%3A123",
                progressPercent = null,
            ),
            importsDir,
            Locale.UK,
            utc,
            fallbackFileName = { "My Book.epub" },
        )
        assertEquals(
            ItemLocation.ReadablePath("My Book.epub"),
            (details.fact(DetailFactLabel.LOCATION) as ItemDetailsFact.Location).location,
        )
    }

    @Test
    fun publicStoragePathsReadWithoutInternalPrefixes() {
        assertEquals(
            ItemLocation.ReadablePath("Books/File.epub"),
            resolveDetailLocation("/storage/emulated/0/Books/File.epub", importsDir),
        )
        assertEquals(
            ItemLocation.ReadablePath("Books/File.epub"),
            resolveDetailLocation("/storage/1234-5678/Books/File.epub", importsDir),
        )
        assertEquals(
            ItemLocation.ReadablePath("Books/File.epub"),
            resolveDetailLocation("/storage/self/primary/Books/File.epub", importsDir),
        )
        assertEquals(
            ItemLocation.ReadablePath("Books/File.epub"),
            resolveDetailLocation("/sdcard/Books/File.epub", importsDir),
        )
        assertEquals(
            ItemLocation.ReadablePath("Books/My Book.epub"),
            resolveDetailLocation("file:///storage/emulated/0/Books/My%20Book.epub", importsDir),
        )
        assertNull(resolveDetailLocation("/storage/emulated/0/", importsDir))
        assertNull(resolveDetailLocation("file://remote-host/Books/File.epub", importsDir))
    }

    @Test
    fun fullRowShowsAllFactsInOrder() {
        val details = buildItemDetails(row(), importsDir, Locale.UK, utc)
        assertEquals(7L, details.id)
        assertEquals("The Glass Orchard", details.title)
        assertEquals("Ilse Marchetti", details.author)
        assertEquals(
            listOf(
                DetailFactLabel.FORMAT,
                DetailFactLabel.SIZE,
                DetailFactLabel.LOCATION,
                DetailFactLabel.SOURCE,
                DetailFactLabel.ADDED,
                DetailFactLabel.PROGRESS,
            ),
            details.facts.map { it.label },
        )
        assertEquals("EPUB", (details.fact(DetailFactLabel.FORMAT) as ItemDetailsFact.Text).value)
        assertEquals("1.8 MB", (details.fact(DetailFactLabel.SIZE) as ItemDetailsFact.Text).value)
        assertEquals(
            ItemLocation.InsideKouhi,
            (details.fact(DetailFactLabel.LOCATION) as ItemDetailsFact.Location).location,
        )
        assertEquals(
            "Golden Grove Books",
            (details.fact(DetailFactLabel.SOURCE) as ItemDetailsFact.Text).value,
        )
        assertEquals(formatDetailAdded(addedAt, Locale.UK, utc), (details.fact(DetailFactLabel.ADDED) as ItemDetailsFact.Text).value)
        assertEquals(62, (details.fact(DetailFactLabel.PROGRESS) as ItemDetailsFact.Progress).percent)
    }

    @Test
    fun pastedTextOmitsMissingAuthorSourceAndProgress() {
        val details = buildItemDetails(
            row(
                id = 9L,
                title = "Harbor Notes",
                author = null,
                format = "TXT",
                location = File(importsDir, "pasted.txt").absolutePath,
                sizeBytes = 1229L,
                sourceName = null,
                progressPercent = null,
            ),
            importsDir,
            Locale.UK,
            utc,
        )
        assertNull(details.author)
        assertEquals(
            listOf(
                DetailFactLabel.FORMAT,
                DetailFactLabel.SIZE,
                DetailFactLabel.LOCATION,
                DetailFactLabel.ADDED,
            ),
            details.facts.map { it.label },
        )
        assertNull(details.fact(DetailFactLabel.SOURCE))
        assertNull(details.fact(DetailFactLabel.PROGRESS))
        assertEquals("TXT", (details.fact(DetailFactLabel.FORMAT) as ItemDetailsFact.Text).value)
        assertEquals("1.2 KB", (details.fact(DetailFactLabel.SIZE) as ItemDetailsFact.Text).value)
    }

    @Test
    fun storedZeroProgressStillShowsAsZeroPercent() {
        val details = buildItemDetails(
            row(progressPercent = 0.0, sourceName = null, author = null),
            importsDir,
            Locale.UK,
            utc,
        )
        assertNull(details.fact(DetailFactLabel.SOURCE))
        val progress = details.fact(DetailFactLabel.PROGRESS) as ItemDetailsFact.Progress
        assertEquals(0, progress.percent)
        assertEquals(DetailFactLabel.PROGRESS, details.facts.last().label)
    }

    @Test
    fun blankOrMissingFieldsAreLeftOutWithoutRewritingText() {
        val details = buildItemDetails(
            row(
                title = "  Keep  Spaces  ",
                author = "   ",
                format = "  ",
                location = "  ",
                sizeBytes = null,
                sourceName = " ",
                progressPercent = null,
            ),
            importsDir,
            Locale.UK,
            utc,
        )
        assertEquals("  Keep  Spaces  ", details.title)
        assertNull(details.author)
        assertEquals(listOf(DetailFactLabel.ADDED), details.facts.map { it.label })
        assertFalse(details.facts.any { it.label == DetailFactLabel.SOURCE })
        assertFalse(details.facts.any { it.label == DetailFactLabel.PROGRESS })
    }

    @Test
    fun readInPlaceRowShowsReadableLocation() {
        val location =
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/" +
                "primary%3ABooks%2FAnthologies%2FLong.epub"
        val details = buildItemDetails(
            row(location = location, progressPercent = 0.37),
            importsDir,
            Locale.UK,
            utc,
        )
        assertEquals(
            ItemLocation.ReadablePath("Books/Anthologies/Long.epub"),
            (details.fact(DetailFactLabel.LOCATION) as ItemDetailsFact.Location).location,
        )
        assertEquals(37, (details.fact(DetailFactLabel.PROGRESS) as ItemDetailsFact.Progress).percent)
    }

    private fun encodePath(path: String): String = buildString {
        for (byte in path.toByteArray(Charsets.UTF_8)) {
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "/._-") {
                append(char)
            } else {
                append('%')
                append("%02X".format(value))
            }
        }
    }
}
