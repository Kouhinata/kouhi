package io.github.kouhinata.kouhi.core.design

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KouhiFontsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = createFontFamilyResolver(context)

    private fun paint(family: FontFamily, weight: FontWeight, style: FontStyle = FontStyle.Normal) = Paint().apply {
        typeface = resolver.resolve(family, weight, style).value as Typeface
        textSize = 100f
    }

    private val sample = "Kouhi membaca 0123456789"

    @Test fun weightAxisChangesTheGlyphs() {
        for (family in listOf(KouhiFonts.serif, KouhiFonts.display)) {
            val regular = paint(family, FontWeight.Normal).measureText(sample)
            assertNotEquals(regular, paint(family, FontWeight.SemiBold).measureText(sample))
        }
    }

    @Test fun italicIsItsOwnDrawing() {
        assertNotEquals(
            paint(KouhiFonts.serif, FontWeight.Normal).measureText(sample),
            paint(KouhiFonts.serif, FontWeight.Normal, FontStyle.Italic).measureText(sample),
        )
    }

    @Test fun charactersOutsideTheSubsetStillDraw() {
        val serif = paint(KouhiFonts.serif, FontWeight.Normal)
        for (text in listOf("Ж", "Ω", "漢")) assertTrue(text, serif.hasGlyph(text) && serif.measureText(text) > 0)
    }
}
