package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The tag chips a library row shows, plus how many tags are folded into the +N chip. */
internal data class LibraryRowTags(
    val visible: List<String>,
    val moreCount: Int,
)

/** Keeps up to [max] non-blank tags in order and counts the rest for the +N chip (T-105). */
internal fun libraryRowTags(tags: List<String>, max: Int = 2): LibraryRowTags {
    val cleaned = tags.map { it.trim() }.filter { it.isNotEmpty() }
    val safeMax = max.coerceAtLeast(0)
    val visible = cleaned.take(safeMax)
    return LibraryRowTags(visible = visible, moreCount = cleaned.size - visible.size)
}

/**
 * One library row approved for T-105: 40 × 56 cover or lacquer jacket, title, author when known,
 * group label, status and up to two tag chips with +N, and the right column with kind plus
 * progress percent and bar when progress exists, otherwise the format.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KouhiLibraryRow(
    title: String,
    kind: String,
    format: String,
    modifier: Modifier = Modifier,
    author: String? = null,
    groupName: String? = null,
    cover: ImageBitmap? = null,
    showDivider: Boolean = true,
    status: String? = null,
    tags: List<String> = emptyList(),
    progressPercent: Int? = null,
) {
    val colors = KouhiTheme.colors
    val coverShape = RoundedCornerShape(2.dp)
    val rowTags = libraryRowTags(tags)
    // At large font the 64dp right column cuts "Comic" and "FOLDER", so its text moves under the title.
    val largeFont = LocalDensity.current.fontScale >= 1.5f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .drawBehind {
                if (showDivider) {
                    val stroke = 1.dp.toPx()
                    drawLine(
                        color = colors.lineRow,
                        start = Offset(0f, size.height - stroke / 2f),
                        end = Offset(size.width, size.height - stroke / 2f),
                        strokeWidth = stroke,
                    )
                }
            }
            .padding(horizontal = 2.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 40.dp, height = 56.dp)
                .shadow(
                    elevation = 4.dp,
                    shape = coverShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.65f),
                    spotColor = Color.Black.copy(alpha = 0.65f),
                )
                .clip(coverShape)
                .background(colors.card3)
                .border(1.dp, colors.line, coverShape),
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                LacquerJacket(modifier = Modifier.fillMaxSize())
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            KouhiText(
                text = title,
                style = KouhiType.heading,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (largeFont) {
                LibraryRowKindLine(kind = kind, format = format, progressPercent = progressPercent)
            }
            if (!author.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                KouhiText(
                    text = author,
                    style = KouhiType.uiSmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!groupName.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.kouhi_ic_folder),
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        colorFilter = ColorFilter.tint(colors.gold),
                    )
                    KouhiText(
                        text = groupName,
                        style = KouhiType.caption.copy(fontWeight = FontWeight.Medium),
                        color = colors.goldHi,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!status.isNullOrBlank() || rowTags.visible.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!status.isNullOrBlank()) {
                        LibraryChip(
                            text = status,
                            iconRes = R.drawable.kouhi_ic_flag,
                            accent = true,
                        )
                    }
                    for (tag in rowTags.visible) {
                        LibraryChip(
                            text = tag,
                            iconRes = R.drawable.kouhi_ic_tag,
                        )
                    }
                    if (rowTags.moreCount > 0) {
                        LibraryChip(
                            text = stringResource(R.string.library_row_more_tags, rowTags.moreCount),
                            iconRes = null,
                        )
                    }
                }
            }
        }
        if (!largeFont) {
            Column(
                modifier = Modifier.width(64.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                KouhiText(
                    text = kind,
                    style = KouhiType.captionItalic.copy(lineHeight = 12.65.sp),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (progressPercent != null) {
                    val percent = progressPercent.coerceIn(0, 100)
                    KouhiText(
                        text = stringResource(R.string.library_row_percent, percent),
                        style = KouhiType.ui.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.goldHi,
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .width(56.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.barTrack),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(percent / 100f)
                                .background(colors.verm),
                        )
                    }
                } else if (format.isNotBlank()) {
                    KouhiText(
                        text = format,
                        style = KouhiType.caption.copy(
                            fontWeight = FontWeight.Bold,
                            lineHeight = 13.8.sp,
                            letterSpacing = 0.23.sp,
                        ),
                        color = colors.goldHi,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Kind with format or progress as one wrapping line, used instead of the right column at large font. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryRowKindLine(kind: String, format: String, progressPercent: Int?) {
    val colors = KouhiTheme.colors
    val detail = if (progressPercent != null) {
        stringResource(R.string.library_row_percent, progressPercent.coerceIn(0, 100))
    } else {
        format
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        KouhiText(text = kind, style = KouhiType.captionItalic, color = colors.muted)
        if (detail.isNotBlank()) {
            KouhiText(text = "·", style = KouhiType.caption, color = colors.muted)
            KouhiText(
                text = detail,
                style = KouhiType.caption.copy(fontWeight = FontWeight.Bold),
                color = colors.goldHi,
            )
        }
    }
}

@Composable
private fun LibraryChip(
    text: String,
    iconRes: Int?,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(4.dp)
    val contentColor = if (accent) colors.goldHi else colors.muted
    Row(
        modifier = modifier
            .heightIn(min = 26.dp)
            .clip(shape)
            .background(colors.field)
            .border(1.dp, if (accent) colors.line else colors.lineSoft, shape)
            .padding(horizontal = if (iconRes == null) 7.dp else 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                colorFilter = ColorFilter.tint(contentColor),
            )
        }
        KouhiText(
            text = text,
            style = KouhiType.caption.copy(
                fontWeight = FontWeight.SemiBold,
                lineHeight = 14.375.sp,
            ),
            color = contentColor,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The approved placeholder for a title without a cover: a lacquer jacket with a spine line and
 * three blind-stamped rules, from the T-105 mockup. Never a broken image or an invented cover.
 */
@Composable
private fun LacquerJacket(modifier: Modifier = Modifier) {
    val dark = KouhiTheme.colors.bg.luminance() < 0.5f
    val stops = if (dark) {
        arrayOf(
            0f to Color(0xFF1D4A3C),
            0.55f to Color(0xFF0C241D),
            1f to Color(0xFF103028),
        )
    } else {
        arrayOf(
            0f to Color(0xFF2C6B56),
            0.55f to Color(0xFF143B30),
            1f to Color(0xFF1B4638),
        )
    }
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.linearGradient(
                *stops,
                start = Offset(size.width * 0.25f, 0f),
                end = Offset(size.width * 0.75f, size.height),
            ),
        )
        val spineX = 5.dp.toPx()
        drawRect(
            color = Color(0x40F2ECD9),
            topLeft = Offset(spineX, 0f),
            size = Size(1.dp.toPx(), size.height),
        )
        val lineLeft = 11.dp.toPx()
        val lineWidth = (size.width - lineLeft - 7.dp.toPx()).coerceAtLeast(0f)
        drawRect(
            color = Color(0x8CE4BD6E),
            topLeft = Offset(lineLeft, 14.dp.toPx()),
            size = Size(lineWidth, 2.dp.toPx()),
        )
        drawRect(
            color = Color(0x38F2ECD9),
            topLeft = Offset(lineLeft, 21.dp.toPx()),
            size = Size(lineWidth, 1.dp.toPx()),
        )
        drawRect(
            color = Color(0x24F2ECD9),
            topLeft = Offset(lineLeft, 28.dp.toPx()),
            size = Size(lineWidth, 1.dp.toPx()),
        )
    }
}
