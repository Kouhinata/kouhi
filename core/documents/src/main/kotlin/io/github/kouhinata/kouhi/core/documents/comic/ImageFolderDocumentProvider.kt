package io.github.kouhinata.kouhi.core.documents.comic

import io.github.kouhinata.kouhi.core.documents.importing.isComicImagePath
import io.github.kouhinata.kouhi.core.documents.importing.naturalCompare
import io.github.kouhinata.kouhi.core.documents.importing.readBounded
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.FolderFile
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentContent
import io.github.kouhinata.kouhi.core.model.DocumentResource
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/** A folder of page pictures read where it is: one image block per picture (FR-002, FR-010, T-204). */
class ImageFolderDocumentProvider : DocumentProvider {
    override val format: String = "FOLDER"
    override val extensions: Set<String> = emptySet()

    override fun open(source: DocumentSource, password: String?): Document {
        val files = source.folderFiles() ?: throw DocumentProblemException(DocumentFailure.MissingFile)
        val pages = files.filter { isComicImagePath(it.name) }
            .sortedWith { left, right -> naturalCompare(left.name, right.name) }
        if (pages.isEmpty()) {
            throw DocumentProblemException(DocumentFailure.Damaged(format, "no page images inside"))
        }
        return Document(
            blocks = pages.map { ImageBlock(ImageSource.Resource(DocumentResource(it.name))) },
            content = FolderContent(pages.associateBy { it.name }),
        )
    }
}

private class FolderContent(private val pages: Map<String, FolderFile>) : DocumentContent {
    override fun openResource(id: String): InputStream {
        val page = pages[id] ?: throw FileNotFoundException("Page not found: $id")
        val bytes = try {
            page.open().use { it.readBounded(MAX_PAGE_BYTES) }
        } catch (error: SecurityException) {
            throw IOException("Permission to read the folder was lost", error)
        }
        return ByteArrayInputStream(bytes ?: throw IOException("Page is too large: $id"))
    }
}
