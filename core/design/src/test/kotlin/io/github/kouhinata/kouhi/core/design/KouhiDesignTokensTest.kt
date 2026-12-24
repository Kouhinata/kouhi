package io.github.kouhinata.kouhi.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KouhiDesignTokensTest {
    @Test
    fun darkPaletteMatchesTokensCss() {
        val colors = KouhiDarkColors
        assertEquals(Color(0xFF06140F), colors.bg)
        assertEquals(Color(0xFF103028), colors.card)
        assertEquals(Color(0xFFF2ECD9), colors.text)
        assertEquals(Color(0xFFA89F80), colors.muted)
        assertEquals(Color(0xFFC89B4A), colors.gold)
        assertEquals(Color(0xFFE4BD6E), colors.goldHi)
        assertEquals(Color(0xFFFF5A36), colors.verm)
        assertEquals(Color(0x5CC89B4A), colors.line)
        assertEquals(Color(0x2EC89B4A), colors.lineSoft)
        assertEquals(Color(0x21C89B4A), colors.lineRow)
        assertEquals(Color(0x1FC89B4A), colors.washStrong)
        assertEquals(Color(0xFF103127), colors.navTop)
        assertEquals(Color(0xFF0A1F19), colors.navMid)
        assertEquals(Color(0xFF081812), colors.navBottom)
    }

    @Test
    fun lightPaletteMatchesTokensCss() {
        val colors = KouhiLightColors
        assertEquals(Color(0xFFF2ECD9), colors.bg)
        assertEquals(Color(0xFFFAF4E4), colors.card)
        assertEquals(Color(0xFF0F2A22), colors.text)
        assertEquals(Color(0xFF5A5948), colors.muted)
        assertEquals(Color(0xFF7A5A1E), colors.gold)
        assertEquals(Color(0xFF5E4414), colors.goldHi)
        assertEquals(Color(0xFFB43620), colors.verm)
        assertEquals(Color(0x6B7A5A1E), colors.line)
        assertEquals(Color(0x337A5A1E), colors.lineSoft)
        assertEquals(Color(0x297A5A1E), colors.lineRow)
        assertEquals(Color(0x1C7A5A1E), colors.washStrong)
        assertEquals(Color(0xFFFBF5E7), colors.navTop)
        assertEquals(Color(0xFFF3EBD9), colors.navMid)
        assertEquals(Color(0xFFEDE3CC), colors.navBottom)
    }

    @Test
    fun nightAndDayAreDifferentThemes() {
        assertNotEquals(KouhiDarkColors, KouhiLightColors)
    }

    @Test
    fun typeRolesUseTheBundledFamilies() {
        assertEquals(KouhiFonts.display, KouhiType.displayXl.fontFamily)
        assertEquals(34f, KouhiType.displayXl.fontSize.value, 0f)
        assertEquals(KouhiFonts.serif, KouhiType.emptyBody.fontFamily)
        assertEquals(FontStyle.Italic, KouhiType.emptyBody.fontStyle)
    }

    @Test
    fun bottomNavTabsStayInMockupOrder() {
        assertEquals(
            listOf(KouhiTab.Library, KouhiTab.Discover, KouhiTab.History, KouhiTab.Settings),
            KouhiTab.entries.toList(),
        )
    }

    @Test
    fun everyTabHasItsOwnLabelAndIcon() {
        val tabs = KouhiTab.entries
        assertEquals(4, tabs.size)
        assertEquals(tabs.size, tabs.map { it.labelRes }.toSet().size)
        assertEquals(tabs.size, tabs.map { it.iconRes }.toSet().size)
        assertTrue(tabs.all { it.labelRes != 0 && it.iconRes != 0 })
    }
}
