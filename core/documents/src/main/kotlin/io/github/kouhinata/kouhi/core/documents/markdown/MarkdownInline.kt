package io.github.kouhinata.kouhi.core.documents.markdown

import io.github.kouhinata.kouhi.core.documents.text.CollapsedText
import io.github.kouhinata.kouhi.core.documents.text.HARD_BREAK
import io.github.kouhinata.kouhi.core.documents.text.INLINE_PRESERVE_END
import io.github.kouhinata.kouhi.core.documents.text.INLINE_PRESERVE_START
import io.github.kouhinata.kouhi.core.documents.text.collapseWhitespace
import io.github.kouhinata.kouhi.core.documents.text.mapCollapsedSpan
import io.github.kouhinata.kouhi.core.model.DocumentResource
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.TextSpan
import java.util.Locale
import org.jsoup.parser.Parser

internal data class MdPendingLink(val start: Int, val end: Int, val href: String)

internal data class MdTextPiece(
    val raw: String,
    val spans: List<TextSpan>,
    val links: List<MdPendingLink>,
)

internal sealed interface MdInlinePiece {
    data class Text(val piece: MdTextPiece) : MdInlinePiece
    data class Image(val resource: DocumentResource, val alt: String?) : MdInlinePiece
}

internal data class MdMaterializedText(
    val text: String,
    val spans: List<TextSpan>,
    val links: List<MdPendingLink>,
)

/** Parses Markdown inline markup into styled text runs and embedded pictures. */
internal fun parseMdInline(
    text: String,
    resolveImage: (String) -> DocumentResource?,
): List<MdInlinePiece> {
    val output = MdInlineOutput()
    MdInlineScanner(text, output, resolveImage).parse(0, text.length, InlineStyle(), inLink = false)
    return output.finish()
}

/** Visible text of an inline fragment, with markers removed and whitespace collapsed. */
internal fun markdownPlainText(text: String): String {
    val output = MdInlineOutput()
    MdInlineScanner(text, output) { null }.parse(0, text.length, InlineStyle(), inLink = false)
    val pieces = output.finish().filterIsInstance<MdInlinePiece.Text>()
    if (pieces.isEmpty()) return ""
    val raw = StringBuilder()
    for (piece in pieces) raw.append(piece.piece.raw)
    return collapseWhitespace(raw.toString()).text
}

/** Collapses one raw text piece and maps its spans and pending links onto the final text. */
internal fun materializeMdText(piece: MdTextPiece): MdMaterializedText? {
    val collapsed = collapseWhitespace(piece.raw)
    val text = collapsed.text
    if (text.isEmpty()) return null
    val mappedSpans = ArrayList<TextSpan>()
    for (span in piece.spans) {
        val range = mapMdSpan(collapsed, piece.raw, span.start, span.end) ?: continue
        val start = range.first
        val end = range.last + 1
        val last = mappedSpans.lastOrNull()
        if (last != null && last.end == start && last.style == span.style) {
            mappedSpans[mappedSpans.lastIndex] = last.copy(end = end)
        } else {
            mappedSpans += TextSpan(start, end, span.style)
        }
    }
    val mappedLinks = ArrayList<MdPendingLink>()
    for (link in piece.links) {
        val range = mapCollapsedSpan(collapsed, link.start, link.end) ?: continue
        mappedLinks += link.copy(start = range.first, end = range.last + 1)
    }
    return MdMaterializedText(text, mappedSpans, mappedLinks)
}

private fun mapMdSpan(
    collapsed: CollapsedText,
    raw: String,
    start: Int,
    end: Int,
): IntRange? {
    val insideInlineCode = start > 0 && raw[start - 1] == INLINE_PRESERVE_START &&
        end < raw.length && raw[end] == INLINE_PRESERVE_END
    if (insideInlineCode) {
        val mappedStart = collapsed.offset(start)
        val mappedEnd = collapsed.offset(end)
        return if (mappedEnd > mappedStart) mappedStart until mappedEnd else null
    }
    return mapCollapsedSpan(collapsed, start, end)
}

private class MdInlineOutput {
    private val pieces = ArrayList<MdInlinePiece>()
    private var raw = StringBuilder()
    private var spans = ArrayList<TextSpan>()
    private var links = ArrayList<MdPendingLink>()

    val rawLength: Int get() = raw.length

    fun appendLiteral(value: String, style: InlineStyle) {
        if (value.isEmpty()) return
        val start = raw.length
        raw.append(value)
        if (style != InlineStyle()) spans += TextSpan(start, raw.length, style)
    }

    fun appendMarker(marker: Char) {
        raw.append(marker)
    }

    fun appendCode(content: String, style: InlineStyle) {
        appendMarker(INLINE_PRESERVE_START)
        appendLiteral(content, style.copy(code = true))
        appendMarker(INLINE_PRESERVE_END)
    }

    fun addLink(start: Int, end: Int, href: String) {
        if (end > start && href.isNotEmpty()) links += MdPendingLink(start, end, href)
    }

    fun flushText() {
        if (raw.isEmpty()) return
        pieces += MdInlinePiece.Text(MdTextPiece(raw.toString(), spans.toList(), links.toList()))
        raw = StringBuilder()
        spans = ArrayList()
        links = ArrayList()
    }

    fun emitImage(resource: DocumentResource, alt: String?) {
        flushText()
        pieces += MdInlinePiece.Image(resource, alt)
    }

    fun finish(): List<MdInlinePiece> {
        flushText()
        return pieces
    }
}

private class MdInlineScanner(
    private val text: String,
    private val output: MdInlineOutput,
    private val resolveImage: (String) -> DocumentResource?,
) {
    fun parse(start: Int, end: Int, style: InlineStyle, inLink: Boolean) {
        var index = start
        while (index < end) {
            val ch = text[index]
            when {
                ch == '\\' -> index = parseBackslash(index, end, style)
                ch == '`' -> index = parseCodeSpan(index, end, style)
                ch == '!' && index + 1 < end && text[index + 1] == '[' ->
                    index = parseImage(index, end, style, inLink)
                ch == '[' && !inLink -> index = parseLink(index, end, style)
                ch == '<' -> index = parseAngle(index, end, style)
                ch == '&' -> index = parseEntity(index, end, style)
                ch == '*' || ch == '_' || ch == '~' -> index = parseEmphasis(index, end, style, inLink)
                ch == HARD_BREAK || ch == '\n' -> {
                    output.appendLiteral(ch.toString(), style)
                    index++
                }
                else -> {
                    val runStart = index
                    index++
                    while (index < end && !isSpecial(index, end)) index++
                    output.appendLiteral(text.substring(runStart, index), style)
                }
            }
        }
    }

    private fun isSpecial(index: Int, end: Int): Boolean {
        val ch = text[index]
        return when (ch) {
            '\\', '`', '[', '<', '&', '*', '_', '~', '\n', HARD_BREAK -> true
            '!' -> index + 1 < end && text[index + 1] == '['
            else -> false
        }
    }

    private fun parseBackslash(index: Int, end: Int, style: InlineStyle): Int {
        if (index + 1 >= end) {
            output.appendLiteral("\\", style)
            return index + 1
        }
        val next = text[index + 1]
        return when {
            next == '\n' || next == HARD_BREAK -> {
                output.appendLiteral(HARD_BREAK.toString(), style)
                index + 2
            }
            isAsciiPunctuation(next) -> {
                output.appendLiteral(next.toString(), style)
                index + 2
            }
            else -> {
                output.appendLiteral("\\", style)
                index + 1
            }
        }
    }

    private fun isAsciiPunctuation(ch: Char): Boolean =
        ch in "!\"#\$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

    private fun parseCodeSpan(index: Int, end: Int, style: InlineStyle): Int {
        var runEnd = index
        while (runEnd < end && text[runEnd] == '`') runEnd++
        val runLength = runEnd - index
        var cursor = runEnd
        var closing = -1
        while (cursor < end) {
            if (text[cursor] == '`') {
                var closingEnd = cursor
                while (closingEnd < end && text[closingEnd] == '`') closingEnd++
                if (closingEnd - cursor == runLength) {
                    closing = cursor
                    break
                }
                cursor = closingEnd
            } else {
                cursor++
            }
        }
        if (closing < 0) {
            output.appendLiteral(text.substring(index, runEnd), style)
            return runEnd
        }
        var content = text.substring(runEnd, closing)
            .replace("\r\n", " ")
            .replace('\n', ' ')
            .replace(HARD_BREAK, ' ')
        if (content.length >= 2 && content.first() == ' ' && content.last() == ' ' &&
            content.any { it != ' ' }
        ) {
            content = content.substring(1, content.length - 1)
        }
        output.appendCode(content, style)
        return closing + runLength
    }

    /** Finds the `]` matching the `[` at [open], skipping escapes and code spans; -1 when absent. */
    private fun findClosingBracket(open: Int, end: Int): Int {
        var depth = 0
        var cursor = open
        while (cursor < end) {
            val ch = text[cursor]
            when {
                ch == '\\' -> cursor += 2
                ch == '`' -> {
                    val skip = skipCodeSpan(cursor, end)
                    cursor = if (skip > cursor) skip else cursor + 1
                }
                ch == '[' -> {
                    depth++
                    cursor++
                }
                ch == ']' -> {
                    depth--
                    if (depth == 0) return cursor
                    cursor++
                }
                else -> cursor++
            }
        }
        return -1
    }

    /** Index after a closed backtick code span starting at [start], or -1 when it never closes. */
    private fun skipCodeSpan(start: Int, end: Int): Int {
        var runEnd = start
        while (runEnd < end && text[runEnd] == '`') runEnd++
        val runLength = runEnd - start
        var cursor = runEnd
        while (cursor < end) {
            if (text[cursor] == '`') {
                var closingEnd = cursor
                while (closingEnd < end && text[closingEnd] == '`') closingEnd++
                if (closingEnd - cursor == runLength) return closingEnd
                cursor = closingEnd
            } else {
                cursor++
            }
        }
        return -1
    }

    private fun parseImage(index: Int, end: Int, style: InlineStyle, inLink: Boolean): Int {
        val labelOpen = index + 1
        val labelClose = findClosingBracket(labelOpen, end)
        if (labelClose < 0 || labelClose + 1 >= end || text[labelClose + 1] != '(') {
            output.appendLiteral("!", style)
            return index + 1
        }
        val parts = parseLinkParts(labelClose + 1, end) ?: run {
            output.appendLiteral("!", style)
            return index + 1
        }
        val alt = markdownPlainText(text.substring(labelOpen + 1, labelClose)).takeIf { it.isNotEmpty() }
        if (!inLink) {
            val resource = resolveImage(parts.dest)
            if (resource != null) {
                output.emitImage(resource, alt)
                return parts.afterClose
            }
        }
        if (alt != null) output.appendLiteral(alt, style)
        return parts.afterClose
    }

    private fun parseLink(index: Int, end: Int, style: InlineStyle): Int {
        val labelClose = findClosingBracket(index, end)
        if (labelClose < 0 || labelClose + 1 >= end || text[labelClose + 1] != '(') {
            output.appendLiteral("[", style)
            return index + 1
        }
        val parts = parseLinkParts(labelClose + 1, end) ?: run {
            output.appendLiteral("[", style)
            return index + 1
        }
        val rawStart = output.rawLength
        parse(index + 1, labelClose, style, inLink = true)
        val rawEnd = output.rawLength
        output.addLink(rawStart, rawEnd, parts.dest)
        return parts.afterClose
    }

    private data class LinkParts(val dest: String, val afterClose: Int)

    /** Reads `(destination "title")` starting at [openParen]; null when the syntax is incomplete. */
    private fun parseLinkParts(openParen: Int, end: Int): LinkParts? {
        var cursor = openParen + 1
        while (cursor < end && (text[cursor] == ' ' || text[cursor] == '\t' || text[cursor] == '\n')) cursor++
        if (cursor >= end) return null
        val dest: String
        if (text[cursor] == '<') {
            val close = text.indexOf('>', cursor + 1)
            if (close < 0 || close >= end) return null
            val inner = text.substring(cursor + 1, close)
            if (inner.any { it == '\n' || it == '<' }) return null
            dest = inner
            cursor = close + 1
        } else {
            val destStart = cursor
            var parens = 0
            while (cursor < end) {
                val ch = text[cursor]
                if (ch == '\\' && cursor + 1 < end) {
                    cursor += 2
                    continue
                }
                if (ch == '(') {
                    parens++
                    cursor++
                    continue
                }
                if (ch == ')') {
                    if (parens == 0) break
                    parens--
                    cursor++
                    continue
                }
                if (ch.isWhitespace()) break
                cursor++
            }
            dest = text.substring(destStart, cursor)
        }
        var sawSpace = cursor < end && text[cursor].isWhitespace()
        while (cursor < end && text[cursor].isWhitespace()) cursor++
        if (cursor < end && text[cursor] != ')' && sawSpace) {
            val opener = text[cursor]
            if (opener == '"' || opener == '\'' || opener == '(') {
                val closer = if (opener == '(') ')' else opener
                cursor++
                var closed = false
                while (cursor < end) {
                    val ch = text[cursor]
                    if (ch == '\\' && cursor + 1 < end) {
                        cursor += 2
                        continue
                    }
                    cursor++
                    if (ch == closer) {
                        closed = true
                        break
                    }
                }
                if (!closed) return null
                while (cursor < end && text[cursor].isWhitespace()) cursor++
            } else if (!dest.isEmpty()) {
                return null
            }
        }
        if (cursor >= end || text[cursor] != ')') return null
        return LinkParts(unescapeDestination(dest), cursor + 1)
    }

    private fun unescapeDestination(raw: String): String {
        val out = StringBuilder(raw.length)
        var index = 0
        while (index < raw.length) {
            val ch = raw[index]
            if (ch == '\\' && index + 1 < raw.length && isAsciiPunctuation(raw[index + 1])) {
                out.append(raw[index + 1])
                index += 2
            } else {
                out.append(ch)
                index++
            }
        }
        return try {
            Parser.unescapeEntities(out.toString(), true)
        } catch (_: Exception) {
            out.toString()
        }
    }

    private fun parseAngle(index: Int, end: Int, style: InlineStyle): Int {
        val close = text.indexOf('>', index + 1)
        if (close < 0 || close >= end) {
            output.appendLiteral("<", style)
            return index + 1
        }
        val inner = text.substring(index + 1, close)
        if (inner.equals("br", ignoreCase = true) || inner.matches(BR_TAG)) {
            output.appendLiteral(HARD_BREAK.toString(), style)
            return close + 1
        }
        if (inner.isNotEmpty() && inner.none { it.isWhitespace() || it == '<' }) {
            val decoded = try {
                Parser.unescapeEntities(inner, true)
            } catch (_: Exception) {
                inner
            }
            if (AUTOLINK_SCHEME.containsMatchIn(decoded)) {
                val scheme = decoded.substringBefore(':').lowercase(Locale.ROOT)
                if (scheme in EXTERNAL_SCHEMES) {
                    val start = output.rawLength
                    output.appendLiteral(decoded, style)
                    output.addLink(start, output.rawLength, decoded)
                    return close + 1
                }
            } else if (EMAIL.matches(decoded)) {
                val start = output.rawLength
                output.appendLiteral(decoded, style)
                output.addLink(start, output.rawLength, "mailto:$decoded")
                return close + 1
            }
        }
        output.appendLiteral("<", style)
        return index + 1
    }

    private fun parseEntity(index: Int, end: Int, style: InlineStyle): Int {
        val limit = minOf(end, index + 40)
        val match = ENTITY.find(text.substring(index, limit))
        if (match != null && match.range.first == 0) {
            val token = match.value
            val decoded = try {
                Parser.unescapeEntities(token, false)
            } catch (_: Exception) {
                token
            }
            if (decoded != token) {
                output.appendLiteral(decoded, style)
                return index + token.length
            }
        }
        output.appendLiteral("&", style)
        return index + 1
    }

    private fun parseEmphasis(
        index: Int,
        end: Int,
        style: InlineStyle,
        inLink: Boolean,
    ): Int {
        val delimiter = text[index]
        var runEnd = index
        while (runEnd < end && text[runEnd] == delimiter) runEnd++
        val runLength = runEnd - index
        if (delimiter == '~' && runLength < 2) {
            output.appendLiteral(text.substring(index, runEnd), style)
            return runEnd
        }
        val useLength = when {
            delimiter == '~' -> 2
            runLength >= 3 -> 3
            runLength == 2 -> 2
            else -> 1
        }
        val styled = when {
            delimiter == '~' -> style.copy(strikethrough = true)
            useLength == 3 -> style.copy(bold = true, italic = true)
            useLength == 2 -> style.copy(bold = true)
            else -> style.copy(italic = true)
        }
        val contentStart = index + useLength
        val canOpen = contentStart < end && !text[contentStart].isWhitespace() &&
            (delimiter != '_' || index == 0 || !text[index - 1].isLetterOrDigit())
        if (!canOpen) {
            output.appendLiteral(text.substring(index, runEnd), style)
            return runEnd
        }
        val closing = findClosingDelimiter(delimiter, contentStart, end, useLength)
        if (closing == null) {
            output.appendLiteral(text.substring(index, runEnd), style)
            return runEnd
        }
        parse(contentStart, closing.start, styled, inLink)
        return closing.after
    }

    private data class Closing(val start: Int, val after: Int)

    private data class ScanKey(val delimiter: Char, val useLength: Int, val end: Int)

    /** Earliest start of a failed closer scan; any later start for the same key fails too. */
    private val failedScans = HashMap<ScanKey, Int>()

    private fun findClosingDelimiter(
        delimiter: Char,
        from: Int,
        end: Int,
        useLength: Int,
    ): Closing? {
        val key = ScanKey(delimiter, useLength, end)
        val failedFrom = failedScans[key]
        if (failedFrom != null && from >= failedFrom) return null
        var cursor = from
        while (cursor < end) {
            val ch = text[cursor]
            when {
                ch == '\\' -> cursor += 2
                ch == '`' -> {
                    val skip = skipCodeSpan(cursor, end)
                    cursor = if (skip > cursor) skip else cursor + 1
                }
                ch == delimiter -> {
                    var runEnd = cursor
                    while (runEnd < end && text[runEnd] == delimiter) runEnd++
                    val runLength = runEnd - cursor
                    if (runLength >= useLength) {
                        val closeStart = cursor + runLength - useLength
                        val before = closeStart > from && !text[closeStart - 1].isWhitespace()
                        val afterOk = delimiter != '_' || runEnd >= end || !text[runEnd].isLetterOrDigit()
                        if (before && afterOk) return Closing(closeStart, runEnd)
                    }
                    cursor = runEnd
                }
                else -> cursor++
            }
        }
        failedScans[key] = minOf(failedFrom ?: from, from)
        return null
    }

    private companion object {
        val BR_TAG = Regex("(?i)^br\\s*/?$")
        val AUTOLINK_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
        val EXTERNAL_SCHEMES = setOf("http", "https", "mailto")
        val EMAIL = Regex(
            "^[A-Za-z0-9.!#\$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?" +
                "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+\$",
        )
        val ENTITY = Regex("^&(?:#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[A-Za-z][A-Za-z0-9]{1,31});")
    }
}
