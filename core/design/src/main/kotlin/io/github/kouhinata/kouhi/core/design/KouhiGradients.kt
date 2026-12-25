package io.github.kouhinata.kouhi.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Colour stops for the gradients in `docs/02-design/tokens.css`. */
@Immutable
data class KouhiGradients(
    val gold: List<Pair<Float, Color>>,
    val seal: List<Pair<Float, Color>>,
    val sheet: List<Pair<Float, Color>>,
    val field: List<Pair<Float, Color>>,
    val panel: List<Pair<Float, Color>>,
)

private val goldStops = listOf(
    0f to Color(0xFFE6BE72),
    0.56f to Color(0xFFC89B4A),
    1f to Color(0xFFB08036),
)

private val sealStops = listOf(
    0f to Color(0xFFFF6B49),
    0.62f to Color(0xFFF24A27),
    1f to Color(0xFFD63C1B),
)

/** Lacquer night gradients. The gold and seal metal stay constant on both themes. */
val KouhiDarkGradients = KouhiGradients(
    gold = goldStops,
    seal = sealStops,
    sheet = listOf(
        0f to Color(0xFF1A4638),
        0.46f to Color(0xFF0F2C24),
        1f to Color(0xFF081C16),
    ),
    field = listOf(
        0f to Color(0xFF133529),
        1f to Color(0xFF0E2A22),
    ),
    panel = listOf(
        0f to Color(0xFF163D31),
        0.58f to Color(0xFF0F2C24),
        1f to Color(0xFF0B231C),
    ),
)

/** Paper day gradients. */
val KouhiLightGradients = KouhiGradients(
    gold = goldStops,
    seal = sealStops,
    sheet = listOf(
        0f to Color(0xFFFFF9ED),
        0.46f to Color(0xFFF4ECDA),
        1f to Color(0xFFEDE3CC),
    ),
    field = listOf(
        0f to Color(0xFFFFFBF1),
        1f to Color(0xFFF5EEDC),
    ),
    panel = listOf(
        0f to Color(0xFFFFF9ED),
        0.58f to Color(0xFFF6EFDF),
        1f to Color(0xFFEEE5D0),
    ),
)

internal fun List<Pair<Float, Color>>.toVerticalBrush(): Brush =
    Brush.verticalGradient(*toTypedArray())

/** The seal gradient runs at 160deg, matching `--grad-seal`. */
internal fun sealBrush(stops: List<Pair<Float, Color>>, size: Size): Brush =
    Brush.linearGradient(
        colorStops = stops.toTypedArray(),
        start = Offset(size.width * 0.281f, size.height * -0.102f),
        end = Offset(size.width * 0.719f, size.height * 1.102f),
    )
