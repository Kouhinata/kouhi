package io.github.kouhinata.kouhi.core.documents.content

import io.github.kouhinata.kouhi.core.documents.importing.decodeBase64
import io.github.kouhinata.kouhi.core.documents.importing.sniffImage
import io.github.kouhinata.kouhi.core.model.DocumentContent
import io.github.kouhinata.kouhi.core.model.DocumentResource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.Locale

/** One picture stored with the document, such as an HTML data URI or an MHTML part. */
internal data class EmbeddedResource(val id: String, val mimeType: String?)

/** Holds decoded pictures beside one document and serves them through [DocumentContent]. */
internal class EmbeddedResources {
    private val bytesById = LinkedHashMap<String, ByteArray>()
    private var dataUriCount = 0

    fun add(id: String, mimeType: String?, bytes: ByteArray): EmbeddedResource {
        val resource = EmbeddedResource(id, mimeType)
        bytesById[id] = bytes
        return resource
    }

    fun addDataUri(src: String): EmbeddedResource? {
        val parsed = parseImageDataUri(src) ?: return null
        val id = "data-image-${dataUriCount++}"
        return add(id, parsed.mimeType, parsed.bytes)
    }

    fun content(): DocumentContent =
        if (bytesById.isEmpty()) DocumentContent.None else EmbeddedDocumentContent(bytesById)
}

/** Caches data-URI pictures for one document, such as HTML or Markdown pages (T-206). */
internal class EmbeddedImageResolver(private val embedded: EmbeddedResources = EmbeddedResources()) {
    private val dataUris = HashMap<String, EmbeddedResource?>()

    fun resolve(src: String): DocumentResource? {
        if (!src.startsWith("data:", ignoreCase = true)) return null
        val resource = if (dataUris.containsKey(src)) {
            dataUris[src]
        } else {
            embedded.addDataUri(src).also { dataUris[src] = it }
        } ?: return null
        return DocumentResource(resource.id, resource.mimeType)
    }

    fun content(): DocumentContent = embedded.content()
}

private class EmbeddedDocumentContent(private val resources: Map<String, ByteArray>) : DocumentContent {
    override fun openResource(id: String): InputStream {
        val bytes = resources[id] ?: throw FileNotFoundException("Document resource not found: $id")
        return ByteArrayInputStream(bytes)
    }
}

internal data class ImageDataUri(val mimeType: String, val bytes: ByteArray)

/** Reads an image data URI; non-image or malformed values return null. */
internal fun parseImageDataUri(raw: String): ImageDataUri? {
    if (!raw.startsWith("data:", ignoreCase = true)) return null
    val comma = raw.indexOf(',')
    if (comma < 0) return null
    val meta = raw.substring(5, comma).trim()
    val tokens = meta.split(';').map { it.trim() }
    val isBase64 = tokens.lastOrNull()?.equals("base64", ignoreCase = true) == true
    val declared = tokens.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
    val payload = raw.substring(comma + 1)
    val bytes = if (isBase64) {
        val clean = payload.filterNot { it.isWhitespace() }
        decodeBase64(clean) ?: return null
    } else {
        percentDecodeBytes(payload)
    }
    if (bytes.isEmpty()) return null
    val mime = if (declared.startsWith("image/")) declared else sniffedImageMime(bytes) ?: return null
    if (!mime.startsWith("image/")) return null
    return ImageDataUri(mime, bytes)
}

/** Image MIME type for bytes whose header sniffing knows the container, else null. */
internal fun sniffedImageMime(bytes: ByteArray): String? = sniffImage(bytes)?.let(::imageMimeFor)

internal fun imageMimeFor(kind: String): String = when (kind) {
    "png" -> "image/png"
    "jpg" -> "image/jpeg"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "bmp" -> "image/bmp"
    else -> "image/$kind"
}

private fun percentDecodeBytes(value: String): ByteArray {
    val out = ByteArrayOutputStream(value.length)
    var index = 0
    while (index < value.length) {
        val ch = value[index]
        if (ch == '%' && index + 2 < value.length) {
            val hi = Character.digit(value[index + 1], 16)
            val lo = Character.digit(value[index + 2], 16)
            if (hi >= 0 && lo >= 0) {
                out.write((hi shl 4) or lo)
                index += 3
                continue
            }
        }
        val end = if (Character.isHighSurrogate(ch) && index + 1 < value.length) index + 2 else index + 1
        out.write(value.substring(index, end).toByteArray(Charsets.UTF_8))
        index = end
    }
    return out.toByteArray()
}
