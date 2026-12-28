package io.github.kouhinata.kouhi.feature.reader

/* Sizing for page pictures, kept free of Android so it can be unit tested (T-204). */

/** Largest slice height drawn as one bitmap; very tall strips are drawn as several slices. */
internal const val MAX_SLICE_HEIGHT = 2048

private const val MAX_PAGE_PIXELS = 12_000_000L

/**
 * The power of two a picture of [width] x [height] is shrunk by: never below [targetWidth]
 * unless that is needed to stay inside the memory budget.
 */
internal fun pageSampleSize(width: Int, height: Int, targetWidth: Int): Int {
    var sample = 1
    while (targetWidth > 0 && width / (sample * 2) >= targetWidth) sample *= 2
    while ((width.toLong() / sample) * (height.toLong() / sample) > MAX_PAGE_PIXELS) sample *= 2
    return sample
}

/** Top and height of each slice of a picture [height] pixels tall. */
internal fun pageSlices(height: Int): List<Pair<Int, Int>> =
    (0 until height step MAX_SLICE_HEIGHT).map { top -> top to minOf(MAX_SLICE_HEIGHT, height - top) }
