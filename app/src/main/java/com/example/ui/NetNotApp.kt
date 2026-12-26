package com.example.ui

import android.app.Activity
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.capture.NetNotAccessibilityService
import com.example.capture.ScreenCaptureService
import com.example.model.AppThemeMode
import com.example.model.PERSONAL_SPACE_ID
import com.example.model.VaultItemType
import com.example.ui.components.DotMatrixBackdrop
import com.example.ui.screens.AskNetNotScreen
import com.example.ui.screens.AttachmentImageHelper
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.EssentialNoteDetailScreen
import com.example.ui.screens.EssentialTaskDetailScreen
import com.example.ui.screens.NoteEditorScreen
import com.example.ui.screens.NotesFeedScreen
import com.example.ui.screens.ProfileAvatarHelper
import com.example.ui.screens.ProfileEditDialog
import com.example.ui.screens.ScreenshotAnnotatorScreen
import com.example.ui.screens.SpaceManagerSheet
import com.example.ui.screens.SyncNetworkScreen
import com.example.ui.screens.VaultOnboardingScreen
import com.example.ui.screens.VaultSettingsScreen
import com.example.ui.screens.VoiceCaptureSheet
import com.example.sync.P2pSyncState
import com.example.ui.theme.NetNotOrange
import com.example.ui.theme.NetNotTheme
import com.example.ui.theme.PhosphorGreen
import kotlinx.coroutines.launch

@Composable
fun NetNotApp(viewModel: NetNotViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceRecordingState.collectAsStateWithLifecycle()
    val playbackState by viewModel.audioPlaybackState.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    var showProfileEditDialog by remember { mutableStateOf(false) }
    var homePagerPage by remember { mutableIntStateOf(1) }

    // On-Demand Android MediaProjection System Screen Capture Launcher
    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            ScreenCaptureService.startCapture(context, res.resultCode, data)
        }
    }

    val requestSystemScreenshot: () -> Unit = {
        if (NetNotAccessibilityService.isRunning()) {
            coroutineScope.launch {
                val (bmp, _) = NetNotAccessibilityService.captureSilentScreenshotSuspend()
                if (bmp != null) {
                    val savedFile = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        AttachmentImageHelper.saveBitmap(context, bmp)
                    }
                    viewModel.openScreenshotAnnotator(savedFile)
                } else {
                    val captureIntent = ScreenCaptureService.createFullScreenCaptureIntent(context)
                    if (captureIntent != null) {
                        screenCaptureLauncher.launch(captureIntent)
                    } else {
                        viewModel.openScreenshotAnnotator(null)
                    }
                }
            }
        } else {
            val captureIntent = ScreenCaptureService.createFullScreenCaptureIntent(context)
            if (captureIntent != null) {
                screenCaptureLauncher.launch(captureIntent)
            } else {
                viewModel.openScreenshotAnnotator(null)
            }
        }
    }

    // Automatically open Screenshot Annotator + Offline ML Kit OCR when system capture finishes
    LaunchedEffect(Unit) {
        ScreenCaptureService.capturedFileFlow.collect { fileName ->
            viewModel.openScreenshotAnnotator(fileName)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            val actionLabel = if (uiState.canUndoDelete && msg.startsWith("Deleted:")) "UNDO" else null
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = actionLabel,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.undoLastDelete()
            } else {
                viewModel.clearUndoBuffer()
            }
            viewModel.consumeSnackbar()
        }
    }

    NetNotTheme(themeMode = uiState.settings.themeMode) {
        if (showProfileEditDialog) {
            ProfileEditDialog(
                initialDisplayName = uiState.settings.userDisplayName,
                initialEmail = uiState.settings.userEmail,
                initialBio = uiState.settings.userBio,
                initialAvatarFileName = uiState.settings.userAvatarFileName,
                rootPublicKeyFingerprint = uiState.rootPublicKeyFingerprint,
                onSaveProfile = viewModel::updateProfile,
                onDismiss = { showProfileEditDialog = false }
            )
        }

        when {
            uiState.isLoadingVault -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            uiState.needsOnboarding -> {
                VaultOnboardingScreen(
                    recoveryPhrase = uiState.recoveryPhrase,
                    vaultFingerprint = uiState.vaultFingerprint,
                    onConfirmStart = viewModel::completeOnboarding,
                    onRegeneratePhrase = viewModel::regenerateFreshPhraseForOnboarding,
                    onImportPhrase = { phrase -> viewModel.importRecoveryPhrase(phrase, reEncryptLocalData = false) },
                    onCopyFeedback = viewModel::showMessage
                )
            }

            uiState.showScreenshotAnnotator -> {
                val existingBmp = remember(uiState.annotatorSourceImageFile) {
                    AttachmentImageHelper.loadAttachmentBitmap(context, uiState.annotatorSourceImageFile)
                }
                ScreenshotAnnotatorScreen(
                    initialBitmap = existingBmp,
                    initialUri = null,
                    onRequestSystemCapture = requestSystemScreenshot,
                    onSaveAnnotatedImage = viewModel::saveAnnotatedImage,
                    onDismiss = viewModel::closeScreenshotAnnotator
                )
            }

            uiState.editingItem != null -> {
                val editing = uiState.editingItem!!
                val exportToCalendar: (com.example.model.VaultItem) -> Unit = { target ->
                    if (!viewModel.writeToLocalCalendarOrFallback(target)) {
                        runCatching {
                            context.startActivity(viewModel.buildCalendarExportIntent(target))
                        }.onFailure {
                            viewModel.showMessage("No calendar app found on device")
                        }
                    }
                }

                val availableCollections = remember(uiState.allItems) {
                    uiState.allItems
                        .flatMap { it.tags }
                        .filter { it.startsWith("koleksiyon:", ignoreCase = true) }
                        .map { it.substringAfter(":").trim() }
                        .filter { it.isNotBlank() }
                        .distinctBy { it.lowercase() }
                        .sorted()
                }

                when (uiState.detailMode) {
                    ItemDetailMode.NOTE_DETAIL -> EssentialNoteDetailScreen(
                        item = editing,
                        playbackState = playbackState,
                        onBack = viewModel::closeEditor,
                        onOpenEditor = { viewModel.switchDetailMode(ItemDetailMode.EDITOR) },
                        onOpenTaskDetail = { viewModel.switchDetailMode(ItemDetailMode.TASK_DETAIL) },
                        onToggleTaskComplete = { viewModel.toggleTaskComplete(editing) },
                        onConvertToTask = { viewModel.convertNoteToTask(editing) },
                        onConvertToNote = { viewModel.convertTaskToNote(editing) },
                        onTogglePin = { viewModel.togglePin(editing) },
                        onExportCalendar = { exportToCalendar(editing) },
                        onOpenScreenshotAnnotator = viewModel::openScreenshotAnnotator,
                        onToggleAudioPlayback = viewModel.voiceManager::togglePlayback,
                        onDelete = { viewModel.deleteItem(editing) },
                        hasLocalVlm = uiState.settings.remoteAiConfig.isConfigured,
                        onOpenAiSettings = {
                            viewModel.closeEditor()
                            viewModel.selectDestination(MainDestination.VAULT)
                        },
                        onReanalyzeWithVlm = { viewModel.reanalyzeItemWithLocalVlm(editing) },
                        allAvailableCollections = availableCollections,
                        onUpdateCollections = { cols -> viewModel.updateItemCollections(editing, cols) }
                    )

                    ItemDetailMode.TASK_DETAIL -> EssentialTaskDetailScreen(
                        item = editing,
                        onBack = viewModel::closeEditor,
                        onOpenNoteDetail = { viewModel.switchDetailMode(ItemDetailMode.NOTE_DETAIL) },
                        onOpenEditor = { viewModel.switchDetailMode(ItemDetailMode.EDITOR) },
                        onToggleTaskComplete = { viewModel.toggleTaskComplete(editing) },
                        onConvertToNote = { viewModel.convertTaskToNote(editing) },
                        onUpdateTaskSchedule = { dueMs, repeatRule ->
                            viewModel.updateTaskSchedule(editing, dueMs, repeatRule)
                        },
                        onSave = { updated -> viewModel.saveEditedItem(updated, closeAfter = false) },
                        onExportCalendar = { exportToCalendar(editing) },
                        onDelete = { viewModel.deleteItem(editing) }
                    )

                    ItemDetailMode.EDITOR -> NoteEditorScreen(
                        item = editing,
                        initialPreviewMode = uiState.editorStartInPreview,
                        activeAiModelName = viewModel.activeAiModelDisplayName(),
                        spaces = uiState.spaces,
                        allObjects = uiState.spaceScopedItems,
                        playbackState = playbackState,
                        onAnalyzeLocally = viewModel::analyzeLocally,
                        onFindRelated = viewModel::findRelatedLocally,
                        onSave = viewModel::saveEditedItem,
                        onDelete = viewModel::deleteItem,
                        onClose = viewModel::closeEditor,
                        onCreateAiTask = viewModel::createTaskFromAiAction,
                        onOpenWikiLink = viewModel::openItemByWikiTitle,
                        onOpenRelatedItem = { rel -> viewModel.openNoteDetail(rel) },
                        onExportCalendar = exportToCalendar,
                        onToggleAudioPlayback = viewModel.voiceManager::togglePlayback,
                        onOpenVoiceCapture = viewModel::openVoiceCaptureSheet,
                        onOpenScreenshotAnnotator = viewModel::openScreenshotAnnotator
                    )
                }
            }

            else -> {
                BackHandler(enabled = drawerState.isOpen) {
                    coroutineScope.launch { drawerState.close() }
                }
                BackHandler(enabled = !drawerState.isOpen && uiState.activeDestination != MainDestination.NOTES) {
                    viewModel.selectDestination(MainDestination.NOTES)
                }

                ModalNavigationDrawer(
                    drawerState = drawerState,
                    // Prevent swipe tug-of-war on Library (page 1) so HorizontalPager swipes cleanly to For You (page 0);
                    // On For You (page 0) or secondary screens, left-edge swipe opens the drawer seamlessly.
                    gesturesEnabled = drawerState.isOpen ||
                        uiState.activeDestination != MainDestination.NOTES ||
                        homePagerPage == 0,
                    drawerContent = {
                        NetNotLeftProfileDrawer(
                            uiState = uiState,
                            syncState = syncState,
                            onEditProfile = {
                                coroutineScope.launch { drawerState.close() }
                                showProfileEditDialog = true
                            },
                            onSelectSpace = { spId ->
                                viewModel.selectSpace(spId)
                                coroutineScope.launch { drawerState.close() }
                            },
                            onOpenSpaceManager = {
                                coroutineScope.launch { drawerState.close() }
                                viewModel.openSpaceManagerSheet()
                            },
                            onOpenScreenshotAnnotator = {
                                coroutineScope.launch { drawerState.close() }
                                requestSystemScreenshot()
                            },
                            onSelectDestination = { dest ->
                                viewModel.selectDestination(dest)
                                coroutineScope.launch { drawerState.close() }
                            },
                            onToggleTheme = {
                                val next = if (uiState.settings.themeMode == AppThemeMode.DARK) {
                                    AppThemeMode.LIGHT
                                } else {
                                    AppThemeMode.DARK
                                }
                                viewModel.setThemeMode(next)
                            }
                        )
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0f),
                            contentWindowInsets = WindowInsets.safeDrawing,
                            snackbarHost = { SnackbarHost(snackbarHostState) }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                val openDrawer: () -> Unit = {
                                    coroutineScope.launch { drawerState.open() }
                                }
                                val exportCalendar: (com.example.model.VaultItem) -> Unit = { item ->
                                    if (!viewModel.writeToLocalCalendarOrFallback(item)) {
                                        runCatching {
                                            context.startActivity(viewModel.buildCalendarExportIntent(item))
                                        }.onFailure {
                                            viewModel.showMessage("No calendar app found on device")
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .widthIn(max = 760.dp)
                                ) {
                                    if (uiState.activeDestination != MainDestination.NOTES) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Surface(
                                                onClick = { viewModel.selectDestination(MainDestination.NOTES) },
                                                modifier = Modifier.testTag("secondary_back_to_notes"),
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .size(40.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                                        contentDescription = "Back",
                                                        tint = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface
                                            ) {
                                                Text(
                                                    text = when (uiState.activeDestination) {
                                                        MainDestination.ASK -> "Ask Notes"
                                                        MainDestination.CALENDAR -> "Calendar"
                                                        MainDestination.SYNC -> "Sync"
                                                        MainDestination.VAULT -> "Settings"
                                                        MainDestination.NOTES -> "Notes"
                                                    },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                                                )
                                            }
                                            Surface(
                                                onClick = openDrawer,
                                                modifier = Modifier.testTag("secondary_open_drawer"),
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .size(40.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Menu,
                                                        contentDescription = "Menu",
                                                        tint = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    when (uiState.activeDestination) {
                                        MainDestination.NOTES -> NotesFeedScreen(
                                            items = uiState.filteredItems,
                                            allSpaceItems = uiState.spaceScopedItems,
                                            activeSpace = uiState.spaces.firstOrNull { it.spaceId == uiState.activeSpaceId },
                                            isGridView = uiState.settings.notesGridView,
                                            feedFilter = uiState.feedFilter,
                                            selectedTag = uiState.selectedTag,
                                            availableTags = uiState.availableTags,
                                            availableSources = uiState.availableSources,
                                            searchQuery = uiState.searchQuery,
                                            playbackState = playbackState,
                                            onToggleGridView = viewModel::toggleNotesGridView,
                                            onOpenDrawer = openDrawer,
                                            onOpenCalendarShortcut = { viewModel.selectDestination(MainDestination.CALENDAR) },
                                            onOpenSyncShortcut = { viewModel.selectDestination(MainDestination.SYNC) },
                                            onOpenVaultShortcut = { viewModel.selectDestination(MainDestination.VAULT) },
                                            onOpenAskNetNot = { viewModel.selectDestination(MainDestination.ASK) },
                                            onRequestSystemScreenshot = requestSystemScreenshot,
                                            onOpenScreenshotAnnotator = { viewModel.openScreenshotAnnotator(null) },
                                            onCaptureClipboard = viewModel::captureFromClipboard,
                                            onFilterChange = viewModel::setFeedFilter,
                                            onTagClick = viewModel::setSelectedTag,
                                            onSearchChange = viewModel::setSearchQuery,
                                            onItemClick = { item -> viewModel.openNoteDetail(item) },
                                            onTaskClick = { task -> viewModel.openTaskDetail(task) },
                                            onItemDoubleTap = { item ->
                                                if (item.isTaskNote) {
                                                    viewModel.toggleTaskComplete(item)
                                                } else {
                                                    viewModel.openEditor(item, startInPreview = false)
                                                }
                                            },
                                            onToggleTaskComplete = viewModel::toggleTaskComplete,
                                            onTogglePin = viewModel::togglePin,
                                            onDeleteItem = viewModel::deleteItem,
                                            onDeleteItems = viewModel::deleteItems,
                                            onQuickCreateTask = { title, dueMs ->
                                                viewModel.createTaskFromAiAction(
                                                    com.example.ai.ExtractedActionItem(
                                                        title = title,
                                                        dueDateMillis = dueMs,
                                                        priority = com.example.model.TaskPriority.NORMAL
                                                    )
                                                )
                                            },
                                            onExportCalendar = exportCalendar,
                                            onCopyFeedback = viewModel::showMessage,
                                            onToggleAudioPlayback = viewModel.voiceManager::togglePlayback,
                                            onCreateObject = { objType ->
                                                viewModel.openNewItem(objType, null)
                                            },
                                            onOpenVoiceCapture = viewModel::openVoiceCaptureSheet,
                                            onPageChanged = { page -> homePagerPage = page },
                                            modifier = Modifier.weight(1f)
                                        )

                                        MainDestination.ASK -> AskNetNotScreen(
                                            allItems = uiState.spaceScopedItems,
                                            remoteConfig = uiState.settings.remoteAiConfig,
                                            onOpenItem = { item ->
                                                if (item.isTaskNote && !item.hasImageAttachment && item.userNoteText.isBlank()) {
                                                    viewModel.openTaskDetail(item)
                                                } else {
                                                    viewModel.openNoteDetail(item)
                                                }
                                            },
                                            onOpenAiSettings = { viewModel.selectDestination(MainDestination.VAULT) },
                                            modifier = Modifier.weight(1f)
                                        )

                                        MainDestination.CALENDAR -> CalendarScreen(
                                            allItems = uiState.spaceScopedItems,
                                            selectedDayMillis = uiState.selectedCalendarDayMillis,
                                            onSelectDay = viewModel::selectCalendarDay,
                                            onItemClick = { item ->
                                                if (item.isTaskNote && !item.hasImageAttachment) {
                                                    viewModel.openTaskDetail(item)
                                                } else {
                                                    viewModel.openNoteDetail(item)
                                                }
                                            },
                                            onToggleTaskComplete = viewModel::toggleTaskComplete,
                                            onDeleteItem = viewModel::deleteItem,
                                            onAddTaskForDay = { dayMs -> viewModel.openNewItem(VaultItemType.TASK, dayMs) },
                                            onAddNoteForDay = { dayMs -> viewModel.openNewItem(VaultItemType.NOTE, dayMs) },
                                            onExportToSystemCalendar = exportCalendar,
                                            modifier = Modifier.weight(1f)
                                        )

                                        MainDestination.SYNC -> SyncNetworkScreen(
                                            syncState = syncState,
                                            settings = uiState.settings,
                                            vaultFingerprint = uiState.vaultFingerprint,
                                            webSessionKeyHashParam = viewModel.getLanWebSessionKeyHashParam(),
                                            lanAuthToken = viewModel.syncManager.getLanAuthToken(),
                                            onEnsureServerActive = viewModel::ensureLanServerLiveIfEnabled,
                                            onToggleP2p = viewModel::setP2pSyncEnabled,
                                            onToggleWebUi = viewModel::setLanWebUiEnabled,
                                            onSyncAllNow = viewModel.syncManager::syncAllPeersNow,
                                            onToggleManualDiscovery = viewModel::toggleManualLanDiscovery,
                                            onManualPeerSync = { host, port ->
                                                viewModel.syncManager.syncManualPeer(host, port) { msg ->
                                                    viewModel.showMessage(msg)
                                                }
                                            },
                                            onRemovePeer = viewModel::removeSavedPeer,
                                            onScanWebPairQr = viewModel::approveWebPairingQr,
                                            onCopyMessage = viewModel::showMessage,
                                            modifier = Modifier.weight(1f)
                                        )

                                        MainDestination.VAULT -> VaultSettingsScreen(
                                            recoveryPhrase = uiState.recoveryPhrase,
                                            vaultFingerprint = uiState.vaultFingerprint,
                                            settings = uiState.settings,
                                            isCalibratingKey = uiState.isCalibratingEssentialKey,
                                            onImportPhrase = viewModel::importRecoveryPhrase,
                                            onThemeModeChange = viewModel::setThemeMode,
                                            onEssentialKeyActionChange = viewModel::setEssentialKeyAction,
                                            onEssentialDoublePressChange = viewModel::setEssentialDoublePressAction,
                                            onEssentialLongPressChange = viewModel::setEssentialLongPressAction,
                                            onStartCalibrateKey = viewModel::startCalibratingEssentialKey,
                                            onCancelCalibrateKey = viewModel::cancelCalibratingEssentialKey,
                                            onSaveRemoteAiConfig = viewModel::saveRemoteAiConfig,
                                            onTestRemoteAiConnection = viewModel::testRemoteAiConnection,
                                            onWidgetPrivacyMaskChange = viewModel::setWidgetPrivacyMask,
                                            onDeviceAliasChange = viewModel::setDeviceAlias,
                                            onOpenSpaceManager = viewModel::openSpaceManagerSheet,
                                            onExportEncryptedBackup = viewModel::exportEncryptedBackupToUri,
                                            onImportEncryptedBackup = viewModel::importEncryptedBackupFromUri,
                                            onCopyFeedback = viewModel::showMessage,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (uiState.showVoiceCaptureSheet) {
            VoiceCaptureSheet(
                recordingState = voiceState,
                onStartRecording = viewModel.voiceManager::startRecording,
                onStopRecording = { viewModel.voiceManager.stopRecording() },
                onStartDictation = viewModel.voiceManager::startLiveDictation,
                onStopDictation = viewModel.voiceManager::stopDictation,
                onSaveVoiceNote = viewModel::saveVoiceNote,
                onDismiss = viewModel::closeVoiceCaptureSheet
            )
        }

        if (uiState.showSpaceManagerSheet) {
            SpaceManagerSheet(
                spaces = uiState.spaces,
                activeSpaceId = uiState.activeSpaceId,
                members = uiState.spaceMembers,
                devices = uiState.devices,
                activeUserId = uiState.activeUserId,
                rootPublicKeyB64 = uiState.rootPublicKeyB64,
                rootPublicKeyFingerprint = uiState.rootPublicKeyFingerprint,
                lastPairingPin = uiState.lastPairingPin,
                lastPairingToken = uiState.lastPairingToken,
                onSelectSpace = viewModel::selectSpace,
                onCreateSpace = viewModel::createSpace,
                onInviteMember = viewModel::inviteMemberToActiveSpace,
                onRevokeAndRotate = viewModel::revokeMemberAndRotate,
                onGeneratePairingToken = viewModel::generateDeviceLinkingBundle,
                onImportPairingToken = viewModel::importDeviceLinkingBundle,
                onRevokeDevice = viewModel::revokeDevice,
                onCopyFeedback = viewModel::showMessage,
                onDismiss = viewModel::closeSpaceManagerSheet
            )
        }
    }
}

@Composable
private fun NetNotLeftProfileDrawer(
    uiState: NetNotUiState,
    syncState: P2pSyncState,
    onEditProfile: () -> Unit,
    onSelectSpace: (String) -> Unit,
    onOpenSpaceManager: () -> Unit,
    onOpenScreenshotAnnotator: () -> Unit,
    onSelectDestination: (MainDestination) -> Unit,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    var profileSpacesExpanded by remember { mutableStateOf(false) }
    val activeSpace = uiState.spaces.firstOrNull { it.spaceId == uiState.activeSpaceId }
    val avatarInitial = uiState.settings.userDisplayName.trim().firstOrNull()?.uppercaseChar()?.toString()
        ?: uiState.settings.userEmail.firstOrNull()?.uppercaseChar()?.toString() ?: "N"
    val avatarBitmap = remember(uiState.settings.userAvatarFileName, uiState.settings.userDisplayName) {
        ProfileAvatarHelper.loadAvatarBitmap(context, uiState.settings.userAvatarFileName)
    }

    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .widthIn(max = 290.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    Text("NetNot", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = onToggleTheme, modifier = Modifier.testTag("drawer_toggle_theme")) {
                    Icon(
                        imageVector = if (uiState.settings.themeMode == AppThemeMode.DARK) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                        contentDescription = "Theme",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            // Primary Top-Level Navigation Destinations (Always Open & Directly Accessible)
            MainDestination.entries.forEach { dest ->
                val selected = uiState.activeDestination == dest
                val titleText = when (dest) {
                    MainDestination.NOTES -> "Notes"
                    MainDestination.ASK -> "Ask Notes"
                    MainDestination.CALENDAR -> "Calendar"
                    MainDestination.SYNC -> "LAN Sync & Web"
                    MainDestination.VAULT -> "Vault & Settings"
                }
                val subtitleText = when (dest) {
                    MainDestination.NOTES -> null
                    MainDestination.ASK -> "AI Chat · RAG & Weekly Digest"
                    MainDestination.CALENDAR -> null
                    MainDestination.SYNC -> "P2P Sync & LAN Web Sharing"
                    MainDestination.VAULT -> "Vault, Local AI & Side Button"
                }
                Surface(
                    onClick = { onSelectDestination(dest) },
                    modifier = Modifier.fillMaxWidth().testTag("nav_${dest.name.lowercase()}"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = destinationIcon(dest, selected),
                            contentDescription = titleText,
                            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subtitleText != null) {
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (dest == MainDestination.SYNC && syncState.serverRunning) {
                            val dotColor = if (syncState.hasUnreachablePeer) NetNotOrange else PhosphorGreen
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                        }
                    }
                }
            }

            Surface(
                onClick = onOpenScreenshotAnnotator,
                modifier = Modifier.fillMaxWidth().testTag("drawer_screenshot_markup"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.background
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Filled.Screenshot, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                    Text("Capture Screen", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                modifier = Modifier.padding(vertical = 4.dp)
            )

            // Compact Profile & Space Switcher Card (secondary, collapsed by default)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .minimumInteractiveComponentSize()
                            .clickable { profileSpacesExpanded = !profileSpacesExpanded }
                            .testTag("drawer_profile_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable { onEditProfile() },
                                contentAlignment = Alignment.Center
                            ) {
                                if (avatarBitmap != null) {
                                    Image(
                                        bitmap = avatarBitmap.asImageBitmap(),
                                        contentDescription = "Profile",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(34.dp)
                                    )
                                } else {
                                    Text(avatarInitial, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimary)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.settings.userDisplayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = activeSpace?.name ?: "Personal",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onEditProfile,
                            modifier = Modifier.testTag("drawer_edit_profile_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit profile",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Icon(
                            imageVector = if (profileSpacesExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "Spaces",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = profileSpacesExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            uiState.spaces.forEach { sp ->
                                val selected = sp.spaceId == uiState.activeSpaceId
                                Surface(
                                    onClick = { onSelectSpace(sp.spaceId) },
                                    modifier = Modifier.fillMaxWidth().testTag("drawer_space_${sp.spaceId}"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = sp.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (selected) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                    }
                                }
                            }

                            Surface(
                                onClick = onOpenSpaceManager,
                                modifier = Modifier.fillMaxWidth().testTag("drawer_open_space_acl"),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                    Text("Manage spaces", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private fun destinationIcon(dest: MainDestination, selected: Boolean) = when (dest) {
    MainDestination.NOTES -> if (selected) Icons.Filled.Notes else Icons.Outlined.Notes
    MainDestination.ASK -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
    MainDestination.CALENDAR -> if (selected) Icons.Filled.CalendarMonth else Icons.Outlined.CalendarMonth
    MainDestination.SYNC -> if (selected) Icons.Filled.Lan else Icons.Outlined.Lan
    MainDestination.VAULT -> if (selected) Icons.Filled.Lock else Icons.Outlined.Lock
}
