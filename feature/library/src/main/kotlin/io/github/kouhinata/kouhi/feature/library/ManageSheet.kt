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
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.design.R as DesignR
import kotlinx.coroutines.flow.drop

/** The 48dp masthead pencil that opens the Manage sheet right of Select and Sort (T-112). */
@Composable
fun LibraryManageButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(6.dp)
    val description = stringResource(R.string.manage_open)
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.kouhi_ic_pencil),
            contentDescription = null,
            modifier = Modifier.size(21.dp),
            colorFilter = ColorFilter.tint(colors.goldHi),
        )
    }
}

/**
 * The Manage sheet (FR-007, T-112): Groups / Tags / Statuses tabs pinned under the header,
 * rows scrolling inside, and a pinned footer with the result notice and Done. The same sheet
 * shows the inline rename form when a row's pencil is tapped.
 */
@Composable
fun ManageSheet(
    state: LibraryUiState,
    onSelectTab: (ManageTab) -> Unit,
    onStartRename: (ManageRowUi) -> Unit,
    onDraftChange: (String) -> Unit,
    onCancelRename: () -> Unit,
    onApplyRename: () -> Unit,
    onRequestDelete: (ManageRowUi) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.manageOpen) return
    val form = state.renameForm
    if (form != null) {
        BackHandler(enabled = true) {
            if (!form.saving) onCancelRename()
        }
        key(form.kind, form.id) {
            RenameSheetContent(
                state = state,
                form = form,
                onDraftChange = onDraftChange,
                onCancel = onCancelRename,
                onApply = onApplyRename,
                modifier = modifier,
            )
        }
        return
    }
    BackHandler(enabled = state.manageDelete == null) {
        onDismiss()
    }
    ManageListContent(
        state = state,
        onSelectTab = onSelectTab,
        onStartRename = onStartRename,
        onRequestDelete = onRequestDelete,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

@Composable
private fun ManageListContent(
    state: LibraryUiState,
    onSelectTab: (ManageTab) -> Unit,
    onStartRename: (ManageRowUi) -> Unit,
    onRequestDelete: (ManageRowUi) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = state.manageDelete != null
    val rows = state.manageRows
    val notice = state.manageNotice
    ManageSheetShell(
        title = stringResource(R.string.manage_title),
        subtitle = stringResource(R.string.manage_subtitle),
        onDismiss = { if (!busy) onDismiss() },
        closeContentDescription = stringResource(R.string.manage_close),
        dismissOnScrim = !busy,
        modifier = modifier,
        pinnedTop = {
            ManageTabs(
                state = state,
                enabled = !busy,
                onSelectTab = onSelectTab,
            )
        },
        footer = {
            if (notice != null) {
                ManageNoticeLine(
                    text = manageNoticeText(notice),
                    error = false,
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                )
            }
            ManageCtaButton(
                text = stringResource(R.string.manage_done),
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 6.dp),
        ) {
            if (rows.isEmpty()) {
                item(key = "empty") {
                    ManageEmptyPanel(
                        tab = state.manageTab,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 18.dp),
                    )
                }
            } else {
                itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                    ManageRow(
                        kind = state.manageTab.kind,
                        row = row,
                        showDivider = index < rows.lastIndex,
                        enabled = !busy,
                        onRename = { onStartRename(row) },
                        onDelete = { onRequestDelete(row) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManageTabs(
    state: LibraryUiState,
    enabled: Boolean,
    onSelectTab: (ManageTab) -> Unit,
) {
    val colors = KouhiTheme.colors
    val tabRowDescription = stringResource(R.string.manage_tablist)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .semantics { contentDescription = tabRowDescription },
            verticalAlignment = Alignment.Top,
        ) {
            for (tab in ManageTab.entries) {
                val selected = state.manageTab == tab
                val iconRes = iconFor(tab.kind)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 62.dp)
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) },
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Image(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            colorFilter = ColorFilter.tint(
                                if (selected) colors.goldHi else colors.gold.copy(alpha = 0.76f),
                            ),
                        )
                        Spacer(Modifier.height(4.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(
                                5.dp,
                                Alignment.CenterHorizontally,
                            ),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            KouhiText(
                                text = stringResource(tabLabelRes(tab)),
                                style = KouhiType.uiSmall.copy(
                                    fontSize = 12.5.sp,
                                    lineHeight = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = if (selected) colors.text else colors.muted,
                            )
                            KouhiText(
                                text = state.manageTabCount(tab).toString(),
                                style = KouhiType.caption.copy(
                                    fontSize = 11.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = if (selected) colors.verm else colors.gold,
                            )
                        }
                    }
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(0.56f)
                                .height(2.dp)
                                .background(colors.verm, RoundedCornerShape(1.dp)),
                        )
                    }
                }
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
private fun ManageRow(
    kind: SelectOrganiseKind,
    row: ManageRowUi,
    showDivider: Boolean,
    enabled: Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val renameDescription = stringResource(R.string.manage_rename_row, row.name)
    val deleteDescription = stringResource(R.string.manage_delete_row, row.name)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 62.dp)
                .padding(start = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tileShape = RoundedCornerShape(6.dp)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(tileShape)
                    .background(Brush.verticalGradient(*gradients.field.toTypedArray()), tileShape)
                    .border(1.dp, colors.lineSoft, tileShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(iconFor(kind)),
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                    colorFilter = ColorFilter.tint(colors.gold),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp, end = 2.dp),
            ) {
                KouhiText(
                    text = row.name,
                    style = KouhiType.heading,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                KouhiText(
                    text = titleCountLabel(row.count),
                    style = KouhiType.captionItalic,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RowActionButton(
                iconRes = R.drawable.kouhi_ic_pencil,
                tint = colors.goldHi,
                description = renameDescription,
                enabled = enabled,
                onClick = onRename,
            )
            RowActionButton(
                iconRes = R.drawable.kouhi_ic_trash,
                tint = colors.verm,
                description = deleteDescription,
                enabled = enabled,
                onClick = onDelete,
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.lineRow),
            )
        }
    }
}

@Composable
private fun RowActionButton(
    iconRes: Int,
    tint: Color,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(19.dp),
            colorFilter = ColorFilter.tint(tint),
        )
    }
}

@Composable
private fun ManageEmptyPanel(
    tab: ManageTab,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val titleRes = when (tab) {
        ManageTab.GROUPS -> R.string.manage_empty_groups_title
        ManageTab.TAGS -> R.string.manage_empty_tags_title
        ManageTab.STATUSES -> R.string.manage_empty_statuses_title
    }
    val bodyRes = when (tab) {
        ManageTab.GROUPS -> R.string.manage_empty_groups_body
        ManageTab.TAGS -> R.string.manage_empty_tags_body
        ManageTab.STATUSES -> R.string.manage_empty_statuses_body
    }
    Column(
        modifier = modifier
            .drawBehind {
                drawRoundRect(
                    color = colors.lineSoft,
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(6.dp.toPx(), 4.dp.toPx()),
                            0f,
                        ),
                    ),
                )
            }
            .padding(horizontal = 16.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(iconFor(tab.kind)),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            colorFilter = ColorFilter.tint(colors.gold),
        )
        Spacer(Modifier.height(7.dp))
        KouhiText(
            text = stringResource(titleRes),
            style = KouhiType.heading.copy(lineHeight = 20.sp),
            color = colors.text,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(3.dp))
        KouhiText(
            text = stringResource(bodyRes),
            style = KouhiType.captionItalic.copy(fontSize = 12.sp, lineHeight = 18.sp),
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RenameSheetContent(
    state: LibraryUiState,
    form: RenameFormState,
    onDraftChange: (String) -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val nameState = state.renameNameState
    val isError = nameState?.isError == true
    val helperText = when (nameState) {
        null, RenameNameState.VALID ->
            stringResource(R.string.manage_rename_helper, ORGANISE_NAME_MAX_LENGTH)
        RenameNameState.EMPTY -> stringResource(R.string.manage_rename_empty)
        RenameNameState.UNCHANGED -> stringResource(R.string.manage_rename_unchanged)
        RenameNameState.TOO_LONG ->
            stringResource(R.string.manage_rename_too_long, ORGANISE_NAME_MAX_LENGTH)
        RenameNameState.DUPLICATE -> stringResource(R.string.manage_rename_duplicate)
    }
    ManageSheetShell(
        title = stringResource(renameTitleRes(form.kind)),
        subtitle = stringResource(R.string.manage_rename_subtitle, form.currentName),
        onDismiss = { if (!form.saving) onCancel() },
        closeContentDescription = stringResource(R.string.manage_rename_close),
        dismissOnScrim = !form.saving,
        modifier = modifier,
        footer = {
            if (form.failed) {
                ManageNoticeLine(
                    text = when {
                        form.failedDetail != null ->
                            stringResource(R.string.manage_rename_failed_detail, form.failedDetail)
                        form.failedReason == ManageFailureReason.DUPLICATE ->
                            stringResource(R.string.manage_rename_failed_duplicate)
                        form.failedReason == ManageFailureReason.MISSING ->
                            stringResource(R.string.manage_rename_failed_missing)
                        else -> stringResource(R.string.manage_rename_failed)
                    },
                    error = true,
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ManageQuietButton(
                    text = stringResource(R.string.manage_rename_cancel),
                    onClick = onCancel,
                    enabled = !form.saving,
                    modifier = Modifier.weight(1f),
                )
                ManageCtaButton(
                    text = stringResource(
                        if (form.saving) R.string.manage_rename_saving else R.string.manage_rename_confirm,
                    ),
                    onClick = onApply,
                    enabled = state.renameCanSave,
                    modifier = Modifier.weight(1.45f),
                )
            }
        },
    ) {
        val fieldState = rememberTextFieldState(
            initialText = form.draft,
            initialSelection = TextRange(0, form.draft.length),
        )
        val currentDraft by rememberUpdatedState(form.draft)
        val currentOnDraftChange by rememberUpdatedState(onDraftChange)
        LaunchedEffect(fieldState) {
            snapshotFlow { fieldState.text.toString() }
                .drop(1)
                .collect { text ->
                    if (text != currentDraft) currentOnDraftChange(text)
                }
        }
        LaunchedEffect(form.draft) {
            if (fieldState.text.toString() != form.draft) {
                fieldState.edit {
                    replace(0, length, form.draft)
                    selection = TextRange(form.draft.length)
                }
            }
        }
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
        ) {
            KouhiText(
                text = stringResource(renameLabelRes(form.kind)),
                style = KouhiType.label,
                color = colors.goldHi,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            Spacer(Modifier.height(8.dp))
            RenameField(
                state = fieldState,
                label = stringResource(renameLabelRes(form.kind)),
                isError = isError,
                enabled = !form.saving,
                focusRequester = focusRequester,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            KouhiText(
                text = helperText,
                style = KouhiType.captionItalic.copy(lineHeight = 17.25.sp),
                color = if (isError) colors.verm else colors.muted,
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .semantics {
                        if (isError) liveRegion = LiveRegionMode.Assertive
                    },
            )
        }
    }
}

@Composable
private fun RenameField(
    state: TextFieldState,
    label: String,
    isError: Boolean,
    enabled: Boolean,
    focusRequester: FocusRequester,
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
    val borderColor = when {
        isError -> colors.verm
        focused -> colors.gold
        else -> colors.lineSoft
    }
    val ringColor = if (focused && !isError) colors.focus else Color.Transparent
    val selectionColors = remember(colors.goldHi, colors.washPress) {
        TextSelectionColors(handleColor = colors.goldHi, backgroundColor = colors.washPress)
    }
    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
        BasicTextField(
            state = state,
            modifier = modifier
                .alpha(if (enabled) 1f else 0.6f)
                .heightIn(min = 50.dp)
                .clip(shape)
                .background(colors.field)
                .border(2.dp, ringColor, shape)
                .border(1.dp, borderColor, shape)
                .focusRequester(focusRequester)
                .semantics { contentDescription = label },
            enabled = enabled,
            textStyle = textStyle,
            lineLimits = TextFieldLineLimits.MultiLine(),
            interactionSource = interactionSource,
            cursorBrush = SolidColor(colors.goldHi),
            decorator = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 13.dp, vertical = 12.dp),
                ) {
                    innerTextField()
                }
            },
        )
    }
}

@Composable
private fun ManageSheetShell(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    closeContentDescription: String,
    dismissOnScrim: Boolean,
    modifier: Modifier = Modifier,
    pinnedTop: (@Composable () -> Unit)? = null,
    footer: @Composable ColumnScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit,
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
                .background(Brush.verticalGradient(*gradients.sheet.toTypedArray()))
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
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = dismissOnScrim, role = Role.Button, onClick = onDismiss)
                        .semantics { contentDescription = closeContentDescription },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(DesignR.drawable.kouhi_ic_close),
                        contentDescription = null,
                        modifier = Modifier.size(21.dp),
                        colorFilter = ColorFilter.tint(colors.goldHi),
                    )
                }
            }
            pinnedTop?.invoke()
            body()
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
                content = footer,
            )
        }
    }
}

@Composable
private fun ManageNoticeLine(
    text: String,
    error: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                liveRegion = if (error) LiveRegionMode.Assertive else LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Image(
            painter = painterResource(R.drawable.kouhi_ic_info),
            contentDescription = null,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(15.dp),
            colorFilter = ColorFilter.tint(if (error) colors.verm else colors.gold),
        )
        KouhiText(
            text = text,
            style = KouhiType.uiSmall.copy(
                fontSize = 12.sp,
                lineHeight = 17.4.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = if (error) colors.verm else colors.goldHi,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ManageCtaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .then(
                if (enabled) {
                    Modifier.shadow(
                        elevation = 3.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.45f),
                        spotColor = Color.Black.copy(alpha = 0.45f),
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(Brush.verticalGradient(*gradients.gold.toTypedArray()), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        KouhiText(
            text = text,
            style = KouhiType.label.copy(
                letterSpacing = 0.195.sp,
                lineHeight = 17.sp,
            ),
            color = colors.goldInk,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ManageQuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .background(Brush.verticalGradient(*gradients.field.toTypedArray()), shape)
            .border(1.dp, colors.lineSoft, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        KouhiText(
            text = text,
            style = KouhiType.uiSmall.copy(
                fontWeight = FontWeight.Medium,
                lineHeight = 17.sp,
                letterSpacing = 0.0625.sp,
            ),
            color = colors.goldHi,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ManageDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .background(colors.verm, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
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

/** Delete confirmation for a group, tag or status, layered over the Manage sheet (T-112). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManageDeleteDialog(
    target: ManageDeleteState,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(10.dp)
    val largeFont = LocalDensity.current.fontScale >= 1.5f
    BackHandler(enabled = true) {
        if (!target.deleting) onCancel()
    }
    val title = stringResource(
        when (target.kind) {
            SelectOrganiseKind.GROUP -> R.string.manage_delete_title_group
            SelectOrganiseKind.TAG -> R.string.manage_delete_title_tag
            SelectOrganiseKind.STATUS -> R.string.manage_delete_title_status
        },
        target.name,
    )
    val body = if (target.count == 0) {
        stringResource(R.string.manage_delete_body_zero)
    } else {
        when (target.kind) {
            SelectOrganiseKind.GROUP ->
                if (target.count == 1) {
                    stringResource(R.string.manage_delete_body_group_one)
                } else {
                    stringResource(R.string.manage_delete_body_group_many, target.count)
                }
            SelectOrganiseKind.TAG ->
                if (target.count == 1) {
                    stringResource(R.string.manage_delete_body_tag_one, target.name)
                } else {
                    stringResource(R.string.manage_delete_body_tag_many, target.name, target.count)
                }
            SelectOrganiseKind.STATUS ->
                if (target.count == 1) {
                    stringResource(R.string.manage_delete_body_status_one)
                } else {
                    stringResource(R.string.manage_delete_body_status_many, target.count)
                }
        }
    }
    val confirmLabel = if (target.deleting) {
        stringResource(R.string.select_delete_deleting)
    } else {
        stringResource(
            when (target.kind) {
                SelectOrganiseKind.GROUP -> R.string.manage_delete_confirm_group
                SelectOrganiseKind.TAG -> R.string.manage_delete_confirm_tag
                SelectOrganiseKind.STATUS -> R.string.manage_delete_confirm_status
            },
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.sheetScrim)
            .pointerInput(target.deleting) {
                detectTapGestures(onTap = { if (!target.deleting) onCancel() })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = if (largeFont) 340.dp else 320.dp)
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
                    .padding(
                        start = if (largeFont) 20.dp else 18.dp,
                        end = if (largeFont) 20.dp else 18.dp,
                        top = if (largeFont) 22.dp else 18.dp,
                        bottom = if (largeFont) 18.dp else 14.dp,
                    ),
            ) {
                KouhiText(
                    text = title,
                    style = KouhiType.title.copy(
                        fontSize = 21.sp,
                        lineHeight = 24.15.sp,
                        letterSpacing = (-0.105f).sp,
                    ),
                    color = colors.text,
                )
                Spacer(Modifier.height(if (largeFont) 10.dp else 7.dp))
                KouhiText(
                    text = body,
                    style = KouhiType.body.copy(
                        fontSize = 13.sp,
                        lineHeight = 19.5.sp,
                        fontStyle = FontStyle.Italic,
                    ),
                    color = colors.muted,
                )
                if (target.failed) {
                    Spacer(Modifier.height(8.dp))
                    KouhiText(
                        text = when {
                            target.failedDetail != null ->
                                stringResource(R.string.manage_delete_failed_detail, target.failedDetail)
                            target.failedReason == ManageFailureReason.MISSING ->
                                stringResource(R.string.manage_delete_failed_missing)
                            else -> stringResource(R.string.select_delete_failed)
                        },
                        style = KouhiType.captionItalic.copy(lineHeight = 15.525.sp),
                        color = colors.verm,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
                Spacer(Modifier.height(if (largeFont) 18.dp else 16.dp))
                if (largeFont) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ManageQuietButton(
                            text = stringResource(R.string.select_delete_cancel),
                            onClick = onCancel,
                            enabled = !target.deleting,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ManageDangerButton(
                            text = confirmLabel,
                            onClick = onConfirm,
                            enabled = !target.deleting,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ManageQuietButton(
                            text = stringResource(R.string.select_delete_cancel),
                            onClick = onCancel,
                            enabled = !target.deleting,
                        )
                        ManageDangerButton(
                            text = confirmLabel,
                            onClick = onConfirm,
                            enabled = !target.deleting,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun titleCountLabel(count: Int): String = when (count) {
    0 -> stringResource(R.string.manage_count_none)
    1 -> stringResource(R.string.manage_count_one)
    else -> stringResource(R.string.manage_count_many, count)
}

@Composable
private fun manageNoticeText(notice: ManageNotice): String {
    val newName = notice.renamedTo
    if (newName != null) {
        return stringResource(R.string.manage_rename_notice, notice.name, newName)
    }
    val count = notice.count
    if (count == 0) {
        val res = when (notice.kind) {
            SelectOrganiseKind.GROUP -> R.string.manage_delete_notice_zero_group
            SelectOrganiseKind.TAG -> R.string.manage_delete_notice_zero_tag
            SelectOrganiseKind.STATUS -> R.string.manage_delete_notice_zero_status
        }
        return stringResource(res, notice.name)
    }
    return when (notice.kind) {
        SelectOrganiseKind.GROUP ->
            if (count == 1) {
                stringResource(R.string.manage_delete_notice_group_one, notice.name)
            } else {
                stringResource(R.string.manage_delete_notice_group_many, notice.name, count)
            }
        SelectOrganiseKind.TAG ->
            if (count == 1) {
                stringResource(R.string.manage_delete_notice_tag_one, notice.name)
            } else {
                stringResource(R.string.manage_delete_notice_tag_many, notice.name, count)
            }
        SelectOrganiseKind.STATUS ->
            if (count == 1) {
                stringResource(R.string.manage_delete_notice_status_one, notice.name)
            } else {
                stringResource(R.string.manage_delete_notice_status_many, notice.name, count)
            }
    }
}

private fun iconFor(kind: SelectOrganiseKind): Int = when (kind) {
    SelectOrganiseKind.GROUP -> DesignR.drawable.kouhi_ic_folder
    SelectOrganiseKind.TAG -> DesignR.drawable.kouhi_ic_tag
    SelectOrganiseKind.STATUS -> DesignR.drawable.kouhi_ic_flag
}

private fun tabLabelRes(tab: ManageTab): Int = when (tab) {
    ManageTab.GROUPS -> R.string.manage_tab_groups
    ManageTab.TAGS -> R.string.manage_tab_tags
    ManageTab.STATUSES -> R.string.manage_tab_statuses
}

private fun renameTitleRes(kind: SelectOrganiseKind): Int = when (kind) {
    SelectOrganiseKind.GROUP -> R.string.manage_rename_title_group
    SelectOrganiseKind.TAG -> R.string.manage_rename_title_tag
    SelectOrganiseKind.STATUS -> R.string.manage_rename_title_status
}

private fun renameLabelRes(kind: SelectOrganiseKind): Int = when (kind) {
    SelectOrganiseKind.GROUP -> R.string.manage_rename_label_group
    SelectOrganiseKind.TAG -> R.string.manage_rename_label_tag
    SelectOrganiseKind.STATUS -> R.string.manage_rename_label_status
}
