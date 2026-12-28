package io.github.kouhinata.kouhi.core.documents.comic

import io.github.kouhinata.kouhi.core.documents.importing.ImportProblemException
import io.github.kouhinata.kouhi.core.documents.importing.MAX_XML_BYTES
import io.github.kouhinata.kouhi.core.documents.importing.SafeXml
import io.github.kouhinata.kouhi.core.documents.importing.TarEntry
import io.github.kouhinata.kouhi.core.documents.importing.isComicImagePath
import io.github.kouhinata.kouhi.core.documents.importing.naturalCompare
import io.github.kouhinata.kouhi.core.documents.importing.normalizeZipPath
import io.github.kouhinata.kouhi.core.documents.importing.openZipOrDamaged
import io.github.kouhinata.kouhi.core.documents.importing.readBounded
import io.github.kouhinata.kouhi.core.documents.importing.readFullyAt
import io.github.kouhinata.kouhi.core.documents.importing.readTarEntries
import io.github.kouhinata.kouhi.core.documents.importing.textOfFirst
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentContent
import io.github.kouhinata.kouhi.core.model.DocumentMetadata
import io.github.kouhinata.kouhi.core.model.DocumentResource
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Locale

/** Comic archives: every page picture becomes one image block, in natural name order (FR-010, K-05, T-204). */
class ComicDocumentProvider private constructor(
    override val format: String,
    private val openArchive: (File) -> ComicArchive,
) : DocumentProvider {
    override val extensions: Set<String> = setOf(format.lowercase(Locale.ROOT))

    override fun open(source: DocumentSource, password: String?): Document {
        try {
            if (source.sizeBytes() == 0L) fail(DocumentFailure.EmptyFile(format))
            val file = ComicFiles.fileFor(source, format)
            if (!file.isFile) fail(DocumentFailure.MissingFile)
            if (file.length() == 0L) fail(DocumentFailure.EmptyFile(format))
            val archive = openArchive(file)
            val pages = archive.names
                .filter { isComicImagePath(normalizeZipPath(it)) }
                .sortedWith { left, right -> naturalCompare(normalizeZipPath(left), normalizeZipPath(right)) }
            if (pages.isEmpty()) fail(DocumentFailure.Damaged(format, "no page images inside"))
            return Document(
                metadata = metadata(archive),
                blocks = pages.map { ImageBlock(ImageSource.Resource(DocumentResource(it, mimeOf(it)))) },
                content = ComicContent(source, format, openArchive),
            )
        } catch (error: DocumentProblemException) {
            throw error
        } catch (error: ImportProblemException) {
            throw DocumentProblemException(DocumentFailure.Damaged(format), error)
        } catch (error: SecurityException) {
            throw DocumentProblemException(DocumentFailure.PermissionDenied, error)
        } catch (error: FileNotFoundException) {
            throw DocumentProblemException(DocumentFailure.MissingFile, error)
        } catch (error: IOException) {
            throw DocumentProblemException(DocumentFailure.Unreadable(error.message), error)
        } catch (error: OutOfMemoryError) {
            throw DocumentProblemException(DocumentFailure.OutOfMemory(format), error)
        }
    }

    /** ComicInfo.xml is optional; a broken one never stops the pages from opening. */
    private fun metadata(archive: ComicArchive): DocumentMetadata {
        val name = archive.names
            .filter { normalizeZipPath(it).substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true) }
            .minByOrNull { normalizeZipPath(it).count { ch -> ch == '/' } }
            ?: return DocumentMetadata()
        return try {
            val xml = SafeXml.parse(archive.read(name, MAX_XML_BYTES)).documentElement
            DocumentMetadata(title = xml.textOfFirst("Title"), author = xml.textOfFirst("Writer"))
        } catch (_: Exception) {
            DocumentMetadata()
        }
    }

    private fun fail(failure: DocumentFailure): Nothing = throw DocumentProblemException(failure)

    private fun mimeOf(name: String): String = when (val extension = name.substringAfterLast('.').lowercase(Locale.ROOT)) {
        "jpg" -> "image/jpeg"
        else -> "image/$extension"
    }

    companion object {
        fun cbz(): ComicDocumentProvider = ComicDocumentProvider("CBZ") { ZipComicArchive(it) }

        fun cbt(): ComicDocumentProvider = ComicDocumentProvider("CBT") { TarComicArchive(it) }
    }
}

/** Largest single page read into memory. */
internal const val MAX_PAGE_BYTES = 32 * 1024 * 1024

/** The names inside one comic archive and the bytes behind each name. */
private interface ComicArchive {
    val names: List<String>

    fun read(name: String, limit: Int): ByteArray
}

private class ZipComicArchive(private val file: File) : ComicArchive {
    override val names: List<String> = openZipOrDamaged(file, "CBZ").use { zip ->
        zip.entries().asSequence().filter { !it.isDirectory }.map { it.name }.toList()
    }

    override fun read(name: String, limit: Int): ByteArray = openZipOrDamaged(file, "CBZ").use { zip ->
        val entry = zip.getEntry(name) ?: throw FileNotFoundException("Page not found: $name")
        zip.getInputStream(entry).use { it.readBounded(limit) } ?: throw IOException("Page is too large: $name")
    }
}

private class TarComicArchive(private val file: File) : ComicArchive {
    private val entries: Map<String, TarEntry> =
        readTarEntries(file, "CBT").filter { !it.isDirectory }.associateBy { it.name }

    override val names: List<String> = entries.keys.toList()

    override fun read(name: String, limit: Int): ByteArray {
        val entry = entries[name] ?: throw FileNotFoundException("Page not found: $name")
        if (entry.size > limit) throw IOException("Page is too large: $name")
        return RandomAccessFile(file, "r").use { it.readFullyAt(entry.offset, entry.size.toInt()) }
    }
}

/** Reads pages on demand; the archive is opened once and reused between pages. */
private class ComicContent(
    private val source: DocumentSource,
    private val format: String,
    private val openArchive: (File) -> ComicArchive,
) : DocumentContent {
    private var cached: Pair<File, ComicArchive>? = null

    @Synchronized
    override fun openResource(id: String): InputStream = try {
        val file = ComicFiles.fileFor(source, format)
        val archive = cached?.takeIf { it.first == file }?.second
            ?: openArchive(file).also { cached = file to it }
        ByteArrayInputStream(archive.read(id, MAX_PAGE_BYTES))
    } catch (error: ImportProblemException) {
        throw IOException("Cannot read the $format archive", error)
    } catch (error: SecurityException) {
        throw IOException("Permission to read the $format file was lost", error)
    }
}

/**
 * Archives need random access. A local file is used directly; a read-in-place location (FR-002) is
 * copied to one temporary file, and only the comic used last keeps its copy.
 */
internal object ComicFiles {
    private const val PREFIX = "kouhi-comic-"
    private var owner: DocumentSource? = null
    private var copy: File? = null

    @Synchronized
    fun fileFor(source: DocumentSource, format: String): File {
        source.fileOrNull?.let { return it }
        copy?.takeIf { owner === source && it.isFile }?.let { return it }
        val target = File.createTempFile(PREFIX, ".${format.lowercase(Locale.ROOT)}")
        // Also removes copies left behind by an earlier run of the app.
        target.parentFile?.listFiles()
            ?.filter { it.name.startsWith(PREFIX) && it != target }
            ?.forEach { it.delete() }
        owner = null
        copy = null
        try {
            source.open().use { input -> target.outputStream().use { input.copyTo(it) } }
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
        owner = source
        copy = target
        return target
    }
}
