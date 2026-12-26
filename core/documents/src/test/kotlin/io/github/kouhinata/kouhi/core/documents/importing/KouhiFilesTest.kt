package io.github.kouhinata.kouhi.core.documents.importing

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KouhiFilesTest {
    private val root: File = Files.createTempDirectory("kouhi-files-test").toFile()
    private val filesDir = File(root, "app-files").apply { mkdirs() }
    private val importsDir = File(filesDir, IMPORTS_DIR).apply { mkdirs() }
    private val userDir = File(root, "user-books").apply { mkdirs() }

    @After
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun ownedFileMustBeAbsoluteAndInsideTheCanonicalOwnedDirectory() {
        val copy = File(importsDir, "copy.epub").apply { writeText("copy") }
        val original = File(userDir, "original.epub").apply { writeText("original") }
        val sibling = File(filesDir, "imports2/copy.epub").apply {
            parentFile?.mkdirs()
            writeText("sibling")
        }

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
    fun percentDecodeDecodesUtf8OnceAndKeepsMalformedValues() {
        assertEquals(
            "primary:Books/Café Vol. 1.epub",
            percentDecode("primary%3ABooks%2FCaf%C3%A9%20Vol.%201.epub"),
        )
        assertEquals("plain-id", percentDecode("plain-id"))
        assertEquals("%2", percentDecode("%2"))
        assertEquals("100%", percentDecode("100%"))
        assertEquals("%ZZ%", percentDecode("%ZZ%"))
    }
}
