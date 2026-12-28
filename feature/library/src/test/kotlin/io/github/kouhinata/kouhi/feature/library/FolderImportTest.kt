package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderImportTest {
    private fun entry(
        name: String,
        size: Long? = 100_000L,
        folder: String? = null,
        mime: String? = null,
    ) = FolderEntry(
        location = "content://docs/$name",
        displayName = name,
        mimeType = mime,
        sizeBytes = size,
        firstLevelFolder = folder,
    )

    @Test
    fun defaultsMatchTheApprovedSheet() {
        val options = FolderImportOptions()

        assertEquals(setOf(LibraryKind.BOOK, LibraryKind.COMIC, LibraryKind.VIDEO), options.kinds)
        assertEquals(20L * 1024L, options.minimumBytes)
        assertTrue(options.readInPlace)
        assertTrue(options.groupsFromSubfolders)
        assertTrue(options.hasKinds)

        assertEquals(0L, FOLDER_MINIMUM_PRESETS.first())
        assertEquals(10L * 1024L * 1024L, FOLDER_MINIMUM_PRESETS.last())
        assertTrue(FOLDER_MINIMUM_PRESETS.contains(DEFAULT_MINIMUM_BYTES))
        assertEquals(FOLDER_MINIMUM_PRESETS.sorted(), FOLDER_MINIMUM_PRESETS)
    }

    @Test
    fun thumbnailAndSystemFolderNamesAreIgnored() {
        assertTrue(isIgnoredFolderName(".thumbnails"))
        assertTrue(isIgnoredFolderName(".git"))
        assertTrue(isIgnoredFolderName("__MACOSX"))
        assertTrue(isIgnoredFolderName("__macosx"))
        assertFalse(isIgnoredFolderName("Chapters"))
        assertFalse(isIgnoredFolderName("Manga"))
    }

    @Test
    fun formatKindsAreTickedPerFormat() {
        val booksOnly = FolderImportOptions(kinds = setOf(LibraryKind.BOOK))
        val plan = planFolderImport(
            listOf(
                entry("novel.epub"),
                entry("plain.pdf"),
                entry("comic.cbz"),
                entry("anime.mp4"),
            ),
            booksOnly,
        )

        assertEquals(listOf("novel.epub", "plain.pdf"), plan.files.map { it.entry.displayName })
        assertEquals(
            listOf(
                FolderSkippedFile("comic.cbz", FolderSkipReason.FORMAT_NOT_TICKED),
                FolderSkippedFile("anime.mp4", FolderSkipReason.FORMAT_NOT_TICKED),
            ),
            plan.skipped,
        )
    }

    @Test
    fun minimumSizeSkipsOnlySmallerKnownFiles() {
        val minimum = 50L * 1024L
        val plan = planFolderImport(
            listOf(
                entry("tiny.txt", size = 20L * 1024L),
                entry("exact.txt", size = minimum),
                entry("big.pdf", size = minimum + 1L),
                entry("unknown-size.epub", size = null),
            ),
            FolderImportOptions(minimumBytes = minimum),
        )

        assertEquals(
            listOf("exact.txt", "big.pdf", "unknown-size.epub"),
            plan.files.map { it.entry.displayName },
        )
        assertEquals(
            listOf(FolderSkippedFile("tiny.txt", FolderSkipReason.TOO_SMALL, minimum)),
            plan.skipped,
        )
    }

    @Test
    fun noMinimumKeepsEverySize() {
        val plan = planFolderImport(
            listOf(entry("empty.txt", size = 0L), entry("small.txt", size = 1L)),
            FolderImportOptions(minimumBytes = 0L),
        )

        assertEquals(2, plan.files.size)
        assertTrue(plan.skipped.isEmpty())
    }

    @Test
    fun skipReasonOrderIsFormatThenTickedThenSize() {
        val plan = planFolderImport(
            listOf(
                entry("photo.png", size = 10L),
                entry("movie.mkv", size = 10L),
                entry("notes.txt", size = 10L),
            ),
            FolderImportOptions(kinds = setOf(LibraryKind.BOOK, LibraryKind.COMIC), minimumBytes = 1024L),
        )

        assertEquals(
            listOf(
                FolderSkippedFile("photo.png", FolderSkipReason.UNSUPPORTED_FORMAT),
                FolderSkippedFile("movie.mkv", FolderSkipReason.FORMAT_NOT_TICKED),
                FolderSkippedFile("notes.txt", FolderSkipReason.TOO_SMALL, 1024L),
            ),
            plan.skipped,
        )
        assertTrue(plan.files.isEmpty())
    }

    @Test
    fun kindTogglesAllTheWayOffAndBackOn() {
        val options = FolderImportOptions(kinds = setOf(LibraryKind.BOOK))
        assertTrue(options.hasKinds)

        val none = options.withKindToggled(LibraryKind.BOOK)
        assertFalse(none.hasKinds)
        assertTrue(none.kinds.isEmpty())

        val comics = none.withKindToggled(LibraryKind.COMIC)
        assertEquals(setOf(LibraryKind.COMIC), comics.kinds)
        assertTrue(comics.hasKinds)

        val both = comics.withKindToggled(LibraryKind.BOOK)
        assertEquals(setOf(LibraryKind.BOOK, LibraryKind.COMIC), both.kinds)

        val justComics = both.withKindToggled(LibraryKind.BOOK)
        assertEquals(setOf(LibraryKind.COMIC), justComics.kinds)
    }

    @Test
    fun minimumStepperStaysInsidePresets() {
        val first = FolderImportOptions(minimumBytes = FOLDER_MINIMUM_PRESETS.first())
        assertFalse(first.canDecreaseMinimum)
        assertTrue(first.canIncreaseMinimum)
        assertEquals(FOLDER_MINIMUM_PRESETS.first(), first.withMinimumStepped(-1).minimumBytes)
        assertEquals(FOLDER_MINIMUM_PRESETS[1], first.withMinimumStepped(1).minimumBytes)

        val last = FolderImportOptions(minimumBytes = FOLDER_MINIMUM_PRESETS.last())
        assertTrue(last.canDecreaseMinimum)
        assertFalse(last.canIncreaseMinimum)
        assertEquals(FOLDER_MINIMUM_PRESETS.last(), last.withMinimumStepped(1).minimumBytes)
        assertEquals(FOLDER_MINIMUM_PRESETS[FOLDER_MINIMUM_PRESETS.lastIndex - 1], last.withMinimumStepped(-1).minimumBytes)

        val middle = FolderImportOptions()
        assertEquals(20L * 1024L, middle.minimumBytes)
        assertTrue(middle.canDecreaseMinimum)
        assertTrue(middle.canIncreaseMinimum)
        assertEquals(FOLDER_MINIMUM_PRESETS[FOLDER_MINIMUM_PRESETS.indexOf(DEFAULT_MINIMUM_BYTES) + 1], middle.withMinimumStepped(1).minimumBytes)
        assertEquals(FOLDER_MINIMUM_PRESETS[FOLDER_MINIMUM_PRESETS.indexOf(DEFAULT_MINIMUM_BYTES) - 1], middle.withMinimumStepped(-1).minimumBytes)
    }

    @Test
    fun unsupportedExtensionsAndArchivesAreUnsupported() {
        val plan = planFolderImport(
            listOf(
                entry("no-extension"),
                entry("cover.png"),
                entry("old.doc"),
                entry("pack.zip"),
                entry("comic.cbr"),
                entry("weird.xyz"),
            ),
            FolderImportOptions(minimumBytes = 0L),
        )

        assertTrue(plan.files.isEmpty())
        assertEquals(
            listOf(
                FolderSkippedFile("no-extension", FolderSkipReason.UNSUPPORTED_FORMAT),
                FolderSkippedFile("cover.png", FolderSkipReason.UNSUPPORTED_FORMAT),
                FolderSkippedFile("old.doc", FolderSkipReason.UNSUPPORTED_FORMAT),
                FolderSkippedFile("pack.zip", FolderSkipReason.UNSUPPORTED_FORMAT),
                FolderSkippedFile("comic.cbr", FolderSkipReason.UNSUPPORTED_FORMAT),
                FolderSkippedFile("weird.xyz", FolderSkipReason.UNSUPPORTED_FORMAT),
            ),
            plan.skipped,
        )
    }

    @Test
    fun groupsModeUsesFirstLevelSubfolderForNestedFiles() {
        val plan = planFolderImport(
            listOf(
                entry("loose.epub", folder = null),
                entry("one.epub", folder = "Novels"),
                entry("nested-two.epub", folder = "Novels"),
                entry("comic.cbz", folder = "Manga"),
            ),
            FolderImportOptions(groupsFromSubfolders = true),
        )

        assertEquals(
            listOf(null, "Novels", "Novels", "Manga"),
            plan.files.map { it.groupName },
        )
        assertEquals(
            listOf("loose.epub", "one.epub", "nested-two.epub", "comic.cbz"),
            plan.files.map { it.entry.displayName },
        )
    }

    @Test
    fun flatModeLeavesEveryFileUngrouped() {
        val plan = planFolderImport(
            listOf(
                entry("one.epub", folder = "Novels"),
                entry("comic.cbz", folder = "Manga"),
                entry("loose.txt", folder = null),
            ),
            FolderImportOptions(groupsFromSubfolders = false),
        )

        assertTrue(plan.files.all { it.groupName == null })
    }

    @Test
    fun blankSubfolderNameStaysUngrouped() {
        val plan = planFolderImport(
            listOf(entry("one.epub", folder = "  ")),
            FolderImportOptions(groupsFromSubfolders = true),
        )

        assertNull(plan.files.single().groupName)
    }

    @Test
    fun skippedReportGroupsNamesByReasonAndKeepsMinimum() {
        val skipped = listOf(
            FolderSkippedFile("cover.png", FolderSkipReason.UNSUPPORTED_FORMAT),
            FolderSkippedFile("preface.txt", FolderSkipReason.TOO_SMALL, 20_480L),
            FolderSkippedFile("night-train.mp4", FolderSkipReason.FORMAT_NOT_TICKED),
            FolderSkippedFile("short-poem.txt", FolderSkipReason.TOO_SMALL, 20_480L),
            FolderSkippedFile("snowline.mkv", FolderSkipReason.FORMAT_NOT_TICKED),
            FolderSkippedFile("old-notes.doc", FolderSkipReason.UNSUPPORTED_FORMAT),
            FolderSkippedFile("reading-list.md", FolderSkipReason.TOO_SMALL, 20_480L),
        )

        val report = folderSkippedReport(skipped)

        assertEquals(7, report.total)
        assertFalse(report.isEmpty)
        assertEquals(
            listOf(
                FolderSkipReason.TOO_SMALL,
                FolderSkipReason.FORMAT_NOT_TICKED,
                FolderSkipReason.UNSUPPORTED_FORMAT,
            ),
            report.groups.map { it.reason },
        )
        assertEquals(
            listOf("preface.txt", "short-poem.txt", "reading-list.md"),
            report.groups[0].files,
        )
        assertEquals(20_480L, report.groups[0].minimumBytes)
        assertEquals(listOf("night-train.mp4", "snowline.mkv"), report.groups[1].files)
        assertNull(report.groups[1].minimumBytes)
        assertEquals(listOf("cover.png", "old-notes.doc"), report.groups[2].files)
    }

    @Test
    fun skippedReportOmitsEmptyReasonsAndEmptyList() {
        val report = folderSkippedReport(
            listOf(FolderSkippedFile("tiny.txt", FolderSkipReason.TOO_SMALL, 1024L)),
            minimumBytes = 1024L,
        )

        assertEquals(1, report.total)
        assertEquals(listOf(FolderSkipReason.TOO_SMALL), report.groups.map { it.reason })
        assertEquals(1024L, report.minimumBytes)

        val empty = folderSkippedReport(emptyList())
        assertTrue(empty.isEmpty)
        assertEquals(0, empty.total)
    }

    @Test
    fun cancelledImportHidesSkippedSheetWhileFinishedImportKeepsIt() {
        val skipped = listOf(FolderSkippedFile("tiny.txt", FolderSkipReason.TOO_SMALL, 20_480L))

        assertNull(finishedFolderSkippedReport(cancelled = true, skipped = skipped, minimumBytes = 20_480L))

        val report = finishedFolderSkippedReport(cancelled = false, skipped = skipped, minimumBytes = 20_480L)
        assertEquals(listOf("tiny.txt"), report?.groups?.single()?.files)
        assertNull(
            finishedFolderSkippedReport(cancelled = false, skipped = emptyList(), minimumBytes = 20_480L),
        )
    }

    @Test
    fun plannedFilesKeepFolderOrderAndFolderNamesWithSizes() {
        val entries = listOf(
            entry("a.txt", size = 100L, folder = "Novels"),
            entry("b.png", size = 100L, folder = "Covers"),
            entry("c.epub", size = 100L, folder = "Novels"),
        )

        val plan = planFolderImport(
            entries,
            FolderImportOptions(kinds = setOf(LibraryKind.BOOK), minimumBytes = 50L),
        )

        assertEquals(listOf("a.txt", "c.epub"), plan.files.map { it.entry.displayName })
        assertEquals(listOf("Novels", "Novels"), plan.files.map { it.groupName })
        assertEquals(listOf("b.png"), plan.skipped.map { it.displayName })
    }

    @Test
    fun folderUpdateReplacesGroupsWhileFilePickUpdateKeepsThem() {
        // Folder import Update in groups mode: old memberships clear, the new group is attached.
        assertEquals(
            GroupPersistPlan(clearGroups = true, attachGroup = "Fantasy"),
            groupPersistPlan(existing = true, replaceGroups = true, groupName = "  Fantasy  "),
        )
        // Flat folder mode (no subfolder group): Update still clears the old group.
        assertEquals(
            GroupPersistPlan(clearGroups = true, attachGroup = null),
            groupPersistPlan(existing = true, replaceGroups = true, groupName = null),
        )
        // Plain file-pick Update keeps whatever group the item already had.
        assertEquals(
            GroupPersistPlan(clearGroups = false, attachGroup = null),
            groupPersistPlan(existing = true, replaceGroups = false, groupName = null),
        )
        // A newly added item never deletes memberships (it has none) and ignores blank names.
        assertEquals(
            GroupPersistPlan(clearGroups = false, attachGroup = null),
            groupPersistPlan(existing = false, replaceGroups = true, groupName = "   "),
        )
        assertEquals(
            GroupPersistPlan(clearGroups = false, attachGroup = "Novels"),
            groupPersistPlan(existing = false, replaceGroups = true, groupName = "Novels"),
        )
    }

    @Test
    fun ungroupedIsReportedOnlyWhenAWantedGroupFailedToAttach() {
        assertEquals("Fantasy", ungroupedGroupName("Fantasy", attachFailed = true))
        assertNull(ungroupedGroupName("Fantasy", attachFailed = false))
        assertNull(ungroupedGroupName(null, attachFailed = true))
    }

    @Test
    fun folderGroupLookupMatchesNamesLikeTheUi() {
        fun group(id: Long, name: String) = LibraryGroupEntity(
            id = id,
            name = name,
            parentId = null,
            sortOrder = 0,
            createdAt = 0L,
        )
        val groups = listOf(group(3L, "éclair"), group(5L, "Novels"))

        // SQLite NOCASE folds ASCII only; the UI folds É to é, so folder import must too (T-111).
        assertEquals(3L, matchingTopLevelGroupId(groups, "Éclair"))
        assertEquals(3L, matchingTopLevelGroupId(groups, "  ÉCLAIR  "))
        assertEquals(5L, matchingTopLevelGroupId(groups, "novels"))
        // An accent-free spelling is a different name, exactly as the UI duplicate check sees it.
        assertNull(matchingTopLevelGroupId(groups, "eclair"))
        assertNull(matchingTopLevelGroupId(groups, "Manga"))
        assertNull(matchingTopLevelGroupId(groups, "   "))
        assertNull(matchingTopLevelGroupId(emptyList(), "Éclair"))

        // With both spellings already stored, the oldest group (lowest id) wins.
        val both = listOf(group(3L, "éclair"), group(9L, "Éclair"))
        assertEquals(3L, matchingTopLevelGroupId(both, "ÉCLAIR"))
    }
}
