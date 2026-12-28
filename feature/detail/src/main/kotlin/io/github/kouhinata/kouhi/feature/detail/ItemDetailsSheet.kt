package io.github.kouhinata.kouhi.feature.detail

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kouhinata.kouhi.core.design.KouhiCtaButton
import io.github.kouhinata.kouhi.core.design.KouhiQuietButton
import io.github.kouhinata.kouhi.core.design.KouhiSheet
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType

/** The title the details footer can open; null unless details for a title are loaded (T-202). */
internal fun detailsOpenId(state: ItemDetailsUiState): Long? =
    (state as? ItemDetailsUiState.Loaded)?.details?.takeIf { it.canOpen }?.id

/**
 * Title details sheet over Library or Select mode (FR-006, T-108): title, optional byline
 * and a facts card holding only the stored fields that exist. Once loaded, a pinned footer
 * button opens the title in the reader (FR-010, T-202); X, scrim and Back close, and
 * closing changes nothing in the library.
 */
@Composable
fun ItemDetailsSheet(
    state: ItemDetailsUiState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state is ItemDetailsUiState.Closed) return
    val colors = KouhiTheme.colors
    val openId = detailsOpenId(state)
    BackHandler(enabled = true, onBack = onDismiss)
    KouhiSheet(
        title = stringResource(R.string.detail_title),
        subtitle = stringResource(R.string.detail_subtitle),
        onDismiss = onDismiss,
        closeContentDescription = stringResource(R.string.detail_close),
        modifier = modifier,
        footer = if (openId != null) {
            {
                KouhiCtaButton(
                    text = stringResource(R.string.detail_open),
                    onClick = { onOpen(openId) },
                    iconRes = R.drawable.kouhi_ic_detail_open,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            null
        },
    ) {
        when (state) {
            ItemDetailsUiState.Closed -> Unit
            is ItemDetailsUiState.Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp),
                ) {
                    KouhiText(
                        text = stringResource(R.string.detail_loading),
                        style = KouhiType.body,
                        color = colors.muted,
                    )
                }
            }
            is ItemDetailsUiState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val detail = state.detail
                    val message = when {
                        state.missing -> stringResource(R.string.detail_missing)
                        detail != null -> stringResource(R.string.detail_error_detail, detail)
                        else -> stringResource(R.string.detail_error)
                    }
                    KouhiText(
                        text = message,
                        style = KouhiType.body,
                        color = if (state.missing) colors.muted else colors.verm,
                    )
                    if (!state.missing) {
                        KouhiQuietButton(
                            text = stringResource(R.string.detail_retry),
                            onClick = onRetry,
                        )
                    }
                }
            }
            is ItemDetailsUiState.Loaded -> ItemDetailsBody(details = state.details)
        }
    }
}

@Composable
private fun ItemDetailsBody(
    details: ItemDetailsUi,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val largeFont = LocalDensity.current.fontScale >= 1.5f
    val titleStyle = KouhiType.displayM.copy(
        fontSize = 22.sp,
        lineHeight = 25.96.sp,
        letterSpacing = (-0.11f).sp,
    )
    val bylineStyle = KouhiType.captionItalic.copy(
        fontSize = 13.5.sp,
        lineHeight = 18.225.sp,
    )
    val labelStyle = KouhiType.captionItalic.copy(lineHeight = 14.375.sp)
    val valueStyle = KouhiType.uiSmall.copy(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.88.sp,
        fontFeatureSettings = "tnum",
    )
    val cardShape = RoundedCornerShape(6.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 2.dp),
    ) {
        Column(modifier = Modifier.padding(top = if (largeFont) 6.dp else 4.dp)) {
            KouhiText(
                text = details.title,
                style = titleStyle,
                color = colors.text,
            )
            details.author?.let { author ->
                Spacer(Modifier.height(if (largeFont) 8.dp else 5.dp))
                KouhiText(
                    text = stringResource(R.string.detail_by, author),
                    style = bylineStyle,
                    color = colors.muted,
                )
            }
        }
        if (details.facts.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .padding(top = 14.dp)
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(colors.card)
                    .border(1.dp, colors.lineSoft, cardShape),
            ) {
                details.facts.forEachIndexed { index, fact ->
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(colors.lineRow),
                        )
                    }
                    FactRow(
                        fact = fact,
                        labelStyle = labelStyle,
                        valueStyle = valueStyle,
                        largeFont = largeFont,
                    )
                }
            }
        }
    }
}

@Composable
private fun FactRow(
    fact: ItemDetailsFact,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    largeFont: Boolean,
) {
    val colors = KouhiTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 12.dp,
                end = 12.dp,
                top = if (largeFont) 12.dp else 10.dp,
                bottom = if (largeFont) 14.dp else 11.dp,
            ),
    ) {
        KouhiText(
            text = stringResource(fact.label.labelRes()),
            style = labelStyle,
            color = colors.muted,
        )
        Spacer(Modifier.height(2.dp))
        when (fact) {
            is ItemDetailsFact.Text -> KouhiText(
                text = fact.value,
                style = valueStyle,
                color = colors.text,
            )
            is ItemDetailsFact.Location -> {
                val locationText = when (val location = fact.location) {
                    ItemLocation.InsideKouhi -> stringResource(R.string.detail_location_inside_kouhi)
                    is ItemLocation.ReadablePath -> location.path
                }
                KouhiText(
                    text = locationText,
                    style = valueStyle,
                    color = colors.text,
                )
            }
            is ItemDetailsFact.Progress -> ProgressValue(
                percent = fact.percent,
                style = valueStyle,
            )
        }
    }
}

@Composable
private fun ProgressValue(
    percent: Int,
    style: TextStyle,
) {
    val colors = KouhiTheme.colors
    val fraction = percent.coerceIn(0, 100) / 100f
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KouhiText(
            text = stringResource(R.string.detail_progress_percent, percent.coerceIn(0, 100)),
            style = style,
            color = colors.text,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.barTrack),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.verm),
                )
            }
        }
    }
}

@StringRes
private fun DetailFactLabel.labelRes(): Int = when (this) {
    DetailFactLabel.FORMAT -> R.string.detail_fact_format
    DetailFactLabel.SIZE -> R.string.detail_fact_size
    DetailFactLabel.LOCATION -> R.string.detail_fact_location
    DetailFactLabel.SOURCE -> R.string.detail_fact_source
    DetailFactLabel.ADDED -> R.string.detail_fact_added
    DetailFactLabel.PROGRESS -> R.string.detail_fact_progress
}
