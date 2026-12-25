package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Gold primary button: 48dp minimum, 4dp corners, gold gradient with an ink label. */
@Composable
fun KouhiCtaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    enabled: Boolean = true,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .shadow(
                elevation = if (enabled) 3.dp else 0.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.45f),
                spotColor = Color.Black.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(gradients.gold.toVerticalBrush(), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                colorFilter = ColorFilter.tint(colors.goldInk),
            )
            Spacer(Modifier.width(8.dp))
        }
        KouhiText(
            text = text,
            style = KouhiType.label.copy(letterSpacing = 0.195.sp),
            color = colors.goldInk,
            maxLines = 1,
        )
    }
}

/** Quiet button: field gradient over a soft rule, 48dp minimum, gold-hi label. */
@Composable
fun KouhiQuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(4.dp)
    val description = contentDescription
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .background(gradients.field.toVerticalBrush(), shape)
            .border(1.dp, colors.lineSoft, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (description != null) this.contentDescription = description }
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                colorFilter = ColorFilter.tint(colors.goldHi),
            )
            Spacer(Modifier.width(6.dp))
        }
        KouhiText(
            text = text,
            style = KouhiType.uiSmall.copy(
                fontWeight = FontWeight.Medium,
                lineHeight = 16.25.sp,
                letterSpacing = 0.0625.sp,
            ),
            color = colors.goldHi,
            maxLines = 1,
        )
    }
}
