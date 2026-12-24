@file:OptIn(ExperimentalTextApi::class)

package io.github.kouhinata.kouhi.core.design

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/**
 * `--font-serif` and `--font-display` of TOKENS.md, from the bundled variable fonts.
 * Characters outside Latin fall back to the system fonts.
 */
object KouhiFonts {
    private val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold)

    private fun variable(resource: Int, weight: FontWeight, style: FontStyle = FontStyle.Normal) =
        Font(resource, weight, style, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

    val serif = FontFamily(
        weights.map { variable(R.font.noto_serif, it) } +
            weights.map { variable(R.font.noto_serif_italic, it, FontStyle.Italic) },
    )

    val display = FontFamily(weights.map { variable(R.font.noto_serif_display, it) })
}
