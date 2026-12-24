package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Failure notice: recessed card with a vermilion left rule, heading and plain reason lines. */
@Composable
fun KouhiFailBox(
    heading: String,
    modifier: Modifier = Modifier,
    lines: List<String> = emptyList(),
    actions: (@Composable () -> Unit)? = null,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card3)
            .border(1.dp, colors.lineSoft, shape)
            .drawBehind {
                drawRect(
                    color = colors.verm,
                    topLeft = Offset.Zero,
                    size = Size(2.dp.toPx(), size.height),
                )
            }
            .padding(start = 11.dp, end = 11.dp, top = 10.dp, bottom = 8.dp),
    ) {
        KouhiText(
            text = heading,
            style = KouhiType.uiSmall.copy(
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.75.sp,
            ),
            color = colors.verm,
        )
        for (line in lines) {
            Spacer(Modifier.height(2.dp))
            KouhiText(
                text = line,
                style = KouhiType.uiSmall.copy(lineHeight = 18.75.sp),
                color = colors.text,
            )
        }
        if (actions != null) {
            Spacer(Modifier.height(8.dp))
            actions()
        }
    }
}
