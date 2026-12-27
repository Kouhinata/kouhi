package io.github.kouhinata.kouhi.core.documents.epub

import io.github.kouhinata.kouhi.core.documents.importing.FormatInspector
import io.github.kouhinata.kouhi.core.documents.importing.SafeXml
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.importing.attributeByLocalName
import io.github.kouhinata.kouhi.core.documents.importing.descendantsByLocalName
import io.github.kouhinata.kouhi.core.documents.importing.firstByLocalName
import io.github.kouhinata.kouhi.core.documents.importing.localName
import io.github.kouhinata.kouhi.core.documents.importing.resolveZipPath
import io.github.kouhinata.kouhi.core.model.DocumentBlock
import io.github.kouhinata.kouhi.core.model.DocumentResource
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.LinkRole
import io.github.kouhinata.kouhi.core.model.RubySpan
import io.github.kouhinata.kouhi.core.model.TableBlock
import io.github.kouhinata.kouhi.core.model.TableCell
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import io.github.kouhinata.kouhi.core.model.TextSpan
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

internal const val EPUB_FORMAT = "EPUB"

internal fun epubDamaged(detail: String): Nothing =
    throw DocumentProblemException(DocumentFailure.Damaged(EPUB_FORMAT, detail))

internal data class EpubPendingLink(val start: Int, val end: Int, val href: String, val role: LinkRole)

internal data class EpubParsedBlock(
    val block: DocumentBlock,
    val pendingLinks: List<EpubPendingLink> = emptyList(),
)

internal data class EpubAnchor(val blockIndex: Int, val offset: Int)

internal data class EpubChapter(
    val path: String,
    val blocks: List<EpubParsedBlock>,
    val anchors: Map<String, EpubAnchor>,
    val resources: Set<String>,
)

/** Turns one EPUB content document into shared blocks while keeping every text character (K-04, T-203). */
internal fun parseEpubXhtml(
    bytes: ByteArray,
    path: String,
    mediaTypes: Map<String, String?>,
    resourceExists: (String) -> Boolean = { true },
): EpubChapter {
    val document = parseEpubXml(bytes, path)
    val root = document.documentElement ?: epubDamaged("$path is not valid XHTML")
    val rootName = root.localName().lowercase(Locale.ROOT)
    if (rootName != "html" && rootName != "body" && rootName != "svg") {
        epubDamaged("$path is not an XHTML document")
    }
    val body = if (rootName == "body") root else root.firstByLocalName("body") ?: root
    val walker = XhtmlWalker(path.substringBeforeLast('/', ""), mediaTypes, resourceExists)
    walker.walkContainer(body, forcedKind = null)
    return EpubChapter(path, walker.blocks, walker.anchors, walker.resources)
}

/** Parses one EPUB XML/XHTML file, decoding its declared text encoding first. */
internal fun parseEpubXml(bytes: ByteArray, path: String): Document {
    val text = decodeEpubXhtml(bytes, path)
    return try {
        SafeXml.parseText(FormatInspector.replaceHtmlNamedEntitiesForXml(text))
    } catch (_: Exception) {
        epubDamaged("$path is not valid XML")
    }
}

private val XML_DECL_ENCODING = Regex("^\\s*<\\?xml[^>]*encoding\\s*=\\s*[\"']([^\"']+)[\"']")

private fun decodeEpubXhtml(bytes: ByteArray, path: String): String {
    if (bytes.isEmpty()) epubDamaged("$path is empty")
    val first = bytes[0].toInt() and 0xFF
    val second = bytes.getOrNull(1)?.toInt()?.and(0xFF)
    val third = bytes.getOrNull(2)?.toInt()?.and(0xFF)
    val charset: Charset
    val offset: Int
    when {
        first == 0xEF && second == 0xBB && third == 0xBF -> {
            charset = Charsets.UTF_8
            offset = 3
        }
        first == 0xFF && second == 0xFE -> {
            charset = Charsets.UTF_16LE
            offset = 2
        }
        first == 0xFE && second == 0xFF -> {
            charset = Charsets.UTF_16BE
            offset = 2
        }
        else -> {
            val head = String(bytes, 0, minOf(bytes.size, 256), Charsets.ISO_8859_1)
            val declared = XML_DECL_ENCODING.find(head)?.groupValues?.get(1)?.trim()
            charset = if (declared == null) {
                Charsets.UTF_8
            } else {
                try {
                    Charset.forName(declared)
                } catch (_: Exception) {
                    epubDamaged("$path has an unknown text encoding")
                }
            }
            offset = 0
        }
    }
    val decoder = charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return try {
        decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    } catch (_: CharacterCodingException) {
        epubDamaged("$path has invalid ${charset.name()} text")
    }
}

private val IGNORED_TAGS = setOf("script", "style", "head", "title", "meta", "link", "base", "template", "noscript", "rt", "rp")

private class InlineRun(var kind: TextBlockKind) {
    val text = StringBuilder()
    val spans = ArrayList<TextSpan>()
    val rubies = ArrayList<RubySpan>()
    val links = ArrayList<EpubPendingLink>()

    fun isEmpty(): Boolean = text.isEmpty()

    fun append(value: String, style: InlineStyle) {
        if (value.isEmpty()) return
        val start = text.length
        text.append(value)
        val end = text.length
        if (style == InlineStyle()) return
        val last = spans.lastOrNull()
        if (last != null && last.end == start && last.style == style) {
            spans[spans.lastIndex] = last.copy(end = end)
        } else {
            spans += TextSpan(start, end, style)
        }
    }

    fun clear() {
        text.setLength(0)
        spans.clear()
        rubies.clear()
        links.clear()
    }
}

private val EPUB_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

/** Resolves a stored EPUB resource path, rejecting links outside the archive. */
internal fun resolveEpubPath(baseDir: String, href: String): String? {
    val raw = href.trim()
    if (raw.isEmpty() || raw.startsWith("#") || raw.startsWith("//") || EPUB_SCHEME.containsMatchIn(raw)) {
        return null
    }
    return resolveZipPath(baseDir, raw).takeIf { it.isNotEmpty() }
}

private class XhtmlWalker(
    private val baseDir: String,
    private val mediaTypes: Map<String, String?>,
    private val resourceExists: (String) -> Boolean,
) {
    val blocks = ArrayList<EpubParsedBlock>()
    val anchors = LinkedHashMap<String, EpubAnchor>()
    val resources = LinkedHashSet<String>()

    fun walkContainer(element: Element, forcedKind: TextBlockKind?) {
        recordAnchor(element, blocks.size, 0)
        val run = InlineRun(forcedKind ?: TextBlockKind.Paragraph)
        var child = element.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val value = child.nodeValue.orEmpty()
                    if (!(run.isEmpty() && value.isBlank())) run.append(value, InlineStyle())
                }
                Node.ELEMENT_NODE -> handleContainerChild(child as Element, run, forcedKind)
            }
            child = child.nextSibling
        }
        flush(run)
    }

    private fun handleContainerChild(element: Element, run: InlineRun, forcedKind: TextBlockKind?) {
        val tag = element.localName().lowercase(Locale.ROOT)
        when {
            tag in IGNORED_TAGS -> return
            tag == "p" || tag == "address" -> {
                flush(run)
                emitInlineBlock(element, forcedKind ?: TextBlockKind.Paragraph)
            }
            tag.length == 2 && tag[0] == 'h' && tag[1] in '1'..'6' -> {
                flush(run)
                emitInlineBlock(element, TextBlockKind.Heading(tag[1] - '0'))
            }
            tag == "blockquote" -> {
                flush(run)
                walkContainer(element, TextBlockKind.Quote)
            }
            tag == "ul" || tag == "ol" -> {
                flush(run)
                walkList(element, ordered = tag == "ol", level = 0)
            }
            tag == "li" -> {
                flush(run)
                walkListItem(element, ordered = false, level = 0)
            }
            tag == "pre" -> {
                flush(run)
                emitInlineBlock(element, TextBlockKind.Code)
            }
            tag == "table" -> {
                flush(run)
                emitTable(element)
            }
            tag == "img" -> {
                flush(run)
                emitImage(element)
            }
            tag == "svg" -> {
                flush(run)
                emitSvgImages(element)
            }
            tag == "hr" || tag == "audio" || tag == "video" -> flush(run)
            tag == "br" -> if (!run.isEmpty()) run.append("\n", InlineStyle())
            tag in CONTAINER_TAGS -> {
                flush(run)
                walkContainer(element, forcedKind)
            }
            else -> appendInlineElement(element, run, InlineStyle())
        }
    }

    private fun emitInlineBlock(element: Element, kind: TextBlockKind) {
        val run = InlineRun(kind)
        recordAnchor(element, blocks.size, 0)
        appendChildren(element, run, InlineStyle())
        flush(run)
    }

    private fun appendChildren(element: Element, run: InlineRun, style: InlineStyle) {
        var child = element.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> run.append(child.nodeValue.orEmpty(), style)
                Node.ELEMENT_NODE -> appendInlineElement(child as Element, run, style)
            }
            child = child.nextSibling
        }
    }

    private fun appendInlineElement(element: Element, run: InlineRun, style: InlineStyle) {
        val tag = element.localName().lowercase(Locale.ROOT)
        if (tag in IGNORED_TAGS) return
        recordAnchor(element, blocks.size, run.text.length)
        when (tag) {
            "br" -> run.append("\n", style)
            "img" -> {
                flush(run)
                emitImage(element)
            }
            "ruby" -> appendRuby(element, run, style)
            "a" -> appendLink(element, run, style)
            "b", "strong" -> appendChildren(element, run, style.copy(bold = true))
            "i", "em", "cite", "var" -> appendChildren(element, run, style.copy(italic = true))
            "u", "ins" -> appendChildren(element, run, style.copy(underline = true))
            "s", "strike", "del" -> appendChildren(element, run, style.copy(strikethrough = true))
            "sup" -> appendChildren(element, run, style.copy(superscript = true))
            "sub" -> appendChildren(element, run, style.copy(subscript = true))
            "code", "kbd", "samp", "tt" -> appendChildren(element, run, style.copy(code = true))
            else -> appendChildren(element, run, style)
        }
    }

    private fun appendLink(element: Element, run: InlineRun, style: InlineStyle) {
        val href = element.attributeByLocalName("href")?.trim().orEmpty()
        if (href.isEmpty()) {
            appendChildren(element, run, style)
            return
        }
        val role = when {
            element.attributeByLocalName("type")?.split(Regex("\\s+"))?.contains("noteref") == true ||
                element.attributeByLocalName("role") == "doc-noteref" -> LinkRole.FOOTNOTE
            element.attributeByLocalName("type")?.split(Regex("\\s+"))?.contains("backlink") == true ||
                element.attributeByLocalName("role") == "doc-backlink" -> LinkRole.FOOTNOTE_BACK
            else -> LinkRole.LINK
        }
        val start = run.text.length
        appendChildren(element, run, style)
        val end = run.text.length
        if (end > start) {
            run.links += EpubPendingLink(start, end, href, role)
        }
    }

    private fun appendRuby(element: Element, run: InlineRun, style: InlineStyle) {
        val baseStart = run.text.length
        val readings = ArrayList<String>()
        var child = element.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val value = child.nodeValue.orEmpty()
                    if (value.isNotBlank()) run.append(value, style)
                }
                Node.ELEMENT_NODE -> {
                    val el = child as Element
                    when (el.localName().lowercase(Locale.ROOT)) {
                        "rt" -> readings += el.textContent.orEmpty()
                        "rp" -> Unit
                        "rb" -> {
                            recordAnchor(el, blocks.size, run.text.length)
                            appendChildren(el, run, style)
                        }
                        else -> appendInlineElement(el, run, style)
                    }
                }
            }
            child = child.nextSibling
        }
        val baseEnd = run.text.length
        if (baseEnd > baseStart) {
            val reading = readings.joinToString("")
            if (reading.isNotEmpty()) run.rubies += RubySpan(baseStart, baseEnd, reading)
        }
    }

    private fun walkList(list: Element, ordered: Boolean, level: Int) {
        recordAnchor(list, blocks.size, 0)
        var child = list.firstChild
        while (child != null) {
            if (child.nodeType == Node.ELEMENT_NODE) {
                val el = child as Element
                if (el.localName().equals("li", ignoreCase = true)) {
                    walkListItem(el, ordered, level)
                } else if (el.localName().lowercase(Locale.ROOT) in CONTAINER_TAGS) {
                    walkList(el, ordered, level)
                }
            }
            child = child.nextSibling
        }
    }

    private fun walkListItem(item: Element, ordered: Boolean, level: Int) {
        val run = InlineRun(TextBlockKind.ListItem(ordered, level))
        recordAnchor(item, blocks.size, 0)
        var child = item.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val value = child.nodeValue.orEmpty()
                    if (!(run.isEmpty() && value.isBlank())) run.append(value, InlineStyle())
                }
                Node.ELEMENT_NODE -> {
                    val el = child as Element
                    val tag = el.localName().lowercase(Locale.ROOT)
                    when {
                        tag == "ul" || tag == "ol" -> {
                            flush(run)
                            walkList(el, ordered = tag == "ol", level = level + 1)
                        }
                        tag == "img" -> {
                            flush(run)
                            emitImage(el)
                        }
                        tag == "table" -> {
                            flush(run)
                            emitTable(el)
                        }
                        tag == "br" -> run.append("\n", InlineStyle())
                        tag in IGNORED_TAGS -> Unit
                        tag in LIST_BLOCK_TAGS -> {
                            if (!run.isEmpty()) run.append("\n", InlineStyle())
                            recordAnchor(el, blocks.size, run.text.length)
                            appendChildren(el, run, InlineStyle())
                        }
                        else -> appendInlineElement(el, run, InlineStyle())
                    }
                }
            }
            child = child.nextSibling
        }
        flush(run)
    }

    private fun emitImage(element: Element) {
        val src = (element.attributeByLocalName("src") ?: element.attributeByLocalName("href"))
            ?.trim()
            .orEmpty()
        if (src.isEmpty()) return
        val path = resolveEpubPath(baseDir, src) ?: return
        if (!resourceExists(path)) return
        val alt = element.attributeByLocalName("alt")?.takeIf { it.isNotEmpty() }
        recordAnchor(element, blocks.size, 0)
        blocks += EpubParsedBlock(
            ImageBlock(
                source = ImageSource.Resource(DocumentResource(path, mediaTypes[path])),
                altText = alt,
            ),
        )
        resources += path
    }

    private fun emitSvgImages(svg: Element) {
        for (image in svg.descendantsByLocalName("image")) {
            emitImage(image)
        }
    }

    private fun emitTable(table: Element) {
        val rows = ArrayList<List<TableCell>>()
        collectTableRows(table, rows)
        if (rows.isEmpty()) return
        val caption = table.descendantsByLocalName("caption").firstOrNull()?.let { plainText(it) }
        recordAnchor(table, blocks.size, 0)
        blocks += EpubParsedBlock(TableBlock(rows = rows, caption = caption))
    }

    private fun collectTableRows(element: Element, rows: MutableList<List<TableCell>>) {
        var child = element.firstChild
        while (child != null) {
            if (child.nodeType == Node.ELEMENT_NODE) {
                val el = child as Element
                when (el.localName().lowercase(Locale.ROOT)) {
                    "tr" -> {
                        val cells = ArrayList<TableCell>()
                        var cellNode = el.firstChild
                        while (cellNode != null) {
                            if (cellNode.nodeType == Node.ELEMENT_NODE) {
                                val cell = cellNode as Element
                                val tag = cell.localName().lowercase(Locale.ROOT)
                                if (tag == "td" || tag == "th") {
                                    cells += TableCell(
                                        text = plainText(cell),
                                        header = tag == "th",
                                        colSpan = cell.attributeByLocalName("colspan")?.trim()?.toIntOrNull()
                                            ?.coerceAtLeast(1) ?: 1,
                                        rowSpan = cell.attributeByLocalName("rowspan")?.trim()?.toIntOrNull()
                                            ?.coerceAtLeast(1) ?: 1,
                                    )
                                }
                            }
                            cellNode = cellNode.nextSibling
                        }
                        if (cells.isNotEmpty()) rows += cells
                    }
                    "thead", "tbody", "tfoot" -> collectTableRows(el, rows)
                }
            }
            child = child.nextSibling
        }
    }

    private fun plainText(element: Element): String {
        val out = StringBuilder()
        fun append(node: Node) {
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> out.append(node.nodeValue.orEmpty())
                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    when (val tag = el.localName().lowercase(Locale.ROOT)) {
                        "br" -> out.append('\n')
                        "script", "style", "rt", "rp", "img" -> Unit
                        else -> {
                            var child = el.firstChild
                            while (child != null) {
                                append(child)
                                child = child.nextSibling
                            }
                        }
                    }
                }
            }
        }
        var child = element.firstChild
        while (child != null) {
            append(child)
            child = child.nextSibling
        }
        return out.toString()
    }

    private fun flush(run: InlineRun) {
        if (run.text.isEmpty()) {
            run.clear()
            return
        }
        val block = TextBlock(
            text = run.text.toString(),
            kind = run.kind,
            spans = run.spans.toList(),
            links = emptyList(),
            ruby = run.rubies.toList(),
        )
        blocks += EpubParsedBlock(block, run.links.toList())
        run.clear()
    }

    private fun recordAnchor(element: Element, blockIndex: Int, offset: Int) {
        val id = element.attributeByLocalName("id")?.trim()
        if (!id.isNullOrEmpty()) anchors.putIfAbsent(id, EpubAnchor(blockIndex, offset))
        if (element.localName().equals("a", ignoreCase = true)) {
            val name = element.attributeByLocalName("name")?.trim()
            if (!name.isNullOrEmpty()) anchors.putIfAbsent(name, EpubAnchor(blockIndex, offset))
        }
    }

    private companion object {
        val CONTAINER_TAGS = setOf(
            "html", "body", "div", "section", "article", "main", "header", "footer", "aside",
            "nav", "hgroup", "details", "summary", "center", "figure", "figcaption", "dl", "dt", "dd",
            "fieldset", "form", "legend",
        )
        val LIST_BLOCK_TAGS = setOf("p", "div", "section", "article", "blockquote", "pre", "figure", "figcaption")
    }
}
