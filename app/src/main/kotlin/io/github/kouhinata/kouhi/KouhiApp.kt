package io.github.kouhinata.kouhi

import android.content.Intent
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import io.github.kouhinata.kouhi.core.design.KouhiBottomNav
import io.github.kouhinata.kouhi.core.design.KouhiEmptyState
import io.github.kouhinata.kouhi.core.design.KouhiMasthead
import io.github.kouhinata.kouhi.core.design.KouhiScreenTitle
import io.github.kouhinata.kouhi.core.design.KouhiTab
import io.github.kouhinata.kouhi.core.design.KouhiTheme
import io.github.kouhinata.kouhi.core.design.kouhiTopGround
import io.github.kouhinata.kouhi.feature.detail.ItemDetailsSheet
import io.github.kouhinata.kouhi.feature.detail.ItemDetailsViewModel
import io.github.kouhinata.kouhi.feature.library.AddSheet
import io.github.kouhinata.kouhi.feature.library.DeleteConfirmDialog
import io.github.kouhinata.kouhi.feature.library.DuplicatePromptSheet
import io.github.kouhinata.kouhi.feature.library.FilterSheet
import io.github.kouhinata.kouhi.feature.library.FolderOptionsSheet
import io.github.kouhinata.kouhi.feature.library.FolderProgressSheet
import io.github.kouhinata.kouhi.feature.library.LibraryManageButton
import io.github.kouhinata.kouhi.feature.library.LibraryScreen
import io.github.kouhinata.kouhi.feature.library.LibrarySelectButton
import io.github.kouhinata.kouhi.feature.library.LibrarySelectMode
import io.github.kouhinata.kouhi.feature.library.LibrarySortButton
import io.github.kouhinata.kouhi.feature.library.LibraryViewModel
import io.github.kouhinata.kouhi.feature.library.ManageDeleteDialog
import io.github.kouhinata.kouhi.feature.library.ManageSheet
import io.github.kouhinata.kouhi.feature.library.PasteTextSheet
import io.github.kouhinata.kouhi.feature.library.SelectOrganiseSheet
import io.github.kouhinata.kouhi.feature.library.SkippedFilesSheet
import io.github.kouhinata.kouhi.feature.library.SortSheet
import io.github.kouhinata.kouhi.feature.reader.ReaderScreen
import io.github.kouhinata.kouhi.feature.reader.ReaderViewModel
import io.github.kouhinata.kouhi.feature.settings.BackupSheetHost
import io.github.kouhinata.kouhi.feature.settings.BackupViewModel
import io.github.kouhinata.kouhi.feature.settings.SettingsScreen

/** App shell: masthead, the four destinations, the bottom navigation and the import sheets. */
@Composable
fun KouhiApp(
    selectedTab: KouhiTab,
    onSelectTab: (KouhiTab) -> Unit,
    versionName: String,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    val context = LocalContext.current
    val libraryViewModel: LibraryViewModel = hiltViewModel()
    val libraryState by libraryViewModel.state.collectAsState()
    val detailsViewModel: ItemDetailsViewModel = hiltViewModel()
    val detailsState by detailsViewModel.state.collectAsState()
    val readerViewModel: ReaderViewModel = hiltViewModel()
    val readerState by readerViewModel.state.collectAsState()
    val backupViewModel: BackupViewModel = hiltViewModel()
    val shellStateHolder = rememberSaveableStateHolder()
    var openReaderId by rememberSaveable { mutableStateOf<Long?>(null) }
    val openReader: (Long) -> Unit = { id ->
        detailsViewModel.close()
        readerViewModel.open(id)
        openReaderId = id
    }
    LaunchedEffect(openReaderId) {
        val id = openReaderId
        if (id != null) readerViewModel.open(id)
    }
    val selectingLibrary = selectedTab == KouhiTab.Library && libraryState.selectMode
    val shareSubject = stringResource(R.string.library_share_subject)
    val shareChooser = stringResource(R.string.library_share_chooser)
    val shareTitles: () -> Unit = {
        val text = libraryViewModel.shareSelectedText()
        if (text != null) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra(Intent.EXTRA_SUBJECT, shareSubject)
            }
            try {
                context.startActivity(Intent.createChooser(send, shareChooser))
            } catch (error: Exception) {
                Log.w("KouhiShare", "Could not open the share sheet", error)
                libraryViewModel.reportShareFailure(error.message)
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            onSelectTab(KouhiTab.Library)
            libraryViewModel.importFiles(uris)
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val accessKept = try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                true
            } catch (_: Exception) {
                false
            }
            onSelectTab(KouhiTab.Library)
            libraryViewModel.startFolderImport(uri, accessKept)
        }
    }
    if (openReaderId != null) {
        ReaderScreen(
            state = readerState,
            onRetry = readerViewModel::retry,
            onClose = {
                openReaderId = null
                readerViewModel.close()
            },
            modifier = modifier,
        )
        return
    }
    shellStateHolder.SaveableStateProvider(key = "library-shell") {
        Box(modifier = modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().background(colors.bg)) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .kouhiTopGround(colors)
                        .statusBarsPadding(),
                ) {
                    if (!selectingLibrary) {
                        KouhiMasthead(
                            actions = {
                                if (selectedTab == KouhiTab.Library) {
                                    if (libraryState.items.isNotEmpty()) {
                                        if (libraryState.visibleItems.isNotEmpty()) {
                                            LibrarySelectButton(onClick = libraryViewModel::enterSelectMode)
                                        }
                                        LibrarySortButton(
                                            active = libraryState.isCustomSort,
                                            onClick = libraryViewModel::openSortSheet,
                                        )
                                    }
                                    if (libraryState.canManageOrganisation) {
                                        LibraryManageButton(onClick = libraryViewModel::openManage)
                                    }
                                }
                            },
                        )
                    }
                    when (selectedTab) {
                        KouhiTab.Library -> if (libraryState.selectMode) {
                            LibrarySelectMode(
                                state = libraryState,
                                onExit = libraryViewModel::exitSelectMode,
                                onToggle = libraryViewModel::toggleSelected,
                                onSelectAll = libraryViewModel::selectAllVisible,
                                onClear = libraryViewModel::clearSelection,
                                onShowAll = libraryViewModel::showAllInSelect,
                                onOpen = openReader,
                                onOpenDetails = detailsViewModel::open,
                                onOrganise = libraryViewModel::openOrganise,
                                onShare = shareTitles,
                                onDelete = libraryViewModel::requestDelete,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            LibraryScreen(
                                state = libraryState,
                                onAddClick = libraryViewModel::openAddSheet,
                                onSelectGroup = libraryViewModel::selectGroup,
                                onQueryChange = libraryViewModel::updateSearchQuery,
                                onClearSearch = libraryViewModel::clearSearch,
                                onOpenFilter = libraryViewModel::openFilterSheet,
                                onClearFilters = libraryViewModel::clearFilters,
                                onClearSearchAndFilters = libraryViewModel::clearSearchAndFilters,
                                onDismissFailures = libraryViewModel::dismissFailures,
                                onDismissUngrouped = libraryViewModel::dismissUngrouped,
                                onOpen = openReader,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        KouhiTab.Discover -> DiscoverScreen(modifier = Modifier.weight(1f))
                        KouhiTab.History -> HistoryScreen(modifier = Modifier.weight(1f))
                        KouhiTab.Settings -> SettingsScreen(
                            versionName = versionName,
                            onOpenBackup = backupViewModel::open,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (!selectingLibrary) {
                    KouhiBottomNav(
                        selected = selectedTab,
                        onSelect = onSelectTab,
                        onAddClick = libraryViewModel::openAddSheet,
                    )
                }
            }
            if (libraryState.showAddSheet) {
                AddSheet(
                    onPickFiles = {
                        libraryViewModel.closeAddSheet()
                        picker.launch(arrayOf("*/*"))
                    },
                    onPickFolder = libraryViewModel::openFolderOptions,
                    onPasteText = libraryViewModel::openPasteSheet,
                    onDismiss = libraryViewModel::closeAddSheet,
                    backupRunning = libraryState.backupRunning,
                )
            }
            if (libraryState.showPasteSheet) {
                PasteTextSheet(
                    state = libraryState,
                    onTitleChange = libraryViewModel::updatePasteTitle,
                    onTextChange = libraryViewModel::updatePasteText,
                    onClipboardProblem = libraryViewModel::reportPasteClipboardProblem,
                    onImport = libraryViewModel::importPastedText,
                    onCancel = libraryViewModel::requestClosePasteSheet,
                    onKeepEditing = libraryViewModel::keepEditingPaste,
                    onDiscard = libraryViewModel::discardPaste,
                    onDismissFailures = libraryViewModel::dismissFailures,
                )
            }
            if (libraryState.showFolderOptions) {
                FolderOptionsSheet(
                    options = libraryState.folderOptions,
                    onToggleKind = libraryViewModel::toggleFolderKind,
                    onStepMinimum = libraryViewModel::stepFolderMinimum,
                    onToggleReadInPlace = libraryViewModel::toggleFolderReadInPlace,
                    onSetGroups = libraryViewModel::setFolderGroups,
                    onChooseFolder = { folderPicker.launch(null) },
                    onDismiss = libraryViewModel::closeFolderOptions,
                    backupRunning = libraryState.backupRunning,
                )
            }
            if (libraryState.duplicates.isNotEmpty()) {
                DuplicatePromptSheet(
                    duplicates = libraryState.duplicates,
                    onSkip = libraryViewModel::skipDuplicates,
                    onUpdate = libraryViewModel::updateDuplicates,
                )
            }
            libraryState.folderProgress?.let { progress ->
                FolderProgressSheet(
                    progress = progress,
                    onCancel = libraryViewModel::cancelFolderImport,
                )
            }
            libraryState.skippedReport?.let { report ->
                SkippedFilesSheet(
                    report = report,
                    onDismiss = libraryViewModel::dismissSkipped,
                )
            }
            if (libraryState.showSortSheet) {
                SortSheet(
                    sort = libraryState.sort,
                    onSelectSort = libraryViewModel::selectSort,
                    onDismiss = libraryViewModel::closeSortSheet,
                )
            }
            if (libraryState.showFilterSheet) {
                FilterSheet(
                    state = libraryState,
                    onSelectKind = libraryViewModel::selectFilterKind,
                    onSelectStatus = libraryViewModel::selectFilterStatus,
                    onSelectTag = libraryViewModel::selectFilterTag,
                    onClearFilters = libraryViewModel::clearFilters,
                    onDismiss = libraryViewModel::closeFilterSheet,
                )
            }
            libraryState.organise?.let { sheet ->
                key(sheet.kind, sheet.remove) {
                    SelectOrganiseSheet(
                        state = libraryState,
                        onQueryChange = libraryViewModel::updateOrganiseQuery,
                        onSelectOption = libraryViewModel::selectOrganiseOption,
                        onToggleRemove = libraryViewModel::setOrganiseRemove,
                        onApply = libraryViewModel::applyOrganise,
                        onDismiss = libraryViewModel::closeOrganise,
                    )
                }
            }
            libraryState.deleteConfirm?.let { confirm ->
                DeleteConfirmDialog(
                    confirm = confirm,
                    onCancel = libraryViewModel::cancelDelete,
                    onConfirm = libraryViewModel::confirmDelete,
                )
            }
            if (libraryState.manageOpen) {
                ManageSheet(
                    state = libraryState,
                    onSelectTab = libraryViewModel::selectManageTab,
                    onStartRename = libraryViewModel::startRename,
                    onDraftChange = libraryViewModel::updateRenameDraft,
                    onCancelRename = libraryViewModel::cancelRename,
                    onApplyRename = libraryViewModel::applyRename,
                    onRequestDelete = libraryViewModel::requestManageDelete,
                    onDismiss = libraryViewModel::closeManage,
                )
            }
            libraryState.manageDelete?.let { target ->
                ManageDeleteDialog(
                    target = target,
                    onCancel = libraryViewModel::cancelManageDelete,
                    onConfirm = libraryViewModel::confirmManageDelete,
                )
            }
            ItemDetailsSheet(
                state = detailsState,
                onRetry = detailsViewModel::retry,
                onDismiss = detailsViewModel::close,
                onOpen = openReader,
            )
            BackupSheetHost(viewModel = backupViewModel)
        }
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

