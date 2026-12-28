package io.github.kouhinata.kouhi.core.documents.markdown

import io.github.kouhinata.kouhi.core.documents.content.EmbeddedImageResolver
import io.github.kouhinata.kouhi.core.documents.importing.decodePercent
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.mapOpenFailures
import io.github.kouhinata.kouhi.core.documents.provider.readSourceBytes
import io.github.kouhinata.kouhi.core.documents.txt.TxtEncoding
import io.github.kouhinata.kouhi.core.documents.txt.TxtText
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentMetadata
import io.github.kouhinata.kouhi.core.model.DocumentPosition
import io.github.kouhinata.kouhi.core.model.LinkTarget
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import io.github.kouhinata.kouhi.core.model.TextLink
import java.util.Locale

/**
 * Markdown books: headings, paragraphs, quotes, lists, code, tables, inline styles, links and
 * embedded pictures all become the shared blocks (FR-010, K-04, K-05, T-206).
 */
class MarkdownDocumentProvider(private val maxBytes: Long = MAX_BYTES) : DocumentProvider {
    override val format: String = "MD"
    override val extensions: Set<String> = setOf("md", "markdown")

    override fun open(source: DocumentSource, password: String?): Document = mapOpenFailures(format) {
        val bytes = readSourceBytes(source, format, maxBytes)
        val decoded = TxtEncoding.decodeChecked(bytes, format)
        val text = decoded.text
        if (TxtText.hasBinaryControls(text)) throw DocumentProblemException(DocumentFailure.NotText(format))
        if (text.isEmpty()) throw DocumentProblemException(DocumentFailure.EmptyFile(format))
        val images = EmbeddedImageResolver()
        val parsed = parseMarkdownDocument(text) { images.resolve(it) }
        if (parsed.isEmpty()) {
            throw DocumentProblemException(DocumentFailure.Damaged(format, "the file has no readable content"))
        }
        buildMarkdownDocument(parsed, images, decoded.damaged)
    }

    companion object {
        /** Upper bound for a Markdown file read into memory; larger files stop with a plain reason. */
        const val MAX_BYTES: Long = 32L * 1024 * 1024
    }
}

private val MD_LINK_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
private val MD_EXTERNAL_SCHEMES = setOf("http", "https", "mailto")

private fun buildMarkdownDocument(
    blocks: List<MdBlock>,
    images: EmbeddedImageResolver,
    damagedText: Boolean,
): Document {
    val anchors = HashMap<String, Int>()
    val usedSlugs = HashMap<String, Int>()
    blocks.forEachIndexed { index, parsed ->
        val block = parsed.block
        if (block !is TextBlock || block.kind !is TextBlockKind.Heading) return@forEachIndexed
        val slug = headingSlug(block.text)
        if (slug.isEmpty()) return@forEachIndexed
        val count = usedSlugs.getOrDefault(slug, 0)
        usedSlugs[slug] = count + 1
        anchors["$slug${if (count == 0) "" else "-$count"}"] = index
    }
    val finalBlocks = blocks.mapIndexed { index, parsed ->
        val block = parsed.block
        if (block !is TextBlock || parsed.pendingLinks.isEmpty()) return@mapIndexed block
        val links = parsed.pendingLinks.mapNotNull { link ->
            val target = resolveMdLink(link.href, anchors) ?: return@mapNotNull null
            TextLink(link.start, link.end, target)
        }
        if (links.isEmpty()) block else block.copy(links = links)
    }
    return Document(
        metadata = DocumentMetadata(),
        blocks = finalBlocks,
        content = images.content(),
        damagedText = damagedText,
    )
}

private fun resolveMdLink(href: String, anchors: Map<String, Int>): LinkTarget? {
    val value = href.trim()
    if (value.isEmpty()) return null
    if (value.startsWith("#")) {
        val fragment = decodePercentSafe(value.substring(1))
        if (fragment.isEmpty()) return null
        val slug = headingSlug(fragment)
        val target = anchors[fragment.lowercase(Locale.ROOT)] ?: anchors[slug] ?: return null
        return LinkTarget.Position(DocumentPosition(target, 0))
    }
    if (!MD_LINK_SCHEME.containsMatchIn(value)) return null
    val scheme = value.substringBefore(':').lowercase(Locale.ROOT)
    if (scheme !in MD_EXTERNAL_SCHEMES) return null
    return LinkTarget.Url(value)
}

private fun decodePercentSafe(value: String): String = try {
    decodePercent(value)
} catch (_: Exception) {
    value
}

private fun headingSlug(text: String): String {
    val out = StringBuilder(text.length)
    for (ch in text.trim()) {
        when {
            ch.isLetterOrDigit() || ch == '_' || ch == '-' -> out.append(ch.lowercaseChar())
            ch.isWhitespace() -> if (out.isNotEmpty() && out.last() != '-') out.append('-')
            else -> Unit
        }
    }
    return out.toString().trim('-')
}
