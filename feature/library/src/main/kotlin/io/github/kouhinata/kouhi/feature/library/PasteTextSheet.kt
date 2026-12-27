package io.github.kouhinata.kouhi.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kouhinata.kouhi.core.design.KouhiCtaButton
import io.github.kouhinata.kouhi.core.design.KouhiFailBox
import io.github.kouhinata.kouhi.core.design.KouhiQuietButton
import io.github.kouhinata.kouhi.core.design.KouhiSheet
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.documents.importing.message
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * The Pasted text sheet (FR-003): optional single-line Title, byte-exact Text, clipboard Paste
 * that inserts at the cursor without overwriting, live character count, disabled Import with a
 * plain reason while the text is empty or whitespace-only, failures that preserve the draft and
 * the Discard text? confirmation once either field holds any character.
 */
@Composable
fun PasteTextSheet(
    state: LibraryUiState,
    onTitleChange: (String) -> Unit,
    onTextChange: (String) -> Unit,
    onClipboardProblem: (PasteClipboardProblem) -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
    onDismissFailures: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val resources = LocalResources.current
    val clipboard = LocalClipboard.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val titleState = rememberTextFieldState(initialText = state.pasteTitle)
    val textState = rememberTextFieldState(initialText = state.pasteText)
    val textFocusRequester = remember { FocusRequester() }
    val editingEnabled = !state.pasteImporting && !state.pasteDiscardOpen
    val backupRunning = state.backupRunning

    LaunchedEffect(state.pasteDiscardOpen) {
        if (state.pasteDiscardOpen) {
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(titleState) {
        snapshotFlow { titleState.text.toString() }
            .drop(1)
            .collect { onTitleChange(it) }
    }
    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() }
            .drop(1)
            .collect { onTextChange(it) }
    }

    val flushDraft: () -> Unit = {
        onTitleChange(titleState.text.toString())
        onTextChange(textState.text.toString())
    }
    val requestClose: () -> Unit = {
        flushDraft()
        onCancel()
    }
    val confirmImport: () -> Unit = {
        flushDraft()
        onImport()
    }
    val pasteFromClipboard: () -> Unit = {
        scope.launch {
            val clipText = try {
                readClipboardText(clipboard)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                onClipboardProblem(PasteClipboardProblem.UNREADABLE)
                return@launch
            }
            if (clipText.isNullOrEmpty()) {
                onClipboardProblem(PasteClipboardProblem.EMPTY)
                return@launch
            }
            val insertion = insertPastedText(
                text = textState.text.toString(),
                selectionStart = textState.selection.start,
                selectionEnd = textState.selection.end,
                insert = clipText,
            )
            textState.edit {
                replace(0, length, insertion.text)
                selection = androidx.compose.ui.text.TextRange(insertion.cursor, insertion.cursor)
            }
            onTextChange(insertion.text)
            textFocusRequester.requestFocus()
        }
    }

    val liveText = textState.text
    val liveTextValue = liveText.toString()
    val characterCount = liveText.length
    val textCanImport = pasteCanImport(liveTextValue)
    val clipboardProblem = state.pasteClipboardProblem
    val metaStyle = KouhiType.captionItalic.copy(lineHeight = 16.1.sp)

    BackHandler(enabled = !state.pasteDiscardOpen && state.duplicates.isEmpty()) {
        requestClose()
    }
    BackHandler(enabled = state.pasteDiscardOpen) {
        onKeepEditing()
    }

    Box(modifier = modifier.fillMaxSize()) {
        KouhiSheet(
            title = stringResource(R.string.paste_sheet_title),
            subtitle = stringResource(R.string.paste_sheet_subtitle),
            onDismiss = { requestClose() },
            closeContentDescription = stringResource(R.string.paste_sheet_close),
            footer = {
                if (backupRunning) {
                    KouhiText(
                        text = stringResource(R.string.library_wait_for_backup),
                        style = KouhiType.captionItalic.copy(lineHeight = 15.525.sp),
                        color = colors.verm,
                        modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                    )
                } else if (!textCanImport) {
                    KouhiText(
                        text = stringResource(R.string.paste_empty_reason),
                        style = KouhiType.captionItalic.copy(lineHeight = 15.525.sp),
                        color = colors.verm,
                        modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KouhiQuietButton(
                        text = stringResource(R.string.paste_cancel),
                        onClick = { requestClose() },
                        enabled = editingEnabled,
                        modifier = Modifier.weight(1f),
                    )
                    KouhiCtaButton(
                        text = stringResource(R.string.paste_import_text),
                        onClick = { confirmImport() },
                        iconRes = R.drawable.kouhi_ic_paste,
                        enabled = textCanImport && editingEnabled && !backupRunning,
                        modifier = Modifier.weight(1.45f),
                    )
                }
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PasteCard(
                    header = stringResource(R.string.paste_title_header),
                    trailing = {
                        KouhiText(
                            text = stringResource(R.string.paste_title_optional),
                            style = KouhiType.captionItalic.copy(lineHeight = 14.375.sp),
                            color = colors.muted,
                        )
                    },
                ) {
                    PasteField(
                        state = titleState,
                        placeholder = stringResource(R.string.paste_title_placeholder),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        enabled = editingEnabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(7.dp))
                    KouhiText(
                        text = stringResource(R.string.paste_title_note),
                        style = metaStyle,
                        color = colors.muted,
                    )
                }

                PasteCard(
                    header = stringResource(R.string.paste_text_header),
                    trailing = {
                        KouhiQuietButton(
                            text = stringResource(R.string.paste_paste),
                            onClick = { pasteFromClipboard() },
                            iconRes = R.drawable.kouhi_ic_paste,
                            enabled = editingEnabled && !backupRunning,
                            contentDescription = stringResource(R.string.paste_from_clipboard),
                        )
                    },
                ) {
                    PasteField(
                        state = textState,
                        placeholder = stringResource(R.string.paste_text_placeholder),
                        lineLimits = TextFieldLineLimits.MultiLine(),
                        enabled = editingEnabled,
                        focusRequester = textFocusRequester,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(172.dp),
                    )
                    Spacer(Modifier.height(7.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KouhiText(
                            text = stringResource(R.string.paste_text_note),
                            style = metaStyle,
                            color = colors.muted,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            modifier = Modifier.semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                            },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            KouhiText(
                                text = pasteCharacterCount(characterCount),
                                style = metaStyle.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontStyle = FontStyle.Normal,
                                ),
                                color = colors.goldHi,
                            )
                            KouhiText(
                                text = stringResource(
                                    if (characterCount == 1) {
                                        R.string.paste_count_character
                                    } else {
                                        R.string.paste_count_characters
                                    },
                                ),
                                style = metaStyle,
                                color = colors.muted,
                            )
                        }
                    }
                }

                if (clipboardProblem != null) {
                    val problemText = when (clipboardProblem) {
                        PasteClipboardProblem.EMPTY -> stringResource(R.string.paste_clipboard_empty)
                        PasteClipboardProblem.UNREADABLE -> stringResource(R.string.paste_clipboard_unreadable)
                    }
                    KouhiText(
                        text = problemText,
                        style = KouhiType.captionItalic.copy(lineHeight = 15.525.sp),
                        color = colors.verm,
                        modifier = Modifier.padding(horizontal = 2.dp),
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
            }
        }

        if (state.pasteDiscardOpen) {
            DiscardTextDialog(
                onKeepEditing = onKeepEditing,
                onDiscard = onDiscard,
            )
        }
    }
}

private suspend fun readClipboardText(clipboard: Clipboard): String? {
    val data = clipboard.getClipEntry()?.clipData ?: return null
    for (index in 0 until data.itemCount) {
        val text = data.getItemAt(index).text?.toString()
        if (!text.isNullOrEmpty()) return text
    }
    return null
}

@Composable
private fun PasteCard(
    header: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.lineSoft, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 13.dp, end = 13.dp, top = 9.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KouhiText(
                text = header,
                style = KouhiType.label,
                color = colors.goldHi,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) trailing()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 13.dp, end = 13.dp, bottom = 13.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun PasteField(
    state: TextFieldState,
    placeholder: String,
    lineLimits: TextFieldLineLimits,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    val colors = KouhiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val fieldShape = RoundedCornerShape(4.dp)
    val textStyle = KouhiType.body.copy(
        fontSize = 15.sp,
        lineHeight = 23.25.sp,
        color = colors.text,
    )
    val placeholderStyle = textStyle.copy(
        fontStyle = FontStyle.Italic,
        color = colors.faint,
    )
    val fieldModifier = modifier
        .clip(fieldShape)
        .background(colors.field)
        .border(2.dp, if (focused) colors.focus else Color.Transparent, fieldShape)
        .border(1.dp, if (focused) colors.gold else colors.lineSoft, fieldShape)
        .then(
            if (focusRequester != null) {
                Modifier.focusRequester(focusRequester)
            } else {
                Modifier
            },
        )
    BasicTextField(
        state = state,
        modifier = fieldModifier,
        enabled = enabled,
        textStyle = textStyle,
        lineLimits = lineLimits,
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

@Composable
private fun DiscardTextDialog(
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.sheetScrim)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onKeepEditing() })
            }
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
                text = stringResource(R.string.paste_discard_title),
                style = KouhiType.title.copy(
                    fontSize = 21.sp,
                    lineHeight = 24.15.sp,
                    letterSpacing = (-0.105f).sp,
                ),
                color = colors.text,
            )
            Spacer(Modifier.height(7.dp))
            KouhiText(
                text = stringResource(R.string.paste_discard_body),
                style = KouhiType.body.copy(
                    fontSize = 13.sp,
                    lineHeight = 19.5.sp,
                    fontStyle = FontStyle.Italic,
                ),
                color = colors.muted,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KouhiQuietButton(
                    text = stringResource(R.string.paste_keep_editing),
                    onClick = onKeepEditing,
                )
                DiscardConfirmButton(onClick = onDiscard)
            }
        }
    }
}

@Composable
private fun DiscardConfirmButton(onClick: () -> Unit) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(colors.verm)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        KouhiText(
            text = stringResource(R.string.paste_discard_confirm),
            style = KouhiType.uiSmall.copy(
                fontWeight = FontWeight.SemiBold,
                lineHeight = 16.25.sp,
            ),
            color = colors.bg,
            maxLines = 1,
        )
    }
}
