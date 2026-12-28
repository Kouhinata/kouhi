package io.github.kouhinata.kouhi.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kouhinata.kouhi.core.design.KouhiCtaButton
import io.github.kouhinata.kouhi.core.design.KouhiQuietButton
import io.github.kouhinata.kouhi.core.design.KouhiSheet
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.design.R as DesignR

/**
 * Import folder options (FR-002): format kinds, minimum file size, read in place or copy,
 * and whether first-level subfolders become groups. At least one kind must stay ticked.
 */
@Composable
fun FolderOptionsSheet(
    options: FolderImportOptions,
    onToggleKind: (LibraryKind) -> Unit,
    onStepMinimum: (Int) -> Unit,
    onToggleReadInPlace: () -> Unit,
    onSetGroups: (Boolean) -> Unit,
    onChooseFolder: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    backupRunning: Boolean = false,
) {
    val colors = KouhiTheme.colors
    BackHandler(onBack = onDismiss)
    KouhiSheet(
        title = stringResource(R.string.folder_options_title),
        subtitle = stringResource(R.string.folder_options_subtitle),
        onDismiss = onDismiss,
        closeContentDescription = stringResource(R.string.folder_options_close),
        modifier = modifier,
        footer = {
            if (backupRunning) {
                KouhiText(
                    text = stringResource(R.string.library_wait_for_backup),
                    style = KouhiType.captionItalic.copy(lineHeight = 15.525.sp),
                    color = colors.verm,
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                )
            } else if (!options.hasKinds) {
                KouhiText(
                    text = stringResource(R.string.folder_no_kinds_error),
                    style = KouhiType.captionItalic.copy(lineHeight = 15.525.sp),
                    color = colors.verm,
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                )
            }
            val largeFont = LocalDensity.current.fontScale >= 1.5f
            if (largeFont) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KouhiQuietButton(
                        text = stringResource(R.string.folder_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    KouhiCtaButton(
                        text = stringResource(R.string.folder_choose),
                        onClick = onChooseFolder,
                        iconRes = DesignR.drawable.kouhi_ic_folder,
                        enabled = options.hasKinds && !backupRunning,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KouhiQuietButton(
                        text = stringResource(R.string.folder_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    KouhiCtaButton(
                        text = stringResource(R.string.folder_choose),
                        onClick = onChooseFolder,
                        iconRes = DesignR.drawable.kouhi_ic_folder,
                        enabled = options.hasKinds && !backupRunning,
                        modifier = Modifier.weight(1.45f),
                    )
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FolderGroupCard(
                title = stringResource(R.string.folder_formats_header),
                caption = stringResource(R.string.folder_formats_caption),
            ) {
                FolderRowDivider()
                FolderCheckRow(
                    title = stringResource(R.string.folder_kind_books),
                    subtitle = stringResource(R.string.folder_kind_books_formats),
                    checked = LibraryKind.BOOK in options.kinds,
                    onClick = { onToggleKind(LibraryKind.BOOK) },
                )
                FolderRowDivider()
                FolderCheckRow(
                    title = stringResource(R.string.folder_kind_comics),
                    subtitle = stringResource(R.string.folder_kind_comics_formats),
                    checked = LibraryKind.COMIC in options.kinds,
                    onClick = { onToggleKind(LibraryKind.COMIC) },
                )
                FolderRowDivider()
                FolderCheckRow(
                    title = stringResource(R.string.folder_kind_video),
                    subtitle = stringResource(R.string.folder_kind_video_formats),
                    checked = LibraryKind.VIDEO in options.kinds,
                    onClick = { onToggleKind(LibraryKind.VIDEO) },
                )
            }
            FolderGroupCard(
                title = stringResource(R.string.folder_minimum_header),
                caption = stringResource(R.string.folder_minimum_caption),
            ) {
                FolderRowDivider()
                FolderMinimumRow(
                    value = minimumSizeLabel(options.minimumBytes),
                    canDecrease = options.canDecreaseMinimum,
                    canIncrease = options.canIncreaseMinimum,
                    onStep = onStepMinimum,
                )
            }
            FolderGroupCard(
                title = stringResource(R.string.folder_where_header),
                caption = stringResource(R.string.folder_where_caption),
            ) {
                FolderRowDivider()
                FolderCheckRow(
                    title = stringResource(R.string.folder_read_in_place_title),
                    subtitle = stringResource(
                        if (options.readInPlace) {
                            R.string.folder_read_in_place_on_hint
                        } else {
                            R.string.folder_read_in_place_off_hint
                        },
                    ),
                    checked = options.readInPlace,
                    onClick = onToggleReadInPlace,
                )
            }
            FolderGroupCard(
                title = stringResource(R.string.folder_subfolders_header),
                caption = stringResource(R.string.folder_subfolders_caption),
            ) {
                Column(modifier = Modifier.selectableGroup()) {
                    FolderRowDivider()
                    FolderRadioRow(
                        title = stringResource(R.string.folder_groups_title),
                        subtitle = stringResource(R.string.folder_groups_subtitle),
                        selected = options.groupsFromSubfolders,
                        onClick = { onSetGroups(true) },
                    )
                    FolderRowDivider()
                    FolderRadioRow(
                        title = stringResource(R.string.folder_flat_title),
                        subtitle = stringResource(R.string.folder_flat_subtitle),
                        selected = !options.groupsFromSubfolders,
                        onClick = { onSetGroups(false) },
                    )
                }
            }
        }
    }
}

/** Importing folder progress: indeterminate while reading, then done / total and Cancel (FR-002). */
@Composable
fun FolderProgressSheet(
    progress: FolderProgressUi,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    BackHandler(onBack = onCancel)
    KouhiSheet(
        title = stringResource(R.string.folder_progress_title),
        subtitle = stringResource(R.string.folder_progress_subtitle),
        onDismiss = onCancel,
        closeContentDescription = stringResource(R.string.folder_cancel_import),
        modifier = modifier,
        showClose = false,
        dismissOnScrim = false,
        footer = {
            KouhiQuietButton(
                text = stringResource(R.string.folder_cancel_import),
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 14.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (progress.reading) {
                    KouhiText(
                        text = stringResource(R.string.folder_progress_reading_folder),
                        style = KouhiType.heading,
                        color = colors.text,
                    )
                } else {
                    KouhiText(
                        text = stringResource(
                            if (progress.total == 1) {
                                R.string.folder_progress_count_one
                            } else {
                                R.string.folder_progress_count_many
                            },
                            progress.done,
                            progress.total,
                        ),
                        style = KouhiType.heading,
                        color = colors.text,
                    )
                    progress.percent?.let { percent ->
                        KouhiText(
                            text = stringResource(R.string.folder_progress_percent, percent),
                            style = KouhiType.captionItalic,
                            color = colors.muted,
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }
            FolderProgressBar(progress)
            if (!progress.reading && !progress.currentFile.isNullOrBlank()) {
                Spacer(Modifier.height(9.dp))
                KouhiText(
                    text = stringResource(R.string.folder_progress_current, progress.currentFile),
                    style = KouhiType.captionItalic.copy(lineHeight = 16.1.sp),
                    color = colors.goldHi,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(16.dp))
            KouhiText(
                text = stringResource(R.string.folder_progress_note),
                style = KouhiType.captionItalic.copy(lineHeight = 17.25.sp),
                color = colors.muted,
            )
        }
    }
}

/** Every file the folder scan left out, grouped by reason with its name (FR-002). */
@Composable
fun SkippedFilesSheet(
    report: FolderSkippedReport,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)
    val subtitle = if (report.total == 1) {
        stringResource(R.string.folder_skipped_subtitle_one)
    } else {
        stringResource(R.string.folder_skipped_subtitle_many, report.total)
    }
    KouhiSheet(
        title = stringResource(R.string.folder_skipped_title),
        subtitle = subtitle,
        onDismiss = onDismiss,
        closeContentDescription = stringResource(R.string.folder_skipped_close),
        modifier = modifier,
        footer = {
            KouhiCtaButton(
                text = stringResource(R.string.folder_done),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        lazyContent = {
            report.groups.forEachIndexed { index, group ->
                item(key = "skipped-header-${group.reason}") {
                    Column(
                        modifier = Modifier.folderCardSlice(
                            first = true,
                            last = group.files.isEmpty(),
                            gapAbove = if (index == 0) 2.dp else 12.dp,
                        ),
                    ) {
                        FolderCardHeader(
                            title = skippedReasonTitle(group.reason),
                            caption = skippedGroupCaption(group),
                        )
                    }
                }
                itemsIndexed(group.files, key = { row, _ -> "skipped-${group.reason}-$row" }) { row, fileName ->
                    Column(
                        modifier = Modifier.folderCardSlice(
                            first = false,
                            last = row == group.files.lastIndex,
                        ),
                    ) {
                        FolderRowDivider()
                        SkippedFileRow(fileName)
                    }
                }
            }
            item(key = "skipped-end") { Spacer(Modifier.height(12.dp)) }
        },
    )
}

/** One lazy row's part of a group card, so a long card looks whole without composing every row. */
@Composable
private fun Modifier.folderCardSlice(first: Boolean, last: Boolean, gapAbove: Dp = 0.dp): Modifier {
    val colors = KouhiTheme.colors
    val top = if (first) 6.dp else 0.dp
    val bottom = if (last) 6.dp else 0.dp
    return fillMaxWidth()
        .padding(start = 16.dp, end = 16.dp, top = gapAbove)
        .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom))
        .background(colors.card)
        .drawBehind {
            val stroke = 1.dp.toPx()
            val radius = 6.dp.toPx()
            // Edges shared with the next slice are pushed outside the clip.
            val y = if (first) stroke / 2 else -radius * 2
            val end = if (last) size.height - stroke / 2 else size.height + radius * 2
            drawRoundRect(
                color = colors.lineSoft,
                topLeft = Offset(stroke / 2, y),
                size = Size(size.width - stroke, end - y),
                cornerRadius = CornerRadius(radius),
                style = Stroke(stroke),
            )
        }
}

@Composable
private fun FolderGroupCard(
    title: String,
    caption: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.lineSoft, shape),
    ) {
        FolderCardHeader(title = title, caption = caption)
        content()
    }
}

@Composable
private fun FolderCardHeader(title: String, caption: String) {
    val colors = KouhiTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 13.dp, end = 13.dp, top = 9.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KouhiText(
            text = title,
            style = KouhiType.label,
            color = colors.goldHi,
        )
        KouhiText(
            text = caption,
            style = KouhiType.captionItalic.copy(lineHeight = 14.375.sp),
            color = colors.muted,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun FolderRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(KouhiTheme.colors.lineRow),
    )
}

@Composable
private fun FolderCheckRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onClick: () -> Unit,
) {
    val colors = KouhiTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onClick() })
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        CheckMark(checked)
        Column(modifier = Modifier.weight(1f)) {
            KouhiText(
                text = title,
                style = KouhiType.uiSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 16.25.sp),
                color = colors.text,
            )
            Spacer(Modifier.height(2.dp))
            KouhiText(
                text = subtitle,
                style = KouhiType.caption.copy(lineHeight = 16.1.sp),
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun CheckMark(checked: Boolean) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(shape)
            .background(if (checked) colors.gold else colors.field)
            .border(1.5.dp, if (checked) colors.gold else colors.goldLo, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Image(
                painter = painterResource(R.drawable.kouhi_ic_check),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                colorFilter = ColorFilter.tint(colors.goldInk),
            )
        }
    }
}

@Composable
private fun FolderRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = KouhiTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        RadioMark(selected)
        Column(modifier = Modifier.weight(1f)) {
            KouhiText(
                text = title,
                style = KouhiType.uiSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 16.25.sp),
                color = colors.text,
            )
            Spacer(Modifier.height(2.dp))
            KouhiText(
                text = subtitle,
                style = KouhiType.caption.copy(lineHeight = 16.1.sp),
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun RadioMark(selected: Boolean) {
    val colors = KouhiTheme.colors
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) colors.washStrong else colors.field)
            .border(1.5.dp, if (selected) colors.gold else colors.goldLo, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(colors.goldHi),
            )
        }
    }
}

@Composable
private fun FolderMinimumRow(
    value: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onStep: (Int) -> Unit,
) {
    val colors = KouhiTheme.colors
    val stepperShape = RoundedCornerShape(4.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(start = 13.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KouhiText(
            text = stringResource(R.string.folder_minimum_file_title),
            style = KouhiType.uiSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 16.25.sp),
            color = colors.text,
            modifier = Modifier.weight(1f),
        )
        Row(
            modifier = Modifier
                .clip(stepperShape)
                .background(colors.field)
                .border(1.dp, colors.lineSoft, stepperShape)
                .padding(1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepButton(
                symbol = stringResource(R.string.folder_minimum_decrease_symbol),
                description = stringResource(R.string.folder_minimum_decrease),
                enabled = canDecrease,
                onClick = { onStep(-1) },
            )
            KouhiText(
                text = value,
                style = KouhiType.uiSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 15.sp),
                color = colors.text,
                modifier = Modifier
                    .widthIn(min = 64.dp)
                    .padding(horizontal = 2.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            StepButton(
                symbol = stringResource(R.string.folder_minimum_increase_symbol),
                description = stringResource(R.string.folder_minimum_increase),
                enabled = canIncrease,
                onClick = { onStep(1) },
            )
        }
    }
}

@Composable
private fun StepButton(
    symbol: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = KouhiTheme.colors
    Box(
        modifier = Modifier
            .size(48.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(2.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        KouhiText(
            text = symbol,
            style = KouhiType.body.copy(
                fontSize = 22.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = if (enabled) colors.goldHi else colors.faint,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FolderProgressBar(progress: FolderProgressUi) {
    val colors = KouhiTheme.colors
    val description = stringResource(R.string.folder_progress_bar_description)
    val shape = RoundedCornerShape(999.dp)
    val indeterminate = progress.reading || progress.total <= 0
    val rangeInfo = if (indeterminate) {
        ProgressBarRangeInfo.Indeterminate
    } else {
        ProgressBarRangeInfo(
            current = progress.done.coerceIn(0, progress.total).toFloat(),
            range = 0f..progress.total.toFloat(),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(shape)
            .background(colors.barTrack)
            .border(1.dp, colors.lineSoft, shape)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = rangeInfo
            },
    ) {
        if (indeterminate) {
            IndeterminateFill()
        } else {
            val fraction = (progress.done.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(colors.gold),
            )
        }
    }
}

@Composable
private fun IndeterminateFill() {
    val colors = KouhiTheme.colors
    var position by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val elapsed = (now - start) % 1_400_000_000L
                position = elapsed.toFloat() / 1_400_000_000f
            }
        }
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val fillWidth = maxWidth * 0.35f
        val travel = maxWidth + fillWidth
        Box(
            modifier = Modifier
                .width(fillWidth)
                .fillMaxHeight()
                .offset(x = -fillWidth + travel * position)
                .background(colors.gold),
        )
    }
}

@Composable
private fun SkippedFileRow(fileName: String) {
    val colors = KouhiTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Image(
            painter = painterResource(DesignR.drawable.kouhi_ic_file),
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            colorFilter = ColorFilter.tint(colors.gold.copy(alpha = 0.85f)),
        )
        KouhiText(
            text = fileName,
            style = KouhiType.uiSmall.copy(fontWeight = FontWeight.Medium, lineHeight = 17.sp),
            color = colors.text,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun skippedReasonTitle(reason: FolderSkipReason): String = stringResource(
    when (reason) {
        FolderSkipReason.TOO_SMALL -> R.string.folder_reason_too_small
        FolderSkipReason.FORMAT_NOT_TICKED -> R.string.folder_reason_not_ticked
        FolderSkipReason.UNSUPPORTED_FORMAT -> R.string.folder_reason_unsupported
    },
)

@Composable
private fun skippedGroupCaption(group: FolderSkippedGroup): String {
    val resources = LocalResources.current
    val count = group.files.size
    val minimum = group.minimumBytes
    return if (group.reason == FolderSkipReason.TOO_SMALL && minimum != null && minimum > 0L) {
        val label = minimumSizeLabel(minimum)
        resources.getString(
            if (count == 1) {
                R.string.folder_skipped_too_small_count_one
            } else {
                R.string.folder_skipped_too_small_count_many
            },
            count,
            label,
        )
    } else {
        resources.getString(
            if (count == 1) {
                R.string.folder_skipped_count_one
            } else {
                R.string.folder_skipped_count_many
            },
            count,
        )
    }
}

@Composable
private fun minimumSizeLabel(bytes: Long): String = when {
    bytes <= 0L -> stringResource(R.string.folder_size_no_minimum)
    bytes % (1024L * 1024L) == 0L -> stringResource(
        R.string.folder_size_mb,
        (bytes / (1024L * 1024L)).toInt(),
    )
    else -> stringResource(R.string.folder_size_kb, (bytes / 1024L).toInt())
}
