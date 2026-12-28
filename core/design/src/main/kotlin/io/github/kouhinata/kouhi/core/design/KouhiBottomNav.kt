package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The four destinations in the bottom navigation, in mockup order. */
enum class KouhiTab(val labelRes: Int, val iconRes: Int) {
    Library(R.string.nav_library, R.drawable.kouhi_ic_book),
    Discover(R.string.nav_discover, R.drawable.kouhi_ic_compass),
    History(R.string.nav_history, R.drawable.kouhi_ic_history),
    Settings(R.string.nav_settings, R.drawable.kouhi_ic_gear),
}

/**
 * 78dp bottom navigation over `--grad-nav`, with the centre Add seal between
 * Discover and History per the approved mockup.
 */
@Composable
fun KouhiBottomNav(
    selected: KouhiTab,
    onSelect: (KouhiTab) -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to colors.navTop,
                    0.58f to colors.navMid,
                    1f to colors.navBottom,
                ),
            )
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawLine(
                    color = colors.line,
                    start = Offset(0f, stroke / 2f),
                    end = Offset(size.width, stroke / 2f),
                    strokeWidth = stroke,
                )
            }
            .navigationBarsPadding()
            .heightIn(min = 78.dp)
            .padding(start = 4.dp, end = 4.dp, top = 5.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.Top,
    ) {
        KouhiTab.entries.forEachIndexed { index, tab ->
            if (index == 2) {
                KouhiNavAddButton(onClick = onAddClick)
            }
            KouhiNavItem(
                tab = tab,
                selected = tab == selected,
                onClick = { onSelect(tab) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun KouhiNavAddButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    Box(
        modifier = modifier
            .width(64.dp)
            .height(58.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .shadow(
                    elevation = 4.dp,
                    shape = CircleShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.42f),
                    spotColor = Color.Black.copy(alpha = 0.42f),
                )
                .drawBehind {
                    drawCircle(brush = sealBrush(gradients.seal, size))
                    val ring = 2.dp.toPx()
                    drawCircle(
                        color = colors.sealInk.copy(alpha = 0.2f),
                        radius = size.minDimension / 2f - ring / 2f,
                        style = Stroke(width = ring),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.kouhi_ic_plus_bold),
                contentDescription = stringResource(R.string.nav_add),
                modifier = Modifier.size(26.dp),
                colorFilter = ColorFilter.tint(colors.sealInk),
            )
        }
    }
}

@Composable
private fun KouhiNavItem(
    tab: KouhiTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val iconTint = if (selected) colors.goldHi else colors.gold.copy(alpha = 0.82f)
    val labelColor = if (selected) colors.text else colors.muted
    Box(
        modifier = modifier
            .heightIn(min = 58.dp)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .padding(top = 2.dp, bottom = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(tab.iconRes),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                colorFilter = ColorFilter.tint(iconTint),
            )
            Spacer(Modifier.height(3.dp))
            KouhiText(
                text = stringResource(tab.labelRes),
                style = KouhiType.navLabel.cappedAt(LocalDensity.current.fontScale),
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .width(14.dp)
                    .height(2.dp)
                    .background(colors.verm, RoundedCornerShape(1.dp)),
            )
        }
    }
}

/** Five slots are too narrow for labels at 2.0, so nav labels stop growing at 1.3 times. */
private fun TextStyle.cappedAt(fontScale: Float): TextStyle {
    if (fontScale <= MAX_NAV_FONT_SCALE) return this
    val shrink = MAX_NAV_FONT_SCALE / fontScale
    return copy(fontSize = fontSize * shrink, lineHeight = lineHeight * shrink, letterSpacing = letterSpacing * shrink)
}

private const val MAX_NAV_FONT_SCALE = 1.3f
