package io.github.kouhinata.kouhi.core.model

/** One block of a document; formats only choose these blocks, never a new layout (FR-010, K-05). */
sealed interface DocumentBlock

/** Running text exactly as the source stores it (K-04). */
data class TextBlock(
    val text: String,
    val kind: TextBlockKind = TextBlockKind.Paragraph,
    val spans: List<TextSpan> = emptyList(),
    val links: List<TextLink> = emptyList(),
    val ruby: List<RubySpan> = emptyList(),
) : DocumentBlock

/** Ruby (furigana) reading shown with the base characters [start] until [end] of a block. */
data class RubySpan(val start: Int, val end: Int, val text: String)

/** How a text block is shown; formats map their markup onto these few kinds. */
sealed interface TextBlockKind {
    data object Paragraph : TextBlockKind
    data class Heading(val level: Int) : TextBlockKind
    data object Quote : TextBlockKind
    data class ListItem(val ordered: Boolean, val level: Int = 0, val start: Int = 1) : TextBlockKind
    data object Code : TextBlockKind
}

/** Character styling inside a [TextBlock]; offsets are UTF-16 indexes into its text. */
data class InlineStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val superscript: Boolean = false,
    val subscript: Boolean = false,
    val code: Boolean = false,
)

data class TextSpan(val start: Int, val end: Int, val style: InlineStyle)

enum class LinkRole { LINK, FOOTNOTE, FOOTNOTE_BACK }

sealed interface LinkTarget {
    /** A place inside this document: another chapter, a footnote or a back link (FR-073). */
    data class Position(val position: DocumentPosition) : LinkTarget

    /** A link outside the document. */
    data class Url(val url: String) : LinkTarget
}

data class TextLink(
    val start: Int,
    val end: Int,
    val target: LinkTarget,
    val role: LinkRole = LinkRole.LINK,
)

/** A stored resource inside or beside the document, such as an image, audio or video file. */
data class DocumentResource(val id: String, val mimeType: String? = null)

/** Where an image block gets its picture. */
sealed interface ImageSource {
    /** Stored encoded image bytes opened through the document's resources (EPUB, CBZ, DOCX...). */
    data class Resource(val resource: DocumentResource) : ImageSource

    /** A page drawn at the requested width by the document's image source (PDF, T-205). */
    data class Page(val index: Int) : ImageSource
}

/**
 * A picture shown in the one reading layout (K-05): comic pages, illustrations and PDF pages.
 * PDF pages carry their shared [textLayer] so search, highlights and contents work on them (G5).
 */
data class ImageBlock(
    val source: ImageSource,
    val altText: String? = null,
    val textLayer: TextLayer? = null,
) : DocumentBlock

/** A simple table; text stays as stored in each cell (K-04). */
data class TableBlock(
    val rows: List<List<TableCell>>,
    val caption: String? = null,
) : DocumentBlock {
    /** Cells joined by tabs and rows by newlines for search and read aloud; the cells stay untouched. */
    val plainText: String
        get() = rows.joinToString("\n") { row -> row.joinToString("\t") { it.text } }
}

data class TableCell(
    val text: String,
    val header: Boolean = false,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
)

enum class MediaKind { AUDIO, VIDEO }

/** Audio or video embedded in a book (FR-076, EPUB3 media). */
data class MediaBlock(
    val kind: MediaKind,
    val resource: DocumentResource,
    val title: String? = null,
    val poster: DocumentResource? = null,
    val width: Int? = null,
    val height: Int? = null,
) : DocumentBlock
