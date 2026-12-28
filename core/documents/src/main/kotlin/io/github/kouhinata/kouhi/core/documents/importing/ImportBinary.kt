package io.github.kouhinata.kouhi.core.documents.importing

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.io.StringReader
import java.nio.charset.Charset
import java.util.Base64
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException

internal const val MAX_XML_BYTES = 4 * 1024 * 1024
internal const val MAX_COVER_BYTES = 12 * 1024 * 1024
internal const val MAX_FB2_BYTES = 32 * 1024 * 1024

internal fun damaged(format: String): Nothing =
    throw ImportProblemException(ImportFailure.Damaged(format))

internal fun drm(format: String): Nothing =
    throw ImportProblemException(ImportFailure.DrmProtected(format))

internal fun tooLarge(format: String): Nothing =
    throw ImportProblemException(ImportFailure.TooLarge(format))

internal fun InputStream.readBounded(limit: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (out.size() + count > limit) return null
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}

internal fun InputStream.readUpTo(max: Int): ByteArray {
    val out = ByteArrayOutputStream(minOf(max, 16 * 1024))
    val buffer = ByteArray(minOf(8 * 1024, max))
    var remaining = max
    while (remaining > 0) {
        val count = read(buffer, 0, minOf(buffer.size, remaining))
        if (count < 0) break
        out.write(buffer, 0, count)
        remaining -= count
    }
    return out.toByteArray()
}

internal fun RandomAccessFile.readFullyAt(offset: Long, length: Int): ByteArray {
    val bytes = ByteArray(length)
    seek(offset)
    readFully(bytes)
    return bytes
}

internal fun unsignedShort(bytes: ByteArray, offset: Int): Int =
    ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

internal fun unsignedInt(bytes: ByteArray, offset: Int): Long =
    ((bytes[offset].toLong() and 0xFF) shl 24) or
        ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
        ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
        (bytes[offset + 3].toLong() and 0xFF)

internal fun ascii(bytes: ByteArray, offset: Int, length: Int): String =
    String(bytes, offset, length, Charsets.ISO_8859_1)

internal fun decodeBase64(text: String): ByteArray? = try {
    Base64.getMimeDecoder().decode(text)
} catch (_: IllegalArgumentException) {
    null
}

private val QUOTED_PRINTABLE_SOFT_BREAK = Regex("=\r?\n")

/** Decodes MIME quoted-printable text into the bytes it represents. */
internal fun decodeQuotedPrintable(text: String): ByteArray {
    val joined = QUOTED_PRINTABLE_SOFT_BREAK.replace(text, "")
    val out = ByteArrayOutputStream(joined.length)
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

/** Joins wrapped lines and trims the ends; spacing inside a line stays as written (K-04). */
internal fun unwrapLines(text: String?): String? =
    text?.replace(Regex("[ \\t]*[\\r\\n]+[ \\t]*"), " ")?.trim()?.takeIf { it.isNotEmpty() }

/** Identifies the image container from its first bytes; SVG and unknown data return null. */
fun sniffImage(bytes: ByteArray): String? {
    if (bytes.size < 4) return null
    if (bytes.size >= 8 &&
        bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() &&
        bytes[4] == 0x0D.toByte() && bytes[5] == 0x0A.toByte() &&
        bytes[6] == 0x1A.toByte() && bytes[7] == 0x0A.toByte()
    ) {
        return "png"
    }
    if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) return "jpg"
    if (bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() &&
        bytes[3] == '8'.code.toByte() && bytes.size >= 6
    ) {
        return "gif"
    }
    if (bytes.size >= 12 &&
        ascii(bytes, 0, 4) == "RIFF" && ascii(bytes, 8, 4) == "WEBP"
    ) {
        return "webp"
    }
    if (bytes[0] == 'B'.code.toByte() && bytes[1] == 'M'.code.toByte()) return "bmp"
    return null
}

internal object SafeXml {
    /**
     * Parses container metadata without loading external entities or DTDs.
     * A malformed document throws; callers turn that into a damaged-file failure.
     */
    fun parse(bytes: ByteArray): Document = parse(InputSource(bytes.inputStream()))

    fun parse(file: File): Document = file.inputStream().buffered().use { parse(InputSource(it)) }

    /** Parses already-decoded XML text with the same entity and DTD guards. */
    fun parseText(text: String): Document = parse(InputSource(StringReader(text)))

    /**
     * Parses XML generated from real-world HTML without namespace checking, so harmless legacy
     * prefixes such as `o:p` or `v:shape` do not reject the document (T-206).
     */
    fun parseHtmlText(text: String): Document = parse(InputSource(StringReader(text)), namespaceAware = false)

    private fun parse(input: InputSource, namespaceAware: Boolean = true): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = namespaceAware
        factory.isExpandEntityReferences = false
        feature(factory, "http://xml.org/sax/features/external-general-entities", false)
        feature(factory, "http://xml.org/sax/features/external-parameter-entities", false)
        feature(factory, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        try {
            factory.isXIncludeAware = false
        } catch (_: UnsupportedOperationException) {
        } catch (_: IllegalArgumentException) {
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        builder.setErrorHandler(object : ErrorHandler {
            override fun warning(exception: SAXParseException) = Unit
            override fun error(exception: SAXParseException) = throw exception
            override fun fatalError(exception: SAXParseException) = throw exception
        })
        return builder.parse(input)
    }

    private fun feature(factory: DocumentBuilderFactory, name: String, value: Boolean) {
        try {
            factory.setFeature(name, value)
        } catch (_: Exception) {
            // The platform parser may not know a feature; the entity resolver still blocks reads.
        }
    }
}

internal fun Element.localName(): String = localName ?: nodeName.substringAfter(':')

internal fun Element.descendantsByLocalName(name: String): List<Element> {
    val found = ArrayList<Element>()
    val stack = ArrayDeque<Element>()
    stack.addLast(this)
    while (stack.isNotEmpty()) {
        val element = stack.removeLast()
        if (element !== this && element.localName() == name) found += element
        var child = element.lastChild
        while (child != null) {
            if (child is Element) stack.addLast(child)
            child = child.previousSibling
        }
    }
    return found
}

internal fun Document.elementsByLocalName(name: String): List<Element> =
    documentElement.descendantsByLocalName(name)

internal fun Element.firstByLocalName(name: String): Element? =
    descendantsByLocalName(name).firstOrNull()

internal fun Element.textOfFirst(name: String): String? =
    firstByLocalName(name)?.textContent?.trim()?.takeIf { it.isNotEmpty() }

internal fun Element.attributeByLocalName(name: String): String? {
    val attrs = attributes ?: return null
    for (index in 0 until attrs.length) {
        val attribute = attrs.item(index)
        val local = attribute.localName ?: attribute.nodeName.substringAfter(':')
        if (local == name) return attribute.nodeValue
    }
    return null
}

internal fun String.extensionLower(): String = substringAfterLast('.', "").lowercase(Locale.ROOT)

internal val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

fun naturalCompare(left: String, right: String): Int {
    var i = 0
    var j = 0
    while (i < left.length && j < right.length) {
        val a = left[i]
        val b = right[j]
        if (a.isDigit() && b.isDigit()) {
            var ai = i
            var bj = j
            while (ai < left.length && left[ai].isDigit()) ai++
            while (bj < right.length && right[bj].isDigit()) bj++
            val aNumber = left.substring(i, ai).trimStart('0')
            val bNumber = right.substring(j, bj).trimStart('0')
            if (aNumber.length != bNumber.length) return aNumber.length - bNumber.length
            val compared = aNumber.compareTo(bNumber)
            if (compared != 0) return compared
            val lengthCompared = (ai - i).compareTo(bj - j)
            if (lengthCompared != 0) return lengthCompared
            i = ai
            j = bj
        } else {
            if (a != b) return a.lowercaseChar().compareTo(b.lowercaseChar())
            i++
            j++
        }
    }
    return (left.length - i) - (right.length - j)
}

internal fun decodePercent(value: String): String {
    val bytes = value.toByteArray(Charsets.UTF_8)
    val out = ByteArrayOutputStream(bytes.size)
    var index = 0
    while (index < bytes.size) {
        val byte = bytes[index]
        if (byte == '%'.code.toByte() && index + 2 < bytes.size) {
            val hi = Character.digit(bytes[index + 1].toInt().toChar(), 16)
            val lo = Character.digit(bytes[index + 2].toInt().toChar(), 16)
            if (hi >= 0 && lo >= 0) {
                out.write((hi shl 4) or lo)
                index += 3
                continue
            }
        }
        out.write(byte.toInt())
        index++
    }
    return String(out.toByteArray(), Charsets.UTF_8)
}

internal fun normalizeZipPath(raw: String): String {
    val parts = raw.replace('\\', '/').split('/')
    val result = ArrayDeque<String>()
    for (part in parts) {
        when (part) {
            "", "." -> Unit
            ".." -> if (result.isNotEmpty()) {
                result.removeAt(result.lastIndex)
            }
            else -> result.addLast(part)
        }
    }
    return result.joinToString("/")
}

internal fun resolveZipPath(baseDir: String, href: String): String {
    val clean = decodePercent(href.substringBefore('#').substringBefore('?')).replace('\\', '/')
    val joined = if (clean.startsWith("/")) clean else if (baseDir.isEmpty()) clean else "$baseDir/$clean"
    return normalizeZipPath(joined)
}

internal fun findZipEntry(zip: ZipFile, path: String): ZipEntry? {
    val normalized = normalizeZipPath(path)
    zip.getEntry(normalized)?.let { return it }
    val decoded = decodePercent(normalized)
    if (decoded != normalized) zip.getEntry(decoded)?.let { return it }
    val lower = decoded.lowercase(Locale.ROOT)
    zip.entries().asSequence().forEach { entry ->
        val name = normalizeZipPath(entry.name).lowercase(Locale.ROOT)
        if (name == lower || decodePercent(name).lowercase(Locale.ROOT) == lower) return entry
    }
    return null
}

/** Null when the entry grows past [limit]; required metadata turns that into TooLarge. */
internal fun readZipEntry(zip: ZipFile, entry: ZipEntry, limit: Int): ByteArray? {
    if (entry.size > limit) return null
    return try {
        zip.getInputStream(entry).use { it.readBounded(limit) }
    } catch (_: IOException) {
        null
    }
}

/**
 * Opens a zip, retrying legacy character sets when a CEN entry name is not valid UTF-8
 * (T-111 F-02). The first attempt is the platform default; fallbacks cover common
 * non-UTF-8 names from Windows and East Asian archive tools.
 *
 * Every entry name is decoded before a charset is accepted: Android's zip reader decodes
 * names lazily, so an invalid UTF-8 name only fails when the entries are iterated.
 */
internal fun openZipOrDamaged(file: File, format: String): ZipFile {
    for (charset in ZIP_CHARSETS) {
        val zip = try {
            if (charset == null) ZipFile(file) else ZipFile(file, charset)
        } catch (_: IOException) {
            continue
        } catch (_: IllegalArgumentException) {
            continue
        }
        try {
            val entries = zip.entries()
            while (entries.hasMoreElements()) entries.nextElement()
            return zip
        } catch (_: IOException) {
            zip.closeQuietly()
        } catch (_: IllegalArgumentException) {
            zip.closeQuietly()
        }
    }
    damaged(format)
}

private fun ZipFile.closeQuietly() {
    try {
        close()
    } catch (_: IOException) {
    }
}

private val ZIP_CHARSETS: List<Charset?> = buildList {
    add(null)
    for (name in listOf("Shift_JIS", "GB18030", "Big5", "EUC-KR", "windows-1252")) {
        try {
            add(Charset.forName(name))
        } catch (_: Exception) {
        }
    }
}

internal fun parseXmlOrDamaged(bytes: ByteArray, format: String): Document = try {
    SafeXml.parse(bytes)
} catch (_: Exception) {
    damaged(format)
}
