package io.github.kouhinata.kouhi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.kouhinata.kouhi.core.design.KouhiBottomNav
import io.github.kouhinata.kouhi.core.design.KouhiEmptyState
import io.github.kouhinata.kouhi.core.design.KouhiInfoRow
import io.github.kouhinata.kouhi.core.design.KouhiMasthead
import io.github.kouhinata.kouhi.core.design.KouhiPanel
import io.github.kouhinata.kouhi.core.design.KouhiScreenTitle
import io.github.kouhinata.kouhi.core.design.KouhiTab
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.kouhiTopGround

/** Minimal app shell: masthead, the four destinations, and the bottom navigation. */
@Composable
fun KouhiApp(
    selectedTab: KouhiTab,
    onSelectTab: (KouhiTab) -> Unit,
    versionName: String,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    Column(modifier = modifier.fillMaxSize().background(colors.bg)) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .kouhiTopGround(colors)
                .statusBarsPadding(),
        ) {
            KouhiMasthead()
            when (selectedTab) {
                KouhiTab.Library -> LibraryScreen(modifier = Modifier.weight(1f))
                KouhiTab.Discover -> DiscoverScreen(modifier = Modifier.weight(1f))
                KouhiTab.History -> HistoryScreen(modifier = Modifier.weight(1f))
                KouhiTab.Settings -> SettingsScreen(
                    versionName = versionName,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        KouhiBottomNav(selected = selectedTab, onSelect = onSelectTab)
    }
}

@Composable
private fun LibraryScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        KouhiEmptyState(
            title = stringResource(R.string.library_empty_title),
            body = stringResource(R.string.library_empty_body),
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 24.dp),
        )
    }
}

@Composable
private fun DiscoverScreen(modifier: Modifier = Modifier) {
    EmptyDestinationScreen(
        title = stringResource(R.string.discover_title),
        subtitle = stringResource(R.string.discover_subtitle),
        emptyTitle = stringResource(R.string.discover_empty_title),
        emptyBody = stringResource(R.string.discover_empty_body),
        modifier = modifier,
    )
}

@Composable
private fun HistoryScreen(modifier: Modifier = Modifier) {
    EmptyDestinationScreen(
        title = stringResource(R.string.history_title),
        subtitle = stringResource(R.string.history_subtitle),
        emptyTitle = stringResource(R.string.history_empty_title),
        emptyBody = stringResource(R.string.history_empty_body),
        modifier = modifier,
    )
}

@Composable
private fun EmptyDestinationScreen(
    title: String,
    subtitle: String,
    emptyTitle: String,
    emptyBody: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        KouhiScreenTitle(title = title, subtitle = subtitle)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            KouhiEmptyState(
                title = emptyTitle,
                body = emptyBody,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun SettingsScreen(versionName: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        KouhiScreenTitle(
            title = stringResource(R.string.settings_title),
            subtitle = stringResource(R.string.settings_subtitle, versionName),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            KouhiPanel(
                header = stringResource(R.string.settings_about_header),
                caption = stringResource(R.string.settings_about_caption),
            ) {
                KouhiInfoRow(
                    label = stringResource(R.string.settings_version_label),
                    value = versionName,
                )
            }
            KouhiPanel(
                header = stringResource(R.string.settings_fonts_header),
                caption = stringResource(R.string.settings_fonts_caption),
            ) {
                KouhiInfoRow(
                    label = stringResource(R.string.settings_serif_label),
                    value = stringResource(R.string.settings_serif_value),
                )
                KouhiInfoRow(
                    label = stringResource(R.string.settings_display_label),
                    value = stringResource(R.string.settings_display_value),
                )
                KouhiInfoRow(
                    label = stringResource(R.string.settings_licence_label),
                    note = stringResource(R.string.settings_licence_note),
                    value = stringResource(R.string.settings_licence_value),
                )
            }
            KouhiPanel(
                header = stringResource(R.string.settings_appearance_header),
                caption = stringResource(R.string.settings_appearance_caption),
            ) {
                KouhiInfoRow(
                    label = stringResource(R.string.settings_theme_label),
                    note = stringResource(R.string.settings_theme_note),
                    value = stringResource(R.string.settings_theme_value),
                )
            }
        }
    }
}
