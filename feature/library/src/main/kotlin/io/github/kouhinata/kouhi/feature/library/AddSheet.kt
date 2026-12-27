package io.github.kouhinata.kouhi.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.kouhinata.kouhi.core.design.KouhiSheet
import io.github.kouhinata.kouhi.core.design.KouhiSheetNote
import io.github.kouhinata.kouhi.core.design.KouhiSheetOptionRow
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.design.R as DesignR

/**
 * The Add sheet with the working File, Folder and Pasted text entries (FR-001, FR-002, FR-003,
 * K-02, K-08). Browser, web novel, feed and catalog entries arrive with their own tasks.
 */
@Composable
fun AddSheet(
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onPasteText: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    backupRunning: Boolean = false,
) {
    val colors = KouhiTheme.colors
    BackHandler(onBack = onDismiss)
    KouhiSheet(
        title = stringResource(R.string.add_sheet_title),
        subtitle = stringResource(R.string.add_sheet_subtitle),
        onDismiss = onDismiss,
        closeContentDescription = stringResource(R.string.add_sheet_close),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 2.dp),
        ) {
            KouhiSheetOptionRow(
                title = stringResource(R.string.add_sheet_file_title),
                subtitle = stringResource(R.string.add_sheet_file_subtitle),
                iconRes = DesignR.drawable.kouhi_ic_file,
                onClick = onPickFiles,
                enabled = !backupRunning,
            )
            KouhiSheetOptionRow(
                title = stringResource(R.string.add_sheet_folder_title),
                subtitle = stringResource(R.string.add_sheet_folder_subtitle),
                iconRes = DesignR.drawable.kouhi_ic_folder,
                onClick = onPickFolder,
                enabled = !backupRunning,
            )
            KouhiSheetOptionRow(
                title = stringResource(R.string.add_sheet_paste_title),
                subtitle = stringResource(R.string.add_sheet_paste_subtitle),
                iconRes = R.drawable.kouhi_ic_paste,
                onClick = onPasteText,
                enabled = !backupRunning,
            )
        }
        if (backupRunning) {
            KouhiText(
                text = stringResource(R.string.library_wait_for_backup),
                style = KouhiType.captionItalic,
                color = colors.verm,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp),
            )
        }
        KouhiSheetNote(text = stringResource(R.string.add_sheet_note))
        Spacer(Modifier.height(8.dp))
    }
}
