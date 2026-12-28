package io.github.kouhinata.kouhi.core.documents.provider

import io.github.kouhinata.kouhi.core.documents.txt.TxtDocumentProvider
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.TextBlock
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentProviderRegistryTest {
    private class BytesSource(override val name: String, private val bytes: ByteArray) : DocumentSource {
        override fun sizeBytes(): Long = bytes.size.toLong()
        override fun open(): InputStream = ByteArrayInputStream(bytes)
    }

    private class FakeProvider(
        override val format: String,
        override val extensions: Set<String>,
        private val result: () -> Document,
    ) : DocumentProvider {
        var password: String? = null
        override fun open(source: DocumentSource, password: String?): Document {
            this.password = password
            return result()
        }
    }

    @Test fun opensTxtThroughTheDefaultRegistry() {
        val doc = DocumentProviders.open(BytesSource("novel.txt", "Hello\r\nworld".toByteArray()))
        assertEquals(listOf("Hello\r\nworld"), doc.blocks.map { (it as TextBlock).text })
    }

    @Test fun matchesByExtensionOrFormatCode() {
        val txt = TxtDocumentProvider()
        val registry = DocumentProviderRegistry(listOf(txt))
        assertSame(txt, registry.providerFor("book.TXT"))
        assertSame(txt, registry.providerFor("book.txt"))
        assertSame(txt, registry.providerFor("Story", "txt"))
        assertSame(txt, registry.providerFor("Story", "TXT"))
        assertSame(txt, registry.providerFor("book.txt", "  "))
        assertNull(registry.providerFor("Story"))
        assertNull(registry.providerFor("archive.zip"))
        assertNull(registry.providerFor("Story", "zip"))
        assertNull(registry.providerFor("book.txt", "pdf"))

        val custom = FakeProvider("CUSTOM", setOf("cst", "alias")) { Document(blocks = listOf(TextBlock("ok"))) }
        val customRegistry = DocumentProviderRegistry(listOf(custom))
        assertSame(custom, customRegistry.providerFor("Story", "cst"))
        assertSame(custom, customRegistry.providerFor("Story", "custom"))
        assertSame(custom, customRegistry.providerFor("file.alias"))
        assertNull(customRegistry.providerFor("Story"))
    }

    @Test fun opensMarkdownHtmlAndMhtmlThroughTheDefaultRegistry() {
        val markdown = DocumentProviders.open(BytesSource("notes.md", "# Title\n\nBody".toByteArray()))
        assertEquals(listOf("Title", "Body"), markdown.blocks.map { (it as TextBlock).text })
        val markdownAlias = DocumentProviders.open(BytesSource("notes.markdown", "Body".toByteArray()))
        assertEquals(listOf("Body"), markdownAlias.blocks.map { (it as TextBlock).text })
        val html = DocumentProviders.open(BytesSource("page.html", "<p>Page</p>".toByteArray()))
        assertEquals(listOf("Page"), html.blocks.map { (it as TextBlock).text })
        val htm = DocumentProviders.open(BytesSource("page.htm", "<p>Page</p>".toByteArray()))
        assertEquals(listOf("Page"), htm.blocks.map { (it as TextBlock).text })
        val mhtml = "MIME-Version: 1.0\r\nContent-Type: text/html\r\n\r\n<p>Saved</p>"
        val archive = DocumentProviders.open(BytesSource("saved.mhtml", mhtml.toByteArray()))
        assertEquals(listOf("Saved"), archive.blocks.map { (it as TextBlock).text })
        val mht = DocumentProviders.open(BytesSource("saved.mht", mhtml.toByteArray()))
        assertEquals(listOf("Saved"), mht.blocks.map { (it as TextBlock).text })

        assertTrue(DocumentProviders.canOpen("md"))
        assertTrue(DocumentProviders.canOpen("MD"))
        assertTrue(DocumentProviders.canOpen("markdown"))
        assertTrue(DocumentProviders.canOpen("html"))
        assertTrue(DocumentProviders.canOpen("htm"))
        assertTrue(DocumentProviders.canOpen("mhtml"))
        assertTrue(DocumentProviders.canOpen("mht"))
        assertFalse(DocumentProviders.canOpen("mobi"))
    }

    @Test fun opensWithFormatHintWhenTheNameHasNoExtension() {
        val doc = DocumentProviders.open(BytesSource("Story", "Once".toByteArray()), format = "txt")
        assertEquals("Once", (doc.blocks.single() as TextBlock).text)
        val failed = assertThrows(DocumentProblemException::class.java) {
            DocumentProviders.open(BytesSource("Story", "Once".toByteArray()))
        }
        assertEquals(DocumentFailure.UnsupportedFormat(null), failed.failure)
    }

    @Test fun unsupportedFormatNamesItsExtension() {
        val zip = assertThrows(DocumentProblemException::class.java) {
            DocumentProviders.open(BytesSource("archive.zip", ByteArray(1)))
        }
        assertEquals(DocumentFailure.UnsupportedFormat("zip"), zip.failure)
        val hinted = assertThrows(DocumentProblemException::class.java) {
            DocumentProviders.open(BytesSource("Book", ByteArray(1)), format = "mobi")
        }
        assertEquals(DocumentFailure.UnsupportedFormat("mobi"), hinted.failure)
        val mismatched = assertThrows(DocumentProblemException::class.java) {
            DocumentProviders.open(BytesSource("book.txt", ByteArray(1)), format = "fb2")
        }
        assertEquals(DocumentFailure.UnsupportedFormat("fb2"), mismatched.failure)
    }

    @Test fun providerFailuresAndUnexpectedErrorsBecomePlainReasons() {
        fun registry(format: String, extension: String, result: () -> Document) =
            DocumentProviderRegistry(listOf(FakeProvider(format, setOf(extension), result)))

        val damaged = registry("CUSTOM", "cst") { throw DocumentProblemException(DocumentFailure.Damaged("CUSTOM", "header missing")) }
        assertEquals(
            DocumentFailure.Damaged("CUSTOM", "header missing"),
            assertThrows(DocumentProblemException::class.java) { damaged.open(BytesSource("a.cst", ByteArray(1))) }.failure,
        )

        val io = registry("IO", "io") { throw IOException("disk full") }
        assertEquals(
            DocumentFailure.Unreadable("disk full"),
            assertThrows(DocumentProblemException::class.java) { io.open(BytesSource("a.io", ByteArray(1))) }.failure,
        )

        val missing = registry("MISS", "miss") { throw FileNotFoundException("gone") }
        assertEquals(
            DocumentFailure.MissingFile,
            assertThrows(DocumentProblemException::class.java) { missing.open(BytesSource("a.miss", ByteArray(1))) }.failure,
        )

        val broken = registry("RUNTIME", "run") { throw IllegalStateException("bad table") }
        assertEquals(
            DocumentFailure.Damaged("RUNTIME", "bad table"),
            assertThrows(DocumentProblemException::class.java) { broken.open(BytesSource("a.run", ByteArray(1))) }.failure,
        )

        val denied = registry("SEC", "sec") { throw SecurityException("no") }
        assertEquals(
            DocumentFailure.PermissionDenied,
            assertThrows(DocumentProblemException::class.java) { denied.open(BytesSource("a.sec", ByteArray(1))) }.failure,
        )

        val outOfMemory = registry("MEM", "mem") { throw OutOfMemoryError("no memory") }
        assertEquals(
            DocumentFailure.OutOfMemory("MEM"),
            assertThrows(DocumentProblemException::class.java) { outOfMemory.open(BytesSource("a.mem", ByteArray(1))) }.failure,
        )
    }

    @Test fun passwordReachesTheProvider() {
        val fake = FakeProvider("LOCK", setOf("lock")) { Document() }
        val registry = DocumentProviderRegistry(listOf(fake))
        registry.open(BytesSource("a.lock", ByteArray(1)), password = "open-sesame")
        assertEquals("open-sesame", fake.password)
    }
}
