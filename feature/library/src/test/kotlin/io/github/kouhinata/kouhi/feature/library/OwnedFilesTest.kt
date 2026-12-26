package io.github.kouhinata.kouhi.feature.library

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnedFilesTest {
    private val root: File = Files.createTempDirectory("kouhi-owned-test").toFile()
    private val filesDir = File(root, "app-files").apply { mkdirs() }
    private val importsDir = File(filesDir, "imports").apply { mkdirs() }
    private val coversDir = File(filesDir, "covers").apply { mkdirs() }
    private val userDir = File(root, "user-books").apply { mkdirs() }

    @After
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun write(file: File, bytes: ByteArray = "original-bytes".toByteArray()): File {
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return file
    }

    @Test
    fun ownedFileMustBeAbsoluteAndInsideTheOwnedDirectory() {
        val copy = write(File(importsDir, "copy.epub"))
        val original = write(File(userDir, "original.epub"))
        val sibling = write(File(filesDir, "imports2/copy.epub"))

        assertEquals(copy.canonicalFile, ownedKouhiFile(copy.absolutePath, importsDir))
        assertNull(ownedKouhiFile(original.absolutePath, importsDir))
        assertNull(ownedKouhiFile(sibling.absolutePath, importsDir))
        assertNull(ownedKouhiFile("${importsDir.absolutePath}/../user-books/original.epub", importsDir))
        assertNull(ownedKouhiFile("content://docs/tree%3Abook", importsDir))
        assertNull(ownedKouhiFile("file://${copy.absolutePath}", importsDir))
        assertNull(ownedKouhiFile("imports/copy.epub", importsDir))
        assertNull(ownedKouhiFile(null, importsDir))
        assertNull(ownedKouhiFile("  ", importsDir))
        assertNull(ownedKouhiFile(importsDir.absolutePath, importsDir))
    }

    @Test
    fun updateNeverDeletesReadInPlaceOriginal() {
        val original = write(File(importsDir, "not-owned-by-user.epub"))
        val contentLocation = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fone.epub"

        assertNull(replacedKouhiFile(contentLocation, "/new/copy.epub", importsDir))
        deleteReplacedKouhiFile(contentLocation, "/new/copy.epub", importsDir)

        assertTrue(original.isFile)
        assertArrayEquals("original-bytes".toByteArray(), original.readBytes())
    }

    @Test
    fun updateNeverDeletesAUserFileOutsideOwnedStorage() {
        val original = write(File(userDir, "original.epub"))
        val bytesBefore = original.readBytes()

        assertNull(replacedKouhiFile(original.absolutePath, "/new/copy.epub", importsDir))
        deleteReplacedKouhiFile(original.absolutePath, "/new/copy.epub", importsDir)

        assertTrue(original.isFile)
        assertArrayEquals(bytesBefore, original.readBytes())
    }

    @Test
    fun updateDeletesOnlyItsOwnOldCopy() {
        val ownedCopy = write(File(importsDir, "old-copy.epub"))
        val replacement = File(importsDir, "new-copy.epub")
        val original = write(File(userDir, "picked.epub"))

        val toDelete = replacedKouhiFile(ownedCopy.absolutePath, replacement.absolutePath, importsDir)
        assertNotNull(toDelete)
        deleteReplacedKouhiFile(ownedCopy.absolutePath, replacement.absolutePath, importsDir)

        assertFalse(ownedCopy.exists())
        assertTrue(original.isFile)
        assertArrayEquals("original-bytes".toByteArray(), original.readBytes())
    }

    @Test
    fun samePathIsNeverDeletedAsItsOwnReplacement() {
        val ownedCopy = write(File(importsDir, "same.epub"))

        assertNull(replacedKouhiFile(ownedCopy.absolutePath, ownedCopy.absolutePath, importsDir))
        deleteReplacedKouhiFile(ownedCopy.absolutePath, ownedCopy.absolutePath, importsDir)

        assertTrue(ownedCopy.isFile)
    }

    @Test
    fun updateReplacingReadInPlaceWithCopyDeletesNoOriginal() {
        val contentLocation = "content://docs/original.epub"
        val copiedReplacement = write(File(importsDir, "fresh-copy.epub"))

        val oldToDelete = replacedKouhiFile(contentLocation, copiedReplacement.absolutePath, importsDir)

        assertNull(oldToDelete)
        assertTrue(copiedReplacement.isFile)
        assertTrue(copiedReplacement.readBytes().isNotEmpty())
    }

    @Test
    fun coversFollowTheSameOwnershipRule() {
        val ownedCover = write(File(coversDir, "cover.jpg"))
        val outsideCover = write(File(userDir, "user-cover.jpg"))
        val newCover = File(coversDir, "new-cover.jpg")

        val owned = replacedKouhiFile(ownedCover.absolutePath, newCover.absolutePath, coversDir)
        assertNotNull(owned)
        deleteReplacedKouhiFile(ownedCover.absolutePath, newCover.absolutePath, coversDir)
        assertFalse(ownedCover.exists())

        assertNull(replacedKouhiFile(outsideCover.absolutePath, newCover.absolutePath, coversDir))
        deleteReplacedKouhiFile(outsideCover.absolutePath, newCover.absolutePath, coversDir)
        assertTrue(outsideCover.isFile)
        assertArrayEquals("original-bytes".toByteArray(), outsideCover.readBytes())
    }

    @Test
    fun deleteRemovesOwnedImportCopyAndCoverOnly() {
        val ownedCopy = write(File(importsDir, "item.epub"), "copy".toByteArray())
        val ownedCover = write(File(coversDir, "item.jpg"), "cover".toByteArray())
        val original = write(File(userDir, "original.epub"), "original".toByteArray())
        val userCover = write(File(userDir, "cover.jpg"), "user-cover".toByteArray())

        val plan = listOf(
            ownedItemFiles(ownedCopy.absolutePath, ownedCover.absolutePath, importsDir, coversDir),
            ownedItemFiles(original.absolutePath, userCover.absolutePath, importsDir, coversDir),
            ownedItemFiles(
                "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fone.epub",
                null,
                importsDir,
                coversDir,
            ),
        )
        assertEquals(listOf(ownedCopy.canonicalFile), plan[0].all.filter { it.parentFile == importsDir.canonicalFile })
        assertEquals(listOf(ownedCover.canonicalFile), plan[0].all.filter { it.parentFile == coversDir.canonicalFile })
        assertTrue(plan[1].all.isEmpty())
        assertTrue(plan[2].all.isEmpty())

        deleteOwnedItemFiles(plan)

        assertFalse(ownedCopy.exists())
        assertFalse(ownedCover.exists())
        assertTrue(original.isFile)
        assertArrayEquals("original".toByteArray(), original.readBytes())
        assertTrue(userCover.isFile)
        assertArrayEquals("user-cover".toByteArray(), userCover.readBytes())
    }

    @Test
    fun deleteNeverUsesOneFolderToDeleteAFileInAnother() {
        val importsFile = write(File(importsDir, "book.epub"), "copy".toByteArray())
        val coversFile = write(File(coversDir, "book.jpg"), "cover".toByteArray())
        val outside = write(File(userDir, "book.epub"), "original".toByteArray())

        // A location inside covers is not an owned import copy; a cover inside imports is not an owned cover.
        val swapped = ownedItemFiles(
            location = coversFile.absolutePath,
            coverPath = importsFile.absolutePath,
            importsDir = importsDir,
            coversDir = coversDir,
        )
        assertTrue(swapped.all.isEmpty())

        // Traversal and missing files never enter the plan.
        val sneaky = ownedItemFiles(
            location = "${importsDir.absolutePath}/../user-books/book.epub",
            coverPath = File(coversDir, "missing.jpg").absolutePath,
            importsDir = importsDir,
            coversDir = coversDir,
        )
        assertTrue(sneaky.all.isEmpty())

        deleteOwnedItemFiles(listOf(swapped, sneaky))

        assertTrue(importsFile.isFile)
        assertTrue(coversFile.isFile)
        assertTrue(outside.isFile)
        assertArrayEquals("original".toByteArray(), outside.readBytes())
    }

    @Test
    fun deleteHandlesSeveralItemsAndMissingFiles() {
        val first = write(File(importsDir, "one.epub"), "one".toByteArray())
        val second = write(File(importsDir, "two.epub"), "two".toByteArray())
        val cover = write(File(coversDir, "one.jpg"), "cover".toByteArray())
        val original = write(File(userDir, "two-original.epub"), "original-two".toByteArray())

        val plan = listOf(
            ownedItemFiles(first.absolutePath, cover.absolutePath, importsDir, coversDir),
            ownedItemFiles(second.absolutePath, null, importsDir, coversDir),
            ownedItemFiles(original.absolutePath, null, importsDir, coversDir),
            ownedItemFiles(first.absolutePath, cover.absolutePath, importsDir, coversDir),
        )
        deleteOwnedItemFiles(plan)

        assertFalse(first.exists())
        assertFalse(second.exists())
        assertFalse(cover.exists())
        assertTrue(original.isFile)
        assertArrayEquals("original-two".toByteArray(), original.readBytes())
    }

    @Test
    fun folderTreeOfExtractsDecodedTreeFromDocumentAndPermissionUris() {
        val location = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fone.epub"
        val permission = "content://com.android.externalstorage.documents/tree/primary%3ABooks"
        val expected = FolderTreeRef("com.android.externalstorage.documents", "primary:Books")

        assertEquals(expected, folderTreeOf(location))
        assertEquals(expected, folderTreeOf(permission))
        assertEquals(expected.key, folderTreeOf(permission)?.key)
        assertEquals(
            expected.key,
            folderTreeOf("content://COM.Android.ExternalStorage.Documents/tree/primary%3ABooks/document/x")?.key,
        )
        // Encoded slash stays inside the tree id because the path splits before decoding.
        assertEquals(
            FolderTreeRef("auth", "primary:Books/Nested"),
            folderTreeOf("content://auth/tree/primary%3ABooks%2FNested/document/primary%3ABooks%2FNested%2Fa.epub"),
        )
        assertEquals(
            FolderTreeRef("auth", "primary:Books"),
            folderTreeOf("  content://auth/tree/primary%3ABooks/document/x?query=1#frag  "),
        )

        assertNull(folderTreeOf(null))
        assertNull(folderTreeOf(""))
        assertNull(folderTreeOf("   "))
        assertNull(folderTreeOf("/app/imports/book.epub"))
        assertNull(folderTreeOf("file:///storage/emulated/0/book.epub"))
        assertNull(folderTreeOf("content://auth/document/primary%3ABooks%2Fone.epub"))
        assertNull(folderTreeOf("content://auth/tree/"))
        assertNull(folderTreeOf("content:///tree/primary%3ABooks"))

        assertEquals(
            listOf(
                FolderTreeRef("com.android.externalstorage.documents", "primary:Books"),
                FolderTreeRef("auth", "primary:Music"),
                FolderTreeRef("auth", "primary:Books"),
            ),
            folderTreesOf(
                listOf(
                    location,
                    "/app/imports/book.epub",
                    "content://auth/tree/primary%3AMusic/document/primary%3AMusic%2Ftrack.mp3",
                    "content://auth/tree/primary%3ABooks/document/primary%3ABooks%2Ftwo.epub",
                    null,
                ),
            ).toList(),
        )
    }

    @Test
    fun treePermissionsToReleaseOnlyDropsUnusedCandidateTrees() {
        val booksUri = "content://com.android.externalstorage.documents/tree/primary%3ABooks"
        val musicUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        val booksTree = FolderTreeRef("com.android.externalstorage.documents", "primary:Books")
        val musicTree = FolderTreeRef("com.android.externalstorage.documents", "primary:Music")

        // Both permissions held and both are candidates: only the tree with no remaining item goes.
        assertEquals(
            listOf(musicUri),
            treePermissionsToRelease(
                heldPermissionUris = listOf(booksUri, musicUri),
                candidateTrees = listOf(booksTree, musicTree),
                remainingItemLocations = listOf(
                    "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fone.epub",
                ),
            ),
        )

        // An item moved to a copied file path (folder Update) no longer uses the tree.
        assertEquals(
            listOf(booksUri),
            treePermissionsToRelease(
                heldPermissionUris = listOf(booksUri),
                candidateTrees = listOf(booksTree),
                remainingItemLocations = listOf("/app/imports/copied.epub", "content://other/tree/x/document/y"),
            ),
        )

        // Same tree matched through decoded id and different authority case keeps the permission.
        assertEquals(
            emptyList<String>(),
            treePermissionsToRelease(
                heldPermissionUris = listOf(booksUri),
                candidateTrees = listOf(booksTree),
                remainingItemLocations = listOf(
                    "content://COM.ANDROID.EXTERNALSTORAGE.DOCUMENTS/tree/primary:Books/document/primary%3ABooks%2Fone.epub",
                ),
            ),
        )

        // Held permissions outside the candidate list are never released; no candidates releases nothing.
        assertEquals(
            listOf(booksUri),
            treePermissionsToRelease(
                heldPermissionUris = listOf(booksUri, musicUri),
                candidateTrees = listOf(booksTree),
                remainingItemLocations = emptyList(),
            ),
        )
        assertEquals(
            emptyList<String>(),
            treePermissionsToRelease(
                heldPermissionUris = listOf(booksUri),
                candidateTrees = emptyList(),
                remainingItemLocations = listOf("/app/imports/copied.epub"),
            ),
        )
        // Non-tree held values and malformed values never crash or get released.
        assertEquals(
            listOf(booksUri),
            treePermissionsToRelease(
                heldPermissionUris = listOf(booksUri, "content://docs/not-a-tree", "/local/path", null),
                candidateTrees = listOf(booksTree),
                remainingItemLocations = listOf("file:///storage/emulated/0/book.epub"),
            ),
        )
    }

    @Test
    fun treePermissionsToReleaseKeepsTreesWithAnActiveFolderImport() {
        val booksUri = "content://com.android.externalstorage.documents/tree/primary%3ABooks"
        val musicUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        val booksTree = FolderTreeRef("com.android.externalstorage.documents", "primary:Books")
        val musicTree = FolderTreeRef("com.android.externalstorage.documents", "primary:Music")

        // A folder import still reading Books keeps its permission even with no saved item yet.
        assertEquals(
            emptyList<String>(),
            treePermissionsToRelease(
                heldPermissionUris = listOf(booksUri),
                candidateTrees = listOf(booksTree),
                remainingItemLocations = emptyList(),
                activeRunLocations = listOf(
                    "content://com.android.externalstorage.documents/tree/primary%3ABooks",
                ),
            ),
        )
        // Only the active tree is kept; the other unused tree is still released.
        assertEquals(
            listOf(musicUri),
            treePermissionsToRelease(
                heldPermissionUris = listOf(booksUri, musicUri),
                candidateTrees = listOf(booksTree, musicTree),
                remainingItemLocations = emptyList(),
                activeRunLocations = listOf(
                    "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/x",
                ),
            ),
        )
        // A copied folder import has no tree location, so it protects nothing.
        assertEquals(
            listOf(booksUri),
            treePermissionsToRelease(
                heldPermissionUris = listOf(booksUri),
                candidateTrees = listOf(booksTree),
                remainingItemLocations = emptyList(),
                activeRunLocations = listOf("/app/imports/copied.epub", null),
            ),
        )
    }
}
