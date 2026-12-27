package io.github.kouhinata.kouhi.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kouhinata.kouhi.core.design.KouhiCtaButton
import io.github.kouhinata.kouhi.core.design.KouhiQuietButton
import io.github.kouhinata.kouhi.core.design.KouhiSheet
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.design.R as DesignR
import kotlinx.coroutines.flow.drop

/** The 48dp masthead Select button that swaps the Library for Select mode (FR-004, T-107). */
@Composable
fun LibrarySelectButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(6.dp)
    val description = stringResource(R.string.select_open)
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.kouhi_ic_select),
            contentDescription = null,
            modifier = Modifier.size(21.dp),
            colorFilter = ColorFilter.tint(colors.goldHi),
        )
    }
}

/**
 * Select mode (FR-004, K-08, T-107): replaces the normal Library with the select bar,
 * selectable rows and the working action panel (Open, Group, Tag, Status, Share, Delete),
 * plus Details when exactly one title is selected (FR-006, T-108). Open and Details need
 * exactly one selected title (FR-010, T-202). Download, Send, Nearby and Pack wait for
 * their own tasks.
 */
@Composable
fun LibrarySelectMode(
    state: LibraryUiState,
    onExit: () -> Unit,
    onToggle: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onShowAll: () -> Unit,
    onOpen: (Long) -> Unit,
    onOpenDetails: (Long) -> Unit,
    onOrganise: (SelectOrganiseKind) -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(
        enabled = state.organise == null && state.deleteConfirm == null,
        onBack = onExit,
    )
    val rows = state.selectableItems
    Column(modifier = modifier.fillMaxSize()) {
        SelectBar(
            selectedCount = state.selectedCount,
            canSelectAll = state.canSelectAll,
            canClear = state.canClearSelection,
            filtered = state.selectFiltered,
            visibleCount = rows.size,
            totalCount = state.items.size,
            onExit = onExit,
            onSelectAll = onSelectAll,
            onClear = onClear,
            onShowAll = onShowAll,
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
        ) {
            itemsIndexed(rows, key = { _, item -> item.id }) { index, item ->
                SelectRow(
                    item = item,
                    selected = item.id in state.selectedIds,
                    showDivider = index < rows.lastIndex,
                    onToggle = { onToggle(item.id) },
                )
            }
        }
        SelectBottomPanel(
            selectedCount = state.selectedCount,
            notice = state.selectNotice,
            shareFailure = state.shareFailure,
            actionsEnabled = state.canActOnSelection,
            openId = selectOpenId(state),
            detailsId = selectDetailsId(state),
            onOpen = onOpen,
            onDetails = onOpenDetails,
            onOrganise = onOrganise,
            onShare = onShare,
            onDelete = onDelete,
        )
    }
}

@Composable
private fun SelectBar(
    selectedCount: Int,
    canSelectAll: Boolean,
    canClear: Boolean,
    filtered: Boolean,
    visibleCount: Int,
    totalCount: Int,
    onExit: () -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onShowAll: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val exitDescription = stringResource(R.string.select_exit)
    val stacked = selectUsesStackedLayout(LocalDensity.current.fontScale)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onExit)
                    .semantics { contentDescription = exitDescription },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(DesignR.drawable.kouhi_ic_close),
                    contentDescription = null,
                    modifier = Modifier.size(21.dp),
                    colorFilter = ColorFilter.tint(colors.goldHi),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp),
            ) {
                KouhiText(
                    text = stringResource(R.string.select_count, selectedCount),
                    style = KouhiType.body.copy(
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 18.75.sp,
                    ),
                    color = colors.text,
                )
                Spacer(Modifier.height(1.dp))
                KouhiText(
                    text = stringResource(R.string.select_count_hint),
                    style = KouhiType.captionItalic,
                    color = colors.muted,
                )
            }
            if (!stacked) {
                SelectTextButton(
                    text = stringResource(R.string.select_all),
                    enabled = canSelectAll,
                    onClick = onSelectAll,
                )
                SelectTextButton(
                    text = stringResource(R.string.select_clear),
                    enabled = canClear,
                    onClick = onClear,
                )
            }
        }
        if (stacked) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
            ) {
                SelectTextButton(
                    text = stringResource(R.string.select_all),
                    enabled = canSelectAll,
                    onClick = onSelectAll,
                )
                SelectTextButton(
                    text = stringResource(R.string.select_clear),
                    enabled = canClear,
                    onClick = onClear,
                )
            }
        }
        if (filtered) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                KouhiText(
                    text = stringResource(
                        if (totalCount == 1) {
                            R.string.select_filtered_summary_one
                        } else {
                            R.string.select_filtered_summary_many
                        },
                        visibleCount,
                        totalCount,
                    ),
                    style = KouhiType.captionItalic.copy(lineHeight = 15.525.sp),
                    color = colors.muted,
                    modifier = Modifier.weight(1f),
                )
                SelectTextButton(
                    text = stringResource(R.string.select_show_all),
                    enabled = true,
                    onClick = onShowAll,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.lineSoft),
        )
    }
}

@Composable
private fun SelectTextButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        KouhiText(
            text = text,
            style = KouhiType.uiSmall.copy(
                fontWeight = FontWeight.SemiBold,
                lineHeight = 16.25.sp,
            ),
            color = colors.goldHi,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SelectRow(
    item: LibraryItemUi,
    selected: Boolean,
    showDivider: Boolean,
    onToggle: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val coverShape = RoundedCornerShape(2.dp)
    val checkShape = RoundedCornerShape(4.dp)
    val cover = rememberCover(item.coverPath)
    val subtitle = selectRowSubtitle(
        author = item.author,
        kindLabel = stringResource(item.kind.labelRes()),
        progressPercent = item.progressPercent,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) colors.washStrong else Color.Transparent)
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
            .semantics(mergeDescendants = true) {}
            .toggleable(
                value = selected,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .heightIn(min = 58.dp)
            .padding(horizontal = 2.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                    painter = painterResource(DesignR.drawable.kouhi_ic_book),
                    contentDescription = null,
                    modifier = Modifier
                        .size(16.dp)
                        .alpha(0.55f),
                    colorFilter = ColorFilter.tint(colors.gold),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            KouhiText(
                text = item.title,
                style = KouhiType.uiSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 15.625.sp,
                ),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Spacer(Modifier.height(1.dp))
                KouhiText(
                    text = subtitle,
                    style = KouhiType.caption,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .size(22.dp)
                .clip(checkShape)
                .background(if (selected) colors.vermBright else colors.field)
                .border(
                    width = 1.5.dp,
                    color = if (selected) colors.vermBright else colors.line,
                    shape = checkShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Image(
                    painter = painterResource(DesignR.drawable.kouhi_ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    colorFilter = ColorFilter.tint(colors.sealInk),
                )
            }
        }
    }
}

@Composable
private fun SelectBottomPanel(
    selectedCount: Int,
    notice: SelectNotice?,
    shareFailure: ShareFailure?,
    actionsEnabled: Boolean,
    openId: Long?,
    detailsId: Long?,
    onOpen: (Long) -> Unit,
    onDetails: (Long) -> Unit,
    onOrganise: (SelectOrganiseKind) -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val largeFont = selectUsesStackedLayout(LocalDensity.current.fontScale)
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.line),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(*gradients.panel.toTypedArray()))
                .navigationBarsPadding()
                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
        ) {
            if (largeFont) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, bottom = 4.dp),
                ) {
                    SelectHintRow(
                        selectedCount = selectedCount,
                        notice = notice,
                        shareFailure = shareFailure,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    detailsId?.let { target ->
                        SelectTextButton(
                            text = stringResource(R.string.select_action_details),
                            enabled = true,
                            onClick = { onDetails(target) },
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(top = 2.dp),
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 8.dp,
                            end = if (detailsId != null) 0.dp else 8.dp,
                            bottom = 6.dp,
                        )
                        .heightIn(min = if (detailsId != null) 48.dp else 26.dp),
                    verticalAlignment = if (detailsId != null) {
                        Alignment.CenterVertically
                    } else {
                        Alignment.Top
                    },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SelectHintRow(
                        selectedCount = selectedCount,
                        notice = notice,
                        shareFailure = shareFailure,
                        modifier = Modifier.weight(1f),
                    )
                    detailsId?.let { target ->
                        SelectTextButton(
                            text = stringResource(R.string.select_action_details),
                            enabled = true,
                            onClick = { onDetails(target) },
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SelectActionButton(
                        label = stringResource(R.string.select_action_open),
                        iconRes = R.drawable.kouhi_ic_open,
                        enabled = actionsEnabled && openId != null,
                        onClick = { openId?.let(onOpen) },
                        modifier = Modifier.weight(1f),
                    )
                    SelectActionButton(
                        label = stringResource(R.string.select_action_group),
                        iconRes = R.drawable.kouhi_ic_group,
                        enabled = actionsEnabled,
                        onClick = { onOrganise(SelectOrganiseKind.GROUP) },
                        modifier = Modifier.weight(1f),
                    )
                    SelectActionButton(
                        label = stringResource(R.string.select_action_tag),
                        iconRes = DesignR.drawable.kouhi_ic_tag,
                        enabled = actionsEnabled,
                        onClick = { onOrganise(SelectOrganiseKind.TAG) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SelectActionButton(
                        label = stringResource(R.string.select_action_status),
                        iconRes = DesignR.drawable.kouhi_ic_flag,
                        enabled = actionsEnabled,
                        onClick = { onOrganise(SelectOrganiseKind.STATUS) },
                        modifier = Modifier.weight(1f),
                    )
                    SelectActionButton(
                        label = stringResource(R.string.select_action_share),
                        iconRes = R.drawable.kouhi_ic_share,
                        enabled = actionsEnabled,
                        onClick = onShare,
                        modifier = Modifier.weight(1f),
                    )
                    SelectActionButton(
                        label = stringResource(R.string.select_action_delete),
                        iconRes = R.drawable.kouhi_ic_trash,
                        enabled = actionsEnabled,
                        onClick = onDelete,
                        danger = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectHintRow(
    selectedCount: Int,
    notice: SelectNotice?,
    shareFailure: ShareFailure?,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val largeFont = selectUsesStackedLayout(LocalDensity.current.fontScale)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.kouhi_ic_info),
            contentDescription = null,
            modifier = Modifier
                .padding(top = if (largeFont) 6.dp else 1.dp)
                .size(15.dp),
            colorFilter = ColorFilter.tint(
                when {
                    shareFailure != null -> colors.verm
                    else -> colors.gold
                },
            ),
        )
        val isResult = shareFailure != null || notice != null
        val hintText = if (shareFailure != null) {
            if (shareFailure.detail == null) {
                stringResource(R.string.select_share_failed)
            } else {
                stringResource(R.string.select_share_failed_detail, shareFailure.detail)
            }
        } else {
            selectHintText(selectedCount, notice)
        }
        KouhiText(
            text = hintText,
            style = if (isResult) {
                KouhiType.caption.copy(
                    fontWeight = FontWeight.Medium,
                    lineHeight = 15.525.sp,
                )
            } else {
                KouhiType.captionItalic.copy(lineHeight = 15.525.sp)
            },
            color = when {
                shareFailure != null -> colors.verm
                notice != null -> colors.goldHi
                else -> colors.muted
            },
            modifier = Modifier
                .weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun selectHintText(selectedCount: Int, notice: SelectNotice?): String {
    if (notice != null) {
        val name = notice.name.orEmpty()
        return when (notice.kind) {
            SelectNoticeKind.GROUP -> if (notice.count == 1) {
                stringResource(R.string.select_notice_group_one, notice.count, name)
            } else {
                stringResource(R.string.select_notice_group_many, notice.count, name)
            }
            SelectNoticeKind.TAG -> if (notice.count == 1) {
                stringResource(R.string.select_notice_tag_one, notice.count, name)
            } else {
                stringResource(R.string.select_notice_tag_many, notice.count, name)
            }
            SelectNoticeKind.STATUS -> if (notice.count == 1) {
                stringResource(R.string.select_notice_status_one, notice.count, name)
            } else {
                stringResource(R.string.select_notice_status_many, notice.count, name)
            }
            SelectNoticeKind.DELETED -> if (notice.count == 1) {
                stringResource(R.string.select_notice_deleted_one, notice.count)
            } else {
                stringResource(R.string.select_notice_deleted_many, notice.count)
            }
            SelectNoticeKind.GROUP_REMOVED -> if (notice.count == 1) {
                stringResource(R.string.select_notice_group_removed_one, notice.count)
            } else {
                stringResource(R.string.select_notice_group_removed_many, notice.count)
            }
            SelectNoticeKind.GROUP_NONE -> stringResource(R.string.select_notice_group_none)
            SelectNoticeKind.TAG_REMOVED -> if (notice.count == 1) {
                stringResource(R.string.select_notice_tag_removed_one, notice.count, name)
            } else {
                stringResource(R.string.select_notice_tag_removed_many, notice.count, name)
            }
            SelectNoticeKind.TAG_NONE -> stringResource(R.string.select_notice_tag_none)
            SelectNoticeKind.STATUS_CLEARED -> if (notice.count == 1) {
                stringResource(R.string.select_notice_status_cleared_one, notice.count)
            } else {
                stringResource(R.string.select_notice_status_cleared_many, notice.count)
            }
            SelectNoticeKind.STATUS_NONE -> stringResource(R.string.select_notice_status_none)
        }
    }
    return when (selectedCount) {
        0 -> stringResource(R.string.select_hint_none)
        1 -> stringResource(R.string.select_hint_one)
        else -> stringResource(R.string.select_hint_many, selectedCount)
    }
}

@Composable
private fun SelectActionButton(
    label: String,
    iconRes: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
) {
    val colors = KouhiTheme.colors
    val largeFont = selectUsesStackedLayout(LocalDensity.current.fontScale)
    val iconTint = when {
        !enabled -> colors.muted
        danger -> colors.verm
        else -> colors.gold
    }
    Column(
        modifier = modifier
            .heightIn(min = if (largeFont) 56.dp else 52.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(RoundedCornerShape(6.dp))
            .semantics(mergeDescendants = true) {}
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(19.dp),
            colorFilter = ColorFilter.tint(iconTint),
        )
        Spacer(Modifier.height(3.dp))
        KouhiText(
            text = label,
            style = KouhiType.caption.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 10.5.sp,
                lineHeight = 11.55.sp,
            ),
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The Group, Tag or Status sheet (FR-004, T-107, T-110): in set mode pick an existing
 * option or type a new name; in remove mode clear the group/status or drop one tag from
 * the selected titles. The header switches modes; switching clears any pick and draft.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectOrganiseSheet(
    state: LibraryUiState,
    onQueryChange: (String) -> Unit,
    onSelectOption: (Long) -> Unit,
    onToggleRemove: (Boolean) -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheet = state.organise ?: return
    val colors = KouhiTheme.colors
    val titleRes: Int
    val subtitleRes: Int
    val closeRes: Int
    val existingHeaderRes: Int
    val emptyRes: Int
    val newHeaderRes: Int
    val placeholderRes: Int
    val removeSectionRes: Int
    val removeSwitchRes: Int
    val setSwitchRes: Int
    val removeCtaRes: Int
    when (sheet.kind) {
        SelectOrganiseKind.GROUP -> {
            titleRes = R.string.select_group_title
            subtitleRes = R.string.select_group_subtitle
            closeRes = R.string.select_group_close
            existingHeaderRes = R.string.select_group_existing
            emptyRes = R.string.select_group_empty
            newHeaderRes = R.string.select_group_new
            placeholderRes = R.string.select_group_placeholder
            removeSectionRes = R.string.select_remove_group
            removeSwitchRes = R.string.select_set_group
            setSwitchRes = R.string.select_remove_group
            removeCtaRes = R.string.select_remove_group
        }
        SelectOrganiseKind.TAG -> {
            titleRes = R.string.select_tag_title
            subtitleRes = R.string.select_tag_subtitle
            closeRes = R.string.select_tag_close
            existingHeaderRes = R.string.select_tag_existing
            emptyRes = R.string.select_tag_empty
            newHeaderRes = R.string.select_tag_new
            placeholderRes = R.string.select_tag_placeholder
            removeSectionRes = R.string.select_tags_on_selected
            removeSwitchRes = R.string.select_set_tag
            setSwitchRes = R.string.select_remove_tag
            removeCtaRes = R.string.select_remove_tag
        }
        SelectOrganiseKind.STATUS -> {
            titleRes = R.string.select_status_title
            subtitleRes = R.string.select_status_subtitle
            closeRes = R.string.select_status_close
            existingHeaderRes = R.string.select_status_existing
            emptyRes = R.string.select_status_empty
            newHeaderRes = R.string.select_status_new
            placeholderRes = R.string.select_status_placeholder
            removeSectionRes = R.string.select_clear_status
            removeSwitchRes = R.string.select_set_status
            setSwitchRes = R.string.select_clear_status
            removeCtaRes = R.string.select_clear_status
        }
    }
    BackHandler(enabled = true) {
        if (!sheet.saving) onDismiss()
    }
    val fieldState = rememberTextFieldState(initialText = sheet.query)
    val currentQuery by rememberUpdatedState(sheet.query)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }
            .drop(1)
            .collect { text ->
                if (text != currentQuery) currentOnQueryChange(text)
            }
    }
    LaunchedEffect(sheet.query) {
        if (fieldState.text.toString() != sheet.query) {
            fieldState.edit {
                replace(0, length, sheet.query)
                selection = TextRange(sheet.query.length)
            }
        }
    }
    val metaStyle = KouhiType.captionItalic.copy(lineHeight = 15.525.sp)
    val options = state.organiseOptions
    val problem = state.organiseNameProblem
    KouhiSheet(
        title = stringResource(titleRes),
        subtitle = stringResource(subtitleRes),
        onDismiss = { if (!sheet.saving) onDismiss() },
        closeContentDescription = stringResource(closeRes),
        dismissOnScrim = !sheet.saving,
        modifier = modifier,
        footer = {
            if (sheet.failed) {
                KouhiText(
                    text = sheet.failedDetail?.let {
                        stringResource(R.string.select_organise_failed_detail, it)
                    } ?: stringResource(R.string.select_organise_failed),
                    style = metaStyle,
                    color = colors.verm,
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                )
            } else if (
                !sheet.remove &&
                !state.organiseCanApply &&
                !sheet.saving &&
                state.organiseTypedName.isEmpty() &&
                sheet.selectedId == null
            ) {
                KouhiText(
                    text = stringResource(R.string.select_organise_need_choice),
                    style = metaStyle,
                    color = colors.muted,
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                KouhiQuietButton(
                    text = stringResource(R.string.select_organise_cancel),
                    onClick = onDismiss,
                    enabled = !sheet.saving,
                    modifier = Modifier.weight(1f),
                )
                KouhiCtaButton(
                    text = if (sheet.saving) {
                        stringResource(R.string.select_organise_saving)
                    } else if (sheet.remove) {
                        stringResource(removeCtaRes)
                    } else {
                        stringResource(R.string.select_organise_apply)
                    },
                    onClick = onApply,
                    enabled = state.organiseCanApply,
                    modifier = Modifier.weight(1.45f),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KouhiText(
                    text = stringResource(if (sheet.remove) removeSectionRes else existingHeaderRes),
                    style = KouhiType.label,
                    color = colors.goldHi,
                    modifier = Modifier.weight(1f),
                )
                SelectTextButton(
                    text = stringResource(if (sheet.remove) removeSwitchRes else setSwitchRes),
                    enabled = !sheet.saving,
                    onClick = { onToggleRemove(!sheet.remove) },
                )
            }
            if (sheet.remove) {
                OrganiseRemoveBody(
                    state = state,
                    sheet = sheet,
                    options = options,
                    onSelectOption = onSelectOption,
                )
            } else {
                if (options.isEmpty()) {
                    KouhiText(
                        text = stringResource(emptyRes),
                        style = metaStyle,
                        color = colors.muted,
                    )
                } else {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        for (option in options) {
                            SelectOptionChip(
                                label = option.name,
                                selected = sheet.selectedId == option.id && sheet.query.isEmpty(),
                                enabled = !sheet.saving,
                                onClick = { onSelectOption(option.id) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                KouhiText(
                    text = stringResource(newHeaderRes),
                    style = KouhiType.label,
                    color = colors.goldHi,
                )
                OrganiseField(
                    state = fieldState,
                    placeholder = stringResource(placeholderRes),
                    enabled = !sheet.saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (problem != null) {
                    val problemText = when (problem) {
                        OrganiseNameProblem.TOO_LONG ->
                            stringResource(R.string.select_organise_too_long, ORGANISE_NAME_MAX_LENGTH)
                        OrganiseNameProblem.DUPLICATE ->
                            stringResource(R.string.select_organise_duplicate)
                    }
                    KouhiText(
                        text = problemText,
                        style = metaStyle,
                        color = colors.verm,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                } else {
                    KouhiText(
                        text = stringResource(R.string.select_organise_note, ORGANISE_NAME_MAX_LENGTH),
                        style = metaStyle,
                        color = colors.muted,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
    }
}

/** Body of the organisation sheet in remove mode: group/status explainer or removable tag chips (T-110). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrganiseRemoveBody(
    state: LibraryUiState,
    sheet: SelectOrganiseState,
    options: List<SelectOptionUi>,
    onSelectOption: (Long) -> Unit,
) {
    val colors = KouhiTheme.colors
    val explainStyle = KouhiType.captionItalic.copy(lineHeight = 17.25.sp)
    when (sheet.kind) {
        SelectOrganiseKind.GROUP -> {
            val countText = stringResource(
                if (state.selectedCount == 1) {
                    R.string.select_remove_selected_one
                } else {
                    R.string.select_remove_selected_many
                },
                state.selectedCount,
            )
            RemoveExplain(
                before = stringResource(R.string.select_remove_group_explain_before),
                bold = countText,
                after = stringResource(R.string.select_remove_group_explain_after),
                style = explainStyle,
            )
            KouhiText(
                text = stringResource(R.string.select_remove_group_note),
                style = explainStyle,
                color = colors.muted,
            )
        }
        SelectOrganiseKind.STATUS -> {
            val countText = stringResource(
                if (state.selectedCount == 1) {
                    R.string.select_remove_selected_one
                } else {
                    R.string.select_remove_selected_many
                },
                state.selectedCount,
            )
            RemoveExplain(
                before = stringResource(R.string.select_clear_status_explain_before),
                bold = countText,
                after = stringResource(R.string.select_clear_status_explain_after),
                style = explainStyle,
            )
            KouhiText(
                text = stringResource(R.string.select_clear_status_note),
                style = explainStyle,
                color = colors.muted,
            )
        }
        SelectOrganiseKind.TAG -> {
            if (options.isEmpty()) {
                KouhiText(
                    text = stringResource(
                        if (state.selectedCount == 1) {
                            R.string.select_remove_tag_empty_one
                        } else {
                            R.string.select_remove_tag_empty_many
                        },
                    ),
                    style = explainStyle,
                    color = colors.muted,
                )
            } else {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    for (option in options) {
                        SelectOptionChip(
                            label = option.name,
                            selected = sheet.selectedId == option.id,
                            removeMark = true,
                            enabled = !sheet.saving,
                            onClick = { onSelectOption(option.id) },
                        )
                    }
                }
                val picked = options.firstOrNull { it.id == sheet.selectedId }
                if (picked != null) {
                    RemoveExplain(
                        before = stringResource(R.string.select_remove_tag_explain_before),
                        bold = picked.name,
                        after = stringResource(R.string.select_remove_tag_explain_after),
                        style = explainStyle,
                    )
                }
            }
        }
    }
}

/** Explain line whose key phrase (the count or tag name) is bold gold, per the T-110 mockup. */
@Composable
private fun RemoveExplain(
    before: String,
    bold: String,
    after: String,
    style: TextStyle,
) {
    val colors = KouhiTheme.colors
    val text = buildAnnotatedString {
        append(before)
        withStyle(
            SpanStyle(
                fontWeight = FontWeight.SemiBold,
                fontStyle = FontStyle.Normal,
                color = colors.goldHi,
            ),
        ) { append(bold) }
        append(after)
    }
    BasicText(
        text = text,
        style = style.copy(color = colors.muted),
        softWrap = true,
    )
}

@Composable
private fun SelectOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    removeMark: Boolean = false,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .semantics(mergeDescendants = true) {}
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(shape)
                .then(
                    if (selected) {
                        Modifier.background(colors.washStrong, shape)
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(*gradients.field.toTypedArray()),
                            shape,
                        )
                    },
                )
                .border(1.dp, if (selected) colors.gold else colors.lineSoft, shape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (removeMark) {
                Image(
                    painter = painterResource(R.drawable.kouhi_ic_minus),
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    colorFilter = ColorFilter.tint(if (selected) colors.verm else colors.gold),
                )
            }
            KouhiText(
                text = label,
                style = KouhiType.caption.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                ),
                color = if (selected) colors.text else colors.muted,
                modifier = Modifier.widthIn(max = 220.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OrganiseField(
    state: TextFieldState,
    placeholder: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(4.dp)
    val textStyle = KouhiType.body.copy(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = colors.text,
    )
    val placeholderStyle = textStyle.copy(
        fontStyle = FontStyle.Italic,
        color = colors.faint,
    )
    BasicTextField(
        state = state,
        modifier = modifier
            .alpha(if (enabled) 1f else 0.6f)
            .clip(shape)
            .background(colors.field)
            .border(2.dp, if (focused) colors.focus else Color.Transparent, shape)
            .border(1.dp, if (focused) colors.gold else colors.lineSoft, shape),
        enabled = enabled,
        textStyle = textStyle,
        lineLimits = TextFieldLineLimits.SingleLine,
        interactionSource = interactionSource,
        cursorBrush = SolidColor(colors.goldHi),
        decorator = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 12.dp),
            ) {
                if (state.text.isEmpty()) {
                    KouhiText(
                        text = placeholder,
                        style = placeholderStyle,
                        color = colors.faint,
                    )
                }
                innerTextField()
            }
        },
    )
}

/** Delete confirmation that spells out the count and that only Kouhi's copies are removed (T-107). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeleteConfirmDialog(
    confirm: DeleteConfirmState,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(10.dp)
    BackHandler(enabled = true) {
        if (!confirm.deleting) onCancel()
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.sheetScrim)
            .pointerInput(confirm.deleting) {
                detectTapGestures(onTap = { if (!confirm.deleting) onCancel() })
            },
        contentAlignment = Alignment.Center,
    ) {
        // Same scroll wrapper as the Manage delete dialog: at font 2.0 in landscape the
        // card is taller than the screen, so it scrolls instead of clipping its buttons (T-111).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .shadow(
                    elevation = 18.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.75f),
                    spotColor = Color.Black.copy(alpha = 0.75f),
                )
                .clip(shape)
                .background(Brush.verticalGradient(*gradients.panel.toTypedArray()))
                .border(1.dp, colors.line, shape)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                }
                .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp),
        ) {
            KouhiText(
                text = stringResource(
                    if (confirm.count == 1) {
                        R.string.select_delete_title_one
                    } else {
                        R.string.select_delete_title_many
                    },
                    confirm.count,
                ),
                style = KouhiType.title.copy(
                    fontSize = 21.sp,
                    lineHeight = 24.15.sp,
                    letterSpacing = (-0.105f).sp,
                ),
                color = colors.text,
            )
            Spacer(Modifier.height(7.dp))
            KouhiText(
                text = stringResource(
                    if (confirm.count == 1) {
                        R.string.select_delete_body_one
                    } else {
                        R.string.select_delete_body_many
                    },
                    confirm.count,
                ),
                style = KouhiType.body.copy(
                    fontSize = 13.sp,
                    lineHeight = 19.5.sp,
                    fontStyle = FontStyle.Italic,
                ),
                color = colors.muted,
            )
            if (confirm.failed) {
                Spacer(Modifier.height(8.dp))
                KouhiText(
                    text = confirm.failedDetail?.let {
                        stringResource(R.string.select_delete_failed_detail, it)
                    } ?: stringResource(R.string.select_delete_failed),
                    style = KouhiType.captionItalic.copy(lineHeight = 15.525.sp),
                    color = colors.verm,
                )
            }
            Spacer(Modifier.height(16.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KouhiQuietButton(
                    text = stringResource(R.string.select_delete_cancel),
                    onClick = onCancel,
                    enabled = !confirm.deleting,
                )
                DeleteConfirmButton(
                    text = stringResource(
                        if (confirm.deleting) R.string.select_delete_deleting else R.string.select_delete_confirm,
                    ),
                    enabled = !confirm.deleting,
                    onClick = onConfirm,
                )
            }
        }
        }
    }
}

@Composable
private fun DeleteConfirmButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .background(colors.verm)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        KouhiText(
            text = text,
            style = KouhiType.uiSmall.copy(
                fontWeight = FontWeight.SemiBold,
                lineHeight = 16.25.sp,
            ),
            color = colors.bg,
            textAlign = TextAlign.Center,
        )
    }
}
