package io.github.kouhinata.kouhi.core.documents.comic

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.FileDocumentSource
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import java.io.File
import java.io.FileNotFoundException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImageFolderDocumentProviderTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun picturesOpenInNaturalOrderAndOtherFilesAreLeftOut() {
        val root = folder.newFolder("comic")
        for (name in listOf("10.png", "2.jpg", "1.jpg", ".hidden.jpg", "info.xml")) {
            File(root, name).writeBytes(name.toByteArray())
        }
        val document = ImageFolderDocumentProvider().open(FileDocumentSource(root))
        assertEquals(
            listOf("1.jpg", "2.jpg", "10.png"),
            document.blocks.map { ((it as ImageBlock).source as ImageSource.Resource).resource.id },
        )
        document.content.openResource("2.jpg").use { assertArrayEquals("2.jpg".toByteArray(), it.readBytes()) }
        assertThrows(FileNotFoundException::class.java) {
            document.content.openResource("gone.jpg")
        }
    }

    @Test fun emptyOrMissingFoldersSayWhy() {
        fun failure(file: File) = assertThrows(DocumentProblemException::class.java) {
            ImageFolderDocumentProvider().open(FileDocumentSource(file))
        }.failure

        assertEquals(DocumentFailure.Damaged("FOLDER", "no page images inside"), failure(folder.newFolder()))
        assertEquals(DocumentFailure.MissingFile, failure(File(folder.root, "gone")))
    }
}
