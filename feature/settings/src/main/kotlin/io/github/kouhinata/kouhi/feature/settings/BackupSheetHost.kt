package io.github.kouhinata.kouhi.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import io.github.kouhinata.kouhi.core.design.KouhiCtaButton
import io.github.kouhinata.kouhi.core.design.KouhiQuietButton
import io.github.kouhinata.kouhi.core.design.KouhiSheet
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.design.R as DesignR
import io.github.kouhinata.kouhi.core.repository.BackupCounts

/**
 * The one Backup sheet (T-109): save and restore states over the approved sheet shell.
 * Busy states hide close and ignore scrim and Back; the system pickers are the only
 * way to choose the destination or the backup file.
 */
@Composable
fun BackupSheetHost(
    viewModel: BackupViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsState()
    val importRunning by viewModel.importRunning.collectAsState()
    // The pickers stay registered while the sheet is closed so Save and Restore work
    // as soon as it opens; returning before remember would change composition state (F-05).
    // "*/*" keeps the suggested `.kouhibak` name instead of appending a MIME extension.
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        if (uri != null) viewModel.saveTo(uri.toString())
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.chooseRestoreFile(uri.toString())
    }
    val current = state
    if (current is BackupSheetState.Closed) return

    val resources = LocalResources.current
    val busy = current.isBusy
    BackHandler(enabled = true) {
        if (!busy) viewModel.close()
    }

    val titleRes: Int = when (current) {
        BackupSheetState.Closed -> R.string.backup_title_idle
        BackupSheetState.Idle -> R.string.backup_title_idle
        is BackupSheetState.Checking -> R.string.backup_title_checking
        is BackupSheetState.Saving -> R.string.backup_title_saving
        is BackupSheetState.Saved -> R.string.backup_title_saved
        is BackupSheetState.Confirm -> R.string.backup_title_confirm
        is BackupSheetState.Restoring -> R.string.backup_title_restoring
        is BackupSheetState.Restored -> R.string.backup_title_restored
        is BackupSheetState.SaveFailed -> R.string.backup_title_save_failed
        is BackupSheetState.RestoreRejected -> if (current.category == RestoreRejectCategory.NOT_BACKUP) {
            R.string.backup_title_not_backup
        } else {
            R.string.backup_title_rejected
        }
        is BackupSheetState.RestoreFailed -> R.string.backup_title_restore_failed
    }
    val subtitle: String = when (current) {
        BackupSheetState.Closed, BackupSheetState.Idle -> stringResource(R.string.backup_subtitle_idle)
        is BackupSheetState.Checking,
        is BackupSheetState.Saving,
        is BackupSheetState.Restoring -> stringResource(R.string.backup_subtitle_busy)
        is BackupSheetState.Saved -> current.fileName
        is BackupSheetState.Confirm -> current.fileName
        is BackupSheetState.Restored -> current.fileName
        is BackupSheetState.SaveFailed -> current.fileName
        is BackupSheetState.RestoreRejected -> current.fileName
        is BackupSheetState.RestoreFailed -> current.fileName
    }

    val saveAction: () -> Unit = { saveLauncher.launch(viewModel.suggestedFileName()) }
    val restoreAction: () -> Unit = { restoreLauncher.launch(arrayOf("*/*")) }
    val hasFooter = when (current) {
        is BackupSheetState.Saved,
        is BackupSheetState.Confirm,
        is BackupSheetState.Restored,
        is BackupSheetState.SaveFailed,
        is BackupSheetState.RestoreRejected,
        is BackupSheetState.RestoreFailed -> true
        else -> false
    }
    val footer: (@Composable ColumnScope.() -> Unit)? = if (hasFooter) {
        {
            BackupFooter(
                state = current,
                blockedByImport = importRunning,
                onClose = viewModel::close,
                onConfirm = viewModel::confirmRestore,
                onRetryRestore = viewModel::retryRestore,
                onRetrySave = saveAction,
                onChooseAnother = restoreAction,
            )
        }
    } else {
        null
    }

    KouhiSheet(
        title = stringResource(titleRes),
        subtitle = subtitle,
        onDismiss = viewModel::close,
        closeContentDescription = stringResource(R.string.backup_close),
        modifier = modifier,
        showClose = !busy,
        dismissOnScrim = !busy,
        footer = footer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 4.dp),
        ) {
            when (current) {
                BackupSheetState.Closed -> Unit
                BackupSheetState.Idle -> BackupIdleBody(
                    blockedByImport = importRunning,
                    onSave = saveAction,
                    onRestore = restoreAction,
                )
                is BackupSheetState.Checking -> BackupCheckingBody(fileName = current.fileName)
                is BackupSheetState.Saving -> BackupRunningBody(
                    fileName = current.fileName,
                    done = current.done,
                    total = current.total,
                    saving = true,
                )
                is BackupSheetState.Saved -> {
                    BackupDoneRow(text = stringResource(R.string.backup_saved_done))
                    BackupFacts(counts = current.counts, fileSizeBytes = current.fileSizeBytes)
                    if (current.counts.readInPlace > 0) {
                        ReadInPlaceNote(count = current.counts.readInPlace, afterRestore = false)
                    }
                    FineNote(text = stringResource(R.string.backup_fine_not_included))
                }
                is BackupSheetState.Confirm -> {
                    MetaNote(
                        text = stringResource(
                            R.string.backup_meta_made,
                            formatBackupDate(current.manifest.createdAtMs),
                            current.manifest.appVersion,
                            formatBackupSize(current.archiveSizeBytes).orEmpty(),
                        ),
                    )
                    BackupFacts(counts = current.manifest.counts, fileSizeBytes = null)
                    if (current.manifest.counts.readInPlace > 0) {
                        ReadInPlaceNote(count = current.manifest.counts.readInPlace, afterRestore = false)
                    }
                    WarningBlock(
                        currentTitleCount = current.currentTitleCount,
                        backupTitleCount = current.manifest.counts.titles,
                    )
                }
                is BackupSheetState.Restoring -> BackupRunningBody(
                    fileName = current.fileName,
                    done = current.done,
                    total = current.total,
                    saving = false,
                )
                is BackupSheetState.Restored -> {
                    BackupDoneRow(text = stringResource(R.string.backup_restored_done))
                    BackupFacts(counts = current.counts, fileSizeBytes = null)
                    if (current.counts.readInPlace > 0) {
                        ReadInPlaceNote(count = current.counts.readInPlace, afterRestore = true)
                    }
                    FineNote(text = stringResource(R.string.backup_fine_not_changed))
                }
                is BackupSheetState.SaveFailed -> {
                    ErrorReason(text = current.reason.resolve(resources))
                    if (current.fileRemoved) {
                        FineNote(text = stringResource(R.string.backup_save_failed_deleted))
                    } else {
                        FineNote(text = stringResource(R.string.backup_save_failed_partial))
                        FineNote(text = stringResource(R.string.backup_save_failed_unchanged))
                    }
                }
                is BackupSheetState.RestoreRejected -> {
                    ErrorReason(text = current.reason.resolve(resources))
                    FineNote(
                        text = stringResource(
                            if (current.category == RestoreRejectCategory.NOT_BACKUP) {
                                R.string.backup_nothing_changed
                            } else {
                                R.string.backup_checked_nothing_changed
                            },
                        ),
                    )
                }
                is BackupSheetState.RestoreFailed -> {
                    ErrorReason(text = current.reason.resolve(resources))
                    FineNote(
                        text = stringResource(
                            if (current.freeSpaceHint) {
                                R.string.backup_restore_fine_space
                            } else {
                                R.string.backup_restore_fine_unchanged
                            },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupIdleBody(
    blockedByImport: Boolean,
    onSave: () -> Unit,
    onRestore: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Column(modifier = Modifier.fillMaxWidth()) {
        KouhiText(
            text = stringResource(R.string.backup_idle_intro),
            style = KouhiType.ui.copy(
                fontWeight = FontWeight.Normal,
                fontSize = 13.5.sp,
                lineHeight = 20.25.sp,
                letterSpacing = 0.sp,
            ),
            color = colors.muted,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 12.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.card)
                .border(1.dp, colors.lineSoft, shape),
        ) {
            BackupOptionRow(
                iconRes = R.drawable.kouhi_ic_save,
                title = stringResource(R.string.backup_save_option_title),
                subtitle = stringResource(R.string.backup_save_option_subtitle),
                enabled = !blockedByImport,
                onClick = onSave,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.lineRow),
            )
            BackupOptionRow(
                iconRes = R.drawable.kouhi_ic_restore,
                title = stringResource(R.string.backup_restore_option_title),
                subtitle = stringResource(R.string.backup_restore_option_subtitle),
                enabled = !blockedByImport,
                onClick = onRestore,
            )
        }
        if (blockedByImport) {
            KouhiText(
                text = stringResource(R.string.backup_wait_for_import),
                style = KouhiType.captionItalic.copy(fontSize = 12.sp, lineHeight = 18.sp),
                color = colors.verm,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 10.dp),
            )
        }
        KouhiText(
            text = stringResource(R.string.backup_idle_note),
            style = KouhiType.captionItalic.copy(fontSize = 12.sp, lineHeight = 18.sp),
            color = colors.muted,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 12.dp),
        )
    }
}

@Composable
private fun BackupOptionRow(
    iconRes: Int,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.55f)
            .heightIn(min = 64.dp)
            .background(if (pressed && enabled) colors.wash else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val tileShape = RoundedCornerShape(4.dp)
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(tileShape)
                .background(colors.washStrong)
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
                style = KouhiType.heading.copy(fontSize = 15.sp, lineHeight = 18.75.sp),
                color = colors.text,
            )
            Spacer(Modifier.height(2.dp))
            KouhiText(
                text = subtitle,
                style = KouhiType.captionItalic.copy(lineHeight = 16.1.sp),
                color = colors.muted,
            )
        }
        Image(
            painter = painterResource(DesignR.drawable.kouhi_ic_chevron),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            colorFilter = ColorFilter.tint(colors.goldHi),
        )
    }
}

@Composable
private fun BackupCheckingBody(fileName: String) {
    val colors = KouhiTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        KouhiText(
            text = fileName,
            style = BackupFileStyle,
            color = colors.text,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 2.dp),
        )
        KouhiText(
            text = stringResource(R.string.backup_checking_note),
            style = KouhiType.uiSmall.copy(fontSize = 13.sp, lineHeight = 19.5.sp),
            color = colors.muted,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 12.dp),
        )
    }
}

private val BackupFileStyle = KouhiType.ui.copy(
    fontWeight = FontWeight.Medium,
    fontSize = 13.sp,
    lineHeight = 18.85.sp,
    letterSpacing = 0.sp,
)

@Composable
private fun BackupRunningBody(
    fileName: String,
    done: Int,
    total: Int?,
    saving: Boolean,
) {
    val colors = KouhiTheme.colors
    val progressText = when {
        total == null && saving -> stringResource(R.string.backup_saving_starting)
        total == null -> stringResource(R.string.backup_restoring_starting)
        saving -> stringResource(R.string.backup_saving_progress, done.coerceIn(0, total), total)
        else -> stringResource(R.string.backup_restoring_progress, done.coerceIn(0, total), total)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        KouhiText(
            text = fileName,
            style = BackupFileStyle,
            color = colors.text,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 2.dp),
        )
        BackupProgressBar(done = done, total = total)
        KouhiText(
            text = progressText,
            style = KouhiType.uiSmall.copy(
                lineHeight = 17.5.sp,
                fontFeatureSettings = "tnum",
            ),
            color = colors.muted,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
private fun BackupProgressBar(done: Int, total: Int?) {
    val colors = KouhiTheme.colors
    val fraction = if (total != null && total > 0) {
        (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val description = stringResource(R.string.backup_progress_bar_description)
    Box(
        modifier = Modifier
            .padding(start = 2.dp, end = 2.dp, top = 14.dp, bottom = 8.dp)
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(colors.barTrack)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            },
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .background(colors.verm),
            )
        }
    }
}

@Composable
private fun BackupDoneRow(text: String) {
    val colors = KouhiTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(
            painter = painterResource(DesignR.drawable.kouhi_ic_check),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            colorFilter = ColorFilter.tint(colors.goldHi),
        )
        KouhiText(
            text = text,
            style = KouhiType.ui.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 20.8.sp,
                letterSpacing = 0.sp,
            ),
            color = colors.text,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun BackupFacts(
    counts: BackupCounts,
    fileSizeBytes: Long?,
) {
    val colors = KouhiTheme.colors
    val titlesLabel = stringResource(R.string.backup_fact_titles)
    val readInPlaceLabel = stringResource(R.string.backup_fact_read_in_place)
    val groupsLabel = stringResource(R.string.backup_fact_groups)
    val tagsLabel = stringResource(R.string.backup_fact_tags)
    val statusesLabel = stringResource(R.string.backup_fact_statuses)
    val settingsLabel = stringResource(R.string.backup_fact_settings)
    val coversLabel = stringResource(R.string.backup_fact_covers)
    val copiedFilesLabel = stringResource(R.string.backup_fact_copied_files)
    val fileSizeLabel = stringResource(R.string.backup_fact_file_size)
    val rows = buildList {
        add(titlesLabel to formatBackupCount(counts.titles))
        add(readInPlaceLabel to formatBackupCount(counts.readInPlace))
        add(groupsLabel to formatBackupCount(counts.groups))
        add(tagsLabel to formatBackupCount(counts.tags))
        add(statusesLabel to formatBackupCount(counts.statuses))
        add(settingsLabel to formatBackupCount(counts.settings))
        add(coversLabel to formatBackupCount(counts.covers))
        add(copiedFilesLabel to formatBackupCount(counts.copiedFiles))
        val fileSize = formatBackupSize(fileSizeBytes)
        if (fileSize != null) {
            add(fileSizeLabel to fileSize)
        }
    }
    val shape = RoundedCornerShape(6.dp)
    val labelStyle = KouhiType.uiSmall.copy(lineHeight = 16.875.sp)
    val valueStyle = KouhiType.uiSmall.copy(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.55.sp,
        fontFeatureSettings = "tnum",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.lineSoft, shape),
    ) {
        rows.forEachIndexed { index, (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (index > 0) {
                            Modifier.drawBehind {
                                val stroke = 1.dp.toPx()
                                drawLine(
                                    color = colors.lineRow,
                                    start = Offset(0f, stroke / 2f),
                                    end = Offset(size.width, stroke / 2f),
                                    strokeWidth = stroke,
                                )
                            }
                        } else {
                            Modifier
                        },
                    )
                    .heightIn(min = 38.dp)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                KouhiText(
                    text = label,
                    style = labelStyle,
                    color = colors.muted,
                    modifier = Modifier.alignByBaseline(),
                )
                KouhiText(
                    text = value,
                    style = valueStyle,
                    color = colors.text,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .weight(1f)
                        .alignByBaseline(),
                )
            }
        }
    }
}

@Composable
private fun ReadInPlaceNote(count: Int, afterRestore: Boolean) {
    val colors = KouhiTheme.colors
    val lead = if (count == 1) {
        stringResource(R.string.backup_read_note_heading_one)
    } else {
        stringResource(R.string.backup_read_note_heading_many, count.toString())
    }
    val files = stringResource(
        if (afterRestore) R.string.backup_read_note_files_after else R.string.backup_read_note_files_before,
    )
    val tail = stringResource(
        if (afterRestore) R.string.backup_read_note_tail_after else R.string.backup_read_note_tail_before,
    )
    val text = buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.text)) {
            append(lead)
        }
        append(" ")
        append(files)
        append(" ")
        append(tail)
    }
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, top = 10.dp)
            .clip(shape)
            .background(colors.wash)
            .border(1.dp, colors.lineSoft, shape)
            .padding(horizontal = 11.dp, vertical = 8.dp),
    ) {
        BasicText(
            text = text,
            style = KouhiType.uiSmall.copy(
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = colors.muted,
            ),
            softWrap = true,
        )
    }
}

@Composable
private fun MetaNote(text: String) {
    val colors = KouhiTheme.colors
    KouhiText(
        text = text,
        style = KouhiType.captionItalic.copy(fontSize = 12.sp, lineHeight = 18.sp),
        color = colors.muted,
        modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 2.dp),
    )
}

@Composable
private fun WarningBlock(
    currentTitleCount: Int,
    backupTitleCount: Int,
) {
    val colors = KouhiTheme.colors
    val body = when {
        currentTitleCount == 1 && backupTitleCount == 1 ->
            stringResource(R.string.backup_warn_body_one_one)
        currentTitleCount == 1 ->
            stringResource(R.string.backup_warn_body_one_many, formatBackupCount(backupTitleCount))
        backupTitleCount == 1 ->
            stringResource(R.string.backup_warn_body_many_one, formatBackupCount(currentTitleCount))
        else -> stringResource(
            R.string.backup_warn_body_many_many,
            formatBackupCount(currentTitleCount),
            formatBackupCount(backupTitleCount),
        )
    }
    val shape = RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 13.dp)
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(colors.wash),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(colors.verm),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 10.dp),
        ) {
            KouhiText(
                text = stringResource(R.string.backup_warn_heading),
                style = KouhiType.uiSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 18.75.sp,
                ),
                color = colors.verm,
            )
            Spacer(Modifier.height(2.dp))
            KouhiText(
                text = body,
                style = KouhiType.uiSmall.copy(lineHeight = 18.75.sp),
                color = colors.text,
            )
        }
    }
}

@Composable
private fun ErrorReason(text: String) {
    val colors = KouhiTheme.colors
    KouhiText(
        text = text,
        style = KouhiType.uiSmall.copy(fontSize = 13.sp, lineHeight = 19.5.sp),
        color = colors.verm,
        modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 4.dp),
    )
}

@Composable
private fun FineNote(text: String) {
    val colors = KouhiTheme.colors
    KouhiText(
        text = text,
        style = KouhiType.captionItalic.copy(fontSize = 12.sp, lineHeight = 18.sp),
        color = colors.muted,
        modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 10.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackupFooter(
    state: BackupSheetState,
    blockedByImport: Boolean,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
    onRetryRestore: () -> Unit,
    onRetrySave: () -> Unit,
    onChooseAnother: () -> Unit,
) {
    val colors = KouhiTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        if (blockedByImport) {
            KouhiText(
                text = stringResource(R.string.backup_wait_for_import),
                style = KouhiType.captionItalic.copy(fontSize = 12.sp, lineHeight = 18.sp),
                color = colors.verm,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            when (state) {
                is BackupSheetState.Saved, is BackupSheetState.Restored -> {
                    KouhiCtaButton(
                        text = stringResource(R.string.backup_action_done),
                        onClick = onClose,
                    )
                }
                is BackupSheetState.Confirm -> {
                    KouhiQuietButton(
                        text = stringResource(R.string.backup_action_cancel),
                        onClick = onClose,
                    )
                    BackupDangerButton(
                        text = stringResource(R.string.backup_action_replace),
                        enabled = !blockedByImport,
                        onClick = onConfirm,
                    )
                }
                is BackupSheetState.SaveFailed -> {
                    KouhiQuietButton(
                        text = stringResource(R.string.backup_action_close),
                        onClick = onClose,
                    )
                    KouhiCtaButton(
                        text = stringResource(R.string.backup_action_try_again),
                        enabled = !blockedByImport,
                        onClick = onRetrySave,
                    )
                }
                is BackupSheetState.RestoreRejected -> {
                    KouhiQuietButton(
                        text = stringResource(R.string.backup_action_close),
                        onClick = onClose,
                    )
                    KouhiCtaButton(
                        text = stringResource(R.string.backup_action_choose_another),
                        enabled = !blockedByImport,
                        onClick = onChooseAnother,
                    )
                }
                is BackupSheetState.RestoreFailed -> {
                    KouhiQuietButton(
                        text = stringResource(R.string.backup_action_close),
                        onClick = onClose,
                    )
                    KouhiQuietButton(
                        text = stringResource(R.string.backup_action_choose_another),
                        enabled = !blockedByImport,
                        onClick = onChooseAnother,
                    )
                    if (state.canRetry) {
                        KouhiCtaButton(
                            text = stringResource(R.string.backup_action_try_again),
                            enabled = !blockedByImport,
                            onClick = onRetryRestore,
                        )
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun BackupDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .background(colors.verm, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        KouhiText(
            text = text,
            style = KouhiType.label.copy(letterSpacing = 0.195.sp),
            color = colors.bg,
            maxLines = 1,
        )
    }
}
