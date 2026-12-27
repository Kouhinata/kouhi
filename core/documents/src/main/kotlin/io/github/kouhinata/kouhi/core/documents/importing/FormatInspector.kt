package io.github.kouhinata.kouhi.core.documents.importing

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import org.w3c.dom.Document

/** What the library can show about a file right after import (FR-001). */
data class ImportMetadata(
    val title: String? = null,
    val author: String? = null,
    val coverBytes: ByteArray? = null,
    val coverMime: String? = null,
)

/**
 * Pure-JVM validation and metadata reader for the formats of Phase 1 (FR-001, FORMATS.md).
 * Full readers and document models belong to Phase 2; this only checks that a file is what its
 * name says and collects title, author and a cover when one is easy to reach.
 * PDF rendering and video probing need Android and live in the feature layer.
 */
object FormatInspector {
    fun inspect(file: File, displayName: String, mimeType: String? = null): ImportMetadata {
        val format = supportedFormat(displayName, mimeType)
        if (!file.isFile) throw ImportProblemException(ImportFailure.Unreadable(null))
        if (file.length() <= 0L) throw ImportProblemException(ImportFailure.EmptyFile)
        try {
            return when (format) {
                ImportFormat.EPUB -> readEpub(file)
                ImportFormat.CBZ -> readCbz(file)
                ImportFormat.CBT -> readCbt(file)
                ImportFormat.MOBI, ImportFormat.AZW, ImportFormat.AZW3, ImportFormat.PRC -> readPalmBook(file, format)
                ImportFormat.FB2 -> readFb2(file)
                ImportFormat.TXT, ImportFormat.MARKDOWN -> readPlainText(file, format)
                ImportFormat.HTML -> readHtml(file)
                ImportFormat.MHTML -> readMhtml(file)
                ImportFormat.RTF -> readRtf(file)
                ImportFormat.DOCX -> readDocx(file)
                ImportFormat.ODT -> readOdt(file)
                ImportFormat.PDF -> readPdf(file)
                ImportFormat.MP4, ImportFormat.MKV, ImportFormat.WEBM, ImportFormat.MOV, ImportFormat.AVI, ImportFormat.TS ->
                    ImportMetadata()
            }
        } catch (error: IOException) {
            throw ImportProblemException(ImportFailure.Unreadable(error.message))
        } catch (_: OutOfMemoryError) {
            throw ImportProblemException(ImportFailure.OutOfMemory)
        }
    }

    private fun supportedFormat(displayName: String, mimeType: String?): ImportFormat =
        when (val detected = FormatDetector.detect(displayName, mimeType)) {
            is DetectedFormat.Supported -> detected.format
            is DetectedFormat.Archive ->
                throw ImportProblemException(ImportFailure.ArchiveNotSupported(detected.displayName))
            is DetectedFormat.UnsupportedContainer ->
                throw ImportProblemException(ImportFailure.ContainerNotSupported(detected.displayName))
            is DetectedFormat.Unknown ->
                throw ImportProblemException(ImportFailure.UnsupportedFormat(detected.extension))
        }

    // ---- shared helpers ---------------------------------------------------------------------

    private fun imageMime(kind: String?): String? = when (kind) {
        "png" -> "image/png"
        "jpg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        else -> null
    }

    private fun readSample(file: File, limit: Int): ByteArray = try {
        file.inputStream().buffered().use { it.readUpTo(limit) }
    } catch (_: IOException) {
        throw ImportProblemException(ImportFailure.Unreadable(null))
    }

    private fun readFileBytes(file: File, limit: Int, format: String): ByteArray {
        if (file.length() > limit) tooLarge(format)
        val bytes = try {
            file.inputStream().buffered().use { it.readBounded(limit) }
        } catch (_: IOException) {
            damaged(format)
        }
        return bytes ?: tooLarge(format)
    }

    private fun nonDirectoryEntries(zip: ZipFile): List<ZipEntry> =
        zip.entries().asSequence().filter { !it.isDirectory }.toList()

    private fun readEntry(zip: ZipFile, entry: ZipEntry, limit: Int, format: String): ByteArray {
        if (entry.size > limit) tooLarge(format)
        val bytes = try {
            zip.getInputStream(entry).use { it.readBounded(limit) }
        } catch (_: IOException) {
            damaged(format)
        }
        return bytes ?: tooLarge(format)
    }

    private fun readOptionalEntry(zip: ZipFile, entry: ZipEntry, limit: Int): ByteArray? {
        if (entry.size > limit) return null
        return try {
            zip.getInputStream(entry).use { it.readBounded(limit) }
        } catch (_: IOException) {
            null
        }
    }

    private fun ensureXmlStart(zip: ZipFile, entry: ZipEntry, format: String) {
        val head = try {
            zip.getInputStream(entry).use { it.readUpTo(512) }
        } catch (_: IOException) {
            damaged(format)
        }
        var index = 0
        if (head.size >= 3 && head[0] == 0xEF.toByte() && head[1] == 0xBB.toByte() && head[2] == 0xBF.toByte()) {
            index = 3
        }
        while (index < head.size) {
            val byte = head[index]
            if (byte != ' '.code.toByte() && byte != '\n'.code.toByte() &&
                byte != '\r'.code.toByte() && byte != '\t'.code.toByte()
            ) {
                break
            }
            index++
        }
        if (index >= head.size || head[index] != '<'.code.toByte()) damaged(format)
    }

    // ---- EPUB -------------------------------------------------------------------------------

    private val EPUB_FONT_OBFUSCATION = setOf(
        "http://www.idpf.org/2008/embedding",
        "http://ns.adobe.com/pdf/enc#RC",
    )

    private fun readEpub(file: File): ImportMetadata {
        val format = "EPUB"
        return openZipOrDamaged(file, format).use { zip ->
            if (nonDirectoryEntries(zip).isEmpty()) {
                throw ImportProblemException(ImportFailure.EmptyArchive(format))
            }
            zip.checkEpubDrm()
            val containerEntry = findZipEntry(zip, "META-INF/container.xml") ?: damaged(format)
            val container = parseXmlOrDamaged(readEntry(zip, containerEntry, MAX_XML_BYTES, format), format)
            val rootFile = container.elementsByLocalName("rootfile").firstOrNull() ?: damaged(format)
            val opfPath = rootFile.attributeByLocalName("full-path")?.trim()?.takeIf { it.isNotEmpty() }
                ?: damaged(format)
            val normalizedOpf = normalizeZipPath(opfPath)
            val opfEntry = findZipEntry(zip, normalizedOpf) ?: damaged(format)
            val opf = parseXmlOrDamaged(readEntry(zip, opfEntry, MAX_XML_BYTES, format), format)
            val title = opf.firstText("title")
            val author = opf.firstText("creator")
            val baseDir = normalizedOpf.substringBeforeLast('/', "")
            val cover = findEpubCover(zip, opf, baseDir)
            ImportMetadata(
                title = title,
                author = author,
                coverBytes = cover?.first,
                coverMime = cover?.second,
            )
        }
    }

    private fun Document.firstText(localName: String): String? =
        elementsByLocalName(localName).asSequence()
            .mapNotNull { unwrapLines(it.textContent) }
            .firstOrNull()

    /**
     * Only publication encryption counts as DRM. EPUB font obfuscation (the IDPF and Adobe
     * algorithms) leaves the book readable and is not treated as protection.
     */
    private fun ZipFile.checkEpubDrm() {
        val rights = findZipEntry(this, "META-INF/rights.xml")
        if (rights != null && !rights.isDirectory) drm("EPUB")
        val encryption = findZipEntry(this, "META-INF/encryption.xml")
        if (encryption == null || encryption.isDirectory) return
        val bytes = readEntry(this, encryption, MAX_XML_BYTES, "EPUB")
        val document = try {
            SafeXml.parse(bytes)
        } catch (_: Exception) {
            damaged("EPUB")
        }
        val protectedContent = document.elementsByLocalName("EncryptedData").any { data ->
            val algorithm = data.descendantsByLocalName("EncryptionMethod").firstOrNull()
                ?.attributeByLocalName("Algorithm")?.trim()
            algorithm !in EPUB_FONT_OBFUSCATION
        }
        if (protectedContent) drm("EPUB")
    }

    private fun findEpubCover(zip: ZipFile, opf: Document, baseDir: String): Pair<ByteArray, String?>? {
        val manifest = opf.elementsByLocalName("item")
        val coverId = opf.elementsByLocalName("meta")
            .firstOrNull { it.attributeByLocalName("name")?.trim() == "cover" }
            ?.attributeByLocalName("content")?.trim()?.takeIf { it.isNotEmpty() }
        var href = if (coverId != null) {
            manifest.firstOrNull { it.attributeByLocalName("id")?.trim() == coverId }
                ?.attributeByLocalName("href")
        } else {
            null
        }
        if (href.isNullOrBlank()) {
            href = manifest.firstOrNull { item ->
                item.attributeByLocalName("properties")
                    ?.split(Regex("\\s+"))
                    ?.any { it == "cover-image" } == true
            }?.attributeByLocalName("href")
        }
        val rawHref = href?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val entry = findZipEntry(zip, resolveZipPath(baseDir, rawHref)) ?: return null
        if (entry.isDirectory) return null
        if (entry.size > MAX_COVER_BYTES) return null
        val bytes = readOptionalEntry(zip, entry, MAX_COVER_BYTES) ?: return null
        val kind = sniffImage(bytes) ?: return null
        return bytes to imageMime(kind)
    }

    // ---- CBZ (zip) and CBT (tar) ----------------------------------------------------------

    private fun isComicImagePath(path: String): Boolean {
        if (path.isEmpty()) return false
        val segments = path.split('/')
        if (segments.any { it.startsWith(".") || it.equals("__MACOSX", ignoreCase = true) }) return false
        return path.extensionLower() in IMAGE_EXTENSIONS
    }

    private fun findComicInfo(entries: List<ZipEntry>): ZipEntry? =
        entries.filter {
            normalizeZipPath(it.name).substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true)
        }.minByOrNull { normalizeZipPath(it.name).count { ch -> ch == '/' } }

    private data class ComicInfo(val title: String?, val author: String?)

    private fun readComicInfo(bytes: ByteArray?): ComicInfo? {
        if (bytes == null) return null
        val document = try {
            SafeXml.parse(bytes)
        } catch (_: Exception) {
            return null
        }
        val title = document.firstText("Title")
        val author = document.firstText("Writer")
        return ComicInfo(title, author)
    }

    private fun readCbz(file: File): ImportMetadata {
        val format = "CBZ"
        return openZipOrDamaged(file, format).use { zip ->
            val entries = nonDirectoryEntries(zip)
            if (entries.isEmpty()) throw ImportProblemException(ImportFailure.EmptyArchive(format))
            val images = entries.filter { isComicImagePath(normalizeZipPath(it.name)) }
            if (images.isEmpty()) damaged(format)
            val sorted = images.sortedWith { left, right ->
                naturalCompare(normalizeZipPath(left.name), normalizeZipPath(right.name))
            }
            var cover: Pair<ByteArray, String?>? = null
            for (entry in sorted) {
                if (entry.size > MAX_COVER_BYTES) continue
                val bytes = readEntry(zip, entry, MAX_COVER_BYTES, format)
                val kind = sniffImage(bytes)
                if (kind != null) {
                    cover = bytes to imageMime(kind)
                    break
                }
            }
            val comicInfo = findComicInfo(entries)?.let { entry ->
                readComicInfo(readOptionalEntry(zip, entry, MAX_XML_BYTES))
            }
            ImportMetadata(
                title = comicInfo?.title,
                author = comicInfo?.author,
                coverBytes = cover?.first,
                coverMime = cover?.second,
            )
        }
    }

    private data class TarEntry(val name: String, val offset: Long, val size: Long, val isDirectory: Boolean)

    private const val MAX_TAR_METADATA_BYTES = 1024L * 1024L

    private fun readCbt(file: File): ImportMetadata {
        val format = "CBT"
        val entries = readTarEntries(file, format)
        if (entries.isEmpty()) throw ImportProblemException(ImportFailure.EmptyArchive(format))
        val images = entries.filter { !it.isDirectory && isComicImagePath(it.name) }
        if (images.isEmpty()) damaged(format)
        val sorted = images.sortedWith { left, right -> naturalCompare(left.name, right.name) }
        var cover: Pair<ByteArray, String?>? = null
        var comicBytes: ByteArray? = null
        RandomAccessFile(file, "r").use { raf ->
            for (entry in sorted) {
                if (entry.size > MAX_COVER_BYTES) continue
                val bytes = readTarEntry(raf, entry, MAX_COVER_BYTES.toLong(), format)
                val kind = sniffImage(bytes)
                if (kind != null) {
                    cover = bytes to imageMime(kind)
                    break
                }
            }
            val comicEntry = entries.filter {
                !it.isDirectory && it.name.substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true)
            }.minByOrNull { it.name.count { ch -> ch == '/' } }
            if (comicEntry != null && comicEntry.size <= MAX_XML_BYTES) {
                comicBytes = readTarEntry(raf, comicEntry, MAX_XML_BYTES.toLong(), format)
            }
        }
        val comicInfo = readComicInfo(comicBytes)
        return ImportMetadata(
            title = comicInfo?.title,
            author = comicInfo?.author,
            coverBytes = cover?.first,
            coverMime = cover?.second,
        )
    }

    private fun readTarEntries(file: File, format: String): List<TarEntry> {
        if (file.length() < 512) damaged(format)
        val entries = ArrayList<TarEntry>()
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(512)
            var position = 0L
            var gnuLongName: String? = null
            var paxPath: String? = null
            while (position + 512 <= raf.length()) {
                raf.seek(position)
                raf.readFully(header)
                if (header.all { it == 0.toByte() }) break
                val rawName = tarString(header, 0, 100)
                val prefix = tarString(header, 345, 155)
                val headerName = (if (prefix.isEmpty()) rawName else "$prefix/$rawName").trim()
                val size = tarString(header, 124, 12).trim { it <= ' ' || it == '\u0000' }.toLongOrNull(8)
                    ?: damaged(format)
                if (size < 0) damaged(format)
                val dataStart = position + 512
                if (dataStart + size > raf.length()) damaged(format)
                val typeFlag = header[156].toInt().toChar()
                when (typeFlag) {
                    'L' -> {
                        gnuLongName = readTarMetadata(raf, dataStart, size, format)
                            .toString(Charsets.UTF_8)
                            .trimEnd('\u0000')
                    }
                    'x' -> {
                        paxPath = parsePaxPath(readTarMetadata(raf, dataStart, size, format), format)
                    }
                    'g' -> Unit
                    else -> {
                        val name = (paxPath ?: gnuLongName ?: headerName).trim()
                        if (name.isNotEmpty()) {
                            entries += TarEntry(
                                name = normalizeZipPath(name),
                                offset = dataStart,
                                size = size,
                                isDirectory = typeFlag == '5',
                            )
                        }
                        gnuLongName = null
                        paxPath = null
                    }
                }
                val blocks = (size + 511) / 512
                position = dataStart + blocks * 512
            }
        }
        return entries
    }

    private fun readTarMetadata(raf: RandomAccessFile, offset: Long, size: Long, format: String): ByteArray {
        if (size > MAX_TAR_METADATA_BYTES) damaged(format)
        return try {
            raf.readFullyAt(offset, size.toInt())
        } catch (_: IOException) {
            damaged(format)
        }
    }

    /** Reads `path` out of a PAX extended header's length-prefixed UTF-8 records (T-111). */
    private fun parsePaxPath(bytes: ByteArray, format: String): String? {
        var path: String? = null
        var index = 0
        while (index < bytes.size) {
            if (bytes[index] == 0.toByte()) break
            var space = index
            while (space < bytes.size && bytes[space] != ' '.code.toByte()) space++
            if (space >= bytes.size) damaged(format)
            val length = String(bytes, index, space - index, Charsets.US_ASCII).toIntOrNull()
                ?: damaged(format)
            if (length <= 0 || length > bytes.size - index) damaged(format)
            val recordEnd = index + length
            if (bytes[recordEnd - 1] != '\n'.code.toByte()) damaged(format)
            if (space + 1 > recordEnd - 1) damaged(format)
            val record = String(bytes, space + 1, recordEnd - 1 - (space + 1), Charsets.UTF_8)
            val equals = record.indexOf('=')
            if (equals > 0) {
                val key = record.substring(0, equals)
                if (key == "path") path = record.substring(equals + 1)
            }
            index = recordEnd
        }
        return path
    }

    private fun tarString(bytes: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = offset + length
        while (end < limit && bytes[end] != 0.toByte()) end++
        return String(bytes, offset, end - offset, Charsets.UTF_8)
    }

    private fun readTarEntry(raf: RandomAccessFile, entry: TarEntry, limit: Long, format: String): ByteArray {
        if (entry.size > limit) tooLarge(format)
        return try {
            raf.readFullyAt(entry.offset, entry.size.toInt())
        } catch (_: IOException) {
            damaged(format)
        }
    }

    // ---- MOBI / AZW / AZW3 / PRC (PalmDB) --------------------------------------------------

    private const val MAX_PALM_RECORD0 = 4L * 1024 * 1024

    private fun readPalmBook(file: File, format: ImportFormat): ImportMetadata {
        val name = format.displayName
        val length = file.length()
        if (length < 78) damaged(name)
        return RandomAccessFile(file, "r").use { raf ->
            val header = raf.readFullyAt(0, 78)
            val recordCount = unsignedShort(header, 76)
            if (recordCount <= 0) damaged(name)
            val tableSize = recordCount.toLong() * 8L
            if (78L + tableSize > length) damaged(name)
            val table = raf.readFullyAt(78, tableSize.toInt())
            val offsets = LongArray(recordCount) { index -> unsignedInt(table, index * 8) }
            for (index in 0 until recordCount) {
                val start = offsets[index]
                val end = if (index + 1 < recordCount) offsets[index + 1] else length
                if (start < 78L + tableSize || start > end || end > length) damaged(name)
            }
            val record0Start = offsets[0]
            val record0Size = (if (recordCount > 1) offsets[1] else length) - record0Start
            if (record0Size < 16) damaged(name)
            if (record0Size > MAX_PALM_RECORD0) tooLarge(name)
            val record0 = raf.readFullyAt(record0Start, record0Size.toInt())
            val palmName = palmName(header)
            val typeCreator = ascii(header, 60, 8)
            val hasMobiHeader = record0.size >= 20 && ascii(record0, 16, 4) == "MOBI"
            if (!hasMobiHeader) {
                if (typeCreator == "TEXtREAd") {
                    ImportMetadata(title = unwrapLines(palmName))
                } else {
                    damaged(name)
                }
            } else {
            if (unsignedShort(record0, 12) != 0) drm(name)
            val mobiLength = unsignedInt(record0, 20)
            if (mobiLength < 24L || 16L + mobiLength > record0.size) damaged(name)
            val charset = charsetFor(if (record0.size >= 32) unsignedInt(record0, 28) else 1252L)
            val hasExth = record0.size >= 132 && (unsignedInt(record0, 128) and 0x40L) != 0L
            val firstResourceRaw = if (record0.size >= 112) unsignedInt(record0, 108) else 0xFFFFFFFFL
            val textRecords = unsignedShort(record0, 8)
            val firstResource = if (firstResourceRaw != 0xFFFFFFFFL) {
                firstResourceRaw
            } else {
                textRecords.toLong() + 1L
            }
            var exthTitle: String? = null
            var exthAuthor: String? = null
            var coverOffset: Long? = null
            if (hasExth) {
                val exthOffset = (16L + mobiLength).toInt()
                if (exthOffset + 12 > record0.size) damaged(name)
                if (ascii(record0, exthOffset, 4) != "EXTH") damaged(name)
                val exthLength = unsignedInt(record0, exthOffset + 4)
                if (exthLength < 12L || exthOffset.toLong() + exthLength > record0.size) damaged(name)
                val itemCount = unsignedInt(record0, exthOffset + 8)
                val exthEnd = (exthOffset + exthLength).toInt()
                var position = exthOffset + 12
                var index = 0L
                while (index < itemCount) {
                    if (position + 8 > exthEnd) damaged(name)
                    val type = unsignedInt(record0, position)
                    val size = unsignedInt(record0, position + 4)
                    if (size < 8L || position.toLong() + size > exthEnd.toLong()) damaged(name)
                    val dataStart = position + 8
                    val dataLength = (size - 8L).toInt()
                    when (type) {
                        100L -> exthAuthor = decodePalmText(record0, dataStart, dataLength, charset)
                        201L -> coverOffset = exthInt(record0, dataStart, dataLength)
                        503L -> exthTitle = decodePalmText(record0, dataStart, dataLength, charset)
                    }
                    position += size.toInt()
                    index++
                }
            }
            val titleOffset = if (record0.size >= 92) unsignedInt(record0, 84) else 0L
            val titleLength = if (record0.size >= 92) unsignedInt(record0, 88) else 0L
            val headerTitle = if (titleOffset > 0L && titleLength > 0L &&
                titleOffset + titleLength <= record0.size.toLong()
            ) {
                decodePalmText(record0, titleOffset.toInt(), titleLength.toInt(), charset)
            } else {
                null
            }
            val title = exthTitle?.takeIf { it.isNotBlank() }
                ?: headerTitle?.takeIf { it.isNotBlank() }
                ?: unwrapLines(palmName)
            var cover: Pair<ByteArray, String?>? = null
            val offset = coverOffset
            if (offset != null && offset >= 0L && offset != 0xFFFFFFFFL) {
                val recordIndex = firstResource + offset
                if (recordIndex >= 0L && recordIndex < recordCount.toLong()) {
                    val index = recordIndex.toInt()
                    val start = offsets[index]
                    val end = if (index + 1 < recordCount) offsets[index + 1] else length
                    val size = end - start
                    if (size > 0L && size <= MAX_COVER_BYTES.toLong()) {
                        val bytes = raf.readFullyAt(start, size.toInt())
                        val kind = sniffImage(bytes)
                        if (kind != null) cover = bytes to imageMime(kind)
                    }
                }
            }
            ImportMetadata(
                title = title,
                author = exthAuthor,
                coverBytes = cover?.first,
                coverMime = cover?.second,
            )
            }
        }
    }

    private fun palmName(header: ByteArray): String =
        String(header, 0, 32, Charsets.ISO_8859_1).substringBefore('\u0000')

    private fun charsetFor(codepage: Long): Charset =
        if (codepage == 65001L) {
            Charsets.UTF_8
        } else {
            try {
                Charset.forName("windows-1252")
            } catch (_: Exception) {
                Charsets.ISO_8859_1
            }
        }

    private fun decodePalmText(bytes: ByteArray, offset: Int, length: Int, charset: Charset): String? =
        unwrapLines(String(bytes, offset, length, charset).replace("\u0000", " "))

    private fun exthInt(bytes: ByteArray, offset: Int, length: Int): Long? {
        if (length <= 0 || length > 8) return null
        var value = 0L
        for (index in 0 until length) {
            value = (value shl 8) or (bytes[offset + index].toLong() and 0xFF)
        }
        return value
    }

    // ---- FB2 --------------------------------------------------------------------------------

    private fun readFb2(file: File): ImportMetadata {
        val format = "FB2"
        val bytes = readFileBytes(file, MAX_FB2_BYTES, format)
        val document = parseXmlOrDamaged(bytes, format)
        val titleInfo = document.documentElement.firstByLocalName("title-info")
        val title = titleInfo?.firstByLocalName("book-title")?.textContent?.let { unwrapLines(it) }
        val author = titleInfo?.firstByLocalName("author")?.let { authorElement ->
            val parts = listOf("first-name", "middle-name", "last-name")
                .mapNotNull { name ->
                    authorElement.firstByLocalName(name)?.textContent?.let { unwrapLines(it) }
                }
            parts.joinToString(" ").takeIf { it.isNotBlank() }
                ?: authorElement.firstByLocalName("nickname")?.textContent?.let { unwrapLines(it) }
        }
        var cover: Pair<ByteArray, String?>? = null
        val coverpage = titleInfo?.firstByLocalName("coverpage")
        if (coverpage != null) {
            for (image in coverpage.descendantsByLocalName("image")) {
                val href = image.attributeByLocalName("href")?.trim() ?: continue
                val id = href.removePrefix("#")
                if (id.isEmpty()) continue
                val binary = document.elementsByLocalName("binary")
                    .firstOrNull { it.attributeByLocalName("id")?.trim() == id } ?: continue
                val decoded = decodeBase64(binary.textContent ?: "") ?: continue
                if (decoded.size > MAX_COVER_BYTES) continue
                val kind = sniffImage(decoded) ?: continue
                cover = decoded to imageMime(kind)
                break
            }
        }
        return ImportMetadata(
            title = title,
            author = author,
            coverBytes = cover?.first,
            coverMime = cover?.second,
        )
    }

    // ---- plain text, Markdown, HTML, MHTML, RTF -------------------------------------------

    private fun readPlainText(file: File, format: ImportFormat): ImportMetadata {
        ensureText(file, format.displayName)
        return ImportMetadata()
    }

    private fun ensureText(file: File, formatName: String) {
        val sample = readSample(file, 64 * 1024)
        if (sample.size >= 2) {
            val first = sample[0].toInt() and 0xFF
            val second = sample[1].toInt() and 0xFF
            if ((first == 0xFF && second == 0xFE) || (first == 0xFE && second == 0xFF)) return
        }
        if (sample.any { it == 0.toByte() }) {
            throw ImportProblemException(ImportFailure.NotText(formatName))
        }
    }

    private fun readHtml(file: File): ImportMetadata {
        ensureText(file, "HTML")
        val sample = readSample(file, 256 * 1024)
        return ImportMetadata(title = extractHtmlTitle(sample, null))
    }

    private fun readMhtml(file: File): ImportMetadata {
        ensureText(file, "MHTML")
        val sample = readSample(file, 256 * 1024)
        val head = String(sample, Charsets.ISO_8859_1).take(16 * 1024)
        if (!MIME_HEADER.containsMatchIn(head)) damaged("MHTML")
        return ImportMetadata(title = extractMhtmlTitle(sample))
    }

    /** Decodes the HTML part (transfer encoding and charset) before reading its title (K-04). */
    private fun extractMhtmlTitle(sample: ByteArray): String? {
        val text = String(sample, Charsets.ISO_8859_1)
        val type = MHTML_HTML_TYPE.find(text) ?: return extractHtmlTitle(sample, null)
        val blanks = BLANK_LINE.findAll(text).toList()
        val headerStart = blanks.lastOrNull { it.range.last < type.range.first }?.range?.last?.plus(1) ?: 0
        val headerEnd = blanks.firstOrNull { it.range.first >= type.range.first } ?: return null
        val headers = text.substring(headerStart, headerEnd.range.first)
        val bodyStart = headerEnd.range.last + 1
        val boundary = text.indexOf("\n--", bodyStart).let { if (it < 0) text.length else it }
        val body = text.substring(bodyStart, boundary)
        val encoding = TRANSFER_ENCODING.find(headers)?.groupValues?.get(1)?.lowercase()
        val bytes = when (encoding) {
            "quoted-printable" -> decodeQuotedPrintable(body)
            "base64" -> {
                val clean = body.filterNot { it.isWhitespace() }
                decodeBase64(clean.take(clean.length - clean.length % 4)) ?: return null
            }
            else -> body.toByteArray(Charsets.ISO_8859_1)
        }
        return extractHtmlTitle(bytes, CHARSET.find(headers)?.groupValues?.get(1))
    }

    private fun decodeQuotedPrintable(text: String): ByteArray {
        val joined = SOFT_BREAK.replace(text, "")
        val out = java.io.ByteArrayOutputStream(joined.length)
        var index = 0
        while (index < joined.length) {
            val hex = if (joined[index] == '=' && index + 2 < joined.length) {
                joined.substring(index + 1, index + 3).toIntOrNull(16)
            } else {
                null
            }
            if (hex != null) {
                out.write(hex)
                index += 3
            } else {
                out.write(joined[index].code)
                index++
            }
        }
        return out.toByteArray()
    }

    private fun charsetNamed(name: String?): Charset? = try {
        name?.let { Charset.forName(it) }
    } catch (_: Exception) {
        null
    }

    private fun readRtf(file: File): ImportMetadata {
        ensureText(file, "RTF")
        val sample = readSample(file, 32)
        val start = if (sample.size >= 3 && sample[0] == 0xEF.toByte() &&
            sample[1] == 0xBB.toByte() && sample[2] == 0xBF.toByte()
        ) {
            3
        } else {
            0
        }
        val head = String(sample, start, sample.size - start, Charsets.ISO_8859_1).trimStart()
        if (!head.startsWith("{\\rtf")) damaged("RTF")
        return ImportMetadata()
    }

    private val MIME_HEADER = Regex("(?im)^(mime-version|content-type|from|subject):")
    private val HTML_TITLE = Regex("(?is)<title[^>]*>(.*?)</title>")
    private val HTML_TAG = Regex("<[^>]*>")
    private val MHTML_HTML_TYPE = Regex("(?im)^content-type:[ \t]*text/html")
    private val BLANK_LINE = Regex("\r?\n\r?\n")
    private val TRANSFER_ENCODING = Regex("(?im)^content-transfer-encoding:[ \t]*([A-Za-z0-9-]+)")
    private val CHARSET = Regex("(?i)charset\\s*=\\s*[\"']?([A-Za-z0-9_.:-]+)")
    private val SOFT_BREAK = Regex("=\r?\n")

    private fun extractHtmlTitle(bytes: ByteArray, declared: String?): String? {
        val first = bytes.getOrNull(0)?.toInt()?.and(0xFF)
        val second = bytes.getOrNull(1)?.toInt()?.and(0xFF)
        val charset = if ((first == 0xFF && second == 0xFE) || (first == 0xFE && second == 0xFF)) {
            Charsets.UTF_16
        } else {
            charsetNamed(declared)
                ?: charsetNamed(CHARSET.find(String(bytes, Charsets.ISO_8859_1))?.groupValues?.get(1))
                ?: Charsets.UTF_8
        }
        val match = HTML_TITLE.find(String(bytes, charset)) ?: return null
        val text = HTML_TAG.replace(match.groupValues[1], "")
        return unwrapLines(decodeHtmlEntities(text))
    }

    private val HTML_ENTITY = Regex("&(#(?:[xX][0-9a-fA-F]{1,6}|[0-9]{1,7})|[A-Za-z][A-Za-z0-9]+);")
    private val HTML_NAMED_ENTITIES: Map<String, String> = mapOf(
        "AElig" to "\u00C6", "Aacute" to "\u00C1", "Acirc" to "\u00C2", "Agrave" to "\u00C0",
        "Alpha" to "\u0391", "Aring" to "\u00C5", "Atilde" to "\u00C3", "Auml" to "\u00C4",
        "Beta" to "\u0392", "Ccedil" to "\u00C7", "Chi" to "\u03A7", "Dagger" to "\u2021",
        "Delta" to "\u0394", "ETH" to "\u00D0", "Eacute" to "\u00C9", "Ecirc" to "\u00CA",
        "Egrave" to "\u00C8", "Epsilon" to "\u0395", "Eta" to "\u0397", "Euml" to "\u00CB",
        "Gamma" to "\u0393", "Iacute" to "\u00CD", "Icirc" to "\u00CE", "Igrave" to "\u00CC",
        "Iota" to "\u0399", "Iuml" to "\u00CF", "Kappa" to "\u039A", "Lambda" to "\u039B",
        "Mu" to "\u039C", "Ntilde" to "\u00D1", "Nu" to "\u039D", "OElig" to "\u0152",
        "Oacute" to "\u00D3", "Ocirc" to "\u00D4", "Ograve" to "\u00D2", "Omega" to "\u03A9",
        "Omicron" to "\u039F", "Oslash" to "\u00D8", "Otilde" to "\u00D5", "Ouml" to "\u00D6",
        "Phi" to "\u03A6", "Pi" to "\u03A0", "Prime" to "\u2033", "Psi" to "\u03A8",
        "Rho" to "\u03A1", "Scaron" to "\u0160", "Sigma" to "\u03A3", "THORN" to "\u00DE",
        "Tau" to "\u03A4", "Theta" to "\u0398", "Uacute" to "\u00DA", "Ucirc" to "\u00DB",
        "Ugrave" to "\u00D9", "Upsilon" to "\u03A5", "Uuml" to "\u00DC", "Xi" to "\u039E",
        "Yacute" to "\u00DD", "Yuml" to "\u0178", "Zeta" to "\u0396", "aacute" to "\u00E1",
        "acirc" to "\u00E2", "acute" to "\u00B4", "aelig" to "\u00E6", "agrave" to "\u00E0",
        "alefsym" to "\u2135", "alpha" to "\u03B1", "amp" to "&", "and" to "\u2227",
        "ang" to "\u2220", "apos" to "'", "aring" to "\u00E5", "asymp" to "\u2248",
        "atilde" to "\u00E3", "auml" to "\u00E4", "bdquo" to "\u201E", "beta" to "\u03B2",
        "brvbar" to "\u00A6", "bull" to "\u2022", "cap" to "\u2229", "ccedil" to "\u00E7",
        "cedil" to "\u00B8", "cent" to "\u00A2", "chi" to "\u03C7", "circ" to "\u02C6",
        "clubs" to "\u2663", "cong" to "\u2245", "copy" to "\u00A9", "crarr" to "\u21B5",
        "cup" to "\u222A", "curren" to "\u00A4", "dArr" to "\u21D3", "dagger" to "\u2020",
        "darr" to "\u2193", "deg" to "\u00B0", "delta" to "\u03B4", "diams" to "\u2666",
        "divide" to "\u00F7", "eacute" to "\u00E9", "ecirc" to "\u00EA", "egrave" to "\u00E8",
        "empty" to "\u2205", "emsp" to "\u2003", "ensp" to "\u2002", "epsilon" to "\u03B5",
        "equiv" to "\u2261", "eta" to "\u03B7", "eth" to "\u00F0", "euml" to "\u00EB",
        "euro" to "\u20AC", "exist" to "\u2203", "fnof" to "\u0192", "forall" to "\u2200",
        "frac12" to "\u00BD", "frac14" to "\u00BC", "frac34" to "\u00BE", "frasl" to "\u2044",
        "gamma" to "\u03B3", "ge" to "\u2265", "gt" to ">", "hArr" to "\u21D4",
        "harr" to "\u2194", "hearts" to "\u2665", "hellip" to "\u2026", "iacute" to "\u00ED",
        "icirc" to "\u00EE", "iexcl" to "\u00A1", "igrave" to "\u00EC", "image" to "\u2111",
        "infin" to "\u221E", "int" to "\u222B", "iota" to "\u03B9", "iquest" to "\u00BF",
        "isin" to "\u2208", "iuml" to "\u00EF", "kappa" to "\u03BA", "lArr" to "\u21D0",
        "lambda" to "\u03BB", "lang" to "\u2329", "laquo" to "\u00AB", "larr" to "\u2190",
        "lceil" to "\u2308", "ldquo" to "\u201C", "le" to "\u2264", "lfloor" to "\u230A",
        "lowast" to "\u2217", "loz" to "\u25CA", "lrm" to "\u200E", "lsaquo" to "\u2039",
        "lsquo" to "\u2018", "lt" to "<", "macr" to "\u00AF", "mdash" to "\u2014",
        "micro" to "\u00B5", "middot" to "\u00B7", "minus" to "\u2212", "mu" to "\u03BC",
        "nabla" to "\u2207", "nbsp" to " ", "ndash" to "\u2013", "ne" to "\u2260",
        "ni" to "\u220B", "not" to "\u00AC", "notin" to "\u2209", "nsub" to "\u2284",
        "ntilde" to "\u00F1", "nu" to "\u03BD", "oacute" to "\u00F3", "ocirc" to "\u00F4",
        "oelig" to "\u0153", "ograve" to "\u00F2", "oline" to "\u203E", "omega" to "\u03C9",
        "omicron" to "\u03BF", "oplus" to "\u2295", "or" to "\u2228", "ordf" to "\u00AA",
        "ordm" to "\u00BA", "oslash" to "\u00F8", "otilde" to "\u00F5", "otimes" to "\u2297",
        "ouml" to "\u00F6", "para" to "\u00B6", "part" to "\u2202", "permil" to "\u2030",
        "perp" to "\u22A5", "phi" to "\u03C6", "pi" to "\u03C0", "piv" to "\u03D6",
        "plusmn" to "\u00B1", "pound" to "\u00A3", "prime" to "\u2032", "prod" to "\u220F",
        "prop" to "\u221D", "psi" to "\u03C8", "quot" to "\"", "rArr" to "\u21D2",
        "radic" to "\u221A", "rang" to "\u232A", "raquo" to "\u00BB", "rarr" to "\u2192",
        "rceil" to "\u2309", "rdquo" to "\u201D", "real" to "\u211C", "reg" to "\u00AE",
        "rfloor" to "\u230B", "rho" to "\u03C1", "rlm" to "\u200F", "rsaquo" to "\u203A",
        "rsquo" to "\u2019", "sbquo" to "\u201A", "scaron" to "\u0161", "sdot" to "\u22C5",
        "sect" to "\u00A7", "shy" to "\u00AD", "sigma" to "\u03C3", "sigmaf" to "\u03C2",
        "sim" to "\u223C", "spades" to "\u2660", "sub" to "\u2282", "sube" to "\u2286",
        "sum" to "\u2211", "sup" to "\u2283", "sup1" to "\u00B9", "sup2" to "\u00B2",
        "sup3" to "\u00B3", "supe" to "\u2287", "szlig" to "\u00DF", "tau" to "\u03C4",
        "there4" to "\u2234", "theta" to "\u03B8", "thetasym" to "\u03D1", "thinsp" to "\u2009",
        "thorn" to "\u00FE", "tilde" to "\u02DC", "times" to "\u00D7", "trade" to "\u2122",
        "uArr" to "\u21D1", "uacute" to "\u00FA", "uarr" to "\u2191", "ucirc" to "\u00FB",
        "ugrave" to "\u00F9", "uml" to "\u00A8", "upsih" to "\u03D2", "upsilon" to "\u03C5",
        "uuml" to "\u00FC", "weierp" to "\u2118", "xi" to "\u03BE", "yacute" to "\u00FD",
        "yen" to "\u00A5", "yuml" to "\u00FF", "zeta" to "\u03B6", "zwj" to "\u200D",
        "zwnj" to "\u200C"
    )

    // Character references resolve once, in a single pass: "&amp;lt;" stays "&lt;" (K-04, T-111).
    private fun decodeHtmlEntities(text: String): String = HTML_ENTITY.replace(text) { match ->
        val body = match.groupValues[1]
        if (body.startsWith("#")) {
            val hex = body.length > 1 && (body[1] == 'x' || body[1] == 'X')
            val digits = body.substring(if (hex) 2 else 1)
            val code = digits.toIntOrNull(if (hex) 16 else 10)
            if (code != null && code in 0..0x10FFFF && code !in 0xD800..0xDFFF) {
                String(Character.toChars(code))
            } else {
                match.value
            }
        } else {
            HTML_NAMED_ENTITIES[body] ?: match.value
        }
    }

    private val XML_ENTITIES = setOf("amp", "lt", "gt", "quot", "apos")

    /**
     * Replaces HTML named entities that XML does not define before parsing XHTML (EPUB).
     * CDATA stays untouched; XML's five entities and numeric references stay for the XML parser,
     * so "&amp;nbsp;" decodes once to the literal text "&nbsp;" (K-04).
     */
    internal fun replaceHtmlNamedEntitiesForXml(text: String): String {
        val out = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            if (text.regionMatches(index, "<![CDATA[", 0, 9)) {
                val end = text.indexOf("]]>", index + 9)
                if (end < 0) {
                    out.append(text, index, text.length)
                    break
                }
                out.append(text, index, end + 3)
                index = end + 3
                continue
            }
            val ch = text[index]
            if (ch == '&') {
                var end = index + 1
                while (end < text.length && end - index <= 32 && text[end].isLetterOrDigit()) end++
                if (end > index + 1 && end < text.length && text[end] == ';') {
                    val name = text.substring(index + 1, end)
                    if (name !in XML_ENTITIES) {
                        val value = if (name == "nbsp") "\u00A0" else HTML_NAMED_ENTITIES[name]
                        if (value != null) {
                            out.append(value)
                            index = end + 1
                            continue
                        }
                    }
                }
            }
            out.append(ch)
            index++
        }
        return out.toString()
    }

    // ---- DOCX and ODT -----------------------------------------------------------------------

    private fun readDocx(file: File): ImportMetadata {
        val format = "DOCX"
        return openZipOrDamaged(file, format).use { zip ->
            if (nonDirectoryEntries(zip).isEmpty()) {
                throw ImportProblemException(ImportFailure.EmptyArchive(format))
            }
            val contentTypes = findZipEntry(zip, "[Content_Types].xml") ?: damaged(format)
            parseXmlOrDamaged(readEntry(zip, contentTypes, MAX_XML_BYTES, format), format)
            val body = findZipEntry(zip, "word/document.xml") ?: damaged(format)
            ensureXmlStart(zip, body, format)
            val coreEntry = findZipEntry(zip, "docProps/core.xml")
            var title: String? = null
            var author: String? = null
            if (coreEntry != null && !coreEntry.isDirectory) {
                val core = parseXmlOrDamaged(readEntry(zip, coreEntry, MAX_XML_BYTES, format), format)
                title = core.firstText("title")
                author = core.firstText("creator")
            }
            ImportMetadata(title = title, author = author)
        }
    }

    private fun readOdt(file: File): ImportMetadata {
        val format = "ODT"
        return openZipOrDamaged(file, format).use { zip ->
            if (nonDirectoryEntries(zip).isEmpty()) {
                throw ImportProblemException(ImportFailure.EmptyArchive(format))
            }
            val mimeEntry = findZipEntry(zip, "mimetype") ?: damaged(format)
            val mime = String(readEntry(zip, mimeEntry, 1024, format), Charsets.US_ASCII).trim()
            if (mime != "application/vnd.oasis.opendocument.text") damaged(format)
            val contentEntry = findZipEntry(zip, "content.xml") ?: damaged(format)
            ensureXmlStart(zip, contentEntry, format)
            val metaEntry = findZipEntry(zip, "meta.xml")
            var title: String? = null
            var author: String? = null
            if (metaEntry != null && !metaEntry.isDirectory) {
                val meta = parseXmlOrDamaged(readEntry(zip, metaEntry, MAX_XML_BYTES, format), format)
                title = meta.firstText("title")
                author = meta.firstText("creator") ?: meta.firstText("initial-creator")
            }
            ImportMetadata(title = title, author = author)
        }
    }

    // ---- PDF --------------------------------------------------------------------------------

    private fun readPdf(file: File): ImportMetadata {
        val sample = readSample(file, 1024)
        if (!String(sample, Charsets.ISO_8859_1).contains("%PDF-")) damaged("PDF")
        return ImportMetadata()
    }
}
