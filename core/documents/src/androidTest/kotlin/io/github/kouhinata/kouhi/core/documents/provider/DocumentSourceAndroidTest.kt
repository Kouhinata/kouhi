package io.github.kouhinata.kouhi.core.documents.provider

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.TextBlock
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentSourceAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun textOf(document: Document): List<String> = document.blocks.map { (it as TextBlock).text }

    @Test fun filePathsAndFileUrisOpenWithTheRightNameAndSize() {
        val file = File(context.cacheDir, "source test ${System.nanoTime()}.txt")
        val bytes = "File bytes".toByteArray(Charsets.UTF_8)
        try {
            file.writeBytes(bytes)
            val fromPath = documentSource(context, file.absolutePath, "Story.txt")
            assertEquals("Story.txt", fromPath.name)
            assertEquals(bytes.size.toLong(), fromPath.sizeBytes())
            assertEquals(file, fromPath.fileOrNull)
            assertArrayEquals(bytes, fromPath.open().use { it.readBytes() })

            val fromUri = documentSource(context, Uri.fromFile(file).toString())
            assertEquals(file.name, fromUri.name)
            assertEquals(file, fromUri.fileOrNull)
            assertArrayEquals(bytes, fromUri.open().use { it.readBytes() })

            assertEquals("My Story", documentSource(context, file.absolutePath, "My Story").name)
            assertEquals(file.name, documentSource(context, file.absolutePath, "   ").name)
        } finally {
            file.delete()
        }
    }

    @Test fun contentUrisReadSizeBytesAndFallbackNames() {
        val known = documentSource(context, TestDocumentContentProvider.uri("known").toString(), "  In Place.txt ")
        assertEquals("In Place.txt", known.name)
        assertEquals(TestDocumentContentProvider.BYTES.size.toLong(), known.sizeBytes())
        assertNull(known.fileOrNull)
        assertArrayEquals(TestDocumentContentProvider.BYTES, known.open().use { it.readBytes() })

        val unknown = documentSource(context, TestDocumentContentProvider.uri("unknown").toString())
        assertEquals("unknown", unknown.name)
        assertNull(unknown.sizeBytes())
        assertArrayEquals(TestDocumentContentProvider.BYTES, unknown.open().use { it.readBytes() })

        val zero = documentSource(context, TestDocumentContentProvider.uri("zero").toString(), "empty.txt")
        assertEquals(0L, zero.sizeBytes())
    }

    @Test fun contentUrisOpenAndReportPlainFailuresThroughTheRegistry() {
        val knownUri = TestDocumentContentProvider.uri("known").toString()
        assertEquals(listOf("Kouhi"), textOf(DocumentProviders.open(context, knownUri, "In Place.txt")))
        assertEquals(listOf("Kouhi"), textOf(DocumentProviders.open(context, knownUri, "My Story", format = "txt")))

        val missing = assertThrows(DocumentProblemException::class.java) {
            DocumentProviders.open(context, TestDocumentContentProvider.uri("missing").toString(), "Gone.txt")
        }
        assertEquals(DocumentFailure.MissingFile, missing.failure)

        val denied = assertThrows(DocumentProblemException::class.java) {
            DocumentProviders.open(context, TestDocumentContentProvider.uri("denied").toString(), "Locked.txt")
        }
        assertEquals(DocumentFailure.PermissionDenied, denied.failure)

        val empty = assertThrows(DocumentProblemException::class.java) {
            DocumentProviders.open(context, TestDocumentContentProvider.uri("zero").toString(), "Empty.txt")
        }
        assertEquals(DocumentFailure.EmptyFile("TXT"), empty.failure)
    }
}
