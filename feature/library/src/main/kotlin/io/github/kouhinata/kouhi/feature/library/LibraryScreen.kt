package io.github.kouhinata.kouhi.feature.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
 * Library list with import progress and plain failure reasons (FR-001, FR-002).
 * Shows imported titles with their group when they have one, the empty state and the failure notice.
 */
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onAddClick: () -> Unit,
    onDismissFailures: () -> Unit,
    onDismissUngrouped: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val resources = LocalResources.current
    val showStatus = state.isImporting || state.failures.isNotEmpty() || state.ungrouped.isNotEmpty()
    val showEmpty = state.items.isEmpty() && !state.isImporting
    val topPadding = if (!showStatus && state.items.isNotEmpty()) 10.dp else 0.dp
    LazyColumn(
        modifier = modifier.fillMaxSize(),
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
        } else if (state.items.isNotEmpty()) {
            itemsIndexed(state.items, key = { _, item -> item.id }) { index, item ->
                val cover = rememberCover(item.coverPath)
                KouhiLibraryRow(
                    title = item.title,
                    author = item.author,
                    groupName = item.groupName,
                    kind = stringResource(item.kind.labelRes()),
                    format = item.format,
                    cover = cover,
                    showDivider = index < state.items.lastIndex,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

@StringRes
private fun LibraryKind.labelRes(): Int = when (this) {
    LibraryKind.BOOK -> R.string.library_kind_book
    LibraryKind.COMIC -> R.string.library_kind_comic
    LibraryKind.VIDEO -> R.string.library_kind_video
}
