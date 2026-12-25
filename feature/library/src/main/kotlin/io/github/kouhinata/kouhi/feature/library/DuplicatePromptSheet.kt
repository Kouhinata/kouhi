package io.github.kouhinata.kouhi.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kouhinata.kouhi.core.design.KouhiCtaButton
import io.github.kouhinata.kouhi.core.design.KouhiQuietButton
import io.github.kouhinata.kouhi.core.design.KouhiSheet
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType

/**
 * Notifies the user that picked files match items already in the library (FR-001).
 * Skip keeps the existing items; Update replaces them with the picked files.
 */
@Composable
fun DuplicatePromptSheet(
    duplicates: List<DuplicateImportItem>,
    onSkip: () -> Unit,
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val resources = LocalResources.current
    val slice = noticeSlice(duplicates)
    val moreLine = if (slice.hiddenCount > 0) {
        resources.getString(
            if (slice.hiddenCount == 1) {
                R.string.library_notice_more_one
            } else {
                R.string.library_notice_more_many
            },
            slice.hiddenCount,
        )
    } else {
        null
    }
    val lines = slice.visible.map { item ->
        resources.getString(
            R.string.library_duplicate_line,
            item.fileName,
            item.existingTitle,
        )
    }.let { if (moreLine != null) it + moreLine else it }
    BackHandler(onBack = onSkip)
    KouhiSheet(
        title = stringResource(R.string.library_duplicates_title),
        subtitle = resources.getString(
            if (duplicates.size == 1) {
                R.string.library_duplicate_subtitle_one
            } else {
                R.string.library_duplicate_subtitle_many
            },
            duplicates.size,
        ),
        onDismiss = onSkip,
        dismissOnScrim = false,
        closeContentDescription = stringResource(R.string.library_duplicates_close),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val shape = RoundedCornerShape(6.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.card3)
                    .border(1.dp, colors.lineSoft, shape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (line in lines) {
                    KouhiText(
                        text = line,
                        style = KouhiType.uiSmall.copy(lineHeight = 18.75.sp),
                        color = colors.text,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                KouhiQuietButton(
                    text = stringResource(R.string.library_skip),
                    onClick = onSkip,
                    modifier = Modifier.weight(1f),
                )
                KouhiCtaButton(
                    text = stringResource(R.string.library_update),
                    onClick = onUpdate,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
