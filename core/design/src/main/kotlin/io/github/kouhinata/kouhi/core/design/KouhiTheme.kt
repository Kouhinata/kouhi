package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale

/** Applies the Kouhi palette: Lacquer night or Paper day, following the device by default. */
@Composable
fun KouhiTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalKouhiColors provides if (darkTheme) KouhiDarkColors else KouhiLightColors,
        LocalKouhiGradients provides if (darkTheme) KouhiDarkGradients else KouhiLightGradients,
        content = content,
    )
}

object KouhiTheme {
    val colors: KouhiColors
        @Composable
        @ReadOnlyComposable
        get() = LocalKouhiColors.current

    val gradients: KouhiGradients
        @Composable
        @ReadOnlyComposable
        get() = LocalKouhiGradients.current
}

internal val LocalKouhiColors = staticCompositionLocalOf { KouhiDarkColors }
internal val LocalKouhiGradients = staticCompositionLocalOf { KouhiDarkGradients }

/** `--topground`: the screen ground with a soft elliptical wash at the top centre. */
fun Modifier.kouhiTopGround(colors: KouhiColors): Modifier = drawBehind {
    drawRect(color = colors.bg)
    val radiusX = size.width * 1.2f
    val radiusY = size.height * 0.38f
    if (radiusX <= 0f || radiusY <= 0f) return@drawBehind
    val verticalScale = radiusY / radiusX
    scale(scaleX = 1f, scaleY = verticalScale, pivot = Offset(size.width / 2f, 0f)) {
        drawRect(
            brush = Brush.radialGradient(
                0f to colors.washStrong,
                0.64f to colors.washStrong.copy(alpha = 0f),
                center = Offset(size.width / 2f, 0f),
                radius = radiusX,
            ),
            topLeft = Offset.Zero,
            size = Size(size.width, size.height / verticalScale),
        )
    }
}
