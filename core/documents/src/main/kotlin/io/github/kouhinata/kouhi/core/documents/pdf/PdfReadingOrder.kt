package io.github.kouhinata.kouhi.core.documents.pdf

import io.github.kouhinata.kouhi.core.model.PageRect
import io.github.kouhinata.kouhi.core.model.TextBox
import io.github.kouhinata.kouhi.core.model.TextLayer

/*
 * Kouhi's own reading order for pages set in columns, shared by both PDF text paths (G5).
 * Characters are never changed (K-04). Only the order of whole line pieces changes, and only when
 * a page clearly has columns; every other page keeps exactly what the engine returned.
 */

/** A run of characters from a PDF engine; [before] is what the engine wrote between it and the last one. */
internal data class PdfWord(val text: String, val rect: PageRect, val before: String = "")

/** Narrowest empty strip, as a fraction of the page width, that can separate two columns. */
private const val MIN_GUTTER = 0.02f

/** Columns of prose are wide; narrower sides are numbers, labels or page references. */
private const val MIN_COLUMN_LINE = 0.18f

private const val MIN_COLUMN_LINES = 3

private const val EDGE_SLACK = 0.002f

internal fun orderedTextLayer(words: List<PdfWord>, suffix: String = ""): TextLayer {
    val pieces = linePieces(words)
    val order = columnOrder(pieces.map { union(it) }, rightToLeft(words))
    val moved = order != null && order != pieces.indices.toList()
    val text = StringBuilder()
    val boxes = ArrayList<TextBox>(words.size)
    (if (moved) order!! else pieces.indices.toList()).forEach { index ->
        pieces[index].forEachIndexed { position, word ->
            // A moved piece starts its own line; everything else keeps the engine's separator.
            text.append(if (moved && position == 0) if (text.isEmpty()) "" else "\n" else word.before)
            val start = text.length
            text.append(word.text)
            boxes += TextBox(start, text.length, word.rect)
        }
    }
    if (!moved) text.append(suffix)
    return TextLayer(text.toString(), boxes)
}

/** Lines as the engine saw them, cut again where a wide gap shows that two columns share a line. */
private fun linePieces(words: List<PdfWord>): List<List<PdfWord>> {
    val pieces = mutableListOf<MutableList<PdfWord>>()
    words.forEach { word ->
        val last = pieces.lastOrNull()?.last()
        val sameLine = last != null && '\n' !in word.before && '\r' !in word.before &&
            word.rect.left - last.rect.right < MIN_GUTTER &&
            word.rect.left > last.rect.left - MIN_GUTTER
        if (sameLine) pieces.last() += word else pieces += mutableListOf(word)
    }
    return pieces
}

private fun union(words: List<PdfWord>) = PageRect(
    words.minOf { it.rect.left },
    words.minOf { it.rect.top },
    words.maxOf { it.rect.right },
    words.maxOf { it.rect.bottom },
)

private fun rightToLeft(words: List<PdfWord>): Boolean {
    var right = 0
    var left = 0
    words.forEach { word ->
        word.text.forEach {
            when (Character.getDirectionality(it)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> right++
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> left++
            }
        }
    }
    return right > left
}

private class Split(val first: List<Int>, val second: List<Int>, val across: List<Int>)

/** Indexes of [rects] in reading order, or null when they do not form columns. */
internal fun columnOrder(rects: List<PageRect>, rightToLeft: Boolean = false): List<Int>? {
    fun order(ids: List<Int>): List<Int>? {
        val split = bestSplit(rects, ids) ?: return null
        val across = split.across.sortedBy { middle(rects[it]) }
        val result = ArrayList<Int>(ids.size)
        var from = Float.NEGATIVE_INFINITY
        // A line over both columns (a heading, a caption) ends the columns above it.
        for (position in 0..across.size) {
            val to = across.getOrNull(position)?.let { middle(rects[it]) } ?: Float.POSITIVE_INFINITY
            val sides = listOf(split.first, split.second).let { if (rightToLeft) it.reversed() else it }
            sides.forEach { side ->
                val band = side.filter { middle(rects[it]) >= from && middle(rects[it]) < to }
                result += order(band) ?: inRows(rects, band)
            }
            across.getOrNull(position)?.let { result += it }
            from = to
        }
        return result
    }
    return order(rects.indices.toList())
}

private fun middle(rect: PageRect) = (rect.top + rect.bottom) / 2f

/** Top to bottom; pieces on one row run left to right even when their tops differ a little. */
private fun inRows(rects: List<PageRect>, ids: List<Int>): List<Int> {
    val rows = mutableListOf<MutableList<Int>>()
    ids.sortedBy { middle(rects[it]) }.forEach { id ->
        val row = rows.lastOrNull()
        val head = row?.first()?.let { rects[it] }
        if (head != null && middle(rects[id]) < head.bottom) row.add(id) else rows.add(mutableListOf(id))
    }
    return rows.flatMap { row -> row.sortedBy { rects[it].left } }
}

private fun bestSplit(rects: List<PageRect>, ids: List<Int>): Split? {
    if (ids.size < MIN_COLUMN_LINES * 2) return null
    var best: Split? = null
    var bestScore = Int.MIN_VALUE
    ids.map { rects[it].right }.distinct().forEach { edge ->
        val first = ids.filter { rects[it].right <= edge + EDGE_SLACK }
        val second = ids.filter { rects[it].left >= edge + MIN_GUTTER }
        val across = ids.size - first.size - second.size
        val score = minOf(first.size, second.size) - across
        if (score > bestScore && across * 2 < ids.size &&
            isColumn(rects, first) && isColumn(rects, second) && sideBySide(rects, first, second)
        ) {
            bestScore = score
            val used = HashSet<Int>(first).apply { addAll(second) }
            best = Split(first, second, ids.filterNot { it in used })
        }
    }
    return best
}

private fun isColumn(rects: List<PageRect>, ids: List<Int>): Boolean {
    if (ids.size < MIN_COLUMN_LINES) return false
    val widths = ids.map { rects[it].right - rects[it].left }.sorted()
    return widths[widths.size / 2] >= MIN_COLUMN_LINE
}

/** Columns run next to each other; text above other text is not two columns. */
private fun sideBySide(rects: List<PageRect>, first: List<Int>, second: List<Int>): Boolean {
    val top = maxOf(first.minOf { rects[it].top }, second.minOf { rects[it].top })
    val bottom = minOf(first.maxOf { rects[it].bottom }, second.maxOf { rects[it].bottom })
    val shorter = minOf(
        first.maxOf { rects[it].bottom } - first.minOf { rects[it].top },
        second.maxOf { rects[it].bottom } - second.minOf { rects[it].top },
    )
    return bottom - top > shorter / 2f
}
