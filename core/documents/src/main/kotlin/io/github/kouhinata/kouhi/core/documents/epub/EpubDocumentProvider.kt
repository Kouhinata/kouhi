package io.github.kouhinata.kouhi.core.documents.epub

import io.github.kouhinata.kouhi.core.documents.importing.ImportProblemException
import io.github.kouhinata.kouhi.core.documents.importing.MAX_XML_BYTES
import io.github.kouhinata.kouhi.core.documents.importing.attributeByLocalName
import io.github.kouhinata.kouhi.core.documents.importing.decodePercent
import io.github.kouhinata.kouhi.core.documents.importing.descendantsByLocalName
import io.github.kouhinata.kouhi.core.documents.importing.elementsByLocalName
import io.github.kouhinata.kouhi.core.documents.importing.findZipEntry
import io.github.kouhinata.kouhi.core.documents.importing.firstByLocalName
import io.github.kouhinata.kouhi.core.documents.importing.localName
import io.github.kouhinata.kouhi.core.documents.importing.normalizeZipPath
import io.github.kouhinata.kouhi.core.documents.importing.openZipOrDamaged
import io.github.kouhinata.kouhi.core.documents.importing.readBounded
import io.github.kouhinata.kouhi.core.documents.importing.resolveZipPath
import io.github.kouhinata.kouhi.core.documents.importing.unwrapLines
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.model.ContentsEntry
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentBlock
import io.github.kouhinata.kouhi.core.model.DocumentContent
import io.github.kouhinata.kouhi.core.model.DocumentMetadata
import io.github.kouhinata.kouhi.core.model.DocumentPosition
import io.github.kouhinata.kouhi.core.model.LinkTarget
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextLink
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import org.w3c.dom.Element

/**
 * EPUB books: opens the package, reads every spine document as shared blocks and keeps the
 * original text exactly (FR-010, FR-076 groundwork, K-04, K-05, T-203).
 */
class EpubDocumentProvider(private val maxBytes: Long = MAX_BYTES) : DocumentProvider {
    override val format: String = EPUB_FORMAT
    override val extensions: Set<String> = setOf("epub")

    override fun open(source: DocumentSource, password: String?): Document {
        try {
            val known = source.sizeBytes()
            if (known != null) {
                if (known > maxBytes) throw DocumentProblemException(DocumentFailure.TooLarge(format))
                if (known == 0L) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
            }
            val local = source.fileOrNull
            if (local != null) {
                if (!local.exists()) throw DocumentProblemException(DocumentFailure.MissingFile)
                if (local.isDirectory) {
                    throw DocumentProblemException(DocumentFailure.Unreadable("The location is a folder, not a file."))
                }
                if (!local.isFile) throw DocumentProblemException(DocumentFailure.MissingFile)
                val length = local.length()
                if (length > maxBytes) throw DocumentProblemException(DocumentFailure.TooLarge(format))
                if (length == 0L) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
                return openArchive(source, local)
            }
            val temp = File.createTempFile("kouhi-epub-", ".epub")
            try {
                copyToFile(source, temp)
                return openArchive(source, temp)
            } finally {
                temp.delete()
            }
        } catch (error: DocumentProblemException) {
            throw error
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

    private fun copyToFile(source: DocumentSource, target: File) {
        source.open().use { input ->
            target.outputStream().buffered().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) throw DocumentProblemException(DocumentFailure.TooLarge(format))
                    output.write(buffer, 0, read)
                }
                if (total == 0L) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
            }
        }
    }

    private fun openArchive(source: DocumentSource, file: File): Document {
        val zip = try {
            openZipOrDamaged(file, format)
        } catch (_: ImportProblemException) {
            epubDamaged("the archive cannot be opened")
        }
        return zip.use { readEpub(it, source) }
    }

    private fun readEpub(zip: ZipFile, source: DocumentSource): Document {
        if (zip.entries().asSequence().none { !it.isDirectory }) epubDamaged("the archive is empty")
        checkEpubDrm(zip)

        val containerPath = "META-INF/container.xml"
        val container = parseEpubXml(readRequired(zip, containerPath, MAX_XML_BYTES), containerPath)
        val rootFile = container.elementsByLocalName("rootfile").firstOrNull()
            ?: epubDamaged("$containerPath has no rootfile")
        val opfRaw = rootFile.attributeByLocalName("full-path")?.trim()?.takeIf { it.isNotEmpty() }
            ?: epubDamaged("$containerPath has no package path")
        val opfPath = normalizeZipPath(opfRaw)
        if (opfPath.isEmpty()) epubDamaged("$containerPath has no package path")
        val opf = parseEpubXml(readRequired(zip, opfPath, MAX_XML_BYTES), opfPath)
        val opfRoot = opf.documentElement ?: epubDamaged("$opfPath has no package")
        if (!opfRoot.localName().equals("package", ignoreCase = true)) {
            epubDamaged("$opfPath is not an EPUB package")
        }
        val baseDir = opfPath.substringBeforeLast('/', "")
        val metadata = readMetadata(opfRoot)

        val manifestElement = opfRoot.firstByLocalName("manifest") ?: epubDamaged("$opfPath has no manifest")
        val manifestById = LinkedHashMap<String, EpubManifestItem>()
        for (element in manifestElement.descendantsByLocalName("item")) {
            val id = element.attributeByLocalName("id")?.trim().orEmpty()
            val href = element.attributeByLocalName("href")?.trim().orEmpty()
            if (id.isEmpty() || href.isEmpty()) continue
            val path = resolveEpubPath(baseDir, href) ?: continue
            val mediaType = element.attributeByLocalName("media-type")
                ?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
            val properties = element.attributeByLocalName("properties")
                ?.trim()?.split(WHITESPACE)?.filter { it.isNotEmpty() }?.toSet().orEmpty()
            manifestById.putIfAbsent(id, EpubManifestItem(path, mediaType, properties))
        }
        val mediaTypes = HashMap<String, String?>()
        for (item in manifestById.values) mediaTypes.putIfAbsent(item.path, item.mediaType)

        val spineElement = opfRoot.firstByLocalName("spine") ?: epubDamaged("$opfPath has no spine")
        val itemRefs = spineElement.descendantsByLocalName("itemref")
        if (itemRefs.isEmpty()) epubDamaged("$opfPath has no reading order")
        val spineItems = itemRefs.map { ref ->
            val idref = ref.attributeByLocalName("idref")?.trim().orEmpty()
            if (idref.isEmpty()) epubDamaged("$opfPath has an itemref without idref")
            manifestById[idref] ?: epubDamaged("$opfPath refers to missing manifest item \"$idref\"")
        }

        val resourceExists: (String) -> Boolean = { path ->
            findZipEntry(zip, path)?.let { !it.isDirectory } == true
        }
        val chapters = ArrayList<LoadedChapter>()
        var totalBlocks = 0
        var totalChars = 0L
        for (item in spineItems) {
            val bytes = readRequired(zip, item.path, MAX_CONTENT_BYTES)
            val chapter = parseEpubXhtml(bytes, item.path, mediaTypes, resourceExists)
            chapters += LoadedChapter(item.path, chapter, totalBlocks)
            totalBlocks += chapter.blocks.size
            for (parsed in chapter.blocks) {
                totalChars += blockTextLength(parsed.block)
                if (totalChars > MAX_TEXT_CHARS) {
                    throw DocumentProblemException(DocumentFailure.TooLarge(format))
                }
            }
        }
        if (totalBlocks == 0) epubDamaged("the book has no readable content")

        val chapterStarts = LinkedHashMap<String, Int>()
        val anchorsByPath = HashMap<String, MutableMap<String, EpubAnchor>>()
        for (loaded in chapters) {
            chapterStarts.putIfAbsent(loaded.path, loaded.start)
            val anchors = anchorsByPath.getOrPut(loaded.path) { HashMap() }
            for ((id, anchor) in loaded.chapter.anchors) {
                anchors.putIfAbsent(id, EpubAnchor(loaded.start + anchor.blockIndex, anchor.offset))
            }
        }
        val resolver = EpubResolver(chapterStarts, anchorsByPath)

        val pendingByBlock = HashMap<Int, List<EpubPendingLink>>()
        val rawBlocks = ArrayList<DocumentBlock>(totalBlocks)
        for (loaded in chapters) {
            loaded.chapter.blocks.forEachIndexed { localIndex, parsed ->
                val globalIndex = loaded.start + localIndex
                if (parsed.pendingLinks.isNotEmpty()) pendingByBlock[globalIndex] = parsed.pendingLinks
                rawBlocks += parsed.block
            }
        }
        val content = EpubZipContent(source)
        val skeleton = Document(metadata = metadata, blocks = rawBlocks, content = content)

        val blocks = rawBlocks.mapIndexed { index, block ->
            val pending = pendingByBlock[index] ?: return@mapIndexed block
            if (block !is TextBlock) return@mapIndexed block
            val chapterPath = chapterPathAt(chapters, index)
            val links = pending.mapNotNull { link ->
                when (val target = resolver.linkTarget(chapterPath, link.href)) {
                    null -> null
                    is EpubLinkTarget.External ->
                        TextLink(link.start, link.end, LinkTarget.Url(target.url), link.role)
                    is EpubLinkTarget.Internal ->
                        TextLink(
                            link.start,
                            link.end,
                            LinkTarget.Position(skeleton.position(target.block, target.offset)),
                            link.role,
                        )
                }
            }
            block.copy(links = links)
        }

        val contents = readContents(
            zip = zip,
            manifestById = manifestById,
            spineElement = spineElement,
            resolver = resolver,
            document = skeleton,
        )
        return Document(metadata = metadata, blocks = blocks, contents = contents, content = content)
    }

    private fun chapterPathAt(chapters: List<LoadedChapter>, blockIndex: Int): String {
        var low = 0
        var high = chapters.lastIndex
        var found = chapters.first().path
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (chapters[mid].start <= blockIndex) {
                found = chapters[mid].path
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }

    private fun readMetadata(opfRoot: Element): DocumentMetadata {
        val metadata = opfRoot.firstByLocalName("metadata") ?: return DocumentMetadata()
        return DocumentMetadata(
            title = firstText(metadata, "title"),
            author = firstText(metadata, "creator"),
            language = firstText(metadata, "language"),
        )
    }

    private fun firstText(parent: Element, name: String): String? =
        parent.descendantsByLocalName(name).asSequence()
            .mapNotNull { unwrapLines(it.textContent) }
            .firstOrNull()

    private fun checkEpubDrm(zip: ZipFile) {
        val rights = findZipEntry(zip, "META-INF/rights.xml")
        if (rights != null && !rights.isDirectory) {
            throw DocumentProblemException(DocumentFailure.DrmProtected(EPUB_FORMAT))
        }
        val encryption = findZipEntry(zip, "META-INF/encryption.xml")?.takeIf { !it.isDirectory } ?: return
        val bytes = readBoundedEntry(zip, encryption, "META-INF/encryption.xml", MAX_XML_BYTES)
        val document = parseEpubXml(bytes, "META-INF/encryption.xml")
        val protectedContent = document.elementsByLocalName("EncryptedData").any { data ->
            val algorithm = data.descendantsByLocalName("EncryptionMethod").firstOrNull()
                ?.attributeByLocalName("Algorithm")?.trim()
            algorithm !in EPUB_FONT_OBFUSCATION
        }
        if (protectedContent) throw DocumentProblemException(DocumentFailure.DrmProtected(EPUB_FORMAT))
    }

    private fun readRequired(zip: ZipFile, path: String, limit: Int): ByteArray {
        val entry = findZipEntry(zip, path)?.takeIf { !it.isDirectory } ?: epubDamaged("$path is missing")
        return readBoundedEntry(zip, entry, path, limit)
    }

    private fun readBoundedEntry(zip: ZipFile, entry: ZipEntry, path: String, limit: Int): ByteArray {
        if (entry.size > limit) throw DocumentProblemException(DocumentFailure.TooLarge(EPUB_FORMAT))
        val bytes = try {
            zip.getInputStream(entry).use { it.readBounded(limit) }
        } catch (_: IOException) {
            epubDamaged("$path cannot be read")
        }
        return bytes ?: throw DocumentProblemException(DocumentFailure.TooLarge(EPUB_FORMAT))
    }

    private fun readOptional(zip: ZipFile, path: String, limit: Int): ByteArray? {
        val entry = findZipEntry(zip, path)?.takeIf { !it.isDirectory } ?: return null
        if (entry.size > limit) return null
        return try {
            zip.getInputStream(entry).use { it.readBounded(limit) }
        } catch (_: IOException) {
            null
        }
    }

    private fun readContents(
        zip: ZipFile,
        manifestById: Map<String, EpubManifestItem>,
        spineElement: Element,
        resolver: EpubResolver,
        document: Document,
    ): List<ContentsEntry> {
        val navItem = manifestById.values.firstOrNull { "nav" in it.properties }
        if (navItem != null) {
            val bytes = readOptional(zip, navItem.path, MAX_XML_BYTES)
            if (bytes != null) {
                val entries = try {
                    readNavEntries(bytes, navItem.path, resolver, document)
                } catch (_: Exception) {
                    emptyList()
                }
                if (entries.isNotEmpty()) return entries
            }
        }
        val tocId = spineElement.attributeByLocalName("toc")?.trim()?.takeIf { it.isNotEmpty() }
        val ncxItem = tocId?.let(manifestById::get)
            ?: manifestById.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }
            ?: return emptyList()
        val bytes = readOptional(zip, ncxItem.path, MAX_XML_BYTES) ?: return emptyList()
        return try {
            readNcxEntries(bytes, ncxItem.path, resolver, document)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readNavEntries(
        bytes: ByteArray,
        navPath: String,
        resolver: EpubResolver,
        document: Document,
    ): List<ContentsEntry> {
        val xml = parseEpubXml(bytes, navPath)
        val navs = xml.elementsByLocalName("nav")
        if (navs.isEmpty()) return emptyList()
        val toc = navs.firstOrNull { nav ->
            nav.attributeByLocalName("type")
                ?.lowercase(Locale.ROOT)
                ?.split(WHITESPACE)
                ?.contains("toc") == true
        } ?: navs.first()
        val entries = ArrayList<ContentsEntry>()
        for (list in directChildren(toc, "ol") + directChildren(toc, "ul")) {
            collectNavList(list, 0, navPath, resolver, document, entries)
        }
        return entries
    }

    private fun collectNavList(
        list: Element,
        level: Int,
        basePath: String,
        resolver: EpubResolver,
        document: Document,
        entries: MutableList<ContentsEntry>,
    ) {
        for (item in directChildren(list, "li")) {
            val anchor = directChildren(item, "a").firstOrNull()
            val label = anchor ?: directChildren(item, "span").firstOrNull()
            val title = label?.textContent?.let { unwrapLines(it) }
            val href = anchor?.attributeByLocalName("href")?.trim()
            if (!title.isNullOrEmpty() && !href.isNullOrEmpty()) {
                resolver.position(basePath, href)?.let { target ->
                    entries += ContentsEntry(title, level, document.position(target.block, target.offset))
                }
            }
            for (child in directChildren(item, "ol") + directChildren(item, "ul")) {
                collectNavList(child, level + 1, basePath, resolver, document, entries)
            }
        }
    }

    private fun readNcxEntries(
        bytes: ByteArray,
        ncxPath: String,
        resolver: EpubResolver,
        document: Document,
    ): List<ContentsEntry> {
        val xml = parseEpubXml(bytes, ncxPath)
        val root = xml.documentElement ?: return emptyList()
        if (!root.localName().equals("ncx", ignoreCase = true)) return emptyList()
        val navMap = root.firstByLocalName("navMap") ?: return emptyList()
        val entries = ArrayList<ContentsEntry>()
        collectNavPoints(navMap, 0, ncxPath, resolver, document, entries)
        return entries
    }

    private fun collectNavPoints(
        parent: Element,
        level: Int,
        basePath: String,
        resolver: EpubResolver,
        document: Document,
        entries: MutableList<ContentsEntry>,
    ) {
        for (point in directChildren(parent, "navPoint")) {
            val label = directChildren(point, "navLabel").firstOrNull()
                ?.firstByLocalName("text")?.textContent
            val title = label?.let { unwrapLines(it) }
            val src = directChildren(point, "content").firstOrNull()
                ?.attributeByLocalName("src")?.trim()?.takeIf { it.isNotEmpty() }
            if (!title.isNullOrEmpty() && src != null) {
                resolver.position(basePath, src)?.let { target ->
                    entries += ContentsEntry(title, level, document.position(target.block, target.offset))
                }
            }
            collectNavPoints(point, level + 1, basePath, resolver, document, entries)
        }
    }

    private data class LoadedChapter(val path: String, val chapter: EpubChapter, val start: Int)

    private data class EpubManifestItem(
        val path: String,
        val mediaType: String?,
        val properties: Set<String>,
    )

    companion object {
        /** Upper bound for an EPUB archive opened into the reader. */
        const val MAX_BYTES: Long = 256L * 1024 * 1024

        private const val MAX_CONTENT_BYTES = 16 * 1024 * 1024
        private const val MAX_TEXT_CHARS = 32L * 1024 * 1024
        private val WHITESPACE = Regex("\\s+")
        private val EPUB_FONT_OBFUSCATION = setOf(
            "http://www.idpf.org/2008/embedding",
            "http://ns.adobe.com/pdf/enc#RC",
        )
    }
}

private fun blockTextLength(block: DocumentBlock): Int = when (block) {
    is TextBlock -> block.text.length
    is io.github.kouhinata.kouhi.core.model.TableBlock -> block.plainText.length
    else -> 0
}

private fun directChildren(element: Element, name: String): List<Element> {
    val found = ArrayList<Element>()
    var child = element.firstChild
    while (child != null) {
        if (child is Element && child.localName().equals(name, ignoreCase = true)) found += child
        child = child.nextSibling
    }
    return found
}

private sealed interface EpubLinkTarget {
    data class Internal(val block: Int, val offset: Int) : EpubLinkTarget
    data class External(val url: String) : EpubLinkTarget
}

private class EpubResolver(
    private val chapterStarts: Map<String, Int>,
    private val anchorsByPath: Map<String, Map<String, EpubAnchor>>,
) {
    fun linkTarget(basePath: String, href: String): EpubLinkTarget? {
        val raw = href.trim()
        if (raw.isEmpty()) return null
        if (EPUB_LINK_SCHEME.containsMatchIn(raw)) {
            val scheme = raw.substringBefore(':').lowercase(Locale.ROOT)
            return if (scheme in EXTERNAL_SCHEMES) EpubLinkTarget.External(raw) else null
        }
        if (raw.startsWith("//")) return null
        return internalTarget(basePath, raw)
    }

    fun position(basePath: String, href: String): EpubLinkTarget.Internal? {
        val raw = href.trim()
        if (raw.isEmpty() || raw.startsWith("//") || EPUB_LINK_SCHEME.containsMatchIn(raw)) return null
        return internalTarget(basePath, raw)
    }

    private fun internalTarget(basePath: String, href: String): EpubLinkTarget.Internal? {
        val hash = href.indexOf('#')
        val before = if (hash >= 0) href.substring(0, hash) else href
        val fragment = if (hash >= 0) decodePercent(href.substring(hash + 1)) else ""
        val targetPath = if (before.isEmpty()) {
            basePath
        } else {
            resolveZipPath(basePath.substringBeforeLast('/', ""), before)
        }
        val start = chapterStarts[targetPath] ?: return null
        if (fragment.isEmpty()) return EpubLinkTarget.Internal(start, 0)
        val anchor = anchorsByPath[targetPath]?.get(fragment) ?: return null
        return EpubLinkTarget.Internal(anchor.blockIndex, anchor.offset)
    }

    private companion object {
        val EPUB_LINK_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
        val EXTERNAL_SCHEMES = setOf("http", "https", "mailto")
    }
}

/** Reads stored resources straight from the EPUB archive; the file stays read-only (K-04). */
private class EpubZipContent(private val source: DocumentSource) : DocumentContent {
    override fun openResource(id: String): InputStream {
        val path = normalizeZipPath(id)
        if (path.isEmpty()) throw IOException("EPUB resource id is empty")
        val file = source.fileOrNull
        if (file != null && file.isFile) {
            val zip = try {
                openZipOrDamaged(file, EPUB_FORMAT)
            } catch (error: ImportProblemException) {
                throw IOException("Cannot open EPUB archive", error)
            }
            try {
                val entry = findZipEntry(zip, path)?.takeIf { !it.isDirectory }
                    ?: throw IOException("EPUB resource not found: $path")
                val stream = zip.getInputStream(entry)
                return object : FilterInputStream(stream) {
                    override fun close() {
                        try {
                            super.close()
                        } finally {
                            zip.close()
                        }
                    }
                }
            } catch (error: IOException) {
                try {
                    zip.close()
                } catch (_: IOException) {
                }
                throw error
            }
        }
        val raw = try {
            source.open()
        } catch (error: IOException) {
            throw IOException("Cannot open EPUB source", error)
        }
        val zip = ZipInputStream(raw.buffered())
        try {
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                if (matchesZipPath(entry.name, path)) return zip
            }
        } catch (error: IOException) {
            try {
                zip.close()
            } catch (_: IOException) {
            }
            throw IOException("Cannot read EPUB archive", error)
        }
        try {
            zip.close()
        } catch (_: IOException) {
        }
        throw IOException("EPUB resource not found: $path")
    }

    private fun matchesZipPath(entryName: String, wanted: String): Boolean {
        val normalized = normalizeZipPath(entryName)
        if (normalized == wanted) return true
        val lower = wanted.lowercase(Locale.ROOT)
        if (normalized.lowercase(Locale.ROOT) == lower) return true
        return decodePercent(normalized).lowercase(Locale.ROOT) == lower
    }
}
