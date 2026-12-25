package io.github.kouhinata.kouhi.feature.library

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kouhinata.kouhi.core.design.KouhiCtaButton
import io.github.kouhinata.kouhi.core.design.KouhiEmptyState
import io.github.kouhinata.kouhi.core.design.KouhiFailBox
import io.github.kouhinata.kouhi.core.design.KouhiLibraryRow
import io.github.kouhinata.kouhi.core.design.KouhiQuietButton
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.design.R as DesignR
import io.github.kouhinata.kouhi.core.documents.importing.message

/**
 * Library list with group browsing, covers, status, tags and progress (FR-001, FR-002, US-02, T-105).
 * Progress-dependent tabs are left out until progress works (owner change, K-08).
 */
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onAddClick: () -> Unit,
    onSelectGroup: (Long?) -> Unit,
    onDismissFailures: () -> Unit,
    onDismissUngrouped: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val resources = LocalResources.current
    val showStatus = state.isImporting || state.failures.isNotEmpty() || state.ungrouped.isNotEmpty()
    val showEmpty = state.items.isEmpty() && !state.isImporting
    val visibleItems = state.visibleItems
    val hasGroups = state.groups.isNotEmpty()
    val topPadding = if (!showStatus && visibleItems.isNotEmpty()) {
        if (hasGroups) 4.dp else 10.dp
    } else {
        0.dp
    }
    Column(modifier = modifier.fillMaxSize()) {
        if (hasGroups && state.items.isNotEmpty()) {
            LibraryGroupStrip(
                groups = state.groups,
                totalCount = state.items.size,
                selectedGroupId = state.selectedGroupId,
                onSelectGroup = onSelectGroup,
            )
        }
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(top = topPadding, bottom = 24.dp),
        ) {
            if (showStatus) {
                item(key = "import-status") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 10.dp,
                                bottom = if (state.items.isEmpty()) 0.dp else 8.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.isImporting) {
                            KouhiText(
                                text = stringResource(
                                    R.string.library_importing,
                                    state.progressDone,
                                    state.progressTotal,
                                ),
                                style = KouhiType.uiSmall,
                                color = colors.muted,
                            )
                        }
                        if (state.failures.isNotEmpty()) {
                            val slice = noticeSlice(state.failures)
                            val lines = slice.visible.map { item ->
                                resources.getString(
                                    R.string.library_import_failure_line,
                                    item.fileName,
                                    item.failure.message(resources),
                                )
                            }.toMutableList()
                            if (slice.hiddenCount > 0) {
                                lines += resources.getString(
                                    if (slice.hiddenCount == 1) {
                                        R.string.library_notice_more_one
                                    } else {
                                        R.string.library_notice_more_many
                                    },
                                    slice.hiddenCount,
                                )
                            }
                            KouhiFailBox(
                                heading = resources.getString(
                                    if (state.failures.size == 1) {
                                        R.string.library_import_failures_one
                                    } else {
                                        R.string.library_import_failures_many
                                    },
                                    state.failures.size,
                                ),
                                lines = lines,
                                actions = {
                                    KouhiQuietButton(
                                        text = stringResource(R.string.library_dismiss),
                                        onClick = onDismissFailures,
                                    )
                                },
                            )
                        }
                        if (state.ungrouped.isNotEmpty()) {
                            val slice = noticeSlice(state.ungrouped)
                            val lines = mutableListOf(
                                resources.getString(
                                    if (state.ungrouped.size == 1) {
                                        R.string.library_ungrouped_body_one
                                    } else {
                                        R.string.library_ungrouped_body_many
                                    },
                                ),
                            )
                            lines += slice.visible.map { item ->
                                resources.getString(
                                    R.string.library_ungrouped_line,
                                    item.fileName,
                                    item.groupName,
                                )
                            }
                            if (slice.hiddenCount > 0) {
                                lines += resources.getString(
                                    if (slice.hiddenCount == 1) {
                                        R.string.library_notice_more_one
                                    } else {
                                        R.string.library_notice_more_many
                                    },
                                    slice.hiddenCount,
                                )
                            }
                            KouhiFailBox(
                                heading = resources.getString(
                                    if (state.ungrouped.size == 1) {
                                        R.string.library_ungrouped_one
                                    } else {
                                        R.string.library_ungrouped_many
                                    },
                                    state.ungrouped.size,
                                ),
                                lines = lines,
                                actions = {
                                    KouhiQuietButton(
                                        text = stringResource(R.string.library_dismiss),
                                        onClick = onDismissUngrouped,
                                    )
                                },
                            )
                        }
                    }
                }
            }
            if (showEmpty) {
                item(key = "empty") {
                    KouhiEmptyState(
                        title = stringResource(R.string.library_empty_title),
                        body = stringResource(R.string.library_empty_body),
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 24.dp),
                        action = {
                            KouhiCtaButton(
                                text = stringResource(R.string.library_add_files),
                                onClick = onAddClick,
                                iconRes = DesignR.drawable.kouhi_ic_plus,
                            )
                        },
                    )
                }
            } else if (visibleItems.isNotEmpty()) {
                itemsIndexed(visibleItems, key = { _, item -> item.id }) { index, item ->
                    val cover = rememberCover(item.coverPath)
                    KouhiLibraryRow(
                        title = item.title,
                        author = item.author,
                        groupName = item.groupName,
                        status = item.statusName,
                        tags = item.tags,
                        progressPercent = item.progressPercent,
                        kind = stringResource(item.kind.labelRes()),
                        format = item.format,
                        cover = cover,
                        showDivider = index < visibleItems.lastIndex,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

/** The approved group strip: All groups and each group with its title count (T-105). */
@Composable
private fun LibraryGroupStrip(
    groups: List<LibraryGroupUi>,
    totalCount: Int,
    selectedGroupId: Long?,
    onSelectGroup: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stripDescription = stringResource(R.string.library_group_strip_description)
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .semantics { contentDescription = stripDescription },
        contentPadding = PaddingValues(start = 7.dp, end = 7.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "all-groups") {
            GroupChip(
                label = stringResource(R.string.library_all_groups),
                count = totalCount,
                selected = selectedGroupId == null,
                onClick = { onSelectGroup(null) },
            )
        }
        items(groups, key = { group -> group.id }) { group ->
            GroupChip(
                label = group.name,
                count = group.itemCount,
                selected = selectedGroupId == group.id,
                onClick = { onSelectGroup(group.id) },
            )
        }
    }
}

@Composable
private fun GroupChip(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val chipShape = RoundedCornerShape(4.dp)
    val pillShape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(chipShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(pillShape)
                .then(
                    if (selected) {
                        Modifier.background(colors.washStrong)
                    } else {
                        Modifier.background(Brush.verticalGradient(*gradients.field.toTypedArray()))
                    },
                )
                .border(1.dp, if (selected) colors.gold else colors.lineSoft, pillShape)
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Image(
                painter = painterResource(DesignR.drawable.kouhi_ic_folder),
                contentDescription = null,
                modifier = Modifier
                    .size(13.dp)
                    .alpha(if (selected) 1f else 0.85f),
                colorFilter = ColorFilter.tint(if (selected) colors.goldHi else colors.gold),
            )
            KouhiText(
                text = label,
                style = KouhiType.caption.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    lineHeight = 12.sp,
                ),
                color = if (selected) colors.text else colors.muted,
                modifier = Modifier.widthIn(max = 220.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            KouhiText(
                text = count.toString(),
                style = KouhiType.caption.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    lineHeight = 11.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = if (selected) colors.verm else colors.gold,
                maxLines = 1,
            )
        }
    }
}

@StringRes
private fun LibraryKind.labelRes(): Int = when (this) {
    LibraryKind.BOOK -> R.string.library_kind_book
    LibraryKind.COMIC -> R.string.library_kind_comic
    LibraryKind.VIDEO -> R.string.library_kind_video
}
