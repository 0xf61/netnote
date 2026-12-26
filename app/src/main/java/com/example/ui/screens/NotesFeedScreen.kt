package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items as staggeredItems
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.audio.AudioPlaybackState
import com.example.model.SpaceSummary
import com.example.model.VaultItem
import com.example.model.VaultItemType
import com.example.ui.FeedFilter
import com.example.ui.components.vectorIcon
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.PhosphorGreen
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class EssentialHomeTab { HUB, LIBRARY }

/**
 * Open Essentials + Google Keep + Anytype Objects unified home screen:
 * - Pitch-black clean surface with elevated 20.dp rounded capture cards
 * - Live "From clipboard" 1-tap capture banner on resume
 * - "CAPTURES" header with white active pill & superscript-count category pills
 * - 2-column Staggered Masonry Grid (with 1-tap List toggle) featuring full-bleed screenshot tiles
 * - Iconic Open Essentials floating bottom pill dock: [ E ] | [ ⁘ Hub | ·•· Kütüphane ] | [ 🔍 ]
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun NotesFeedScreen(
    items: List<VaultItem>,
    allSpaceItems: List<VaultItem>,
    activeSpace: SpaceSummary?,
    isGridView: Boolean,
    feedFilter: FeedFilter,
    selectedTag: String?,
    availableTags: List<String>,
    availableSources: List<String> = emptyList(),
    searchQuery: String,
    playbackState: AudioPlaybackState,
    onToggleGridView: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenCalendarShortcut: () -> Unit,
    onOpenSyncShortcut: () -> Unit,
    onOpenVaultShortcut: () -> Unit,
    onOpenAskNetNot: () -> Unit = {},
    onRequestSystemScreenshot: () -> Unit,
    onOpenScreenshotAnnotator: () -> Unit,
    onCaptureClipboard: (String) -> Unit,
    onFilterChange: (FeedFilter) -> Unit,
    onTagClick: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onItemClick: (VaultItem) -> Unit,
    onTaskClick: (VaultItem) -> Unit = onItemClick,
    onItemDoubleTap: (VaultItem) -> Unit,
    onToggleTaskComplete: (VaultItem) -> Unit,
    onTogglePin: (VaultItem) -> Unit,
    onDeleteItem: (VaultItem) -> Unit,
    onDeleteItems: (List<VaultItem>) -> Unit = { list -> list.forEach(onDeleteItem) },
    onBulkPin: ((List<VaultItem>) -> Unit)? = null,
    onQuickCreateTask: (title: String, dueDateMillis: Long?) -> Unit = { _, _ -> },
    onExportCalendar: (VaultItem) -> Unit,
    onCopyFeedback: (String) -> Unit,
    onToggleAudioPlayback: (String) -> Unit,
    onCreateObject: (VaultItemType) -> Unit,
    onOpenVoiceCapture: () -> Unit,
    onPageChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val dateFmt = remember { SimpleDateFormat("dd MMM", Locale.ENGLISH) }

    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 2 })
    LaunchedEffect(pagerState.currentPage) {
        onPageChanged(pagerState.currentPage)
    }
    var searchExpanded by remember { mutableStateOf(searchQuery.isNotEmpty()) }
    var showEssentialSheet by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val isSelectionMode = selectedIds.isNotEmpty()

    LaunchedEffect(allSpaceItems) {
        val validIds = allSpaceItems.map { it.id }.toSet()
        if (selectedIds.any { it !in validIds }) {
            selectedIds = selectedIds.filter { it in validIds }.toSet()
        }
    }

    BackHandler(enabled = isSelectionMode) {
        selectedIds = emptySet()
    }

    fun toggleSelect(itemId: String) {
        selectedIds = if (itemId in selectedIds) selectedIds - itemId else selectedIds + itemId
    }

    // Live Open Essentials "From clipboard" banner state (re-checks automatically on every resume!)
    var clipboardPreview by remember { mutableStateOf<String?>(null) }
    var dismissedClipboardText by remember { mutableStateOf<String?>(null) }

    fun refreshClipboard() {
        runCatching {
            val mgr = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = mgr?.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
            clipboardPreview = if (!clipText.isNullOrBlank() && clipText != dismissedClipboardText) {
                clipText
            } else null
        }
    }

    DisposableEffect(lifecycleOwner, dismissedClipboardText) {
        refreshClipboard()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshClipboard()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Clean Essential Space filter counts for horizontal CAPTURES pill bar
    val filterCounts = remember(allSpaceItems) {
        mapOf(
            FeedFilter.ALL to allSpaceItems.size,
            FeedFilter.NOTES to allSpaceItems.count { !it.isTaskNote || it.hasImageAttachment },
            FeedFilter.TASKS to allSpaceItems.count { it.isTaskNote }
        )
    }

    val pinnedItems = remember(items) { items.filter { it.isPinned } }
    val regularItems = remember(items) { items.filterNot { it.isPinned } }

    // Open Essentials [ E ] Quick Capture & Anytype Objects Launcher Sheet
    if (showEssentialSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEssentialSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Capture",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = activeSpace?.name ?: "Personal",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // 4 Primary Quick Capture Tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CaptureTileButton(
                        icon = Icons.Filled.Screenshot,
                        label = "Screen",
                        accent = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_capture_screenshot"),
                        onClick = {
                            showEssentialSheet = false
                            onRequestSystemScreenshot()
                        }
                    )
                    CaptureTileButton(
                        icon = Icons.Filled.Mic,
                        label = "Voice",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_capture_voice"),
                        onClick = {
                            showEssentialSheet = false
                            onOpenVoiceCapture()
                        }
                    )
                    CaptureTileButton(
                        icon = Icons.Outlined.Description,
                        label = "Note",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_capture_note"),
                        onClick = {
                            showEssentialSheet = false
                            onCreateObject(VaultItemType.NOTE)
                        }
                    )
                    CaptureTileButton(
                        icon = Icons.Filled.TaskAlt,
                        label = "#task",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_capture_task"),
                        onClick = {
                            showEssentialSheet = false
                            onCreateObject(VaultItemType.TASK)
                        }
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    val libraryHeader: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Instant Search bar (toggled by right 🔍 dock button)
            AnimatedVisibility(visible = searchExpanded) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("feed_search_input")
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable {
                                    onSearchChange("")
                                    searchExpanded = false
                                }
                        )
                    }
                }
            }

            // OPEN ESSENTIALS "From clipboard" LIVE BANNER (matches Screenshot 2!)
            val clip = clipboardPreview
            AnimatedVisibility(visible = !clip.isNullOrBlank()) {
                if (!clip.isNullOrBlank()) {
                    val isUrl = clip.startsWith("http://", true) || clip.startsWith("https://", true)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "From clipboard",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        dismissedClipboardText = clip
                                        clipboardPreview = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Dismiss clipboard suggestion",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                onCaptureClipboard(clip)
                                dismissedClipboardText = clip
                                clipboardPreview = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clipboard_quick_capture"),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.background),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isUrl) {
                                        Icon(
                                            imageVector = Icons.Filled.Link,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        Text(
                                            text = "T",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = clip,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 20.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Capture from clipboard",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            // CAPTURES HEADER ROW (Open Essentials uppercase label)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CAPTURES",
                    style = MaterialTheme.typography.labelMedium.copy(
                        letterSpacing = 1.8.sp,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // OPEN ESSENTIALS CATEGORY PILLS WITH SUPERSCRIPT COUNTS (`Tümü`, `Yakalama ¹`, `Not ²`, ...)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(FeedFilter.entries) { filter ->
                    val selected = feedFilter == filter && selectedTag == null
                    val count = filterCounts[filter] ?: 0
                    val pillBg = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface
                    val pillFg = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant
                    Surface(
                        onClick = {
                            if (selectedTag != null) onTagClick(selectedTag)
                            onFilterChange(filter)
                        },
                        modifier = Modifier.testTag("filter_${filter.name.lowercase()}"),
                        shape = CircleShape,
                        color = pillBg
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                append(filter.label)
                                if (filter != FeedFilter.ALL && count > 0) {
                                    append(" ")
                                    withStyle(
                                        SpanStyle(
                                            fontSize = 10.sp,
                                            baselineShift = BaselineShift.Superscript,
                                            color = if (selected) pillFg.copy(alpha = 0.7f) else pillFg.copy(alpha = 0.65f)
                                        )
                                    ) {
                                        append(count.toString())
                                    }
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 13.5.sp
                            ),
                            color = pillFg,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                // Source app filter pills (e.g. Kuveyt Türk, Mesajlar)
                items(availableSources.take(5)) { source ->
                    val isSourceActive = selectedTag.equals(source, ignoreCase = true)
                    val sourceCount = allSpaceItems.count { it.sourceAppName.equals(source, ignoreCase = true) }
                    Surface(
                        onClick = {
                            if (feedFilter != FeedFilter.ALL) onFilterChange(FeedFilter.ALL)
                            onTagClick(source)
                        },
                        shape = CircleShape,
                        color = if (isSourceActive) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                append(source)
                                if (sourceCount > 0) {
                                    append(" ")
                                    withStyle(
                                        SpanStyle(
                                            fontSize = 10.sp,
                                            baselineShift = BaselineShift.Superscript
                                        )
                                    ) {
                                        append(sourceCount.toString())
                                    }
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isSourceActive) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 13.5.sp
                            ),
                            color = if (isSourceActive) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                // Dynamic user tag pills seamlessly integrated after source pills
                val extraTags = availableTags.filterNot { t ->
                    t.equals("task", true) || t.equals("görev", true) || t.equals("gorev", true) ||
                        availableSources.any { s -> s.equals(t, ignoreCase = true) }
                }
                items(extraTags.take(6)) { tag ->
                    val isTagActive = selectedTag.equals(tag, ignoreCase = true)
                    val tagCount = allSpaceItems.count { it.tags.any { t -> t.equals(tag, ignoreCase = true) } }
                    Surface(
                        onClick = {
                            if (feedFilter != FeedFilter.ALL) onFilterChange(FeedFilter.ALL)
                            onTagClick(tag)
                        },
                        shape = CircleShape,
                        color = if (isTagActive) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                append("#$tag")
                                if (tagCount > 0) {
                                    append(" ")
                                    withStyle(
                                        SpanStyle(
                                            fontSize = 10.sp,
                                            baselineShift = BaselineShift.Superscript
                                        )
                                    ) {
                                        append(tagCount.toString())
                                    }
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isTagActive) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 13.5.sp
                            ),
                            color = if (isTagActive) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (isSelectionMode) {
                // CONTEXTUAL MULTI-SELECT TOP ACTION BAR (Exit • Count • Select All • Pin • Delete)
                val visibleList = if (pagerState.currentPage == 1) items else allSpaceItems
                val allVisibleSelected = visibleList.isNotEmpty() && visibleList.all { it.id in selectedIds }
                val selectedItemsList = allSpaceItems.filter { it.id in selectedIds }
                val allSelectedPinned = selectedItemsList.isNotEmpty() && selectedItemsList.all { it.isPinned }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("multi_select_top_bar"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { selectedIds = emptySet() },
                            modifier = Modifier.testTag("exit_multi_select_button"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(42.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Exit selection",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Text(
                            text = "${selectedIds.size} selected",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = {
                                selectedIds = if (allVisibleSelected) {
                                    emptySet()
                                } else {
                                    visibleList.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.testTag("multi_select_all_button"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Text(
                                text = if (allVisibleSelected) "Clear" else "All",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }

                        Surface(
                            onClick = {
                                val toPin = allSpaceItems.filter { it.id in selectedIds }
                                selectedIds = emptySet()
                                if (onBulkPin != null) {
                                    onBulkPin(toPin)
                                } else {
                                    val shouldPin = toPin.any { !it.isPinned }
                                    toPin.filter { it.isPinned != shouldPin }.forEach(onTogglePin)
                                }
                            },
                            modifier = Modifier.testTag("bulk_pin_selected_button"),
                            shape = CircleShape,
                            color = if (allSelectedPinned) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PushPin,
                                    contentDescription = if (allSelectedPinned) "Unpin selected" else "Pin selected",
                                    tint = if (allSelectedPinned) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                val toDelete = allSpaceItems.filter { it.id in selectedIds }
                                selectedIds = emptySet()
                                onDeleteItems(toDelete)
                            },
                            modifier = Modifier.testTag("bulk_delete_selected_button"),
                            shape = CircleShape,
                            color = DangerCrimson
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "Delete",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            } else {
                // Persistent Minimal Top Bar: Top-Left Hamburger Drawer Button + Space Pill + Contextual Right Action
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("open_left_drawer_button"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(42.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Menu,
                                    contentDescription = "Open menu",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = onOpenDrawer,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Text(
                                    text = activeSpace?.name ?: "NetNot",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (pagerState.currentPage == 1) {
                        Surface(
                            onClick = onToggleGridView,
                            modifier = Modifier.testTag("toggle_grid_list_view"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(42.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isGridView) Icons.Filled.ViewAgenda else Icons.Filled.GridView,
                                    contentDescription = if (isGridView) "List view" else "Grid view",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    } else {
                        Surface(
                            onClick = onOpenCalendarShortcut,
                            modifier = Modifier.testTag("home_calendar_shortcut"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(42.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CalendarMonth,
                                    contentDescription = "Calendar",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("home_horizontal_pager")
            ) { page ->
                if (page == 0) {
                    EssentialHubSection(
                        allSpaceItems = allSpaceItems,
                        selectedIds = selectedIds,
                        isSelectionMode = isSelectionMode,
                        onTaskClick = { item ->
                            if (isSelectionMode) toggleSelect(item.id) else onTaskClick(item)
                        },
                        onItemLongPress = { item -> toggleSelect(item.id) },
                        onToggleTaskComplete = onToggleTaskComplete,
                        onQuickCreateTask = onQuickCreateTask,
                        onCreateObject = onCreateObject,
                        onOpenAllTasks = {
                            if (selectedTag != null) onTagClick(selectedTag)
                            onFilterChange(FeedFilter.TASKS)
                            coroutineScope.launch { pagerState.animateScrollToPage(1) }
                        },
                        onOpenAskNetNot = onOpenAskNetNot,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (isGridView) {
                // OPEN ESSENTIALS / GOOGLE KEEP 2-COLUMN STAGGERED MASONRY GRID
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("notes_masonry_grid"),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 104.dp),
                    verticalItemSpacing = 10.dp,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(span = StaggeredGridItemSpan.FullLine) {
                        libraryHeader()
                    }
                    if (items.isEmpty()) {
                        item(span = StaggeredGridItemSpan.FullLine) {
                            EmptyCapturesCard(
                                hasSearch = searchQuery.isNotBlank() || selectedTag != null,
                                onQuickCapture = { showEssentialSheet = true }
                            )
                        }
                    } else {
                        if (pinnedItems.isNotEmpty()) {
                            item(span = StaggeredGridItemSpan.FullLine, key = "grid_header_pinned") {
                                FeedSectionHeader(
                                    title = "PINNED",
                                    modifier = Modifier.testTag("feed_section_pinned")
                                )
                            }
                            staggeredItems(pinnedItems, key = { it.id }) { item ->
                                val isSelected = item.id in selectedIds
                                OpenEssentialsMasonryCard(
                                    item = item,
                                    dateFmt = dateFmt,
                                    isPlayingThis = playbackState.playingFileName == item.audioFileName && playbackState.isPlaying,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = isSelected,
                                    onClick = {
                                        if (isSelectionMode) toggleSelect(item.id) else onItemClick(item)
                                    },
                                    onDoubleTap = {
                                        if (isSelectionMode) {
                                            toggleSelect(item.id)
                                        } else {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onItemDoubleTap(item)
                                        }
                                    },
                                    onLongPress = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        toggleSelect(item.id)
                                    },
                                    onToggleComplete = { onToggleTaskComplete(item) },
                                    onToggleAudio = { item.audioFileName?.let(onToggleAudioPlayback) }
                                )
                            }
                            if (regularItems.isNotEmpty()) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "grid_header_others") {
                                    FeedSectionHeader(
                                        title = "OTHERS",
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .testTag("feed_section_others")
                                    )
                                }
                            }
                        }
                        staggeredItems(regularItems, key = { it.id }) { item ->
                            val isSelected = item.id in selectedIds
                            OpenEssentialsMasonryCard(
                                item = item,
                                dateFmt = dateFmt,
                                isPlayingThis = playbackState.playingFileName == item.audioFileName && playbackState.isPlaying,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                onClick = {
                                    if (isSelectionMode) toggleSelect(item.id) else onItemClick(item)
                                },
                                onDoubleTap = {
                                    if (isSelectionMode) {
                                        toggleSelect(item.id)
                                    } else {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onItemDoubleTap(item)
                                    }
                                },
                                onLongPress = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    toggleSelect(item.id)
                                },
                                onToggleComplete = { onToggleTaskComplete(item) },
                                onToggleAudio = { item.audioFileName?.let(onToggleAudioPlayback) }
                            )
                        }
                    }
                }
            } else {
                // SINGLE-COLUMN COMPACT LIST VIEW WITH PINNED GROUPING & SWIPE ACTIONS
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("notes_list_view"),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item { libraryHeader() }
                    if (items.isEmpty()) {
                        item {
                            EmptyCapturesCard(
                                hasSearch = searchQuery.isNotBlank() || selectedTag != null,
                                onQuickCapture = { showEssentialSheet = true }
                            )
                        }
                    } else {
                        if (pinnedItems.isNotEmpty()) {
                            item(key = "list_header_pinned") {
                                FeedSectionHeader(
                                    title = "PINNED",
                                    modifier = Modifier.testTag("feed_section_pinned")
                                )
                            }
                            items(pinnedItems, key = { it.id }) { item ->
                                val isSelected = item.id in selectedIds
                                SwipeableListCaptureRow(
                                    item = item,
                                    isSelectionMode = isSelectionMode,
                                    onToggleComplete = onToggleTaskComplete,
                                    onTogglePin = onTogglePin,
                                    onDelete = onDeleteItem
                                ) {
                                    OpenEssentialsMasonryCard(
                                        item = item,
                                        dateFmt = dateFmt,
                                        isPlayingThis = playbackState.playingFileName == item.audioFileName && playbackState.isPlaying,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = isSelected,
                                        onClick = {
                                            if (isSelectionMode) toggleSelect(item.id) else onItemClick(item)
                                        },
                                        onDoubleTap = {
                                            if (isSelectionMode) {
                                                toggleSelect(item.id)
                                            } else {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onItemDoubleTap(item)
                                            }
                                        },
                                        onLongPress = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            toggleSelect(item.id)
                                        },
                                        onToggleComplete = { onToggleTaskComplete(item) },
                                        onToggleAudio = { item.audioFileName?.let(onToggleAudioPlayback) }
                                    )
                                }
                            }
                            if (regularItems.isNotEmpty()) {
                                item(key = "list_header_others") {
                                    FeedSectionHeader(
                                        title = "OTHERS",
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .testTag("feed_section_others")
                                    )
                                }
                            }
                        }
                        items(regularItems, key = { it.id }) { item ->
                            val isSelected = item.id in selectedIds
                            SwipeableListCaptureRow(
                                item = item,
                                isSelectionMode = isSelectionMode,
                                onToggleComplete = onToggleTaskComplete,
                                onTogglePin = onTogglePin,
                                onDelete = onDeleteItem
                            ) {
                                OpenEssentialsMasonryCard(
                                    item = item,
                                    dateFmt = dateFmt,
                                    isPlayingThis = playbackState.playingFileName == item.audioFileName && playbackState.isPlaying,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = isSelected,
                                    onClick = {
                                        if (isSelectionMode) toggleSelect(item.id) else onItemClick(item)
                                    },
                                    onDoubleTap = {
                                        if (isSelectionMode) {
                                            toggleSelect(item.id)
                                        } else {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onItemDoubleTap(item)
                                        }
                                    },
                                    onLongPress = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        toggleSelect(item.id)
                                    },
                                    onToggleComplete = { onToggleTaskComplete(item) },
                                    onToggleAudio = { item.audioFileName?.let(onToggleAudioPlayback) }
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // Dedicated 28.dp Left-Edge Swipe-Right Zone:
        // Lets user swipe right from the left edge on BOTH Library and For You to open the main Navigation Drawer,
        // while center/body swipes smoothly control the For You <-> Library HorizontalPager without conflict.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(28.dp)
                .pointerInput(Unit) {
                    var totalDrag = 0f
                    var triggered = false
                    detectHorizontalDragGestures(
                        onDragStart = {
                            totalDrag = 0f
                            triggered = false
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            if (dragAmount > 0f) {
                                totalDrag += dragAmount
                                if (!triggered && totalDrag > 24f) {
                                    triggered = true
                                    onOpenDrawer()
                                }
                            }
                        }
                    )
                }
        )

        // ICONIC OPEN ESSENTIALS FLOATING BOTTOM PILL DOCK: [ E ]  [ ⁘ For you | ·•· Library ]  [ 🔍 ]
        if (!isSelectionMode) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Circular [ E ] Essential Capture Button (Tap = Capture Sheet, Long-press = Voice)
            Surface(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = { showEssentialSheet = true },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onOpenVoiceCapture()
                        }
                    )
                    .testTag("fab_quick_capture_e"),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                shadowElevation = 6.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "E",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Center Segmented Pill synchronized with HorizontalPager: [ For you ] | [ Library ]
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val hubActive = pagerState.currentPage == 0
                    Surface(
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                        modifier = Modifier.testTag("dock_tab_hub"),
                        shape = CircleShape,
                        color = if (hubActive) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (hubActive) 16.dp else 14.dp,
                                vertical = 10.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Apps,
                                contentDescription = "For you",
                                tint = if (hubActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                            if (hubActive) {
                                Text(
                                    text = "For you",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    val libActive = pagerState.currentPage == 1
                    Surface(
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                        modifier = Modifier.testTag("dock_tab_library"),
                        shape = CircleShape,
                        color = if (libActive) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (libActive) 18.dp else 14.dp,
                                vertical = 10.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Library",
                                tint = if (libActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            if (libActive) {
                                Text(
                                    text = "Library",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Right Circular [ 🔍 ] Search Button
            Surface(
                onClick = {
                    coroutineScope.launch { pagerState.animateScrollToPage(1) }
                    searchExpanded = !searchExpanded
                    if (!searchExpanded) onSearchChange("")
                },
                modifier = Modifier
                    .size(54.dp)
                    .testTag("dock_search_button"),
                shape = CircleShape,
                color = if (searchExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                shadowElevation = 6.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (searchExpanded) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = "Search",
                        tint = if (searchExpanded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
        }
    }
}

/**
 * Minimalist Essential Space matte dark capture card:
 * - Clean rounded screenshot preview (no overlay clutter)
 * - Clean title (`item.displayHeadline`) underneath
 * - Subtle 2-line preview only for text-only notes
 * - Zero cluttered tag/date/source footers
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OpenEssentialsMasonryCard(
    item: VaultItem,
    dateFmt: SimpleDateFormat,
    isPlayingThis: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onDoubleTap: () -> Unit,
    onLongPress: () -> Unit,
    onToggleComplete: () -> Unit,
    onToggleAudio: () -> Unit
) {
    val context = LocalContext.current
    val thumbBitmap = remember(item.imageFileName) {
        AttachmentImageHelper.loadAttachmentBitmap(context, item.imageFileName)
    }
    val hasImage = thumbBitmap != null

    val cardHeadline = remember(item.id, item.aiHeadline, item.title, item.content) {
        item.displayHeadline
    }
    val subtleTextSnippet = remember(item.content, cardHeadline, hasImage) {
        if (hasImage) "" else item.userNoteText
            .lines()
            .map { it.trim().removePrefix("- [ ] ").removePrefix("- [x] ").removePrefix("- ").removePrefix("# ") }
            .filter { it.isNotBlank() && !it.equals(cardHeadline, ignoreCase = true) }
            .take(2)
            .joinToString("\n")
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onClick,
                onDoubleClick = onDoubleTap,
                onLongClick = onLongPress
            )
            .testTag("vault_item_card_${item.id}"),
        shape = RoundedCornerShape(20.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        border = when {
            isSelected -> BorderStroke(1.8.dp, MaterialTheme.colorScheme.primary)
            else -> null
        }
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Clean full-bleed screenshot preview with zero overlaid badges
                if (thumbBitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 128.dp, max = 210.dp)
                            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        Image(
                            bitmap = thumbBitmap.asImageBitmap(),
                            contentDescription = "Capture preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = cardHeadline,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 14.5.sp,
                            lineHeight = 19.5.sp,
                            fontWeight = FontWeight.Medium,
                            textDecoration = if (item.isTaskNote && item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = if (item.isTaskNote && item.isCompleted) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = if (hasImage) 2 else 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (subtleTextSnippet.isNotBlank()) {
                        Text(
                            text = subtleTextSnippet,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 17.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (!hasImage && item.audioFileName != null) {
                        Surface(
                            onClick = onToggleAudio,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.background
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPlayingThis) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlayingThis) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "${item.audioDurationSec}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Top-right selection badge overlay during multi-select mode, or subtle pin indicator
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else Color.Black.copy(alpha = 0.55f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            } else if (item.isPinned) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(9.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasImage) Color.Black.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PushPin,
                        contentDescription = "Pinned",
                        tint = if (hasImage) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (title == "PINNED") {
            Icon(
                imageVector = Icons.Filled.PushPin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(
                letterSpacing = 1.8.sp,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableListCaptureRow(
    item: VaultItem,
    isSelectionMode: Boolean,
    onToggleComplete: (VaultItem) -> Unit,
    onTogglePin: (VaultItem) -> Unit,
    onDelete: (VaultItem) -> Unit,
    content: @Composable () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val latestItem by rememberUpdatedState(item)
    val latestToggleComplete by rememberUpdatedState(onToggleComplete)
    val latestTogglePin by rememberUpdatedState(onTogglePin)
    val latestDelete by rememberUpdatedState(onDelete)

    val swipeState = rememberSwipeToDismissBoxState()
    LaunchedEffect(swipeState.currentValue) {
        when (swipeState.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (latestItem.isTaskNote) {
                    latestToggleComplete(latestItem)
                } else {
                    latestTogglePin(latestItem)
                }
                swipeState.reset()
            }
            SwipeToDismissBoxValue.EndToStart -> {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                latestDelete(latestItem)
            }
            SwipeToDismissBoxValue.Settled -> Unit
        }
    }

    SwipeToDismissBox(
        state = swipeState,
        enableDismissFromStartToEnd = !isSelectionMode,
        enableDismissFromEndToStart = !isSelectionMode,
        backgroundContent = {
            val dir = swipeState.dismissDirection
            val isStartAction = dir == SwipeToDismissBoxValue.StartToEnd
            val isEndAction = dir == SwipeToDismissBoxValue.EndToStart
            val bgColor = when {
                isStartAction && item.isTaskNote -> PhosphorGreen.copy(alpha = 0.2f)
                isStartAction -> MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                isEndAction -> DangerCrimson.copy(alpha = 0.22f)
                else -> Color.Transparent
            }
            val fgColor = when {
                isStartAction && item.isTaskNote -> PhosphorGreen
                isStartAction -> MaterialTheme.colorScheme.primary
                isEndAction -> DangerCrimson
                else -> Color.Transparent
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(bgColor)
                    .padding(horizontal = 20.dp),
                contentAlignment = if (isEndAction) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                if (isStartAction) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (item.isTaskNote) Icons.Filled.Check else Icons.Filled.PushPin,
                            contentDescription = null,
                            tint = fgColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = when {
                                item.isTaskNote && item.isCompleted -> "Undo"
                                item.isTaskNote -> "Done"
                                item.isPinned -> "Unpin"
                                else -> "Pin"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = fgColor
                        )
                    }
                } else if (isEndAction) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Delete",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = fgColor
                        )
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            tint = fgColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    ) {
        content()
    }
}

@Composable
private fun EmptyCapturesCard(
    hasSearch: Boolean,
    onQuickCapture: () -> Unit
) {
    Surface(
        onClick = onQuickCapture,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (hasSearch) "No results" else "Nothing here yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!hasSearch) {
                Text(
                    text = "Tap to capture",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CaptureTileButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (accent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = if (accent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WorkspaceMiniPill(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .padding(horizontal = 6.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EssentialSheetRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint
        )
    }
}
