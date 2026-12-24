package io.github.kouhinata.kouhi.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Semantic colour tokens from `docs/02-design/tokens.css`.
 * Screens never hard-code a theme colour; they read these through [KouhiTheme].
 */
@Immutable
data class KouhiColors(
    val bg: Color,
    val card: Color,
    val text: Color,
    val muted: Color,
    val gold: Color,
    val goldHi: Color,
    val verm: Color,
    val line: Color,
    val lineSoft: Color,
    val lineRow: Color,
    val washStrong: Color,
    val navTop: Color,
    val navMid: Color,
    val navBottom: Color,
)

/** Lacquer night, the default dark palette. */
val KouhiDarkColors = KouhiColors(
    bg = Color(0xFF06140F),
    card = Color(0xFF103028),
    text = Color(0xFFF2ECD9),
    muted = Color(0xFFA89F80),
    gold = Color(0xFFC89B4A),
    goldHi = Color(0xFFE4BD6E),
    verm = Color(0xFFFF5A36),
    line = Color(0x5CC89B4A),
    lineSoft = Color(0x2EC89B4A),
    lineRow = Color(0x21C89B4A),
    washStrong = Color(0x1FC89B4A),
    navTop = Color(0xFF103127),
    navMid = Color(0xFF0A1F19),
    navBottom = Color(0xFF081812),
)

/** Paper day, the light palette. */
val KouhiLightColors = KouhiColors(
    bg = Color(0xFFF2ECD9),
    card = Color(0xFFFAF4E4),
    text = Color(0xFF0F2A22),
    muted = Color(0xFF5A5948),
    gold = Color(0xFF7A5A1E),
    goldHi = Color(0xFF5E4414),
    verm = Color(0xFFB43620),
    line = Color(0x6B7A5A1E),
    lineSoft = Color(0x337A5A1E),
    lineRow = Color(0x297A5A1E),
    washStrong = Color(0x1C7A5A1E),
    navTop = Color(0xFFFBF5E7),
    navMid = Color(0xFFF3EBD9),
    navBottom = Color(0xFFEDE3CC),
)
