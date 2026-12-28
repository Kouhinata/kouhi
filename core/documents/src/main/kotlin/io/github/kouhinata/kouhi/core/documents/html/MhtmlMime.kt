package io.github.kouhinata.kouhi.core.documents.html

import io.github.kouhinata.kouhi.core.documents.importing.decodeBase64
import io.github.kouhinata.kouhi.core.documents.importing.decodeQuotedPrintable
import java.util.Locale

/** One MIME header block and where its body starts in the source text. */
internal data class MimeHeaderBlock(val headers: Map<String, String>, val bodyStart: Int)

/** One MIME part: headers and the raw (still transfer-encoded) body text. */
internal data class MimePart(val headers: Map<String, String>, val bodyText: String)

/** A MIME content type with its lowercased parameters. */
internal data class MimeContentType(val mimeType: String, val params: Map<String, String>)

/** A broken MIME structure; [detail] is the plain reason shown with the failure (K-09). */
internal class MimeFormatException(val detail: String) : Exception(detail)

/**
 * Reads one MIME header block starting at [start] and stops before [end].
 * Lines without a colon in a header block are rejected as damaged MIME.
 */
internal fun readMimeHeaders(
    text: String,
    start: Int,
    end: Int,
    malformedDetail: String,
): MimeHeaderBlock {
    val headers = LinkedHashMap<String, String>()
    val current = StringBuilder()
    var currentName: String? = null
    fun flush() {
        val name = currentName ?: return
        headers[name] = current.toString().trim()
        current.setLength(0)
        currentName = null
    }
    var index = start
    while (index < end) {
        val lineStart = index
        val newline = text.indexOf('\n', index)
        val lineEnd = if (newline < 0 || newline >= end) end else newline
        var contentEnd = lineEnd
        if (contentEnd > lineStart && text[contentEnd - 1] == '\r') contentEnd--
        if (contentEnd == lineStart) {
            flush()
            val bodyStart = if (lineEnd < end) lineEnd + 1 else end
            return MimeHeaderBlock(headers, bodyStart)
        }
        val line = text.substring(lineStart, contentEnd)
        if ((line[0] == ' ' || line[0] == '\t') && currentName != null) {
            current.append(line)
        } else {
            flush()
            val colon = line.indexOf(':')
            if (colon <= 0) throw MimeFormatException(malformedDetail)
            currentName = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            current.append(line.substring(colon + 1).trimStart())
        }
        index = if (lineEnd < end) lineEnd + 1 else end
    }
    flush()
    return MimeHeaderBlock(headers, end)
}

/** Reads a `type/subtype; name=value` header value; null when absent or malformed. */
internal fun parseContentType(value: String?): MimeContentType? {
    if (value == null) return null
    val segments = splitHeaderParameters(value)
    val mime = segments.firstOrNull()?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (mime.isEmpty() || '/' !in mime) return null
    val params = LinkedHashMap<String, String>()
    for (segment in segments.drop(1)) {
        val equals = segment.indexOf('=')
        if (equals <= 0) continue
        val name = segment.substring(0, equals).trim().lowercase(Locale.ROOT)
        val raw = segment.substring(equals + 1).trim()
        if (name.isNotEmpty()) params[name] = unquoteHeaderValue(raw)
    }
    return MimeContentType(mime, params)
}

private fun splitHeaderParameters(value: String): List<String> {
    val parts = ArrayList<String>()
    val current = StringBuilder()
    var quoted = false
    var escaped = false
    for (ch in value) {
        when {
            escaped -> {
                current.append(ch)
                escaped = false
            }
            ch == '\\' && quoted -> {
                current.append(ch)
                escaped = true
            }
            ch == '"' -> {
                current.append(ch)
                quoted = !quoted
            }
            ch == ';' && !quoted -> {
                parts += current.toString()
                current.setLength(0)
            }
            else -> current.append(ch)
        }
    }
    parts += current.toString()
    return parts
}

private fun unquoteHeaderValue(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.length < 2 || !trimmed.startsWith('"') || !trimmed.endsWith('"')) return trimmed
    val inner = trimmed.substring(1, trimmed.length - 1)
    val out = StringBuilder(inner.length)
    var escaped = false
    for (ch in inner) {
        when {
            escaped -> {
                out.append(ch)
                escaped = false
            }
            ch == '\\' -> escaped = true
            else -> out.append(ch)
        }
    }
    return out.toString()
}

/** Splits a multipart body by [boundary] into its MIME parts. */
internal fun splitMimeParts(text: String, bodyStart: Int, boundary: String): List<MimePart> {
    val delimiter = "--$boundary"
    val closing = "$delimiter--"
    val rawParts = ArrayList<Pair<Int, Int>>()
    var inPart = false
    var partStart = -1
    var sawBoundary = false
    var index = bodyStart
    while (index < text.length) {
        val lineStart = index
        val newline = text.indexOf('\n', index)
        val lineEnd = if (newline < 0) text.length else newline
        var contentEnd = lineEnd
        if (contentEnd > lineStart && text[contentEnd - 1] == '\r') contentEnd--
        val next = if (newline < 0) text.length else newline + 1
        val trimmed = text.substring(lineStart, contentEnd).trimEnd(' ', '\t')
        if (trimmed == delimiter || trimmed == closing) {
            sawBoundary = true
            if (inPart) {
                var partEnd = lineStart
                if (partEnd > partStart && text[partEnd - 1] == '\n') {
                    partEnd--
                    if (partEnd > partStart && text[partEnd - 1] == '\r') partEnd--
                } else if (partEnd > partStart && text[partEnd - 1] == '\r') {
                    partEnd--
                }
                rawParts += partStart to partEnd
                inPart = false
            }
            if (trimmed == closing) break
            partStart = next
            inPart = true
        }
        index = next
    }
    if (!sawBoundary) throw MimeFormatException("the multipart boundary is missing")
    if (inPart) rawParts += partStart to text.length
    val parts = ArrayList<MimePart>()
    for ((start, end) in rawParts) {
        if (start >= end) continue
        val block = readMimeHeaders(text, start, end, "a part is not valid MIME")
        parts += MimePart(block.headers, text.substring(block.bodyStart, end))
    }
    return parts
}

/** Decodes a part body through its transfer encoding; null when base64 or the encoding is invalid. */
internal fun decodeMimeBody(headers: Map<String, String>, bodyText: String): ByteArray? {
    val encoding = headers["content-transfer-encoding"]
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.substringBefore(' ')
        ?: return bodyText.toByteArray(Charsets.ISO_8859_1)
    return when (encoding) {
        "", "7bit", "8bit", "binary" -> bodyText.toByteArray(Charsets.ISO_8859_1)
        "base64" -> decodeBase64(bodyText)
        "quoted-printable" -> decodeQuotedPrintable(bodyText)
        else -> null
    }
}
