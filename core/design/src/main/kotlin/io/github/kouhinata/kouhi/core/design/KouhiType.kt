package io.github.kouhinata.kouhi.core.design

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Type roles from the typography table in `docs/02-design/TOKENS.md`.
 * Titles use [KouhiFonts.display]; readable interface text uses [KouhiFonts.serif].
 */
object KouhiType {
    /** Display XL: 34 / 1.05, 500 display, -0.005em. Screen titles. */
    val displayXl = TextStyle(
        fontFamily = KouhiFonts.display,
        fontWeight = FontWeight.Medium,
        fontSize = 34.sp,
        lineHeight = 35.7.sp,
        letterSpacing = (-0.17f).sp,
    )

    /** Screen subtitle: 12.5 / 1.45 italic serif. */
    val screenSubtitle = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Italic,
        fontSize = 12.5.sp,
        lineHeight = 18.125.sp,
    )

    /** Micro wordmark: 10.5 / 1, 600 display, 0.13em caps. */
    val wordmark = TextStyle(
        fontFamily = KouhiFonts.display,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.5.sp,
        lineHeight = 10.5.sp,
        letterSpacing = 1.365f.sp,
    )

    /** Bottom nav label: 11 / 1.1, 500 serif, 0.01em. */
    val navLabel = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 12.1.sp,
        letterSpacing = 0.11f.sp,
    )

    /** Empty-state heading: 16 serif semibold. */
    val emptyTitle = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.8.sp,
    )

    /** Empty-state explanation: italic 12.5 / 1.5 serif. */
    val emptyBody = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Italic,
        fontSize = 12.5.sp,
        lineHeight = 18.75.sp,
    )

    /** Settings panel heading: 600 13 / 1.25 serif. */
    val panelHeader = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.25.sp,
    )

    /** Settings panel caption: italic 11.5 / 1.25 serif. */
    val panelCaption = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Italic,
        fontSize = 11.5.sp,
        lineHeight = 14.375.sp,
    )

    /** Information row label: 500 12.5 / 1.3 serif. */
    val rowLabel = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 16.25.sp,
    )

    /** Note under a row label: italic 11.5 / 1.35 serif. */
    val rowNote = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Italic,
        fontSize = 11.5.sp,
        lineHeight = 15.525.sp,
    )

    /** Information row value: 11.5 / 1.3 serif. */
    val rowValue = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 14.95.sp,
    )

    /** Display L: 31 / 1.08, 500 display, -0.005em. Reading chapter titles. */
    val displayL = TextStyle(
        fontFamily = KouhiFonts.display,
        fontWeight = FontWeight.Medium,
        fontSize = 31.sp,
        lineHeight = 33.48.sp,
        letterSpacing = (-0.155f).sp,
    )

    /** Display M: 26 / 1.04, 500 display, -0.005em. Feature and detail titles. */
    val displayM = TextStyle(
        fontFamily = KouhiFonts.display,
        fontWeight = FontWeight.Medium,
        fontSize = 26.sp,
        lineHeight = 27.04.sp,
        letterSpacing = (-0.13f).sp,
    )

    /** Title: 20 / 1.15, 500 display. Sheet and dialog titles. */
    val title = TextStyle(
        fontFamily = KouhiFonts.display,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 23.sp,
    )

    /** Heading: 15.5 / 1.25, 600 serif. List titles and section headings. */
    val heading = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.5.sp,
        lineHeight = 19.375.sp,
    )

    /** Body: 15 / 1.45, 400 serif. General UI copy. */
    val body = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.75.sp,
    )

    /** Prose: 15.9 / 1.56, 400 serif. Reading pages only. */
    val prose = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.9.sp,
        lineHeight = 24.804.sp,
    )

    /** UI: 13.5 / 1.25, 500 serif, 0.005em. Buttons, tabs and fields. */
    val ui = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 16.875.sp,
        letterSpacing = 0.0675.sp,
    )

    /** Label: 13 / 1.2, 600 serif. Compact buttons and chips. */
    val label = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 15.6.sp,
    )

    /** UI small: 12.5 / 1.3, 400 serif. Secondary rows and helper lines. */
    val uiSmall = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 16.25.sp,
    )

    /** Caption: 11.5 / 1.3, 400 serif. Metadata, times and counts. */
    val caption = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 14.95.sp,
    )

    /** Caption italic: 11.5 / 1.3, 400 italic serif. Secondary metadata and subtitles. */
    val captionItalic = TextStyle(
        fontFamily = KouhiFonts.serif,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Italic,
        fontSize = 11.5.sp,
        lineHeight = 14.95.sp,
    )

    /** Micro: 10.5 / 1, 600 display, 0.13em caps. Wordmark and small labels. */
    val micro = TextStyle(
        fontFamily = KouhiFonts.display,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.5.sp,
        lineHeight = 10.5.sp,
        letterSpacing = 1.365f.sp,
    )
}
