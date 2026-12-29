package io.github.kouhinata.kouhi.core.documents.markdown

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.text.HARD_BREAK
import io.github.kouhinata.kouhi.core.model.DocumentBlock
import io.github.kouhinata.kouhi.core.model.DocumentResource
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.ImageSource
import io.github.kouhinata.kouhi.core.model.TableBlock
import io.github.kouhinata.kouhi.core.model.TableCell
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind

/** One block read from Markdown text, with links waiting to be resolved against the whole file. */
internal data class MdBlock(
    val block: DocumentBlock,
    val pendingLinks: List<MdPendingLink> = emptyList(),
)

/** Turns Markdown text into shared blocks, keeping every content character (K-04, T-206). */
internal fun parseMarkdownDocument(
    text: String,
    resolveImage: (String) -> DocumentResource?,
): List<MdBlock> {
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    val split = normalized.split('\n')
    val lines = if (split.isNotEmpty() && split.last().isEmpty() && normalized.endsWith('\n')) {
        split.dropLast(1)
    } else {
        split
    }
    return MdBlockParser(lines, resolveImage).parseLines()
}

private data class MdListLevel(val indent: Int)

private data class MdListMatch(
    val indent: Int,
    val ordered: Boolean,
    val start: Int,
    val text: String,
)

private class MdBlockParser(
    private val lines: List<String>,
    private val resolveImage: (String) -> DocumentResource?,
    private val quoteDepth: Int = 0,
) {
    private val blocks = ArrayList<MdBlock>()
    private val listStack = ArrayList<MdListLevel>()

    fun parseLines(): List<MdBlock> {
        var index = 0
        if (quoteDepth == 0 && index < lines.size && startsFrontMatter(index)) {
            var close = index + 1
            while (close < lines.size && !FRONT_MATTER_CLOSE.matches(lines[close])) close++
            if (close < lines.size) {
                val body = lines.subList(index + 1, close).joinToString("\n")
                if (body.isNotEmpty()) {
                    blocks += MdBlock(TextBlock(text = body, kind = TextBlockKind.Paragraph))
                }
                index = close + 1
            }
        }
        while (index < lines.size) {
            val line = lines[index]
            if (line.isBlank()) {
                index++
                continue
            }
            val quote = QUOTE_LINE.matchEntire(line)
            if (quote != null) {
                listStack.clear()
                index = parseQuote(index)
                continue
            }
            val fence = matchFence(line)
            if (fence != null) {
                listStack.clear()
                index = parseFence(index, fence)
                continue
            }
            if (THEMATIC_BREAK.matches(line)) {
                listStack.clear()
                index++
                continue
            }
            val heading = ATX_HEADING.matchEntire(line)
            if (heading != null) {
                listStack.clear()
                val level = heading.groupValues[1].length
                val content = heading.groupValues.getOrNull(2).orEmpty()
                addInlineBlocks(listOf(stripClosingHashes(content)), TextBlockKind.Heading(level))
                index++
                continue
            }
            val listMatch = matchList(line)
            val indent = indentColumns(line)
            if (listMatch != null && !(listStack.isEmpty() && indent >= 4)) {
                index = parseListItem(index, listMatch)
                continue
            }
            if (indent >= 4) {
                listStack.clear()
                index = parseIndentedCode(index)
                continue
            }
            val table = matchTableStart(index)
            if (table != null) {
                listStack.clear()
                index = parseTable(index, table)
                continue
            }
            listStack.clear()
            index = parseParagraph(index)
        }
        return blocks
    }

    private fun startsFrontMatter(index: Int): Boolean {
        if (!FRONT_MATTER_OPEN.matches(lines[index])) return false
        val first = lines.getOrNull(index + 1) ?: return false
        if (first.isBlank()) return false
        var hasKey = false
        var cursor = index + 1
        while (cursor < lines.size && !FRONT_MATTER_CLOSE.matches(lines[cursor])) {
            val line = lines[cursor]
            if (line.isNotBlank() && !looksLikeFrontMatterLine(line)) return false
            if (FRONT_MATTER_KEY.matches(line)) hasKey = true
            cursor++
        }
        return hasKey && cursor < lines.size
    }

    private fun looksLikeFrontMatterLine(line: String): Boolean =
        FRONT_MATTER_KEY.matches(line) ||
            FRONT_MATTER_INDENTED.matches(line) ||
            FRONT_MATTER_LIST_ITEM.matches(line) ||
            FRONT_MATTER_COMMENT.matches(line)

    private fun parseQuote(start: Int): Int {
        if (quoteDepth >= MAX_QUOTE_DEPTH) {
            throw DocumentProblemException(DocumentFailure.Damaged("MD", "quotes are nested too deeply"))
        }
        val inner = ArrayList<String>()
        var index = start
        while (index < lines.size) {
            val match = QUOTE_LINE.matchEntire(lines[index]) ?: break
            inner += match.groupValues[1]
            index++
        }
        val innerBlocks = MdBlockParser(inner, resolveImage, quoteDepth + 1).parseLines()
        for (parsed in innerBlocks) {
            val block = parsed.block
            if (block is TextBlock && block.kind == TextBlockKind.Paragraph) {
                blocks += parsed.copy(block = block.copy(kind = TextBlockKind.Quote))
            } else {
                blocks += parsed
            }
        }
        return index
    }

    private data class FenceStart(val indent: Int, val char: Char, val length: Int)

    private fun matchFence(line: String): FenceStart? {
        val match = FENCE_OPEN.matchEntire(line) ?: return null
        val indent = match.groupValues[1].length
        val run = match.groupValues[2]
        val info = match.groupValues[3]
        val char = run[0]
        if (char == '`' && '`' in info) return null
        return FenceStart(indent, char, run.length)
    }

    private fun parseFence(start: Int, fence: FenceStart): Int {
        val content = ArrayList<String>()
        var index = start + 1
        while (index < lines.size) {
            val line = lines[index]
            if (isClosingFence(line, fence.char, fence.length)) {
                index++
                break
            }
            content += if (fence.indent > 0) stripIndentColumns(line, fence.indent) else line
            index++
        }
        val code = content.joinToString("\n")
        if (code.isNotEmpty()) blocks += MdBlock(TextBlock(text = code, kind = TextBlockKind.Code))
        return index
    }

    private fun isClosingFence(line: String, char: Char, minLength: Int): Boolean {
        var cursor = 0
        while (cursor < line.length && line[cursor] == ' ' && cursor < 3) cursor++
        var count = 0
        while (cursor < line.length && line[cursor] == char) {
            count++
            cursor++
        }
        if (count < minLength) return false
        while (cursor < line.length) {
            if (line[cursor] != ' ' && line[cursor] != '\t') return false
            cursor++
        }
        return true
    }

    private fun parseIndentedCode(start: Int): Int {
        val codeLines = ArrayList<String>()
        var pendingBlanks = 0
        var index = start
        while (index < lines.size) {
            val line = lines[index]
            if (line.isBlank()) {
                pendingBlanks++
                index++
                continue
            }
            if (indentColumns(line) >= 4) {
                repeat(pendingBlanks) { codeLines += "" }
                pendingBlanks = 0
                codeLines += stripIndentColumns(line, 4)
                index++
            } else {
                break
            }
        }
        val code = codeLines.joinToString("\n")
        if (code.isNotEmpty()) blocks += MdBlock(TextBlock(text = code, kind = TextBlockKind.Code))
        return index
    }

    private fun parseListItem(start: Int, first: MdListMatch): Int {
        while (listStack.isNotEmpty() && first.indent < listStack.last().indent) {
            listStack.removeAt(listStack.lastIndex)
        }
        if (listStack.isEmpty() || first.indent != listStack.last().indent) {
            listStack += MdListLevel(first.indent)
        }
        val level = listStack.lastIndex
        val itemLines = ArrayList<String>()
        itemLines += first.text
        var index = start + 1
        var openFence: FenceStart? = null
        while (index < lines.size) {
            val next = lines[index]
            if (next.isBlank() && openFence == null) break
            if (next.isNotBlank() && matchList(next) != null) break
            if (next.isBlank() || indentColumns(next) > first.indent) {
                val stripped = next.trimStart()
                itemLines += stripped
                val fence = openFence
                if (fence == null) {
                    openFence = matchFence(stripped)
                } else if (isClosingFence(stripped, fence.char, fence.length)) {
                    openFence = null
                }
                index++
            } else {
                break
            }
        }
        addListItemBlocks(
            itemLines,
            TextBlockKind.ListItem(ordered = first.ordered, level = level, start = first.start),
        )
        return index
    }

    private fun addListItemBlocks(lines: List<String>, kind: TextBlockKind) {
        val textLines = ArrayList<String>()
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val fence = matchFence(line)
            if (fence == null) {
                textLines += line
                index++
                continue
            }
            if (textLines.isNotEmpty()) {
                addInlineBlocks(textLines, kind)
                textLines.clear()
            }
            val content = ArrayList<String>()
            index++
            while (index < lines.size) {
                if (isClosingFence(lines[index], fence.char, fence.length)) {
                    index++
                    break
                }
                content += if (fence.indent > 0) stripIndentColumns(lines[index], fence.indent) else lines[index]
                index++
            }
            val code = content.joinToString("\n")
            if (code.isNotEmpty()) blocks += MdBlock(TextBlock(text = code, kind = TextBlockKind.Code))
        }
        if (textLines.isNotEmpty()) addInlineBlocks(textLines, kind)
    }

    private fun parseParagraph(start: Int): Int {
        val paragraph = ArrayList<String>()
        var index = start
        while (index < lines.size) {
            val line = lines[index]
            if (line.isBlank()) break
            if (paragraph.isNotEmpty()) {
                val setext = SETEXT_UNDERLINE.matchEntire(line)
                if (setext != null) {
                    val level = if (setext.groupValues[1][0] == '=') 1 else 2
                    addInlineBlocks(paragraph, TextBlockKind.Heading(level))
                    return index + 1
                }
                if (startsBlock(line)) break
            }
            paragraph += line.trimStart()
            index++
        }
        addInlineBlocks(paragraph, TextBlockKind.Paragraph)
        return index
    }

    private fun startsBlock(line: String): Boolean {
        if (line.startsWith("    ") || line.startsWith("\t")) return false
        if (QUOTE_LINE.matches(line)) return true
        if (matchFence(line) != null) return true
        if (THEMATIC_BREAK.matches(line)) return true
        if (ATX_HEADING.matches(line)) return true
        val list = matchList(line)
        if (list != null && list.indent < 4 && (!list.ordered || list.start == 1)) return true
        return false
    }

    private data class TableStart(val header: List<String>, val delimiterCount: Int)

    private fun matchTableStart(start: Int): TableStart? {
        if (start + 1 >= lines.size) return null
        val headerLine = lines[start]
        val delimiterLine = lines[start + 1]
        if (!hasUnescapedPipe(headerLine) || !hasUnescapedPipe(delimiterLine)) return null
        val header = splitTableRow(headerLine)
        val delimiter = splitTableRow(delimiterLine)
        if (header.isEmpty() || header.size != delimiter.size) return null
        if (!delimiter.all { DELIMITER_CELL.matches(it.trim()) }) return null
        return TableStart(header, delimiter.size)
    }

    private fun parseTable(start: Int, table: TableStart): Int {
        val rows = ArrayList<List<TableCell>>()
        rows += table.header.map { TableCell(markdownPlainText(it), header = true) }
        var index = start + 2
        while (index < lines.size) {
            val line = lines[index]
            if (line.isBlank()) break
            if (startsBlock(line)) break
            if (!hasUnescapedPipe(line)) break
            val cells = splitTableRow(line)
            val row = ArrayList<TableCell>(table.delimiterCount)
            for (column in 0 until maxOf(table.delimiterCount, cells.size)) {
                val text = cells.getOrNull(column)
                row += TableCell(if (text == null) "" else markdownPlainText(text))
            }
            rows += row
            index++
        }
        blocks += MdBlock(TableBlock(rows = rows))
        return index
    }

    private fun hasUnescapedPipe(line: String): Boolean {
        var index = 0
        while (index < line.length) {
            val ch = line[index]
            if (ch == '\\') {
                index += 2
                continue
            }
            if (ch == '|') return true
            index++
        }
        return false
    }

    private fun splitTableRow(line: String): List<String> {
        val trimmed = line.trim()
        var start = if (trimmed.startsWith("|")) 1 else 0
        var end = trimmed.length
        if (end > start && trimmed[end - 1] == '|' && (end - 2 < start || trimmed[end - 2] != '\\')) end--
        val cells = ArrayList<String>()
        val current = StringBuilder()
        var index = start
        while (index < end) {
            val ch = trimmed[index]
            if (ch == '\\' && index + 1 < end) {
                if (trimmed[index + 1] == '|') current.append('|') else {
                    current.append('\\')
                    current.append(trimmed[index + 1])
                }
                index += 2
                continue
            }
            if (ch == '|') {
                cells += current.toString().trim()
                current.setLength(0)
                index++
                continue
            }
            current.append(ch)
            index++
        }
        cells += current.toString().trim()
        return cells
    }

    private fun addInlineBlocks(lines: List<String>, kind: TextBlockKind) {
        val raw = joinInlineLines(lines)
        if (raw.isEmpty()) return
        val pieces = parseMdInline(raw, resolveImage)
        for (piece in pieces) {
            when (piece) {
                is MdInlinePiece.Image -> blocks += MdBlock(
                    ImageBlock(
                        source = ImageSource.Resource(piece.resource),
                        altText = piece.alt,
                    ),
                )
                is MdInlinePiece.Text -> {
                    val materialized = materializeMdText(piece.piece) ?: continue
                    blocks += MdBlock(
                        block = TextBlock(
                            text = materialized.text,
                            kind = kind,
                            spans = materialized.spans,
                        ),
                        pendingLinks = materialized.links,
                    )
                }
            }
        }
    }

    private fun joinInlineLines(lines: List<String>): String {
        if (lines.isEmpty()) return ""
        val out = StringBuilder()
        for ((index, line) in lines.withIndex()) {
            if (index == lines.lastIndex) {
                out.append(line)
                break
            }
            var contentEnd = line.length
            while (contentEnd > 0 && line[contentEnd - 1] == ' ') contentEnd--
            val trailingSpaces = line.length - contentEnd
            if (trailingSpaces >= 2) {
                out.append(line, 0, contentEnd)
                out.append(HARD_BREAK)
            } else {
                out.append(line)
                out.append('\n')
            }
        }
        return out.toString()
    }

    private fun stripClosingHashes(content: String): String {
        var text = content.trim()
        val closing = CLOSING_HASHES.find(text)
        if (closing != null) text = text.substring(0, closing.range.first).trimEnd(' ', '\t')
        return text
    }

    private fun matchList(line: String): MdListMatch? {
        val match = LIST_MARKER.matchEntire(line) ?: return null
        val marker = match.groupValues[2]
        val ordered = marker[0].isDigit()
        return MdListMatch(
            indent = match.groupValues[1].length,
            ordered = ordered,
            start = if (ordered) marker.dropLast(1).toInt() else 1,
            text = match.groupValues[4],
        )
    }

    private fun indentColumns(line: String): Int {
        var columns = 0
        for (ch in line) {
            when (ch) {
                ' ' -> columns++
                '\t' -> columns += 4 - (columns % 4)
                else -> return columns
            }
        }
        return columns
    }

    private fun stripIndentColumns(line: String, columns: Int): String {
        var count = 0
        var index = 0
        while (index < line.length && count < columns) {
            when (val ch = line[index]) {
                ' ' -> {
                    count++
                    index++
                }
                '\t' -> {
                    val next = count + 4 - (count % 4)
                    if (next > columns) {
                        return " ".repeat(next - columns) + line.substring(index + 1)
                    }
                    count = next
                    index++
                }
                else -> return line.substring(index)
            }
        }
        return line.substring(index)
    }

    private companion object {
        const val MAX_QUOTE_DEPTH = 100
        val FRONT_MATTER_OPEN = Regex("^---[ \\t]*$")
        val FRONT_MATTER_CLOSE = Regex("^(?:---|\\.\\.\\.)[ \\t]*$")
        val FRONT_MATTER_KEY = Regex("^[A-Za-z0-9_][A-Za-z0-9_. -]*:(?:[ \\t].*)?$")
        val FRONT_MATTER_INDENTED = Regex("^[ \\t]+.*$")
        val FRONT_MATTER_LIST_ITEM = Regex("^-(?:[ \\t].*)?$")
        val FRONT_MATTER_COMMENT = Regex("^#.*$")
        val QUOTE_LINE = Regex("^ {0,3}> ?(.*)$")
        val FENCE_OPEN = Regex("^( {0,3})(`{3,}|~{3,})(.*)$")
        val ATX_HEADING = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?[ \\t]*$")
        val SETEXT_UNDERLINE = Regex("^ {0,3}(=+|-+)[ \\t]*$")
        val THEMATIC_BREAK = Regex("^ {0,3}(?:(?:\\*[ \\t]*){3,}|(?:-[ \\t]*){3,}|(?:_[ \\t]*){3,})$")
        val LIST_MARKER = Regex("^( *)([-+*]|[0-9]{1,9}[.)])(?:([ \\t]+)(.*)|[ \\t]*)$")
        val CLOSING_HASHES = Regex("[ \\t]+#+[ \\t]*$")
        val DELIMITER_CELL = Regex("^:?-+:?$")
    }
}
