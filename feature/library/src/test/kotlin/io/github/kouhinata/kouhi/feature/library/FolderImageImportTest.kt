package io.github.kouhinata.kouhi.feature.library

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderImageImportTest {
    private fun file(name: String, folder: FolderRef, first: String? = null) = FolderEntry(
        location = "${folder.location}/$name",
        displayName = name,
        sizeBytes = 30_000L,
        firstLevelFolder = first,
        folder = folder,
    )

    @Test fun aFolderOfPicturesBecomesOneComicWithPagesInOrder() {
        val comic = FolderRef("root/comic", "comic", depth = 1)
        val plan = planFolderImport(
            listOf(file("10.jpg", comic, "comic"), file("2.jpg", comic, "comic")),
            FolderImportOptions(),
        )
        assertEquals(listOf("comic"), plan.files.map { it.entry.displayName })
        assertEquals(listOf("2.jpg", "10.jpg"), plan.files[0].pages.map { it.displayName })
        assertEquals(null, plan.files[0].groupName)
    }

    @Test fun chapterFoldersJoinTheirSeriesGroup() {
        val chapter = FolderRef("root/series/ch1", "ch1", depth = 2)
        val plan = planFolderImport(
            listOf(file("1.jpg", chapter, "series"), file("2.jpg", chapter, "series")),
            FolderImportOptions(),
        )
        assertEquals("series", plan.files.single().groupName)
    }

    @Test fun picturesBesideBooksOrSubfoldersStaySkipped() {
        val books = FolderRef("root/books", "books", depth = 1)
        val parent = FolderRef("root", "root", depth = 0, hasSubfolders = true)
        val plan = planFolderImport(
            listOf(file("a.epub", books), file("1.jpg", books), file("2.jpg", books), file("c.jpg", parent)),
            FolderImportOptions(),
        )
        assertEquals(listOf("a.epub"), plan.files.map { it.entry.displayName })
        assertEquals(3, plan.skipped.count { it.reason == FolderSkipReason.UNSUPPORTED_FORMAT })
    }

    @Test fun comicsNotTickedSkipsTheWholeFolderOnce() {
        val comic = FolderRef("root/comic", "comic", depth = 1)
        val plan = planFolderImport(
            listOf(file("1.jpg", comic), file("2.jpg", comic)),
            FolderImportOptions(kinds = setOf(LibraryKind.BOOK)),
        )
        assertEquals(listOf(FolderSkippedFile("comic", FolderSkipReason.FORMAT_NOT_TICKED)), plan.skipped)
    }
}
