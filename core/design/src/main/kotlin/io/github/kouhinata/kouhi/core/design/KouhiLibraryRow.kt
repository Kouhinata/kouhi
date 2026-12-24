package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One library row: cover if any, title, author, optional group, kind and format. */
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
) {
    val colors = KouhiTheme.colors
    val coverShape = RoundedCornerShape(2.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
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
            .padding(horizontal = 2.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 32.dp, height = 44.dp)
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
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Image(
                    painter = painterResource(R.drawable.kouhi_ic_file),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    colorFilter = ColorFilter.tint(colors.gold.copy(alpha = 0.55f)),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            KouhiText(
                text = title,
                style = KouhiType.uiSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 15.625.sp,
                ),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!author.isNullOrBlank()) {
                Spacer(Modifier.height(1.dp))
                KouhiText(
                    text = author,
                    style = KouhiType.caption,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!groupName.isNullOrBlank()) {
                Spacer(Modifier.height(if (author.isNullOrBlank()) 1.dp else 2.dp))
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
        }
        Column(horizontalAlignment = Alignment.End) {
            KouhiText(
                text = kind,
                style = KouhiType.captionItalic.copy(lineHeight = 13.8.sp),
                color = colors.muted,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            KouhiText(
                text = format,
                style = KouhiType.caption.copy(
                    fontWeight = FontWeight.Bold,
                    lineHeight = 13.8.sp,
                ),
                color = colors.goldHi,
                maxLines = 1,
            )
        }
    }
}
