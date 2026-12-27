package io.github.kouhinata.kouhi.feature.library

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kouhinata.kouhi.core.database.LibraryWorkKind
import io.github.kouhinata.kouhi.core.documents.importing.IMPORTS_DIR
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented coverage for LibraryViewModel file import, folder Skip/Update and delete (T-111 F-03). */
@RunWith(AndroidJUnit4::class)
class LibraryViewModelAndroidTest {
    @Test
    fun pickedFileImportAddsOwnedCopyAndUpdatesLibraryState() {
        LibraryTestFixture().use { fixture ->
            val viewModel = fixture.viewModel()
            val bytes = "A picked note for the library.\n".repeat(8).toByteArray()
            val uri = fixture.providerFile("Field Notes.txt", bytes)
            val original = fixture.providerFileOnDisk("Field Notes.txt")

            viewModel.importFiles(listOf(uri))
            val state = fixture.awaitState(viewModel) {
                it.items.size == 1 && !it.isImporting && !it.isCheckingDuplicates && it.failures.isEmpty()
            }
            val ui = state.items.single()
            assertEquals("Field Notes", ui.title)
            assertEquals(LibraryKind.BOOK, ui.kind)
            assertEquals("TXT", ui.format)

            val item = runBlocking { fixture.itemDao.findById(ui.id) }
            requireNotNull(item)
            val owned = File(requireNotNull(item.location))
            assertTrue(owned.isFile)
            assertTrue(owned.canonicalFile.parentFile == File(fixture.context.filesDir, IMPORTS_DIR).canonicalFile)
            assertArrayEquals(bytes, owned.readBytes())
            assertTrue(original.isFile)
            assertArrayEquals(bytes, original.readBytes())
        }
    }

    @Test
    fun folderImportDuplicateSkipThenUpdateKeepsOneItemAndReplacesItsGroup() {
        LibraryTestFixture().use { fixture ->
            val viewModel = fixture.viewModel()
            val bytes = "Kouhi folder note line.\n".repeat(1_500).toByteArray()
            val original = fixture.providerFileOnDisk("SeriesA/Notes.txt")
            fixture.providerFile("SeriesA/Notes.txt", bytes)
            val tree = TestDocumentsProvider.treeUri()
            val documentUri = TestDocumentsProvider.fileUri("Notes.txt")

            viewModel.startFolderImport(tree, accessKept = true)
            val first = fixture.awaitState(viewModel) {
                it.items.size == 1 && it.items.single().groupName == "SeriesA" &&
                    it.folderProgress == null && it.duplicates.isEmpty() && it.failures.isEmpty()
            }
            val itemId = first.items.single().id
            val firstRow = runBlocking { fixture.itemDao.findById(itemId) }
            requireNotNull(firstRow)
            assertEquals(documentUri, firstRow.location)
            assertTrue(original.isFile)

            // Second run: the same bytes are found, Skip leaves the library untouched.
            viewModel.startFolderImport(tree, accessKept = true)
            val skipPrompt = fixture.awaitState(viewModel) { it.duplicates.size == 1 }
            assertEquals(itemId, skipPrompt.duplicates.single().existingId)
            viewModel.skipDuplicates()
            val skipped = fixture.awaitState(viewModel) {
                it.duplicates.isEmpty() && it.folderProgress == null
            }
            assertEquals(1, skipped.items.size)

            // Move the file to another first-level folder; its document URI and bytes stay the same.
            val moved = File(fixture.providerRoot, "SeriesB").apply { mkdirs() }
            assertTrue(original.renameTo(File(moved, "Notes.txt")))
            assertFalse(original.exists())

            // Third run: Update replaces the item in one pass and swaps its group to SeriesB.
            viewModel.startFolderImport(tree, accessKept = true)
            val updatePrompt = fixture.awaitState(viewModel) { it.duplicates.size == 1 }
            assertEquals(itemId, updatePrompt.duplicates.single().existingId)
            viewModel.updateDuplicates()
            val updated = fixture.awaitState(viewModel) {
                it.items.size == 1 && it.items.single().groupName == "SeriesB" &&
                    it.duplicates.isEmpty() && it.folderProgress == null && it.failures.isEmpty()
            }
            assertEquals(itemId, updated.items.single().id)
            val groups = runBlocking { fixture.groupDao.observeItemGroups().first() }
            assertEquals(listOf("SeriesB"), groups.map { it.name })
            val updatedRow = runBlocking { fixture.itemDao.findById(itemId) }
            requireNotNull(updatedRow)
            assertEquals(documentUri, updatedRow.location)
            assertEquals("Notes", updatedRow.title)
            assertTrue(File(moved, "Notes.txt").isFile)
        }
    }

    @Test
    fun deleteSelectedItemRemovesRowAndOwnedFileButKeepsOriginal() {
        LibraryTestFixture().use { fixture ->
            val viewModel = fixture.viewModel()
            val bytes = "Delete this library copy, not my original.\n".toByteArray()
            val uri = fixture.providerFile("Delete Me.txt", bytes)
            val original = fixture.providerFileOnDisk("Delete Me.txt")

            viewModel.importFiles(listOf(uri))
            val imported = fixture.awaitState(viewModel) {
                it.items.size == 1 && !it.isImporting && !it.isCheckingDuplicates && it.failures.isEmpty()
            }
            val id = imported.items.single().id
            val item = runBlocking { fixture.itemDao.findById(id) }
            requireNotNull(item)
            val owned = File(requireNotNull(item.location))
            assertTrue(owned.isFile)

            viewModel.enterSelectMode()
            viewModel.toggleSelected(id)
            assertEquals(setOf(id), viewModel.state.value.selectedIds)
            viewModel.requestDelete()
            assertNotNull(viewModel.state.value.deleteConfirm)
            viewModel.confirmDelete()

            fixture.awaitState(viewModel) { it.items.isEmpty() && it.deleteConfirm == null }

            assertNull(runBlocking { fixture.itemDao.findById(id) })
            assertFalse(owned.exists())
            assertTrue(original.isFile)
            assertArrayEquals(bytes, original.readBytes())
        }
    }
    @Test
    fun backupWorkBlocksFilePasteAndFolderImportsWithAVisibleReasonUntilReleased() {
        LibraryTestFixture().use { fixture ->
            val viewModel = fixture.viewModel()
            val uri = fixture.providerFile("Blocked Note.txt", "Blocked by backup.\n".repeat(80).toByteArray())
            val tree = TestDocumentsProvider.treeUri()
            val backup = fixture.workLock.tryBegin(LibraryWorkKind.BACKUP)!!
            fixture.awaitState(viewModel) { it.backupRunning }
            assertFalse(viewModel.state.value.showAddSheet)

            viewModel.importFiles(listOf(uri))
            val fileBlocked = fixture.awaitState(viewModel) { it.showAddSheet }
            assertTrue(fileBlocked.backupRunning)
            assertFalse(fileBlocked.isImporting)
            assertTrue(fileBlocked.items.isEmpty())
            viewModel.closeAddSheet()

            viewModel.openPasteSheet()
            viewModel.openFolderOptions()
            viewModel.startFolderImport(tree, accessKept = true)
            assertFalse(viewModel.state.value.showPasteSheet)
            assertFalse(viewModel.state.value.showFolderOptions)
            assertNull(viewModel.state.value.folderProgress)
            assertTrue(viewModel.state.value.items.isEmpty())

            // A Pasted text sheet already open stays open, but its Import is refused until released.
            viewModel.openPasteSheet()
            assertFalse(viewModel.state.value.showPasteSheet)
            backup.release()
            fixture.awaitState(viewModel) { !it.backupRunning }

            viewModel.openPasteSheet()
            viewModel.updatePasteTitle("After Backup")
            viewModel.updatePasteText("Text saved after the backup work finishes.")
            assertTrue(viewModel.state.value.showPasteSheet)
            val duringPaste = fixture.workLock.tryBegin(LibraryWorkKind.BACKUP)!!
            viewModel.importPastedText()
            assertFalse(viewModel.state.value.pasteImporting)
            assertTrue(viewModel.state.value.showPasteSheet)
            duringPaste.release()
            fixture.awaitState(viewModel) { !it.backupRunning }

            viewModel.importPastedText()
            assertEquals(LibraryWorkKind.IMPORT, fixture.workLock.owner.value)
            assertNull(fixture.workLock.tryBegin(LibraryWorkKind.BACKUP))
            val done = fixture.awaitState(viewModel) {
                it.items.size == 1 && !it.pasteImporting && !it.showPasteSheet && it.failures.isEmpty()
            }
            assertEquals("After Backup", done.items.single().title)
            assertNull(fixture.workLock.owner.value)
        }
    }

    @Test
    fun fileImportHoldsTheSharedLockUntilItFinishes() {
        LibraryTestFixture().use { fixture ->
            val viewModel = fixture.viewModel()
            val bytes = "Holding the shared lock during import.\n".repeat(80).toByteArray()
            val uri = fixture.providerFile("Held Note.txt", bytes)

            viewModel.importFiles(listOf(uri))
            assertEquals(LibraryWorkKind.IMPORT, fixture.workLock.owner.value)
            assertNull(fixture.workLock.tryBegin(LibraryWorkKind.BACKUP))

            val done = fixture.awaitState(viewModel) {
                it.items.size == 1 && !it.isImporting && !it.isCheckingDuplicates && it.failures.isEmpty()
            }
            assertEquals("Held Note", done.items.single().title)
            assertNull(fixture.workLock.owner.value)
        }
    }

}
