package io.github.kouhinata.kouhi.core.documents.html

import io.github.kouhinata.kouhi.core.documents.content.EmbeddedResource
import io.github.kouhinata.kouhi.core.documents.content.EmbeddedResources
import io.github.kouhinata.kouhi.core.documents.content.sniffedImageMime
import io.github.kouhinata.kouhi.core.documents.importing.decodePercent
import io.github.kouhinata.kouhi.core.documents.importing.unwrapLines
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.mapOpenFailures
import io.github.kouhinata.kouhi.core.documents.provider.readSourceBytes
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentResource
import java.net.URI

/**
 * MHTML web archives: reads the MIME multipart/related message, opens its HTML part through
 * the shared XHTML walker and serves the archived pictures from memory (FR-010, T-206).
 */
class MhtmlDocumentProvider(private val maxBytes: Long = MAX_BYTES) : DocumentProvider {
    override val format: String = MHTML_FORMAT
    override val extensions: Set<String> = setOf("mhtml", "mht")

    override fun open(source: DocumentSource, password: String?): Document = mapOpenFailures(format) {
        val bytes = readSourceBytes(source, format, maxBytes)
        ensureHtmlText(bytes, format)
        val offset = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            3
        } else {
            0
        }
        val text = String(bytes, offset, bytes.size - offset, Charsets.ISO_8859_1)
        try {
            openMessage(text, source.name)
        } catch (error: MimeFormatException) {
            htmlDamaged(format, error.detail)
        }
    }

    private fun openMessage(text: String, sourceName: String): Document {
        val top = readMimeHeaders(text, 0, text.length, "the file has no MIME header")
        val topHeaders = top.headers
        if (topHeaders.isEmpty()) throw MimeFormatException("the file has no MIME header")
        val topType = parseContentType(topHeaders["content-type"])
            ?: throw MimeFormatException("the file has no MIME content type")
        val embedded = EmbeddedResources()
        val resources = ArrayList<MhtmlResource>()
        val loaded = when {
            topType.mimeType.startsWith("multipart/") ->
                loadMultipart(text, top, topType, sourceName, embedded, resources)
            topType.mimeType == "text/html" -> loadSinglePart(text, top, topType, sourceName)
            else -> throw MimeFormatException("the file has no HTML part")
        }
        val parsed = parseJsoupHtml(loaded.bytes, format, loaded.charset)
        val htmlMeta = htmlMetadata(parsed)
        val metadata = if (htmlMeta.title != null) {
            htmlMeta
        } else {
            htmlMeta.copy(title = unwrapLines(topHeaders["subject"]))
        }
        val resolver = MhtmlImageResolver(embedded, resources, loaded.base)
        val chapter = parseHtmlBlocks(parsed, format, loaded.path) { resolver.resolve(it) }
        if (chapter.blocks.isEmpty()) htmlDamaged(format, "the file has no readable content")
        return buildHtmlDocument(metadata, chapter, embedded.content(), loaded.path)
    }

    private fun loadSinglePart(
        text: String,
        top: MimeHeaderBlock,
        type: MimeContentType,
        sourceName: String,
    ): LoadedHtmlPart {
        val bodyText = text.substring(top.bodyStart)
        val bytes = decodeMimeBody(top.headers, bodyText)
            ?: throw MimeFormatException("a part has invalid base64 data")
        val location = top.headers["content-location"]?.trim().orEmpty()
        return LoadedHtmlPart(
            bytes = bytes,
            charset = type.params["charset"],
            base = top.headers["content-base"]?.trim()?.takeIf { it.isNotEmpty() } ?: location,
            path = locationName(location).ifEmpty { sourceName },
        )
    }

    private fun loadMultipart(
        text: String,
        top: MimeHeaderBlock,
        topType: MimeContentType,
        sourceName: String,
        embedded: EmbeddedResources,
        resources: MutableList<MhtmlResource>,
    ): LoadedHtmlPart {
        val boundary = topType.params["boundary"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw MimeFormatException("the multipart boundary is missing")
        val parts = splitMimeParts(text, top.bodyStart, boundary)
        if (parts.isEmpty()) throw MimeFormatException("the file has no HTML part")
        val startId = normalizeContentId(decodePercentSafe(topType.params["start"].orEmpty()))
        var chosen = -1
        if (startId.isNotEmpty()) {
            chosen = parts.indexOfFirst {
                normalizeContentId(decodePercentSafe(it.headers["content-id"].orEmpty())) == startId
            }
        }
        if (chosen >= 0 && parseContentType(parts[chosen].headers["content-type"])?.mimeType != "text/html") {
            chosen = -1
        }
        if (chosen < 0) {
            chosen = parts.indexOfFirst {
                parseContentType(it.headers["content-type"])?.mimeType == "text/html"
            }
        }
        if (chosen < 0) throw MimeFormatException("the file has no HTML part")

        parts.forEachIndexed { index, part ->
            if (index == chosen) return@forEachIndexed
            val type = parseContentType(part.headers["content-type"])
            val mime = type?.mimeType.orEmpty()
            val decoded = decodeMimeBody(part.headers, part.bodyText) ?: return@forEachIndexed
            if (decoded.isEmpty()) return@forEachIndexed
            val sniffed = sniffedImageMime(decoded)
            if (!mime.startsWith("image/") && sniffed == null) return@forEachIndexed
            val resource = embedded.add("mhtml-$index", if (mime.startsWith("image/")) mime else sniffed, decoded)
            resources += MhtmlResource(
                resource = resource,
                location = part.headers["content-location"]?.trim()?.takeIf { it.isNotEmpty() },
                contentId = part.headers["content-id"]?.trim()?.takeIf { it.isNotEmpty() },
                contentBase = part.headers["content-base"]?.trim()?.takeIf { it.isNotEmpty() },
            )
        }

        val htmlPart = parts[chosen]
        val htmlType = parseContentType(htmlPart.headers["content-type"])
        val bytes = decodeMimeBody(htmlPart.headers, htmlPart.bodyText)
            ?: throw MimeFormatException("a part has invalid base64 data")
        val location = htmlPart.headers["content-location"]?.trim().orEmpty()
        val base = htmlPart.headers["content-base"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: location.takeIf { it.isNotEmpty() }
            ?: top.headers["content-base"]?.trim()?.takeIf { it.isNotEmpty() }.orEmpty()
        return LoadedHtmlPart(
            bytes = bytes,
            charset = htmlType?.params?.get("charset"),
            base = base,
            path = locationName(location).ifEmpty { sourceName },
        )
    }

    companion object {
        /** Upper bound for an MHTML archive read into memory; larger files stop with a plain reason. */
        const val MAX_BYTES: Long = HTML_MAX_BYTES
    }
}

private data class LoadedHtmlPart(
    val bytes: ByteArray,
    val charset: String?,
    val base: String,
    val path: String,
)

private data class MhtmlResource(
    val resource: EmbeddedResource,
    val location: String?,
    val contentId: String?,
    val contentBase: String?,
)

private class MhtmlImageResolver(
    private val embedded: EmbeddedResources,
    private val parts: List<MhtmlResource>,
    private val htmlBase: String,
) {
    private val dataUris = HashMap<String, EmbeddedResource?>()

    fun resolve(src: String): DocumentResource? {
        val value = src.trim()
        if (value.isEmpty()) return null
        if (value.startsWith("data:", ignoreCase = true)) {
            val resource = if (dataUris.containsKey(value)) {
                dataUris[value]
            } else {
                embedded.addDataUri(value).also { dataUris[value] = it }
            } ?: return null
            return DocumentResource(resource.id, resource.mimeType)
        }
        val part = matchPart(value) ?: return null
        return DocumentResource(part.resource.id, part.resource.mimeType)
    }

    private fun matchPart(src: String): MhtmlResource? {
        if (src.startsWith("cid:", ignoreCase = true)) {
            val id = normalizeContentId(decodePercentSafe(src.substring(4)))
            if (id.isEmpty()) return null
            return parts.firstOrNull {
                normalizeContentId(decodePercentSafe(it.contentId.orEmpty())) == id
            }
        }
        val candidates = LinkedHashSet<String>()
        fun addCandidate(value: String) {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) return
            candidates += trimmed
            val noFragment = trimmed.substringBefore('#')
            if (noFragment.isNotEmpty()) {
                candidates += noFragment
                candidates += decodePercent(noFragment)
            }
        }
        addCandidate(src)
        val resolved = resolveUrl(htmlBase, src)
        if (resolved.isNotEmpty()) addCandidate(resolved)

        for (part in parts) {
            val location = part.location ?: continue
            val locations = ArrayList<String>(2)
            locations += location
            if (part.contentBase != null) {
                val resolvedLocation = resolveUrl(part.contentBase, location)
                if (resolvedLocation.isNotEmpty()) locations += resolvedLocation
            }
            for (candidateLocation in locations) {
                val noFragment = candidateLocation.substringBefore('#')
                val decoded = decodePercent(noFragment)
                val matched = candidates.any { candidate ->
                    candidate == candidateLocation || candidate == noFragment || candidate == decoded ||
                        candidate.equals(candidateLocation, ignoreCase = true) ||
                        candidate.equals(decoded, ignoreCase = true)
                }
                if (matched) return part
            }
        }
        val srcName = basename(decodePercent(src.substringBefore('#').substringBefore('?')))
        if (srcName.isEmpty()) return null
        return parts.firstOrNull { part ->
            val location = part.location ?: return@firstOrNull false
            val name = basename(decodePercent(location.substringBefore('#').substringBefore('?')))
            name.isNotEmpty() && name.equals(srcName, ignoreCase = true)
        }
    }
}

private val URL_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

private fun resolveUrl(base: String, reference: String): String {
    if (reference.isEmpty() || base.isEmpty()) return ""
    if (URL_SCHEME.containsMatchIn(reference) || reference.startsWith("//")) return reference
    return try {
        URI(base).resolve(reference.replace(" ", "%20")).toString()
    } catch (_: Exception) {
        ""
    }
}

private fun normalizeContentId(raw: String): String =
    raw.trim().removeSurrounding("<", ">").trim()

private fun decodePercentSafe(value: String): String = try {
    decodePercent(value)
} catch (_: Exception) {
    value
}

private fun basename(value: String): String =
    value.replace('\\', '/').substringAfterLast('/').trim()

private fun locationName(location: String): String {
    if (location.isEmpty()) return ""
    val noFragment = location.substringBefore('#').substringBefore('?')
    return basename(decodePercentSafe(noFragment))
}
