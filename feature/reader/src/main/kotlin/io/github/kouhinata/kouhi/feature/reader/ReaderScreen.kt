package io.github.kouhinata.kouhi.feature.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.kouhinata.kouhi.core.design.KouhiEmptyState
import io.github.kouhinata.kouhi.core.design.KouhiFailBox
import io.github.kouhinata.kouhi.core.design.KouhiQuietButton
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.documents.pdf.PdfDocumentContent
import io.github.kouhinata.kouhi.core.documents.pdf.PdfTextEvent
import io.github.kouhinata.kouhi.core.documents.pdf.message
import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.message
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentContent
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.MediaBlock
import io.github.kouhinata.kouhi.core.model.TableBlock
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import io.github.kouhinata.kouhi.core.reader.ReaderBlock
import io.github.kouhinata.kouhi.core.reader.ReaderContent
import io.github.kouhinata.kouhi.core.reader.readerBlocks
import io.github.kouhinata.kouhi.core.reader.readerProgressPercent

/* Reading paper stays cream and green-ink on both themes (TOKENS.md, reading paper). */
private val PaperInk = Color(0xFF12291F)
private val PaperRule = Color(0xFF55584A)
private val PaperNoticeRule = Color(0xFFC89B4A)
private val PaperProse = KouhiType.prose.copy(color = PaperInk, letterSpacing = 0.0318.sp)
private val RunHeadStyle = KouhiType.caption.copy(
    fontWeight = FontWeight.SemiBold,
    lineHeight = 11.5.sp,
    letterSpacing = 0.805.sp,
    fontFeatureSettings = "smcp",
)
private val PaperShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
private val DockShape = RoundedCornerShape(10.dp)

/**
 * The one reading layout for every format (FR-010, K-05, T-202): a top bar with back,
 * title and format/percent, the approved cream paper with its seal ribbon, running head
 * and document blocks, and the working progress strip. Loading, missing-file, failed and
 * empty-title states stay in the same frame and say plainly what happened (K-09).
 */
@Composable
fun ReaderScreen(
    state: ReaderUiState,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val dark = colors.bg.luminance() < 0.5f
    BackHandler(enabled = true, onBack = onClose)
    Box(modifier = modifier.fillMaxSize().readerGround(dark)) {
        when (state) {
            ReaderUiState.Closed -> ReaderStatusScreen(
                title = stringResource(R.string.reader_title),
                onClose = onClose,
            ) {
                ReaderLoadingPanel()
            }
            is ReaderUiState.Loading -> ReaderStatusScreen(
                title = stringResource(R.string.reader_title),
                onClose = onClose,
            ) {
                ReaderLoadingPanel()
            }
            is ReaderUiState.Missing -> ReaderStatusScreen(
                title = stringResource(R.string.reader_title),
                onClose = onClose,
            ) {
                ReaderMissingPanel(onClose = onClose)
            }
            is ReaderUiState.Failed -> ReaderStatusScreen(
                title = stringResource(R.string.reader_title),
                onClose = onClose,
            ) {
                ReaderFailedPanel(
                    fileName = state.fileName,
                    failure = state.failure,
                    detail = state.detail,
                    onRetry = onRetry,
                )
            }
            is ReaderUiState.Loaded -> key(state.content.id) {
                ReaderLoadedBody(content = state.content, onClose = onClose)
            }
        }
    }
}

/** Reading progress 0..100 for the visible list state; tests call this without Compose. */
internal fun readerListProgressPercent(
    document: Document,
    blocks: List<ReaderBlock>,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    firstVisibleItemHeight: Int,
    canScrollForward: Boolean,
    measured: Boolean,
): Int {
    if (blocks.isEmpty() || !measured) return 0
    if (!canScrollForward) return 100
    if (firstVisibleItemIndex <= 0) return 0
    val blockPosition = (firstVisibleItemIndex - 1).coerceIn(0, blocks.lastIndex)
    val entry = blocks[blockPosition]
    val fraction = if (firstVisibleItemHeight > 0) {
        firstVisibleItemScrollOffset.toFloat() / firstVisibleItemHeight.toFloat()
    } else {
        0f
    }
    return readerProgressPercent(
        document = document,
        blockIndex = entry.index,
        fractionInBlock = fraction.coerceIn(0f, 1f),
        atEnd = false,
    )
}

@Composable
private fun ReaderLoadedBody(
    content: ReaderContent,
    onClose: () -> Unit,
) {
    val blocks = remember(content.id, content.document, content.format) {
        readerBlocks(content.document, content.format)
    }
    val listState = rememberLazyListState()
    var controlsVisible by rememberSaveable(content.id) { mutableStateOf(true) }
    val progress = remember(content.id, content.document, blocks, listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val measured = info.totalItemsCount > 0 && info.visibleItemsInfo.isNotEmpty()
            val first = info.visibleItemsInfo.firstOrNull { it.index == listState.firstVisibleItemIndex }
            readerListProgressPercent(
                document = content.document,
                blocks = blocks,
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                firstVisibleItemHeight = first?.size ?: 0,
                canScrollForward = listState.canScrollForward,
                measured = measured,
            )
        }
    }
    val progressPercent: () -> Int = { progress.value }
    val toggleControls: () -> Unit = {
        controlsVisible = !controlsVisible
    }
    val toggleLabel = stringResource(
        if (controlsVisible) R.string.reader_toggle_controls_hide else R.string.reader_toggle_controls_show,
    )
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(52.dp) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (controlsVisible) 52.dp else headerHeight)
                    .then(
                        if (controlsVisible) {
                            Modifier.onSizeChanged { size ->
                                headerHeight = with(density) { size.height.toDp() }
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (controlsVisible) {
                    ReaderHeader(
                        title = content.title,
                        format = content.format,
                        progress = progressPercent,
                        onClose = onClose,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
            ) {
                ReaderPaper(modifier = Modifier.fillMaxSize()) {
                    ReaderPaperList(
                        content = content,
                        blocks = blocks,
                        listState = listState,
                        toggleLabel = toggleLabel,
                        onToggleControls = toggleControls,
                    )
                }
            }
        }
        if (controlsVisible && blocks.isNotEmpty()) {
            ReaderDock(
                progress = progressPercent,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
            )
        }
    }
}

@Composable
private fun ReaderStatusScreen(
    title: String,
    onClose: () -> Unit,
    body: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            ReaderHeader(title = title, format = null, progress = { null }, onClose = onClose)
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item { body() }
        }
    }
}

@Composable
private fun ReaderHeader(
    title: String,
    format: String?,
    progress: () -> Int?,
    onClose: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val backLabel = stringResource(R.string.reader_back)
    val percent = progress()
    val subtitle = when {
        format != null && percent != null -> stringResource(R.string.reader_subtitle_format, format, percent)
        percent != null -> stringResource(R.string.reader_percent, percent)
        else -> null
    }
    val titleStyle = KouhiType.heading.copy(
        fontWeight = FontWeight.Medium,
        fontStyle = FontStyle.Italic,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClose)
                .semantics { contentDescription = backLabel },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.kouhi_ic_back),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                colorFilter = ColorFilter.tint(colors.goldHi),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KouhiText(
                text = title,
                style = titleStyle,
                color = colors.text,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(1.dp))
                KouhiText(
                    text = subtitle,
                    style = KouhiType.caption,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.size(48.dp))
    }
}

@Composable
private fun ReaderLoadingPanel() {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.lineSoft, shape)
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KouhiText(
            text = stringResource(R.string.reader_loading_title),
            style = KouhiType.heading,
            color = colors.text,
            textAlign = TextAlign.Center,
        )
        KouhiText(
            text = stringResource(R.string.reader_loading),
            style = KouhiType.uiSmall,
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReaderMissingPanel(onClose: () -> Unit) {
    KouhiEmptyState(
        title = stringResource(R.string.reader_missing_title),
        body = stringResource(R.string.reader_missing),
        modifier = Modifier.widthIn(max = 440.dp),
        action = {
            KouhiQuietButton(
                text = stringResource(R.string.reader_back),
                onClick = onClose,
            )
        },
    )
}

@Composable
private fun ReaderFailedPanel(
    fileName: String?,
    failure: DocumentFailure?,
    detail: String?,
    onRetry: () -> Unit,
) {
    val resources = LocalResources.current
    val reason = when {
        failure != null -> failure.message(resources)
        detail != null -> stringResource(R.string.reader_error_detail, detail)
        else -> stringResource(R.string.reader_error)
    }
    KouhiFailBox(
        heading = stringResource(R.string.reader_error_title),
        modifier = Modifier.widthIn(max = 440.dp),
        lines = listOfNotNull(fileName, reason),
        actions = {
            KouhiQuietButton(
                text = stringResource(R.string.reader_retry),
                onClick = onRetry,
            )
        },
    )
}

@Composable
private fun ReaderPaper(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val paperBrush = Brush.verticalGradient(
        0f to Color(0xFFF5F0E1),
        0.46f to Color(0xFFF2ECD9),
        1f to Color(0xFFECE4CF),
    )
    Box(
        modifier = modifier
            .shadow(
                elevation = 18.dp,
                shape = PaperShape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.9f),
                spotColor = Color.Black.copy(alpha = 0.9f),
            )
            .clip(PaperShape)
            .drawBehind {
                drawRect(brush = paperBrush)
                val ruleStep = 3.dp.toPx()
                val ruleStroke = 1.dp.toPx()
                val ruleColor = Color(0x050F2A22)
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = ruleColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = ruleStroke,
                    )
                    y += ruleStep
                }
                if (size.width > 0f) {
                    val leftEnd = (18.dp.toPx() / size.width).coerceIn(0f, 1f)
                    if (leftEnd > 0f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to Color(0x217A602C),
                                leftEnd to Color.Transparent,
                            ),
                            size = Size(size.width, size.height),
                        )
                    }
                    val rightStart = (1f - 16.dp.toPx() / size.width).coerceIn(0f, 1f)
                    if (rightStart < 1f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                rightStart to Color.Transparent,
                                1f to Color(0x177A602C),
                            ),
                            size = Size(size.width, size.height),
                        )
                    }
                }
            },
    ) {
        content()
        ReaderRibbon(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-22).dp)
                .size(width = 14.dp, height = 46.dp),
        )
    }
}

@Composable
private fun ReaderRibbon(modifier: Modifier = Modifier) {
    val brush = Brush.verticalGradient(
        0f to Color(0xFFFF6B49),
        0.55f to Color(0xFFF24A27),
        1f to Color(0xFFD63C1B),
    )
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        fun ribbonPath(dy: Float) = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, dy)
            lineTo(w, dy)
            lineTo(w, h + dy)
            lineTo(w / 2f, h * 0.82f + dy)
            lineTo(0f, h + dy)
            close()
        }
        drawPath(path = ribbonPath(3.dp.toPx()), color = Color(0x523C1E0A))
        drawPath(path = ribbonPath(0f), brush = brush)
    }
}

@Composable
private fun ReaderPaperList(
    content: ReaderContent,
    blocks: List<ReaderBlock>,
    listState: LazyListState,
    toggleLabel: String,
    onToggleControls: () -> Unit,
) {
    val currentToggle by rememberUpdatedState(onToggleControls)
    val textNotice = pdfTextNotice(content.document.content)
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(content.id) {
                detectTapGestures(onTap = { currentToggle() })
            }
            .semantics {
                onClick(label = toggleLabel) {
                    currentToggle()
                    true
                }
            },
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 132.dp),
    ) {
        // Notices share the first item, so item index minus one stays the block index for progress.
        item(key = "runhead") {
            Column(modifier = Modifier.fillMaxWidth()) {
                ReaderRunHead(title = content.title)
                if (content.document.damagedText) {
                    ReaderNotice(stringResource(R.string.reader_text_damaged))
                }
                textNotice?.let { ReaderNotice(it) }
            }
        }
        if (blocks.isEmpty()) {
            item(key = "empty") {
                ReaderEmptyPaper()
            }
        } else {
            items(blocks, key = { entry -> entry.index }) { entry ->
                ReaderBlockView(entry = entry, document = content.document)
            }
        }
    }
}

@Composable
private fun ReaderRunHead(title: String) {
    KouhiText(
        text = title,
        style = RunHeadStyle,
        color = PaperRule,
        modifier = Modifier.fillMaxWidth().padding(end = 22.dp, bottom = 9.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Says why a PDF cannot be searched, such as pages that are only pictures (K-09). */
@Composable
private fun pdfTextNotice(content: DocumentContent): String? {
    val problem by produceState<PdfTextEvent?>(null, content) {
        value = (content as? PdfDocumentContent)?.textProblem()
    }
    val resources = LocalResources.current
    return when (val current = problem) {
        is PdfTextEvent.Finished -> current.status.message(resources)
        is PdfTextEvent.Failed -> current.problem.message(resources, current.page)
        else -> null
    }
}

@Composable
private fun ReaderNotice(text: String) {
    KouhiText(
        text = text,
        style = KouhiType.captionItalic,
        color = PaperRule,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .drawBehind {
                val stroke = 1.dp.toPx()
                for (y in listOf(stroke / 2f, size.height - stroke / 2f)) {
                    drawLine(PaperNoticeRule, Offset(0f, y), Offset(size.width, y), stroke)
                }
            }
            .padding(vertical = 6.dp),
    )
}

@Composable
private fun ReaderEmptyPaper() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KouhiText(
            text = stringResource(R.string.reader_empty_title),
            style = KouhiType.emptyTitle,
            color = PaperInk,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        KouhiText(
            text = stringResource(R.string.reader_empty_body),
            style = KouhiType.emptyBody,
            color = PaperRule,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReaderBlockView(entry: ReaderBlock, document: Document) {
    when (val block = entry.block) {
        is TextBlock -> ReaderTextBlock(entry = entry, block = block)
        is ImageBlock -> ReaderPageImage(
            content = document.content,
            source = block.source,
            altText = block.altText,
            color = PaperRule,
        )
        is TableBlock -> ReaderTableFallback(block = block)
        is MediaBlock -> ReaderMediaFallback(block = block)
    }
}

@Composable
private fun ReaderTextBlock(entry: ReaderBlock, block: TextBlock) {
    when (val kind = block.kind) {
        TextBlockKind.Paragraph -> {
            val style = if (entry.firstLineIndented) {
                PaperProse.copy(textIndent = TextIndent(firstLine = 1.35.em))
            } else {
                PaperProse
            }
            BasicText(
                text = readerAnnotatedText(block, dropTrailingLineBreak = entry.splitBeforeNext),
                modifier = Modifier.fillMaxWidth(),
                style = style,
            )
        }
        is TextBlockKind.Heading -> {
            val base = if (kind.level <= 2) KouhiType.displayL else KouhiType.displayM
            val spacing = if (kind.level <= 2) 0.062.sp else 0.052.sp
            val style = base.copy(
                color = PaperInk,
                letterSpacing = spacing,
                textAlign = TextAlign.Center,
            )
            BasicText(
                text = readerAnnotatedText(block),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 9.dp),
                style = style,
            )
        }
        TextBlockKind.Quote -> {
            BasicText(
                text = readerAnnotatedText(block),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                style = PaperProse.copy(fontStyle = FontStyle.Italic),
            )
        }
        is TextBlockKind.ListItem -> {
            val indentLevel = kind.level.coerceIn(0, 8)
            val marker = entry.orderedNumber?.let { number ->
                stringResource(R.string.reader_ordered_marker, number)
            } ?: stringResource(R.string.reader_bullet_marker)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (indentLevel * 16).dp, top = 2.dp, bottom = 2.dp),
            ) {
                BasicText(
                    text = AnnotatedString(marker),
                    modifier = Modifier.padding(end = 6.dp),
                    style = PaperProse,
                )
                BasicText(
                    text = readerAnnotatedText(block),
                    modifier = Modifier.weight(1f),
                    style = PaperProse,
                )
            }
        }
        TextBlockKind.Code -> {
            val codeStyle = PaperProse.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.sp,
            )
            BasicText(
                text = readerAnnotatedText(block),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0x0F0F2A22))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                style = codeStyle,
            )
        }
    }
}

@Composable
private fun ReaderTableFallback(block: TableBlock) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        BasicText(
            text = AnnotatedString(block.plainText),
            modifier = Modifier.fillMaxWidth(),
            style = PaperProse,
        )
        block.caption?.takeIf { it.isNotBlank() }?.let { caption ->
            Spacer(Modifier.height(2.dp))
            KouhiText(
                text = caption,
                style = KouhiType.captionItalic,
                color = PaperRule,
            )
        }
    }
}

@Composable
private fun ReaderMediaFallback(block: MediaBlock) {
    val title = block.title?.takeIf { it.isNotBlank() } ?: return
    KouhiText(
        text = title,
        style = KouhiType.captionItalic,
        color = PaperRule,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
}

@Composable
private fun ReaderDock(
    progress: () -> Int,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val dark = colors.bg.luminance() < 0.5f
    val percent = progress().coerceIn(0, 100)
    val dockMid = if (dark) Color(0xFF0F2C24) else Color(0xFFF6EFDF)
    val shadowColor = if (dark) {
        Color.Black.copy(alpha = 0.85f)
    } else {
        Color(0xFF32250C).copy(alpha = 0.32f)
    }
    val percentStyle = KouhiType.caption.copy(
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    )
    Box(
        modifier = modifier
            .shadow(
                elevation = 14.dp,
                shape = DockShape,
                clip = false,
                ambientColor = shadowColor,
                spotColor = shadowColor,
            )
            .clip(DockShape)
            .background(Brush.verticalGradient(*gradients.panel.toTypedArray()), DockShape)
            .border(1.dp, colors.line, DockShape)
            .pointerInput(Unit) {
                detectTapGestures(onTap = {})
            }
            .padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 24.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            KouhiText(
                text = stringResource(R.string.reader_percent, percent),
                style = percentStyle,
                color = colors.goldHi,
                modifier = Modifier.widthIn(min = 38.dp),
                maxLines = 1,
            )
            ReaderProgressTrack(
                percent = percent,
                trackColor = colors.barTrack,
                fillColor = colors.verm,
                knobColor = colors.goldHi,
                ringColor = dockMid,
                modifier = Modifier.weight(1f).height(24.dp),
            )
        }
    }
}

@Composable
private fun ReaderProgressTrack(
    percent: Int,
    trackColor: Color,
    fillColor: Color,
    knobColor: Color,
    ringColor: Color,
    modifier: Modifier = Modifier,
) {
    val fraction = percent.coerceIn(0, 100) / 100f
    Canvas(modifier = modifier) {
        val inset = 7.dp.toPx()
        val trackLeft = inset
        val trackWidth = (size.width - inset * 2f).coerceAtLeast(0f)
        val trackY = size.height / 2f
        val stroke = 3.dp.toPx()
        val radius = 2.dp.toPx()
        if (trackWidth > 0f) {
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(trackLeft, trackY - stroke / 2f),
                size = Size(trackWidth, stroke),
                cornerRadius = CornerRadius(radius, radius),
            )
            val fillWidth = trackWidth * fraction
            if (fillWidth > 0f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(trackLeft, trackY - stroke / 2f),
                    size = Size(fillWidth, stroke),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
        }
        val centerX = trackLeft + trackWidth * fraction
        val outer = 13.dp.toPx()
        val inner = 9.dp.toPx()
        rotate(degrees = 45f, pivot = Offset(centerX, trackY)) {
            drawRect(
                color = ringColor,
                topLeft = Offset(centerX - outer / 2f, trackY - outer / 2f),
                size = Size(outer, outer),
            )
            drawRect(
                color = knobColor,
                topLeft = Offset(centerX - inner / 2f, trackY - inner / 2f),
                size = Size(inner, inner),
            )
        }
    }
}

/** The approved reading ground: dark green wash or morning paper wash, elliptical from the top centre. */
private fun Modifier.readerGround(dark: Boolean): Modifier = drawBehind {
    val base = if (dark) Color(0xFF06140F) else Color(0xFFEFE7D2)
    drawRect(color = base)
    val radiusX = size.width * 1.2f
    val radiusY = size.height * 0.42f
    if (radiusX <= 0f || radiusY <= 0f) return@drawBehind
    val verticalScale = radiusY / radiusX
    scale(scaleX = 1f, scaleY = verticalScale, pivot = Offset(size.width / 2f, 0f)) {
        val brush = if (dark) {
            Brush.radialGradient(
                0f to Color(0xFF123A2E),
                0.48f to Color(0xFF081C16),
                1f to Color(0xFF06140F),
                center = Offset(size.width / 2f, 0f),
                radius = radiusX,
            )
        } else {
            Brush.radialGradient(
                0f to Color(0xFFFBF6E9),
                0.48f to Color(0xFFF4EEDD),
                1f to Color(0xFFEFE7D2),
                center = Offset(size.width / 2f, 0f),
                radius = radiusX,
            )
        }
        drawRect(
            brush = brush,
            topLeft = Offset.Zero,
            size = Size(size.width, size.height / verticalScale),
        )
    }
}
