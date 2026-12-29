package io.github.kouhinata.kouhi.core.documents.epub

import io.github.kouhinata.kouhi.core.documents.importing.FormatInspector
import io.github.kouhinata.kouhi.core.documents.importing.SafeXml
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.text.HARD_BREAK
import io.github.kouhinata.kouhi.core.documents.text.PRESERVE_END
import io.github.kouhinata.kouhi.core.documents.text.PRESERVE_START
import io.github.kouhinata.kouhi.core.documents.text.collapseWhitespace
import io.github.kouhinata.kouhi.core.documents.text.isCollapsibleWhitespace
import io.github.kouhinata.kouhi.core.documents.text.mapCollapsedSpan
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

internal data class XhtmlPendingLink(val start: Int, val end: Int, val href: String, val role: LinkRole)

internal data class XhtmlParsedBlock(
    val block: DocumentBlock,
    val pendingLinks: List<XhtmlPendingLink> = emptyList(),
)

internal data class XhtmlAnchor(val blockIndex: Int, val offset: Int)

internal data class XhtmlChapter(
    val path: String,
    val blocks: List<XhtmlParsedBlock>,
    val anchors: Map<String, XhtmlAnchor>,
)

/** Turns one EPUB content document into shared blocks while keeping every text character (K-04, T-203). */
internal fun parseEpubXhtml(
    bytes: ByteArray,
    path: String,
    mediaTypes: Map<String, String?>,
): XhtmlChapter {
    val baseDir = path.substringBeforeLast('/', "")
    return parseXhtmlDocument(parseEpubXml(bytes, path), path, EPUB_FORMAT) { src ->
        resolveEpubPath(baseDir, src)?.let { resolved -> DocumentResource(resolved, mediaTypes[resolved]) }
    }
}

/** Turns a parsed XHTML document into shared blocks, also used by HTML and MHTML (T-206). */
internal fun parseXhtmlDocument(
    document: Document,
    path: String,
    format: String,
    resolveImage: (String) -> DocumentResource?,
): XhtmlChapter {
    val root = document.documentElement
        ?: throw DocumentProblemException(DocumentFailure.Damaged(format, "$path is not valid XHTML"))
    val rootName = root.localName().lowercase(Locale.ROOT)
    if (rootName != "html" && rootName != "body" && rootName != "svg") {
        throw DocumentProblemException(DocumentFailure.Damaged(format, "$path is not an XHTML document"))
    }
    val body = if (rootName == "body") root else root.firstByLocalName("body") ?: root
    val walker = XhtmlWalker(resolveImage)
    if (body.localName().equals("svg", ignoreCase = true)) {
        walker.emitSvgImages(body)
    } else {
        walker.walkContainer(body, forcedKind = null)
    }
    return XhtmlChapter(path, walker.blocks, walker.anchors)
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
    val links = ArrayList<XhtmlPendingLink>()
    val anchors = ArrayList<Pair<String, Int>>()
    var pendingBlockBoundary = false

    fun isEmpty(): Boolean = text.isEmpty()

    fun hasVisibleContent(): Boolean = text.any { ch ->
        !isCollapsibleWhitespace(ch) && ch != HARD_BREAK && ch != PRESERVE_START && ch != PRESERVE_END
    }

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
        anchors.clear()
        pendingBlockBoundary = false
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
    private val resolveImage: (String) -> DocumentResource?,
) {
    val blocks = ArrayList<XhtmlParsedBlock>()
    val anchors = LinkedHashMap<String, XhtmlAnchor>()

    fun walkContainer(element: Element, forcedKind: TextBlockKind?) {
        recordAnchor(element, blocks.size, 0)
        val run = InlineRun(forcedKind ?: TextBlockKind.Paragraph)
        var child = element.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val value = child.nodeValue.orEmpty()
                    if (!(run.isEmpty() && value.isBlank())) appendRunText(run, value, InlineStyle())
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
                emitInlineBlock(element, TextBlockKind.Code, preserveWhitespace = true)
            }
            tag == "table" -> {
                flush(run)
                emitTable(element)
            }
            tag == "img" -> {
                val src = imageSource(element)
                val resource = if (src.isEmpty()) null else resolveImage(src)
                if (resource != null) {
                    flush(run)
                    emitImageBlock(element, resource, imageAlt(element))
                } else {
                    val alt = imageAlt(element)
                    if (!alt.isNullOrEmpty()) appendRunText(run, alt, InlineStyle())
                }
            }
            tag == "svg" -> {
                flush(run)
                emitSvgImages(element)
            }
            tag == "hr" || tag == "audio" || tag == "video" -> flush(run)
            tag == "br" -> if (!run.isEmpty()) run.append(HARD_BREAK.toString(), InlineStyle())
            tag in CONTAINER_TAGS -> {
                flush(run)
                walkContainer(element, forcedKind)
            }
            else -> appendInlineElement(element, run, InlineStyle())
        }
    }

    private fun emitInlineBlock(element: Element, kind: TextBlockKind, preserveWhitespace: Boolean = false) {
        val run = InlineRun(kind)
        recordAnchor(element, blocks.size, 0)
        if (preserveWhitespace) run.text.append(PRESERVE_START)
        appendChildren(element, run, InlineStyle())
        if (preserveWhitespace) run.text.append(PRESERVE_END)
        flush(run)
    }

    private fun appendChildren(element: Element, run: InlineRun, style: InlineStyle) {
        var child = element.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val value = child.nodeValue.orEmpty()
                    appendRunText(run, value, style)
                }
                Node.ELEMENT_NODE -> appendInlineElement(child as Element, run, style)
            }
            child = child.nextSibling
        }
    }

    private fun appendInlineElement(element: Element, run: InlineRun, style: InlineStyle) {
        val tag = element.localName().lowercase(Locale.ROOT)
        if (tag in IGNORED_TAGS) return
        // Prefixed unknown tags such as Word's <o:p> stay inline, like a browser does.
        val blockTag = !element.nodeName.contains(':') && tag in BLOCK_TAGS
        recordRunAnchor(element, run)
        when {
            tag == "br" -> run.append(HARD_BREAK.toString(), style)
            tag == "img" -> {
                val src = imageSource(element)
                val resource = if (src.isEmpty()) null else resolveImage(src)
                if (resource != null) {
                    flush(run)
                    emitImageBlock(element, resource, imageAlt(element))
                } else {
                    val alt = imageAlt(element)
                    if (!alt.isNullOrEmpty()) appendRunText(run, alt, style)
                }
            }
            tag == "svg" -> if (hasSvgImage(element)) {
                flush(run)
                emitSvgImages(element)
            } else {
                appendChildren(element, run, style)
            }
            tag == "ruby" -> appendRuby(element, run, style)
            tag == "a" -> appendLink(element, run, style)
            tag == "pre" && !element.nodeName.contains(':') -> {
                startBlock(run, style)
                run.text.append(PRESERVE_START)
                appendChildren(element, run, style)
                run.text.append(PRESERVE_END)
                endBlock(run)
            }
            blockTag -> {
                startBlock(run, style)
                appendChildren(element, run, style)
                endBlock(run)
            }
            else -> {
                val nextStyle = inlineStyleFor(tag, style)
                appendChildren(element, run, nextStyle)
            }
        }
    }

    private fun inlineStyleFor(tag: String, style: InlineStyle): InlineStyle = when (tag) {
        "b", "strong" -> style.copy(bold = true)
        "i", "em", "cite", "var" -> style.copy(italic = true)
        "u", "ins" -> style.copy(underline = true)
        "s", "strike", "del" -> style.copy(strikethrough = true)
        "sup" -> style.copy(superscript = true)
        "sub" -> style.copy(subscript = true)
        "code", "kbd", "samp", "tt" -> style.copy(code = true)
        else -> style
    }

    private fun appendLink(
        element: Element,
        run: InlineRun,
        style: InlineStyle,
        appendKids: (Element, InlineRun, InlineStyle) -> Unit = { el, target, nextStyle ->
            appendChildren(el, target, nextStyle)
        },
    ) {
        val href = element.attributeByLocalName("href")?.trim().orEmpty()
        if (href.isEmpty()) {
            appendKids(element, run, style)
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
        appendKids(element, run, style)
        val end = run.text.length
        if (end > start) {
            run.links += XhtmlPendingLink(start, end, href, role)
        }
    }

    private fun appendRuby(element: Element, run: InlineRun, style: InlineStyle) {
        if (run.pendingBlockBoundary && hasRubyBaseContent(element)) startBlock(run, style)
        val baseStart = run.text.length
        val readings = ArrayList<String>()
        var child = element.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val value = child.nodeValue.orEmpty()
                    if (value.isNotBlank()) appendRunText(run, value, style)
                }
                Node.ELEMENT_NODE -> {
                    val el = child as Element
                    when (el.localName().lowercase(Locale.ROOT)) {
                        "rt" -> readings += el.textContent.orEmpty()
                        "rp" -> Unit
                        "rb" -> {
                            recordRunAnchor(el, run)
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
            val reading = collapseWhitespace(readings.joinToString("")).text
            if (reading.isNotEmpty()) run.rubies += RubySpan(baseStart, baseEnd, reading)
        }
    }

    private fun hasRubyBaseContent(element: Element): Boolean {
        var child = element.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    if (child.nodeValue.orEmpty().any { !isCollapsibleWhitespace(it) }) return true
                }
                Node.ELEMENT_NODE -> {
                    val el = child as Element
                    val tag = el.localName().lowercase(Locale.ROOT)
                    if (tag != "rt" && tag != "rp" && hasRubyBaseContent(el)) return true
                }
            }
            child = child.nextSibling
        }
        return false
    }

    private fun walkList(list: Element, ordered: Boolean, level: Int) {
        recordAnchor(list, blocks.size, 0)
        val loose = InlineRun(TextBlockKind.ListItem(ordered, level))
        var child = list.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val value = child.nodeValue.orEmpty()
                    if (!(loose.isEmpty() && value.isBlank())) {
                        appendListText(loose, value, InlineStyle())
                    }
                }
                Node.ELEMENT_NODE -> {
                    val el = child as Element
                    val tag = el.localName().lowercase(Locale.ROOT)
                    when {
                        tag in IGNORED_TAGS -> Unit
                        tag == "li" -> {
                            flush(loose)
                            walkListItem(el, ordered, level)
                        }
                        tag == "ul" || tag == "ol" -> {
                            flush(loose)
                            walkList(el, ordered = tag == "ol", level = level + 1)
                        }
                        tag in CONTAINER_TAGS -> {
                            flush(loose)
                            walkList(el, ordered, level)
                        }
                        else -> appendListElement(el, loose, InlineStyle(), ordered, level)
                    }
                }
            }
            child = child.nextSibling
        }
        flush(loose)
    }

    private fun walkListItem(item: Element, ordered: Boolean, level: Int) {
        val run = InlineRun(TextBlockKind.ListItem(ordered, level))
        recordAnchor(item, blocks.size, 0)
        appendListChildren(item, run, InlineStyle(), ordered, level)
        flush(run)
    }

    private fun appendListChildren(
        element: Element,
        run: InlineRun,
        style: InlineStyle,
        ordered: Boolean,
        level: Int,
    ) {
        var child = element.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val value = child.nodeValue.orEmpty()
                    if (!(run.isEmpty() && value.isBlank())) appendListText(run, value, style)
                }
                Node.ELEMENT_NODE -> appendListElement(child as Element, run, style, ordered, level)
            }
            child = child.nextSibling
        }
    }

    private fun appendListText(run: InlineRun, value: String, style: InlineStyle) {
        if (run.pendingBlockBoundary && value.any { !isCollapsibleWhitespace(it) }) {
            startBlock(run, style)
        }
        run.append(value, style)
    }

    private fun appendRunText(run: InlineRun, value: String, style: InlineStyle) {
        if (run.pendingBlockBoundary && value.any { !isCollapsibleWhitespace(it) }) {
            startBlock(run, style)
        }
        run.append(value, style)
    }

    private fun startBlock(run: InlineRun, style: InlineStyle) {
        if (run.pendingBlockBoundary) {
            if (run.hasVisibleContent()) run.append(HARD_BREAK.toString(), style)
            run.pendingBlockBoundary = false
        }
    }

    private fun endBlock(run: InlineRun) {
        if (run.hasVisibleContent()) run.pendingBlockBoundary = true
    }

    private fun appendListElement(
        element: Element,
        run: InlineRun,
        style: InlineStyle,
        ordered: Boolean,
        level: Int,
    ) {
        val tag = element.localName().lowercase(Locale.ROOT)
        if (tag in IGNORED_TAGS) return
        when {
            tag == "ul" || tag == "ol" -> {
                flush(run)
                walkList(element, ordered = tag == "ol", level = level + 1)
            }
            tag == "img" -> {
                recordRunAnchor(element, run)
                val src = imageSource(element)
                val resource = if (src.isEmpty()) null else resolveImage(src)
                if (resource != null) {
                    flush(run)
                    emitImageBlock(element, resource, imageAlt(element))
                } else {
                    val alt = imageAlt(element)
                    if (!alt.isNullOrEmpty()) appendListText(run, alt, style)
                }
            }
            tag == "table" -> {
                recordRunAnchor(element, run)
                flush(run)
                emitTable(element)
            }
            tag == "svg" && hasSvgImage(element) -> {
                recordRunAnchor(element, run)
                flush(run)
                emitSvgImages(element)
            }
            tag == "br" -> {
                startBlock(run, style)
                recordRunAnchor(element, run)
                run.append(HARD_BREAK.toString(), style)
            }
            tag == "pre" -> {
                startBlock(run, style)
                recordRunAnchor(element, run)
                run.text.append(PRESERVE_START)
                appendChildren(element, run, style)
                run.text.append(PRESERVE_END)
                endBlock(run)
            }
            tag in BLOCK_TAGS -> {
                startBlock(run, style)
                recordRunAnchor(element, run)
                appendListChildren(element, run, style, ordered, level)
                endBlock(run)
            }
            tag == "ruby" -> {
                startBlock(run, style)
                recordRunAnchor(element, run)
                appendRuby(element, run, style)
            }
            tag == "a" -> {
                startBlock(run, style)
                recordRunAnchor(element, run)
                appendLink(element, run, style) { el, target, nextStyle ->
                    appendListChildren(el, target, nextStyle, ordered, level)
                }
            }
            else -> {
                startBlock(run, style)
                recordRunAnchor(element, run)
                val nextStyle = inlineStyleFor(tag, style)
                appendListChildren(element, run, nextStyle, ordered, level)
            }
        }
    }

    private fun imageSource(element: Element): String =
        (element.attributeByLocalName("src") ?: element.attributeByLocalName("href"))
            ?.trim()
            .orEmpty()

    private fun imageAlt(element: Element): String? =
        element.attributeByLocalName("alt")?.takeIf { it.isNotEmpty() }

    private fun emitImageBlock(element: Element, resource: DocumentResource, alt: String?) {
        recordAnchor(element, blocks.size, 0)
        blocks += XhtmlParsedBlock(
            ImageBlock(
                source = ImageSource.Resource(resource),
                altText = alt,
            ),
        )
    }

    private fun emitImage(element: Element, fallbackKind: TextBlockKind = TextBlockKind.Paragraph) {
        val src = imageSource(element)
        val resource = if (src.isEmpty()) null else resolveImage(src)
        val alt = imageAlt(element)
        if (resource != null) {
            emitImageBlock(element, resource, alt)
        } else if (!alt.isNullOrEmpty()) {
            recordAnchor(element, blocks.size, 0)
            blocks += XhtmlParsedBlock(TextBlock(text = alt, kind = fallbackKind))
        }
    }

    fun emitSvgImages(svg: Element) {
        for (image in svg.descendantsByLocalName("image")) {
            emitImage(image)
        }
    }

    private fun hasSvgImage(svg: Element): Boolean = svg.descendantsByLocalName("image").isNotEmpty()

    /** Table cells hold text only, so their pictures follow the table, in document order. */
    private fun emitNestedImages(element: Element) {
        var child = element.firstChild
        while (child != null) {
            if (child is Element) {
                when (child.localName().lowercase(Locale.ROOT)) {
                    "img", "image" -> emitImage(child)
                    else -> emitNestedImages(child)
                }
            }
            child = child.nextSibling
        }
    }

    private fun emitTable(table: Element) {
        val rows = ArrayList<List<TableCell>>()
        collectTableRows(table, rows)
        if (rows.isEmpty()) return
        val caption = table.descendantsByLocalName("caption").firstOrNull()?.let { plainText(it) }
        recordAnchor(table, blocks.size, 0)
        // A table that only lays out pictures has no text worth an empty block.
        if (!caption.isNullOrEmpty() || rows.any { row -> row.any { it.text.isNotEmpty() } }) {
            blocks += XhtmlParsedBlock(TableBlock(rows = rows, caption = caption))
        }
        emitNestedImages(table)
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
        val raw = StringBuilder()
        var pendingBoundary = false
        fun hasVisible(): Boolean = raw.any { ch ->
            !isCollapsibleWhitespace(ch) && ch != HARD_BREAK && ch != PRESERVE_START && ch != PRESERVE_END
        }
        fun startBlock() {
            if (pendingBoundary) {
                if (hasVisible()) raw.append(HARD_BREAK)
                pendingBoundary = false
            }
        }
        fun endBlock() {
            if (hasVisible()) pendingBoundary = true
        }
        fun appendText(value: String) {
            if (pendingBoundary && value.any { !isCollapsibleWhitespace(it) }) startBlock()
            raw.append(value)
        }
        fun appendPreserved(node: Node) {
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> raw.append(node.nodeValue.orEmpty())
                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    val tag = el.localName().lowercase(Locale.ROOT)
                    if (tag in IGNORED_TAGS) return
                    if (tag == "br") {
                        raw.append(HARD_BREAK)
                        return
                    }
                    var child = el.firstChild
                    while (child != null) {
                        appendPreserved(child)
                        child = child.nextSibling
                    }
                }
            }
        }
        fun appendNode(node: Node) {
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> appendText(node.nodeValue.orEmpty())
                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    val tag = el.localName().lowercase(Locale.ROOT)
                    if (tag in IGNORED_TAGS) return
                    when {
                        tag == "br" -> {
                            if (pendingBoundary) startBlock()
                            raw.append(HARD_BREAK)
                        }
                        tag == "pre" -> {
                            startBlock()
                            raw.append(PRESERVE_START)
                            appendPreserved(el)
                            raw.append(PRESERVE_END)
                            endBlock()
                        }
                        tag in PLAIN_BLOCK_TAGS -> {
                            startBlock()
                            var child = el.firstChild
                            while (child != null) {
                                appendNode(child)
                                child = child.nextSibling
                            }
                            endBlock()
                        }
                        else -> {
                            var child = el.firstChild
                            while (child != null) {
                                appendNode(child)
                                child = child.nextSibling
                            }
                        }
                    }
                }
            }
        }
        var child = element.firstChild
        while (child != null) {
            appendNode(child)
            child = child.nextSibling
        }
        return collapseWhitespace(raw).text
    }

    private fun flush(run: InlineRun) {
        if (run.text.isEmpty()) {
            recordRunAnchors(run, blocks.size, 0)
            run.clear()
            return
        }
        val collapsed = collapseWhitespace(run.text)
        val blockIndex = blocks.size
        if (collapsed.text.isEmpty()) {
            recordRunAnchors(run, blockIndex, 0)
            run.clear()
            return
        }
        val mappedSpans = ArrayList<TextSpan>()
        for (span in run.spans) {
            val range = mapCollapsedSpan(collapsed, span.start, span.end) ?: continue
            val start = range.first
            val end = range.last + 1
            val last = mappedSpans.lastOrNull()
            if (last != null && last.end == start && last.style == span.style) {
                mappedSpans[mappedSpans.lastIndex] = last.copy(end = end)
            } else {
                mappedSpans += TextSpan(start, end, span.style)
            }
        }
        val mappedLinks = ArrayList<XhtmlPendingLink>()
        for (link in run.links) {
            val range = mapCollapsedSpan(collapsed, link.start, link.end) ?: continue
            mappedLinks += link.copy(start = range.first, end = range.last + 1)
        }
        val mappedRubies = ArrayList<RubySpan>()
        for (ruby in run.rubies) {
            val range = mapCollapsedSpan(collapsed, ruby.start, ruby.end) ?: continue
            mappedRubies += ruby.copy(start = range.first, end = range.last + 1)
        }
        for ((id, rawOffset) in run.anchors) {
            anchors.putIfAbsent(id, XhtmlAnchor(blockIndex, collapsed.offset(rawOffset)))
        }
        val block = TextBlock(
            text = collapsed.text,
            kind = run.kind,
            spans = mappedSpans,
            links = emptyList(),
            ruby = mappedRubies,
        )
        blocks += XhtmlParsedBlock(block, mappedLinks)
        run.clear()
    }

    private fun recordRunAnchors(run: InlineRun, blockIndex: Int, offset: Int) {
        for ((id, _) in run.anchors) anchors.putIfAbsent(id, XhtmlAnchor(blockIndex, offset))
    }

    private fun anchorIds(element: Element): List<String> {
        val ids = ArrayList<String>(1)
        val id = element.attributeByLocalName("id")?.trim()
        if (!id.isNullOrEmpty()) ids += id
        if (element.localName().equals("a", ignoreCase = true)) {
            val name = element.attributeByLocalName("name")?.trim()
            if (!name.isNullOrEmpty()) ids += name
        }
        return ids
    }

    private fun recordAnchor(element: Element, blockIndex: Int, offset: Int) {
        for (id in anchorIds(element)) anchors.putIfAbsent(id, XhtmlAnchor(blockIndex, offset))
    }

    private fun recordRunAnchor(element: Element, run: InlineRun) {
        val offset = run.text.length
        for (id in anchorIds(element)) run.anchors += id to offset
    }

    private companion object {
        val CONTAINER_TAGS = setOf(
            "html", "body", "div", "section", "article", "main", "header", "footer", "aside",
            "nav", "hgroup", "details", "summary", "center", "figure", "figcaption", "dl", "dt", "dd",
            "fieldset", "form", "legend",
        )
        val BLOCK_TAGS = setOf(
            "p", "div", "section", "article", "blockquote", "pre", "figure", "figcaption",
            "h1", "h2", "h3", "h4", "h5", "h6", "address",
            "header", "footer", "main", "aside", "nav", "hgroup", "details", "summary", "center",
            "dl", "dt", "dd", "fieldset", "form", "legend",
        )
        val PLAIN_BLOCK_TAGS = BLOCK_TAGS + setOf(
            "ul", "ol", "li", "table", "thead", "tbody", "tfoot", "tr", "td", "th", "caption", "hr",
        )
    }
}
