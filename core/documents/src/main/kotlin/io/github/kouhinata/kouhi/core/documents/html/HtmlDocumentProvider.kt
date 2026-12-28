package io.github.kouhinata.kouhi.core.documents.html

import io.github.kouhinata.kouhi.core.documents.content.EmbeddedImageResolver
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.mapOpenFailures
import io.github.kouhinata.kouhi.core.documents.provider.readSourceBytes
import io.github.kouhinata.kouhi.core.model.Document

/**
 * HTML pages: jsoup reads the tag soup and the shared XHTML walker turns it into blocks
 * (FR-010, K-04, K-05, T-206).
 */
class HtmlDocumentProvider(private val maxBytes: Long = MAX_BYTES) : DocumentProvider {
    override val format: String = HTML_FORMAT
    override val extensions: Set<String> = setOf("html", "htm")

    override fun open(source: DocumentSource, password: String?): Document = mapOpenFailures(format) {
        val bytes = readSourceBytes(source, format, maxBytes)
        ensureHtmlText(bytes, format)
        val parsed = parseJsoupHtml(bytes, format, charsetName = null)
        val metadata = htmlMetadata(parsed)
        val resolver = EmbeddedImageResolver()
        val chapter = parseHtmlBlocks(parsed, format, source.name) { resolver.resolve(it) }
        if (chapter.blocks.isEmpty()) htmlDamaged(format, "the file has no readable content")
        buildHtmlDocument(metadata, chapter, resolver.content(), source.name)
    }

    companion object {
        /** Upper bound for an HTML page read into memory; larger files stop with a plain reason. */
        const val MAX_BYTES: Long = HTML_MAX_BYTES
    }
}
