package io.github.kouhinata.kouhi.core.documents.html

import io.github.kouhinata.kouhi.core.documents.epub.XhtmlAnchor
import io.github.kouhinata.kouhi.core.documents.epub.XhtmlChapter
import io.github.kouhinata.kouhi.core.documents.epub.XhtmlPendingLink
import io.github.kouhinata.kouhi.core.documents.epub.parseXhtmlDocument
import io.github.kouhinata.kouhi.core.documents.importing.SafeXml
import io.github.kouhinata.kouhi.core.documents.importing.decodePercent
import io.github.kouhinata.kouhi.core.documents.importing.unwrapLines
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.txt.TxtEncoding
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentContent
import io.github.kouhinata.kouhi.core.model.DocumentMetadata
import io.github.kouhinata.kouhi.core.model.DocumentResource
import io.github.kouhinata.kouhi.core.model.LinkTarget
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextLink
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.util.Locale
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import org.jsoup.nodes.TextNode

internal const val HTML_FORMAT = "HTML"
internal const val MHTML_FORMAT = "MHTML"
internal const val HTML_MAX_BYTES: Long = 32L * 1024 * 1024

internal fun htmlDamaged(format: String, detail: String): Nothing =
    throw DocumentProblemException(DocumentFailure.Damaged(format, detail))

/** Rejects binary files named as HTML or MHTML; UTF-16 text keeps its NUL bytes. */
internal fun ensureHtmlText(bytes: ByteArray, format: String) {
    if (bytes.isEmpty()) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
    val first = bytes[0].toInt() and 0xFF
    val second = bytes.getOrNull(1)?.toInt()?.and(0xFF)
    val third = bytes.getOrNull(2)?.toInt()?.and(0xFF)
    val utf16 = (first == 0xFF && second == 0xFE) || (first == 0xFE && second == 0xFF)
    if (!utf16 && bytes.any { it == 0.toByte() }) {
        throw DocumentProblemException(DocumentFailure.NotText(format))
    }
    val bomOnly = (first == 0xEF && second == 0xBB && third == 0xBF && bytes.size == 3) ||
        (utf16 && bytes.size == 2)
    if (bomOnly) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
}

/** Parses HTML with jsoup, letting its BOM and meta charset detection pick the text encoding. */
internal fun parseJsoupHtml(bytes: ByteArray, format: String, charsetName: String?): org.jsoup.nodes.Document {
    val charset = charsetName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
        try {
            Charset.forName(name).name()
        } catch (_: Exception) {
            null
        }
    }
    return try {
        when {
            charset != null -> Jsoup.parse(ByteArrayInputStream(bytes), charset, "")
            hasHtmlCharsetDeclaration(bytes) -> Jsoup.parse(ByteArrayInputStream(bytes), null, "")
            else -> {
                val detected = TxtEncoding.detectCharset(maskHtmlTags(bytes), format)
                Jsoup.parse(decodeHtmlBytes(bytes, detected), "")
            }
        }
    } catch (error: DocumentProblemException) {
        throw error
    } catch (_: Exception) {
        htmlDamaged(format, "the file cannot be read")
    }
}

private val META_TAG = Regex("(?i)<meta\\b[^>]*>")
private val CHARSET_PARAMETER = Regex("(?i)\\bcharset\\s*=")

/** True when the first bytes carry a meta charset declaration; jsoup itself detects meta encodings. */
private fun hasHtmlCharsetDeclaration(bytes: ByteArray): Boolean {
    val prefix = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
    return META_TAG.findAll(prefix).any { CHARSET_PARAMETER.containsMatchIn(it.value) }
}

/** Replaces tag bytes with spaces so encoding detection scores only the page's text, not markup punctuation. */
private fun maskHtmlTags(bytes: ByteArray): ByteArray {
    val masked = bytes.copyOf()
    var inTag = false
    for (index in masked.indices) {
        val value = masked[index].toInt() and 0xFF
        if (inTag) {
            masked[index] = ' '.code.toByte()
            if (value == '>'.code) inTag = false
        } else if (value == '<'.code && index + 1 < masked.size && isTagStart(masked[index + 1].toInt() and 0xFF)) {
            masked[index] = ' '.code.toByte()
            inTag = true
        }
    }
    return masked
}

private fun isTagStart(value: Int): Boolean =
    value == '/'.code || value == '!'.code || value == '?'.code ||
        value in 'A'.code..'Z'.code || value in 'a'.code..'z'.code

private fun decodeHtmlBytes(bytes: ByteArray, charset: Charset): String {
    val skip = when {
        charset == Charsets.UTF_8 && startsWith(bytes, 0xEF, 0xBB, 0xBF) -> 3
        charset == Charsets.UTF_16LE && startsWith(bytes, 0xFF, 0xFE) -> 2
        charset == Charsets.UTF_16BE && startsWith(bytes, 0xFE, 0xFF) -> 2
        else -> 0
    }
    return String(bytes, skip, bytes.size - skip, charset)
}

private fun startsWith(bytes: ByteArray, vararg prefix: Int): Boolean {
    if (bytes.size < prefix.size) return false
    return prefix.indices.all { (bytes[it].toInt() and 0xFF) == prefix[it] }
}

/** Reads the page metadata from a parsed HTML tree; every field stays null when absent. */
internal fun htmlMetadata(source: org.jsoup.nodes.Document): DocumentMetadata {
    val title = unwrapLines(source.title())
    val author = source.select("meta").firstNotNullOfOrNull { meta ->
        if (meta.attr("name").equals("author", ignoreCase = true)) {
            unwrapLines(meta.attr("content"))
        } else {
            null
        }
    }
    val language = source.selectFirst("html")?.attr("lang")?.trim()?.takeIf { it.isNotEmpty() }
    return DocumentMetadata(title = title, author = author, language = language)
}

private val DROPPED_HTML_TAGS = setOf("script", "style", "noscript", "template", "iframe")
private val KEPT_HTML_ATTRIBUTES = setOf(
    "id", "name", "href", "xlink:href", "src", "alt", "type", "role", "colspan", "rowspan",
)

/**
 * Turns a jsoup HTML tree into the shared blocks through the XHTML walker (T-206).
 * Scripts, styles, comments and unsafe attribute names are removed before serializing XML.
 */
internal fun parseHtmlBlocks(
    source: org.jsoup.nodes.Document,
    format: String,
    path: String,
    resolveImage: (String) -> DocumentResource?,
): XhtmlChapter {
    val body = source.body()
    cleanHtmlNode(body)
    val settings = source.outputSettings()
    settings.prettyPrint(false)
    settings.syntax(org.jsoup.nodes.Document.OutputSettings.Syntax.xml)
    settings.escapeMode(Entities.EscapeMode.xhtml)
    settings.charset(Charsets.UTF_8)
    val xml = "<html>" + body.outerHtml() + "</html>"
    val dom = try {
        SafeXml.parseHtmlText(xml)
    } catch (_: Exception) {
        htmlDamaged(format, "the document cannot be read")
    }
    return parseXhtmlDocument(dom, path, format, resolveImage)
}

private fun cleanHtmlNode(root: Element) {
    val stack = ArrayDeque<Element>()
    stack.addLast(root)
    while (stack.isNotEmpty()) {
        val element = stack.removeLast()
        for (child in element.childNodes().toList()) {
            when (child) {
                is TextNode -> Unit
                is Element -> {
                    val tag = child.tagName().lowercase(Locale.ROOT)
                    if (tag in DROPPED_HTML_TAGS || isHiddenHtmlElement(child, tag)) {
                        child.remove()
                    } else {
                        stripUnneededAttributes(child)
                        stack.addLast(child)
                    }
                }
                else -> child.remove()
            }
        }
    }
}

/** Hidden elements are not rendered and their text must not leak into the reading text. */
private fun isHiddenHtmlElement(element: Element, tag: String): Boolean {
    if (element.hasAttr("hidden")) return true
    if (tag == "input" && element.attr("type").trim().equals("hidden", ignoreCase = true)) return true
    val style = element.attr("style")
    if (style.isEmpty()) return false
    for (declaration in style.split(';')) {
        val colon = declaration.indexOf(':')
        if (colon < 0) continue
        val property = declaration.substring(0, colon).trim().lowercase(Locale.ROOT)
        val value = declaration.substring(colon + 1)
            .replace("!important", "", ignoreCase = true)
            .trim()
            .lowercase(Locale.ROOT)
        if (property == "display" && value == "none") return true
        if (property == "visibility" && (value == "hidden" || value == "collapse")) return true
    }
    return false
}

private fun stripUnneededAttributes(element: Element) {
    for (key in element.attributes().asList().map { it.key }) {
        if (key.lowercase(Locale.ROOT) !in KEPT_HTML_ATTRIBUTES) element.removeAttr(key)
    }
}

private val LINK_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
private val EXTERNAL_LINK_SCHEMES = setOf("http", "https", "mailto")

/** Resolves the stored pending links of one HTML page into reader links. */
internal fun buildHtmlDocument(
    metadata: DocumentMetadata,
    chapter: XhtmlChapter,
    content: DocumentContent,
    path: String,
): Document {
    val rawBlocks = chapter.blocks.map { it.block }
    val skeleton = Document(metadata = metadata, blocks = rawBlocks, content = content)
    val blocks = rawBlocks.mapIndexed { index, block ->
        val pending = chapter.blocks[index].pendingLinks
        if (pending.isEmpty() || block !is TextBlock) return@mapIndexed block
        val links = pending.mapNotNull { link -> htmlLink(link, chapter.anchors, skeleton, path) }
        block.copy(links = links)
    }
    return Document(metadata = metadata, blocks = blocks, content = content)
}

private fun htmlLink(
    link: XhtmlPendingLink,
    anchors: Map<String, XhtmlAnchor>,
    document: Document,
    path: String,
): TextLink? {
    val raw = link.href.trim()
    if (raw.isEmpty()) return null
    val target = when {
        raw.startsWith("//") -> null
        LINK_SCHEME.containsMatchIn(raw) -> {
            val scheme = raw.substringBefore(':').lowercase(Locale.ROOT)
            if (scheme in EXTERNAL_LINK_SCHEMES) LinkTarget.Url(raw) else null
        }
        else -> internalHtmlTarget(raw, anchors, document, path)
    } ?: return null
    return TextLink(link.start, link.end, target, link.role)
}

private fun internalHtmlTarget(
    raw: String,
    anchors: Map<String, XhtmlAnchor>,
    document: Document,
    path: String,
): LinkTarget.Position? {
    val hash = raw.indexOf('#')
    val before = if (hash >= 0) raw.substring(0, hash) else raw
    val fragment = if (hash >= 0) decodePercent(raw.substring(hash + 1)) else ""
    val ownPath = path.substringAfterLast('/')
    val sameDocument = before.isEmpty() || before.equals(path, ignoreCase = true) ||
        before.substringAfterLast('/').equals(ownPath, ignoreCase = true)
    if (!sameDocument) return null
    val position = if (fragment.isEmpty()) {
        document.position(0, 0)
    } else {
        val anchor = anchors[fragment] ?: return null
        document.position(anchor.blockIndex, anchor.offset)
    }
    return LinkTarget.Position(position)
}
