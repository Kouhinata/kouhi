package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Settings panel: `--card` on `--r-m` with a gold heading and an optional muted caption. */
@Composable
fun KouhiPanel(
    header: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.lineSoft, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 13.dp, end = 13.dp, top = 9.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            KouhiText(
                text = header,
                style = KouhiType.panelHeader,
                color = colors.goldHi,
                modifier = Modifier.semantics { heading() },
            )
            if (caption != null) {
                Spacer(Modifier.width(10.dp))
                KouhiText(
                    text = caption,
                    style = KouhiType.panelCaption,
                    color = colors.muted,
                )
            }
        }
        content()
    }
}

/** Read-only information row inside a [KouhiPanel]: 50dp minimum height with a top rule. */
@Composable
fun KouhiInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    note: String? = null,
) {
    val colors = KouhiTheme.colors
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawLine(
                    color = colors.lineRow,
                    start = Offset(0f, stroke / 2f),
                    end = Offset(size.width, stroke / 2f),
                    strokeWidth = stroke,
                )
            },
    ) {
        val valueMaxWidth = maxWidth * 0.56f
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                KouhiText(
                    text = label,
                    style = KouhiType.rowLabel,
                    color = colors.text,
                )
                if (note != null) {
                    Spacer(Modifier.heightIn(min = 2.dp))
                    KouhiText(
                        text = note,
                        style = KouhiType.rowNote,
                        color = colors.muted,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            KouhiText(
                text = value,
                style = KouhiType.rowValue,
                color = colors.muted,
                modifier = Modifier.widthIn(max = valueMaxWidth),
                textAlign = TextAlign.End,
            )
        }
    }
}
