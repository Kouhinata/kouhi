package io.github.kouhinata.kouhi.core.documents.comic

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.FileDocumentSource
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ComicDocumentProviderTest {
    @get:Rule val folder = TemporaryFolder()

    private val pages = listOf(
        "ch1/page10.png" to byteArrayOf(10),
        "ch1/page2.jpg" to byteArrayOf(2),
        "ch1/page1.jpg" to byteArrayOf(1),
        "__MACOSX/ch1/page1.jpg" to byteArrayOf(99),
        "notes.txt" to byteArrayOf(98),
        "ComicInfo.xml" to "<ComicInfo><Title>T</Title><Writer>W</Writer></ComicInfo>".toByteArray(),
    )

    private fun zip(entries: List<Pair<String, ByteArray>>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            for ((name, bytes) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
    }

    private fun tar(entries: List<Pair<String, ByteArray>>): File = folder.newFile().also { file ->
        file.outputStream().use { out ->
            for ((name, bytes) in entries) {
                val header = ByteArray(512)
                name.toByteArray().copyInto(header)
                String.format("%011o", bytes.size).toByteArray().copyInto(header, 124)
                header[156] = '0'.code.toByte()
                out.write(header)
                out.write(bytes.copyOf((bytes.size + 511) / 512 * 512))
            }
            out.write(ByteArray(1024))
        }
    }

    private fun ids(document: Document) =
        document.blocks.map { ((it as ImageBlock).source as ImageSource.Resource).resource.id }

    private fun assertPages(document: Document) {
        assertEquals(listOf("ch1/page1.jpg", "ch1/page2.jpg", "ch1/page10.png"), ids(document))
        assertEquals("T", document.metadata.title)
        assertEquals("W", document.metadata.author)
        document.content.openResource("ch1/page10.png").use { assertArrayEquals(byteArrayOf(10), it.readBytes()) }
        assertThrows(FileNotFoundException::class.java) {
            document.content.openResource("ch1/gone.jpg")
        }
    }

    @Test fun cbzPagesOpenInNaturalOrderWithoutHiddenOrOtherFiles() {
        assertPages(ComicDocumentProvider.cbz().open(FileDocumentSource(zip(pages), "a.cbz")))
    }

    @Test fun cbtPagesOpenInNaturalOrderWithoutHiddenOrOtherFiles() {
        assertPages(ComicDocumentProvider.cbt().open(FileDocumentSource(tar(pages), "a.cbt")))
    }

    @Test fun readInPlaceComicIsCopiedOnceAndStillReadableAfterAnotherOpens() {
        var opened = 0
        val bytes = zip(pages).readBytes()
        val source = object : DocumentSource {
            override val name = "a.cbz"
            override fun sizeBytes(): Long = bytes.size.toLong()
            override fun open(): InputStream = bytes.inputStream().also { opened++ }
        }
        val first = ComicDocumentProvider.cbz().open(source)
        assertPages(first)
        assertEquals(1, opened)
        ComicDocumentProvider.cbt().open(
            object : DocumentSource by source {
                override fun open(): InputStream = tar(pages).inputStream()
            },
        )
        first.content.openResource("ch1/page1.jpg").use { assertArrayEquals(byteArrayOf(1), it.readBytes()) }
        assertEquals(2, opened)
    }

    @Test fun badArchivesSayWhy() {
        fun failure(provider: ComicDocumentProvider, file: File): DocumentFailure =
            assertThrows(DocumentProblemException::class.java) { provider.open(FileDocumentSource(file)) }.failure

        assertEquals(DocumentFailure.EmptyFile("CBZ"), failure(ComicDocumentProvider.cbz(), folder.newFile()))
        val junk = folder.newFile().apply { writeBytes(ByteArray(2048) { 7 }) }
        assertEquals(DocumentFailure.Damaged("CBZ"), failure(ComicDocumentProvider.cbz(), junk))
        assertEquals(DocumentFailure.Damaged("CBT"), failure(ComicDocumentProvider.cbt(), junk))
        assertEquals(
            DocumentFailure.Damaged("CBZ", "no page images inside"),
            failure(ComicDocumentProvider.cbz(), zip(listOf("a.txt" to byteArrayOf(1)))),
        )
        assertEquals(DocumentFailure.MissingFile, failure(ComicDocumentProvider.cbz(), File(folder.root, "gone.cbz")))
    }
}
