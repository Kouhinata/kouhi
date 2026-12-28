package io.github.kouhinata.kouhi.core.documents.importing

import java.util.Locale

/** The three kinds stored in `item.type` by the canonical schema. */
enum class ImportType(val value: String) {
    BOOK("book"),
    COMIC("comic"),
    VIDEO("video"),
}

/** File formats Kouhi can list in the library today (FR-001, FORMATS.md). */
enum class ImportFormat(
    val code: String,
    val type: ImportType,
    val aliases: List<String> = emptyList(),
) {
    EPUB("epub", ImportType.BOOK),
    PDF("pdf", ImportType.BOOK),
    MOBI("mobi", ImportType.BOOK),
    AZW("azw", ImportType.BOOK),
    AZW3("azw3", ImportType.BOOK),
    PRC("prc", ImportType.BOOK),
    FB2("fb2", ImportType.BOOK),
    TXT("txt", ImportType.BOOK),
    MARKDOWN("md", ImportType.BOOK, listOf("markdown")),
    HTML("html", ImportType.BOOK, listOf("htm")),
    MHTML("mhtml", ImportType.BOOK, listOf("mht")),
    RTF("rtf", ImportType.BOOK),
    DOCX("docx", ImportType.BOOK),
    ODT("odt", ImportType.BOOK),
    CBZ("cbz", ImportType.COMIC),
    CBT("cbt", ImportType.COMIC),

    /** A folder of page pictures read in place; folder import finds it, no file name ever does. */
    IMAGE_FOLDER("folder", ImportType.COMIC),
    MP4("mp4", ImportType.VIDEO),
    MKV("mkv", ImportType.VIDEO),
    WEBM("webm", ImportType.VIDEO),
    MOV("mov", ImportType.VIDEO),
    AVI("avi", ImportType.VIDEO),
    TS("ts", ImportType.VIDEO);

    val displayName: String = code.uppercase(Locale.ROOT)
    val extensions: List<String> get() = if (code == "folder") emptyList() else listOf(code) + aliases
}

/** What the file name and MIME type say a picked file is. */
sealed interface DetectedFormat {
    data class Supported(val format: ImportFormat) : DetectedFormat
    data class Archive(val displayName: String) : DetectedFormat
    data class UnsupportedContainer(val displayName: String) : DetectedFormat
    data class Unknown(val extension: String?) : DetectedFormat
}

object FormatDetector {
    private val byExtension: Map<String, ImportFormat> = buildMap {
        ImportFormat.entries.forEach { format ->
            format.extensions.forEach { put(it, format) }
        }
    }

    private val archives = mapOf("zip" to "ZIP", "rar" to "RAR", "7z" to "7Z")
    private val containers = mapOf("cbr" to "CBR", "cb7" to "CB7")

    private val byMime: Map<String, DetectedFormat> = mapOf(
        "application/epub+zip" to DetectedFormat.Supported(ImportFormat.EPUB),
        "application/pdf" to DetectedFormat.Supported(ImportFormat.PDF),
        "application/x-mobipocket-ebook" to DetectedFormat.Supported(ImportFormat.MOBI),
        "application/vnd.amazon.ebook" to DetectedFormat.Supported(ImportFormat.AZW),
        "application/x-fictionbook+xml" to DetectedFormat.Supported(ImportFormat.FB2),
        "text/fb2+xml" to DetectedFormat.Supported(ImportFormat.FB2),
        "text/plain" to DetectedFormat.Supported(ImportFormat.TXT),
        "text/markdown" to DetectedFormat.Supported(ImportFormat.MARKDOWN),
        "text/x-markdown" to DetectedFormat.Supported(ImportFormat.MARKDOWN),
        "text/html" to DetectedFormat.Supported(ImportFormat.HTML),
        "multipart/related" to DetectedFormat.Supported(ImportFormat.MHTML),
        "application/rtf" to DetectedFormat.Supported(ImportFormat.RTF),
        "text/rtf" to DetectedFormat.Supported(ImportFormat.RTF),
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to
            DetectedFormat.Supported(ImportFormat.DOCX),
        "application/vnd.oasis.opendocument.text" to DetectedFormat.Supported(ImportFormat.ODT),
        "application/vnd.comicbook+zip" to DetectedFormat.Supported(ImportFormat.CBZ),
        "application/x-cbz" to DetectedFormat.Supported(ImportFormat.CBZ),
        "application/x-cbt" to DetectedFormat.Supported(ImportFormat.CBT),
        "video/mp4" to DetectedFormat.Supported(ImportFormat.MP4),
        "video/x-matroska" to DetectedFormat.Supported(ImportFormat.MKV),
        "video/webm" to DetectedFormat.Supported(ImportFormat.WEBM),
        "video/quicktime" to DetectedFormat.Supported(ImportFormat.MOV),
        "video/x-msvideo" to DetectedFormat.Supported(ImportFormat.AVI),
        "video/mp2t" to DetectedFormat.Supported(ImportFormat.TS),
        "application/zip" to DetectedFormat.Archive("ZIP"),
        "application/x-zip-compressed" to DetectedFormat.Archive("ZIP"),
        "application/vnd.rar" to DetectedFormat.Archive("RAR"),
        "application/x-rar-compressed" to DetectedFormat.Archive("RAR"),
        "application/x-7z-compressed" to DetectedFormat.Archive("7Z"),
        "application/vnd.comicbook-rar" to DetectedFormat.UnsupportedContainer("CBR"),
        "application/x-cbr" to DetectedFormat.UnsupportedContainer("CBR"),
    )

    fun extensionOf(displayName: String): String? {
        val name = displayName.substringAfterLast('/').trim()
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return null
        val extension = name.substring(dot + 1).lowercase(Locale.ROOT)
        if (extension.isEmpty() || extension.length > 16) return null
        if (!extension.all { it in 'a'..'z' || it in '0'..'9' }) return null
        return extension
    }

    fun detect(displayName: String, mimeType: String? = null): DetectedFormat {
        val extension = extensionOf(displayName)
        if (extension != null) {
            byExtension[extension]?.let { return DetectedFormat.Supported(it) }
            archives[extension]?.let { return DetectedFormat.Archive(it) }
            containers[extension]?.let { return DetectedFormat.UnsupportedContainer(it) }
        }
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        mime?.let(byMime::get)?.let { return it }
        return DetectedFormat.Unknown(extension)
    }

    /** The title shown before any metadata is read: the file name without its folder or extension. */
    fun titleFromName(displayName: String): String {
        val name = displayName.substringAfterLast('/').trim()
        if (name.isEmpty()) return displayName.trim()
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot).trim() else name
        return stem.ifEmpty { name }
    }
}
