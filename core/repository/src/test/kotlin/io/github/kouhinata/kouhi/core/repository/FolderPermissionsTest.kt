package io.github.kouhinata.kouhi.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderPermissionsTest {
    private val primaryTree =
        "content://com.android.externalstorage.documents/tree/primary%3ABooks"
    private val primaryDoc =
        "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FOne.epub"
    private val sdTree =
        "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AManga"
    private val sdDoc =
        "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AManga/document/1A2B-3C4D%3AManga%2FTwo.cbz"

    @Test
    fun folderTreeOfReadsTreeGrantsAndDocumentLocations() {
        val fromGrant = folderTreeOf(primaryTree)!!
        assertEquals("com.android.externalstorage.documents", fromGrant.authority)
        assertEquals("primary:Books", fromGrant.treeId)
        assertEquals(fromGrant, folderTreeOf(primaryDoc))
        val upperAuthority =
            "content://COM.ANDROID.EXTERNALSTORAGE.DOCUMENTS/tree/primary%3ABooks/document/primary%3ABooks%2FOne.epub"
        assertEquals(fromGrant.key, folderTreeOf(upperAuthority)!!.key)
        assertEquals("1A2B-3C4D:Manga", folderTreeOf(sdGrantWithQuery())!!.treeId)
        assertEquals("1A2B-3C4D:Manga", folderTreeOf(sdDoc)!!.treeId)
    }

    private fun sdGrantWithQuery(): String =
        "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AManga?foo=bar"

    @Test
    fun nonTreeOrNonContentLocationsAreIgnored() {
        assertNull(folderTreeOf(null))
        assertNull(folderTreeOf(""))
        assertNull(folderTreeOf("   "))
        assertNull(folderTreeOf("/storage/emulated/0/Downloads/a.epub"))
        assertNull(folderTreeOf("file:///storage/emulated/0/a.epub"))
        assertNull(folderTreeOf("content://com.android.externalstorage.documents/document/primary%3ABooks%2Fa.epub"))
        assertNull(folderTreeOf("content://com.android.externalstorage.documents/tree/"))
        assertNull(folderTreeOf("content://"))
    }

    @Test
    fun restoreReleasesOnlyUnusedTreeGrantsKeptNonTreeAndActiveOnes() {
        val filesGrant = "content://com.android.externalstorage.documents/tree/xyz"
        val activeTree =
            "content://com.android.externalstorage.documents/tree/primary%3AActive"
        val activeDoc =
            "content://com.android.externalstorage.documents/tree/primary%3AActive/document/primary%3AActive%2FCurrent.epub"
        val nonTreeGrant = "content://com.example.notes/note/42"
        val activeRun = listOf(activeDoc)
        val released = folderPermissionsToReleaseAfterRestore(
            heldPermissionUris = listOf(
                primaryTree,
                sdTree,
                nonTreeGrant,
                filesGrant,
                activeTree,
                null,
                primaryTree,
            ),
            restoredItemLocations = listOf(primaryDoc, "/storage/emulated/0/Local.pdf", null),
            activeRunLocations = activeRun,
        )
        assertEquals(listOf(sdTree, filesGrant), released)
    }

    @Test
    fun restoreKeepsEveryTreeGrantWhenRestoredTitlesStillUseThem() {
        val released = folderPermissionsToReleaseAfterRestore(
            heldPermissionUris = listOf(primaryTree, sdTree),
            restoredItemLocations = listOf(primaryDoc, sdDoc),
        )
        assertEquals(emptyList<String>(), released)
    }

    @Test
    fun restoreReleasesAllTreeGrantsWhenNoRestoredTitleReadsInPlace() {
        val released = folderPermissionsToReleaseAfterRestore(
            heldPermissionUris = listOf(primaryTree, sdTree, "content://com.example.notes/note/42"),
            restoredItemLocations = listOf(
                "/data/user/0/io.github.kouhinata.kouhi/files/imports/book.epub",
                null,
            ),
        )
        assertEquals(listOf(primaryTree, sdTree), released)
    }

    @Test
    fun restoreTreatsPercentDecodeAndHexCaseOfAuthorityAsTheSameTree() {
        val upperAuthorityDoc =
            "content://COM.ANDROID.EXTERNALSTORAGE.DOCUMENTS/tree/primary%3ABooks/document/primary%3ABooks%2FTwo.epub"
        val released = folderPermissionsToReleaseAfterRestore(
            heldPermissionUris = listOf(primaryTree, sdTree),
            restoredItemLocations = listOf(upperAuthorityDoc),
        )
        assertEquals(listOf(sdTree), released)
    }

    @Test
    fun treePermissionRuleAlsoHonoursCandidateFilterAndActiveRuns() {
        val released = treePermissionsToRelease(
            heldPermissionUris = listOf(primaryTree, sdTree),
            candidateTrees = listOf(folderTreeOf(primaryTree)!!, folderTreeOf(sdTree)!!),
            remainingItemLocations = listOf(primaryDoc),
            activeRunLocations = listOf(sdDoc),
        )
        assertEquals(emptyList<String>(), released)
    }
}
