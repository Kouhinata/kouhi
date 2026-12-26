package io.github.kouhinata.kouhi.feature.library

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kouhinata.kouhi.core.documents.importing.IMPORTS_DIR
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented coverage for LibraryImporter file import and owned-copy handling (T-111 F-03). */
@RunWith(AndroidJUnit4::class)
class LibraryImporterAndroidTest {
    @Test
    fun importCopiesPickedFileIntoOwnedStorageAndKeepsOriginal() {
        LibraryTestFixture().use { fixture ->
            val bytes = "A picked note for the library.\n".repeat(8).toByteArray()
            val uri = fixture.providerFile("Field Notes.txt", bytes)
            val original = fixture.providerFileOnDisk("Field Notes.txt")

            val outcomes = runBlocking { fixture.importer.import(listOf(uri)) }
            val outcome = outcomes.single()
            assertTrue("import failed: ${outcome.failure}", outcome.succeeded)
            val id = requireNotNull(outcome.result)

            val item = runBlocking { fixture.itemDao.findById(id) }
            requireNotNull(item)
            assertEquals("Field Notes", item.title)
            assertEquals("book", item.type)
            assertEquals("txt", item.format)

            val importsDir = File(fixture.context.filesDir, IMPORTS_DIR).canonicalFile
            val owned = File(requireNotNull(item.location)).canonicalFile
            assertTrue(owned.isFile)
            assertEquals(importsDir, owned.parentFile)
            assertTrue(owned.path.startsWith(importsDir.path + File.separator))
            assertArrayEquals(bytes, owned.readBytes())

            assertTrue(original.isFile)
            assertArrayEquals(bytes, original.readBytes())
        }
    }
}
