package io.github.kouhinata.kouhi.feature.library

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kouhinata.kouhi.core.design.KouhiCtaButton
import io.github.kouhinata.kouhi.core.design.KouhiQuietButton
import io.github.kouhinata.kouhi.core.design.KouhiSheet
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.design.R as DesignR
import java.util.Locale
import kotlinx.coroutines.flow.drop

/** The 48dp masthead Sort button; it stays lit while a sort other than Recently added is on (T-106). */
@Composable
fun LibrarySortButton(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(6.dp)
    val description = stringResource(R.string.library_sort_open)
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(shape)
            .then(if (active) Modifier.background(colors.washStrong, shape) else Modifier)
            .border(1.dp, if (active) colors.gold else Color.Transparent, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(DesignR.drawable.kouhi_ic_sort),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            colorFilter = ColorFilter.tint(colors.goldHi),
        )
    }
}

/** The search field with its live title count beside the 48dp Filter button (FR-005, T-106). */
@Composable
internal fun LibrarySearchRow(
    query: String,
    visibleCount: Int,
    filter: LibraryFilter,
    onQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onOpenFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp)
            .height(50.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LibrarySearchField(
            query = query,
            visibleCount = visibleCount,
            onQueryChange = onQueryChange,
            onClearSearch = onClearSearch,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
        LibraryFilterButton(
            activeCount = filter.activeCount,
            onClick = onOpenFilter,
        )
    }
}

@Composable
private fun LibrarySearchField(
    query: String,
    visibleCount: Int,
    onQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(6.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    val searchState = rememberTextFieldState(initialText = query)
    val currentQuery by rememberUpdatedState(query)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    val placeholder = stringResource(R.string.library_search_placeholder)
    val clearLabel = stringResource(R.string.library_search_clear)
    val countLabel = if (visibleCount == 1) {
        stringResource(R.string.library_search_count_one, visibleCount)
    } else {
        stringResource(R.string.library_search_count_many, visibleCount)
    }
    val inputStyle = KouhiType.ui.copy(
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp,
        color = colors.text,
    )
    val placeholderStyle = inputStyle.copy(
        fontStyle = FontStyle.Italic,
        color = colors.muted,
    )
    val clearField: () -> Unit = {
        searchState.edit { replace(0, length, "") }
        onClearSearch()
    }

    LaunchedEffect(searchState) {
        snapshotFlow { searchState.text.toString() }
            .drop(1)
            .collect { text ->
                if (text != currentQuery) currentOnQueryChange(text)
            }
    }
    LaunchedEffect(query) {
        if (searchState.text.toString() != query) {
            searchState.edit {
                replace(0, length, query)
                selection = TextRange(query.length)
            }
        }
    }

    Row(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(*gradients.field.toTypedArray()), shape)
            .border(1.dp, if (focused) colors.gold else colors.lineSoft, shape)
            .padding(start = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(DesignR.drawable.kouhi_ic_search),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            colorFilter = ColorFilter.tint(colors.gold),
        )
        Spacer(Modifier.width(9.dp))
        BasicTextField(
            state = searchState,
            textStyle = inputStyle,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = KeyboardActionHandler { focusManager.clearFocus() },
            lineLimits = TextFieldLineLimits.SingleLine,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(colors.goldHi),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .semantics { contentDescription = placeholder },
            decorator = { innerTextField ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (searchState.text.isEmpty()) {
                        KouhiText(
                            text = placeholder,
                            style = placeholderStyle,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(role = Role.Button, onClick = clearField)
                    .semantics { contentDescription = clearLabel },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(DesignR.drawable.kouhi_ic_close),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    colorFilter = ColorFilter.tint(colors.muted),
                )
            }
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(colors.lineSoft),
        )
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(min = 36.dp)
                .clearAndSetSemantics {
                    contentDescription = countLabel
                    liveRegion = LiveRegionMode.Polite
                }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            KouhiText(
                text = visibleCount.toString(),
                style = KouhiType.caption.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = if (visibleCount == 0) colors.verm else colors.goldHi,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LibraryFilterButton(
    activeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(6.dp)
    val active = activeCount > 0
    val description = when {
        activeCount == 0 -> stringResource(R.string.library_filter_open)
        activeCount == 1 -> stringResource(R.string.library_filter_open_one, activeCount)
        else -> stringResource(R.string.library_filter_open_many, activeCount)
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(shape)
            .then(
                if (active) {
                    Modifier.background(colors.washStrong, shape)
                } else {
                    Modifier.background(Brush.verticalGradient(*gradients.field.toTypedArray()), shape)
                },
            )
            .border(1.dp, if (active) colors.gold else colors.lineSoft, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(DesignR.drawable.kouhi_ic_filter),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            colorFilter = ColorFilter.tint(colors.goldHi),
        )
        if (active) {
            // The badge is a small marker whose count is already in the button's description;
            // keep it compact when the system font is scaled up so it never covers the icon.
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 3.dp, end = 3.dp)
                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                        .clip(CircleShape)
                        .background(colors.verm)
                        .clearAndSetSemantics {}
                        .padding(horizontal = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    KouhiText(
                        text = activeCount.toString(),
                        style = KouhiType.caption.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            lineHeight = 16.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.goldInk,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Sort sheet: four single-choice orders; picking one applies it and closes (T-106). */
@Composable
fun SortSheet(
    sort: LibrarySort,
    onSelectSort: (LibrarySort) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)
    KouhiSheet(
        title = stringResource(R.string.library_sort_title),
        subtitle = stringResource(R.string.library_sort_subtitle),
        onDismiss = onDismiss,
        closeContentDescription = stringResource(R.string.library_sort_close),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
        ) {
            LibrarySort.entries.forEach { option ->
                SortOptionRow(
                    label = stringResource(option.labelRes()),
                    selected = option == sort,
                    onClick = { onSelectSort(option) },
                )
            }
        }
    }
}

@Composable
private fun SortOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(colors.washStrong, shape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KouhiText(
            text = label,
            style = KouhiType.body.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                lineHeight = 19.sp,
            ),
            color = colors.text,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Image(
            painter = painterResource(DesignR.drawable.kouhi_ic_check),
            contentDescription = null,
            modifier = Modifier
                .size(18.dp)
                .alpha(if (selected) 1f else 0f),
            colorFilter = ColorFilter.tint(colors.goldHi),
        )
    }
}

@StringRes
private fun LibrarySort.labelRes(): Int = when (this) {
    LibrarySort.RECENTLY_ADDED -> R.string.library_sort_recent
    LibrarySort.TITLE_ASC -> R.string.library_sort_title_asc
    LibrarySort.TITLE_DESC -> R.string.library_sort_title_desc
    LibrarySort.AUTHOR_ASC -> R.string.library_sort_author_asc
}

/**
 * Filter sheet: one kind, one status and one tag at most; chips apply live, the footer
 * counts matching titles and Clear filters resets all three (T-106).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(
    state: LibraryUiState,
    onSelectKind: (LibraryKind?) -> Unit,
    onSelectStatus: (String?) -> Unit,
    onSelectTag: (String?) -> Unit,
    onClearFilters: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val matchCount = state.visibleItems.size
    BackHandler(onBack = onDismiss)
    KouhiSheet(
        title = stringResource(R.string.library_filter_title),
        subtitle = stringResource(R.string.library_filter_subtitle),
        onDismiss = onDismiss,
        closeContentDescription = stringResource(R.string.library_filter_close),
        modifier = modifier,
        footer = {
            if (matchCount == 0) {
                KouhiText(
                    text = stringResource(R.string.library_filter_no_match),
                    style = KouhiType.captionItalic.copy(lineHeight = 15.525.sp),
                    color = colors.muted,
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                )
            }
            // FlowRow lets the two buttons share one row normally and stack at large font sizes.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.filter.isActive) {
                    KouhiQuietButton(
                        text = stringResource(R.string.library_filter_clear),
                        onClick = onClearFilters,
                    )
                }
                KouhiCtaButton(
                    text = if (matchCount == 1) {
                        stringResource(R.string.library_filter_show_one, matchCount)
                    } else {
                        stringResource(R.string.library_filter_show_many, matchCount)
                    },
                    onClick = onDismiss,
                    enabled = matchCount > 0,
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FilterSection(header = stringResource(R.string.library_filter_section_kind)) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        label = stringResource(R.string.library_filter_all_kinds),
                        selected = state.filter.kind == null,
                        onClick = { onSelectKind(null) },
                    )
                    LibraryKind.entries.forEach { kind ->
                        FilterChip(
                            label = stringResource(kind.labelRes()),
                            selected = state.filter.kind == kind,
                            onClick = { onSelectKind(kind) },
                        )
                    }
                }
            }
            if (state.statusOptions.isNotEmpty()) {
                FilterSection(header = stringResource(R.string.library_filter_section_status)) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            label = stringResource(R.string.library_filter_any_status),
                            selected = state.filter.status == null,
                            onClick = { onSelectStatus(null) },
                        )
                        state.statusOptions.forEach { status ->
                            FilterChip(
                                label = status,
                                selected = state.filter.status == status,
                                onClick = { onSelectStatus(status) },
                            )
                        }
                    }
                }
            }
            if (state.tagOptions.isNotEmpty()) {
                FilterSection(header = stringResource(R.string.library_filter_section_tag)) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            label = stringResource(R.string.library_filter_any_tag),
                            selected = state.filter.tag == null,
                            onClick = { onSelectTag(null) },
                        )
                        state.tagOptions.forEach { tag ->
                            FilterChip(
                                label = tag,
                                selected = state.filter.tag == tag,
                                onClick = { onSelectTag(tag) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterSection(
    header: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = KouhiTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        KouhiText(
            text = header.uppercase(Locale.ROOT),
            style = KouhiType.caption.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                letterSpacing = 1.sp,
            ),
            color = colors.goldHi,
            modifier = Modifier.padding(horizontal = 2.dp),
            maxLines = 1,
        )
        content()
    }
}

@Composable
private fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = KouhiTheme.colors
    val gradients = KouhiTheme.gradients
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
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
                        Modifier.background(Brush.verticalGradient(*gradients.field.toTypedArray()), shape)
                    },
                )
                .border(1.dp, if (selected) colors.gold else colors.lineSoft, shape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            KouhiText(
                text = label,
                style = KouhiType.caption.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                ),
                color = if (selected) colors.text else colors.muted,
                modifier = Modifier.widthIn(max = 200.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
