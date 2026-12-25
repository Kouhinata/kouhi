package io.github.kouhinata.kouhi.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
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
    fun darkExtendedTokensMatchTokensCss() {
        val colors = KouhiDarkColors
        assertEquals(Color(0xFF030C08), colors.bgDeep)
        assertEquals(Color(0xFF153A2F), colors.card2)
        assertEquals(Color(0xFF0C241D), colors.card3)
        assertEquals(Color(0xFF0E2A22), colors.field)
        assertEquals(Color(0xFF0C261F), colors.field2)
        assertEquals(Color(0xFF9A9078), colors.faint)
        assertEquals(Color(0xFF0F2A22), colors.ink)
        assertEquals(Color(0xFFBF8F3D), colors.goldLo)
        assertEquals(Color(0xFF1B1204), colors.goldInk)
        assertEquals(Color(0xFFC89B4A), colors.goldBright)
        assertEquals(Color(0xFFFF5A36), colors.vermBright)
        assertEquals(Color(0xFFD9FF5C), colors.lime)
        assertEquals(Color(0xFFE4BD6E), colors.focus)
        assertEquals(Color(0xFFFF6B49), colors.seal1)
        assertEquals(Color(0xFFF24A27), colors.seal2)
        assertEquals(Color(0xFFD63C1B), colors.seal3)
        assertEquals(Color(0xFF0B140F), colors.sealInk)
        assertEquals(Color(0x1CC89B4A), colors.lineRowSoft)
        assertEquals(Color(0x14C89B4A), colors.wash)
        assertEquals(Color(0x33C89B4A), colors.washPress)
        assertEquals(Color(0x29F2ECD9), colors.barTrack)
        assertEquals(Color(0x47F2ECD9), colors.barTrackStrong)
        assertEquals(Color(0xBD020A07), colors.scrim)
        assertEquals(Color(0xAD020A07), colors.sheetScrim)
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
    fun lightExtendedTokensMatchTokensCss() {
        val colors = KouhiLightColors
        assertEquals(Color(0xFFE6DDC4), colors.bgDeep)
        assertEquals(Color(0xFFFFF9ED), colors.card2)
        assertEquals(Color(0xFFEDE4CE), colors.card3)
        assertEquals(Color(0xFFF0E8D6), colors.field)
        assertEquals(Color(0xFFEAE0CA), colors.field2)
        assertEquals(Color(0xFF6B6552), colors.faint)
        assertEquals(Color(0xFF0F2A22), colors.ink)
        assertEquals(Color(0xFF6B4E16), colors.goldLo)
        assertEquals(Color(0xFF1B1204), colors.goldInk)
        assertEquals(Color(0xFFC89B4A), colors.goldBright)
        assertEquals(Color(0xFFFF5A36), colors.vermBright)
        assertEquals(Color(0xFF4F6B00), colors.lime)
        assertEquals(Color(0xFF5E4414), colors.focus)
        assertEquals(Color(0xFFFF6B49), colors.seal1)
        assertEquals(Color(0xFFF24A27), colors.seal2)
        assertEquals(Color(0xFFD63C1B), colors.seal3)
        assertEquals(Color(0xFF0B140F), colors.sealInk)
        assertEquals(Color(0x1F7A5A1E), colors.lineRowSoft)
        assertEquals(Color(0x127A5A1E), colors.wash)
        assertEquals(Color(0x2E7A5A1E), colors.washPress)
        assertEquals(Color(0x290F2A22), colors.barTrack)
        assertEquals(Color(0x420F2A22), colors.barTrackStrong)
        assertEquals(Color(0x730F2A22), colors.scrim)
        assertEquals(Color(0x6B0F2A22), colors.sheetScrim)
    }

    @Test
    fun gradientsMatchTokensCss() {
        val dark = KouhiDarkGradients
        assertEquals(listOf(0f to Color(0xFFE6BE72), 0.56f to Color(0xFFC89B4A), 1f to Color(0xFFB08036)), dark.gold)
        assertEquals(listOf(0f to Color(0xFFFF6B49), 0.62f to Color(0xFFF24A27), 1f to Color(0xFFD63C1B)), dark.seal)
        assertEquals(listOf(0f to Color(0xFF1A4638), 0.46f to Color(0xFF0F2C24), 1f to Color(0xFF081C16)), dark.sheet)
        assertEquals(listOf(0f to Color(0xFF133529), 1f to Color(0xFF0E2A22)), dark.field)
        assertEquals(listOf(0f to Color(0xFF163D31), 0.58f to Color(0xFF0F2C24), 1f to Color(0xFF0B231C)), dark.panel)

        val light = KouhiLightGradients
        assertEquals(dark.gold, light.gold)
        assertEquals(dark.seal, light.seal)
        assertEquals(listOf(0f to Color(0xFFFFF9ED), 0.46f to Color(0xFFF4ECDA), 1f to Color(0xFFEDE3CC)), light.sheet)
        assertEquals(listOf(0f to Color(0xFFFFFBF1), 1f to Color(0xFFF5EEDC)), light.field)
        assertEquals(listOf(0f to Color(0xFFFFF9ED), 0.58f to Color(0xFFF6EFDF), 1f to Color(0xFFEEE5D0)), light.panel)
    }

    @Test
    fun nightAndDayAreDifferentThemes() {
        assertNotEquals(KouhiDarkColors, KouhiLightColors)
        assertNotEquals(KouhiDarkGradients, KouhiLightGradients)
    }

    @Test
    fun typeRolesUseTheBundledFamilies() {
        assertEquals(KouhiFonts.display, KouhiType.displayXl.fontFamily)
        assertEquals(34f, KouhiType.displayXl.fontSize.value, 0f)
        assertEquals(KouhiFonts.serif, KouhiType.emptyBody.fontFamily)
        assertEquals(FontStyle.Italic, KouhiType.emptyBody.fontStyle)
        assertEquals(KouhiFonts.display, KouhiType.title.fontFamily)
        assertEquals(20f, KouhiType.title.fontSize.value, 0f)
        assertEquals(23f, KouhiType.title.lineHeight.value, 0f)
        assertEquals(FontWeight.Medium, KouhiType.title.fontWeight)
        assertEquals(15.5f, KouhiType.heading.fontSize.value, 0f)
        assertEquals(FontWeight.SemiBold, KouhiType.heading.fontWeight)
        assertEquals(15f, KouhiType.body.fontSize.value, 0f)
        assertEquals(21.75f, KouhiType.body.lineHeight.value, 0f)
        assertEquals(15.9f, KouhiType.prose.fontSize.value, 0f)
        assertEquals(13.5f, KouhiType.ui.fontSize.value, 0f)
        assertEquals(FontWeight.Medium, KouhiType.ui.fontWeight)
        assertEquals(13f, KouhiType.label.fontSize.value, 0f)
        assertEquals(12.5f, KouhiType.uiSmall.fontSize.value, 0f)
        assertEquals(11.5f, KouhiType.caption.fontSize.value, 0f)
        assertEquals(FontStyle.Italic, KouhiType.captionItalic.fontStyle)
        assertEquals(10.5f, KouhiType.micro.fontSize.value, 0f)
        assertEquals(1.365f, KouhiType.micro.letterSpacing.value, 0.0005f)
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
