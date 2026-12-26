package io.github.kouhinata.kouhi.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.kouhinata.kouhi.core.design.KouhiInfoRow
import io.github.kouhinata.kouhi.core.design.KouhiPanel
import io.github.kouhinata.kouhi.core.design.KouhiScreenTitle
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.design.R as DesignR

/**
 * Settings destination (T-105, T-109): the new Backup panel with one "Backup and restore"
 * row at the top, then the unchanged About, Typefaces and Appearance panels below.
 */
@Composable
fun SettingsScreen(
    versionName: String,
    onOpenBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                header = stringResource(R.string.settings_backup_header),
                caption = stringResource(R.string.settings_backup_caption),
            ) {
                SettingsBackupRow(onClick = onOpenBackup)
            }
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

@Composable
private fun SettingsBackupRow(onClick: () -> Unit) {
    val colors = KouhiTheme.colors
    val label = stringResource(R.string.settings_backup_label)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (pressed) colors.wash else Color.Transparent)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawLine(
                    color = colors.lineRow,
                    start = Offset(0f, stroke / 2f),
                    end = Offset(size.width, stroke / 2f),
                    strokeWidth = stroke,
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label }
            .heightIn(min = 56.dp)
            .padding(start = 13.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            KouhiText(
                text = label,
                style = KouhiType.rowLabel,
                color = colors.text,
            )
            Spacer(Modifier.height(2.dp))
            KouhiText(
                text = stringResource(R.string.settings_backup_note),
                style = KouhiType.rowNote,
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
