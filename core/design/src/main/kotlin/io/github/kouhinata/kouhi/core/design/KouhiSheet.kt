package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Bottom sheet over a scrim: 14dp top corners, sheet gradient, handle, display title,
 * italic subtitle and a 48dp close button. Content scrolls inside when it grows tall;
 * an optional footer stays pinned under the scrolling body. A long list goes in [lazyContent],
 * which replaces [content] and only composes the rows on screen.
 */
@Composable
fun KouhiSheet(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    closeContentDescription: String,
    modifier: Modifier = Modifier,
    showClose: Boolean = true,
    dismissOnScrim: Boolean = true,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    lazyContent: (LazyListScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.sheetScrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = closeContentDescription.takeIf { dismissOnScrim },
                    onClick = { if (dismissOnScrim) onDismiss() },
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .shadow(
                    elevation = 18.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.75f),
                    spotColor = Color.Black.copy(alpha = 0.75f),
                )
                .clip(shape)
                .background(gradients.sheet.toVerticalBrush())
                .border(1.dp, colors.line, shape)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                }
                .navigationBarsPadding()
                .imePadding()
                .padding(top = 8.dp, bottom = 26.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 8.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .background(colors.line, RoundedCornerShape(4.dp)),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    KouhiText(
                        text = title,
                        style = KouhiType.title,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(3.dp))
                    KouhiText(
                        text = subtitle,
                        style = KouhiType.captionItalic.copy(lineHeight = 16.1.sp),
                        color = colors.muted,
                    )
                }
                if (showClose) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .semantics { contentDescription = closeContentDescription },
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.kouhi_ic_close),
                            contentDescription = null,
                            modifier = Modifier.size(21.dp),
                            colorFilter = ColorFilter.tint(colors.goldHi),
                        )
                    }
                }
            }
            val pinnedFooter = footer
            if (lazyContent != null) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    content = lazyContent,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (pinnedFooter != null) {
                                Modifier.weight(1f, fill = false)
                            } else {
                                Modifier
                            },
                        )
                        .verticalScroll(rememberScrollState()),
                    content = content,
                )
            }
            if (pinnedFooter != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.lineSoft),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 10.dp),
                    content = pinnedFooter,
                )
            }
        }
    }
}

/** One choice inside a [KouhiSheet]: 40dp icon tile, title over a caption, chevron. */
@Composable
fun KouhiSheetOptionRow(
    title: String,
    subtitle: String,
    iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val tileShape = RoundedCornerShape(6.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.55f)
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(tileShape)
                .background(gradients.field.toVerticalBrush(), tileShape)
                .border(1.dp, colors.lineSoft, tileShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                colorFilter = ColorFilter.tint(colors.goldHi),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            KouhiText(
                text = title,
                style = KouhiType.body.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            Spacer(Modifier.height(2.dp))
            KouhiText(
                text = subtitle,
                style = KouhiType.caption.copy(lineHeight = 16.1.sp),
                color = colors.muted,
            )
        }
        Image(
            painter = painterResource(R.drawable.kouhi_ic_chevron),
            contentDescription = null,
            modifier = Modifier.size(17.dp),
            colorFilter = ColorFilter.tint(colors.gold.copy(alpha = 0.8f)),
        )
    }
}

/** Centred italic helper note at the foot of a [KouhiSheet]. */
@Composable
fun KouhiSheetNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp)
            .heightIn(min = 38.dp),
        contentAlignment = Alignment.Center,
    ) {
        KouhiText(
            text = text,
            style = KouhiType.uiSmall.copy(
                fontStyle = FontStyle.Italic,
                lineHeight = 17.5.sp,
            ),
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}
