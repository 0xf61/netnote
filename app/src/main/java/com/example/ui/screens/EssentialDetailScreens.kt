package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.StructuredAiPipeline
import com.example.audio.AudioPlaybackState
import com.example.location.LocationReminderManager
import com.example.model.VaultItem
import com.example.ui.startOfDayMillis
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.DotDisplayFontFamily
import com.example.ui.theme.FiraCodeFontFamily
import com.example.ui.theme.PhosphorGreen
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val RepeatOptions = listOf(
    "Never",
    "Daily",
    "Weekly",
    "Monthly",
    "Yearly"
)

private val LocationRadiusOptions = listOf(100f, 150f, 300f, 500f)
private val QuickPlaceSuggestions = listOf("Market", "Home", "Office")

/**
 * Shared square Essential Space checkbox with guaranteed 48.dp touch target.
 */
@Composable
fun EssentialSquareCheckbox(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .clip(CircleShape)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggle()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (checked) accentColor else Color.Transparent)
                .border(
                    width = 1.6.dp,
                    color = if (checked) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(5.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Completed",
                    tint = MaterialTheme.colorScheme.background,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * Formats a task due timestamp into compact Essential Space format (e.g. "04 Oca 00:00")
 * and indicates whether the task is due today or overdue (red highlight).
 */
fun formatEssentialTaskDate(dueMillis: Long?, trLocale: Locale): Pair<String, Boolean> {
    if (dueMillis == null) return "" to false
    val todayStart = startOfDayMillis(System.currentTimeMillis())
    val tomorrowStart = todayStart + 24L * 60L * 60L * 1000L
    val isTodayOrOverdue = dueMillis < tomorrowStart
    val fmt = SimpleDateFormat("dd MMM HH:mm", trLocale)
    return fmt.format(Date(dueMillis)) to isTodayOrOverdue
}

/**
 * Essential Space-style Note Detail Screen:
 * 1. Captured screenshot preview at top (if attached)
 * 2. Nothing dot-matrix uppercase AI summary headline immediately below
 * 3. User's own note pill (+ audio quick-play if recorded)
 * 4. Structured bullet-by-bullet DETAILS card
 * 5. Linked TASKS row at bottom (square checkbox + smart task title + date/time -> taps into Task Detail)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EssentialNoteDetailScreen(
    item: VaultItem,
    playbackState: AudioPlaybackState,
    onBack: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenTaskDetail: () -> Unit,
    onToggleTaskComplete: () -> Unit,
    onConvertToTask: () -> Unit,
    onConvertToNote: () -> Unit = {},
    onTogglePin: () -> Unit,
    onExportCalendar: () -> Unit,
    onOpenScreenshotAnnotator: (String?) -> Unit,
    onToggleAudioPlayback: (String) -> Unit,
    onDelete: () -> Unit,
    hasLocalVlm: Boolean = false,
    onOpenAiSettings: () -> Unit = {},
    onReanalyzeWithVlm: () -> Unit = {},
    allAvailableCollections: List<String> = emptyList(),
    onUpdateCollections: (List<String>) -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val trLocale = remember { Locale.forLanguageTag("tr") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCollectionsSheet by remember { mutableStateOf(false) }
    var newCollectionDraft by remember { mutableStateOf("") }
    var copiedKeyRecently by remember(item.id) { mutableStateOf(false) }

    val itemCollections = remember(item.tags) {
        item.tags
            .filter { it.startsWith("koleksiyon:", ignoreCase = true) }
            .map { it.substringAfter(":").trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(trLocale) }
    }

    LaunchedEffect(copiedKeyRecently) {
        if (copiedKeyRecently) {
            delay(2000L)
            copiedKeyRecently = false
        }
    }

    BackHandler { onBack() }

    val imageFile = remember(item.imageFileName, item.content) {
        item.imageFileName?.takeIf { it.isNotBlank() }
            ?: Regex("""!\[[^\]]*]\(([^)]+)\)""").find(item.content)?.groupValues?.getOrNull(1)
    }
    val bitmap = remember(imageFile) {
        AttachmentImageHelper.loadAttachmentBitmap(context, imageFile)
    }

    // Fast offline extraction so both new & previously saved cards/documents render full Essential Space details immediately
    val liveExtraction = remember(item.id, item.title, item.content, item.ocrText, item.sourceAppName) {
        StructuredAiPipeline.extract(
            title = item.title,
            content = item.content,
            ocrText = item.ocrText.orEmpty(),
            sourceAppName = item.sourceAppName,
            sourceAppPackage = item.sourceAppPackage
        )
    }

    val dotMatrixHeadline = remember(item, liveExtraction) {
        val hasSavedStructuredDetails = !item.aiHeadline.isNullOrBlank() &&
            (item.aiDetailLines.isNotEmpty() || !item.aiSectionTitle.isNullOrBlank())
        val preferLive = !hasSavedStructuredDetails &&
            (liveExtraction.copyableValue != null || liveExtraction.sectionTitle != "DETAYLAR")
        val chosen = when {
            preferLive && liveExtraction.aiHeadline.isNotBlank() -> liveExtraction.aiHeadline
            !item.aiHeadline.isNullOrBlank() -> item.aiHeadline
            liveExtraction.aiHeadline.isNotBlank() -> liveExtraction.aiHeadline
            else -> item.title.ifBlank { "NOTE" }
        }
        chosen.uppercase(trLocale)
    }

    val sectionTitle = remember(item.aiSectionTitle, liveExtraction.sectionTitle) {
        val resolved = when {
            !item.aiSectionTitle.isNullOrBlank() && item.aiSectionTitle != "DETAYLAR" -> item.aiSectionTitle
            liveExtraction.sectionTitle.isNotBlank() && liveExtraction.sectionTitle != "DETAYLAR" -> liveExtraction.sectionTitle
            else -> "DETAILS"
        }
        if (resolved.equals("DETAYLAR", ignoreCase = true)) "DETAILS" else resolved.uppercase(trLocale)
    }

    val detailLines = remember(item, liveExtraction) {
        when {
            item.aiDetailLines.isNotEmpty() -> item.aiDetailLines
            liveExtraction.detailLines.isNotEmpty() -> liveExtraction.detailLines
            !item.aiSummary.isNullOrBlank() -> item.aiSummary.split(" · ").map { it.trim() }.filter { it.isNotBlank() }
            else -> emptyList()
        }
    }

    val copyableLabel = remember(item.aiCopyableLabel, liveExtraction.copyableLabel) {
        item.aiCopyableLabel?.takeIf { it.isNotBlank() } ?: liveExtraction.copyableLabel
    }
    val copyableValue = remember(item.aiCopyableValue, liveExtraction.copyableValue) {
        item.aiCopyableValue?.takeIf { it.isNotBlank() } ?: liveExtraction.copyableValue
    }

    // User's own note text — shown strictly ONCE (never duplicated with dotMatrixHeadline)
    val userNote = remember(item.content, item.title, dotMatrixHeadline) {
        val bodyNote = item.userNoteText.trim()
        when {
            bodyNote.isNotBlank() && !bodyNote.equals(dotMatrixHeadline, ignoreCase = true) -> bodyNote
            item.title.isNotBlank() && !item.title.trim().equals(dotMatrixHeadline, ignoreCase = true) -> item.title.trim()
            else -> ""
        }
    }
    val showUserNotePill = userNote.isNotBlank()

    val resolvedTaskTitle = remember(item, liveExtraction) {
        item.aiTaskTitle?.takeIf { it.isNotBlank() }
            ?: liveExtraction.aiTaskTitle.takeIf { it.isNotBlank() && (item.isTaskNote || liveExtraction.shouldAutoCreateTaskAndCalendar) }
            ?: item.title.ifBlank { "Task" }
    }
    val showLinkedTask = item.isTaskNote
    val (taskDateLabel, taskUrgent) = remember(item.dueDateMillis) {
        formatEssentialTaskDate(item.dueDateMillis, Locale.ENGLISH)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("essential_note_detail_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            // Top Minimal Floating Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onBack,
                    modifier = Modifier.testTag("note_detail_back_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onOpenEditor,
                        modifier = Modifier.testTag("note_detail_edit_button"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Edit",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Box {
                        Surface(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("note_detail_more_button"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(44.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreHoriz,
                                    contentDescription = "More options",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (item.isTaskNote) "Convert to note" else "Convert to task") },
                                leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    showOverflowMenu = false
                                    if (item.isTaskNote) onConvertToNote() else onConvertToTask()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (item.isPinned) "Unpin" else "Pin") },
                                leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                onClick = { showOverflowMenu = false; onTogglePin() }
                            )
                            if (imageFile != null) {
                                if (hasLocalVlm) {
                                    DropdownMenuItem(
                                        text = { Text("Re-analyze with Vision AI") },
                                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)) },
                                        onClick = { showOverflowMenu = false; onReanalyzeWithVlm() }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Crop / annotate image") },
                                    leadingIcon = { Icon(Icons.Filled.Crop, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    onClick = { showOverflowMenu = false; onOpenScreenshotAnnotator(imageFile) }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Export to calendar") },
                                leadingIcon = { Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                onClick = { showOverflowMenu = false; onExportCalendar() }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = DangerCrimson) },
                                leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = DangerCrimson, modifier = Modifier.size(16.dp)) },
                                onClick = { showOverflowMenu = false; onDelete() }
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Captured Screenshot Preview (top hero visual)
                if (bitmap != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_detail_screenshot"),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Captured screenshot",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 180.dp, max = 380.dp)
                            )
                            Surface(
                                onClick = { onOpenScreenshotAnnotator(imageFile) },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(12.dp),
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.72f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(38.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Crop,
                                        contentDescription = "Edit image",
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Technical Uppercase AI Summary Headline (full Turkish Latin-Extended glyph support)
                Text(
                    text = dotMatrixHeadline,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = DotDisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        lineHeight = 27.sp,
                        letterSpacing = 1.4.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .testTag("note_detail_ai_headline")
                )

                // 3. User's Own Note Pill (e.g. "Kart öde") + Audio Pill if recorded
                if (showUserNotePill) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_detail_user_pill"),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 7.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = userNote,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (!item.audioFileName.isNullOrBlank()) {
                    val isPlaying = playbackState.isPlaying && playbackState.playingFileName == item.audioFileName
                    Surface(
                        onClick = { onToggleAudioPlayback(item.audioFileName) },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play voice note",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isPlaying) "Playing · ${item.audioDurationSec}s" else "Voice note · ${item.audioDurationSec}s",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // 4. Structured Card / Document / Statement Details Card (Bullet-by-Bullet)
                if (detailLines.isNotEmpty()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_detail_structured_card"),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = sectionTitle,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    letterSpacing = 1.8.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                detailLines.forEach { rawLine ->
                                    val colonIdx = rawLine.indexOf(':')
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (colonIdx in 2..24) {
                                            val label = rawLine.substring(0, colonIdx + 1)
                                            val value = rawLine.substring(colonIdx + 1).trim()
                                            Text(
                                                text = buildAnnotatedString {
                                                    withStyle(
                                                        SpanStyle(
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            fontWeight = FontWeight.Normal
                                                        )
                                                    ) {
                                                        append("$label ")
                                                    }
                                                    withStyle(
                                                        SpanStyle(
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    ) {
                                                        append(value)
                                                    }
                                                },
                                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else {
                                            Text(
                                                text = rawLine,
                                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. Copyable Key-Value Card (Card No, IBAN, Serial No, PNR, Tracking, Website — 1-tap copy)
                if (!copyableLabel.isNullOrBlank() && !copyableValue.isNullOrBlank()) {
                    Surface(
                        onClick = {
                            clipboard.setText(AnnotatedString(copyableValue))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            copiedKeyRecently = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_detail_copyable_card"),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (copiedKeyRecently) {
                                PhosphorGreen.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = copyableLabel.uppercase(trLocale),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        letterSpacing = 1.8.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (copiedKeyRecently) {
                                        PhosphorGreen.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.background
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (copiedKeyRecently) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                            contentDescription = if (copiedKeyRecently) "Copied" else "Copy",
                                            tint = if (copiedKeyRecently) PhosphorGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (copiedKeyRecently) "Copied" else "Copy",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (copiedKeyRecently) PhosphorGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Text(
                                text = copyableValue,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FiraCodeFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 17.sp,
                                    letterSpacing = 0.8.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // 5b. Subtle Remote Vision AI Hint on image notes when no remote Vision AI is configured
                if (bitmap != null && !hasLocalVlm) {
                    Surface(
                        onClick = onOpenAiSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_detail_vlm_hint"),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "For deeper image analysis, connect Remote Vision AI in Settings",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Open settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // 5c. Collections Section (existing koleksiyon:* chips + "+ Koleksiyona ekle" sheet)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_detail_collections_card"),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "COLLECTIONS",
                            style = MaterialTheme.typography.labelMedium.copy(
                                letterSpacing = 1.8.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemCollections.forEach { colName ->
                                Surface(
                                    onClick = { showCollectionsSheet = true },
                                    modifier = Modifier.testTag("note_detail_collection_chip_$colName"),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = colName,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = { showCollectionsSheet = true },
                                modifier = Modifier.testTag("note_detail_add_collection_btn"),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Add to collection",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. Linked Tasks Card (ONLY shown if this item is genuinely a Task; quiet pill for plain reference Notes)
                if (showLinkedTask) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_detail_tasks_card"),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "TASKS",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        letterSpacing = 1.8.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    onClick = onConvertToNote,
                                    modifier = Modifier.testTag("note_detail_convert_to_note_btn"),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.background
                                ) {
                                    Text(
                                        text = "Convert to note",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenTaskDetail() }
                                    .padding(vertical = 4.dp)
                                    .testTag("note_detail_linked_task_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                EssentialSquareCheckbox(
                                    checked = item.isCompleted,
                                    onToggle = onToggleTaskComplete,
                                    accentColor = if (item.isCompleted) PhosphorGreen else MaterialTheme.colorScheme.onSurface
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = resolvedTaskTitle,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = FontWeight.Medium,
                                            textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                        ),
                                        color = if (item.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (taskDateLabel.isNotBlank()) {
                                        Text(
                                            text = taskDateLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (taskUrgent && !item.isCompleted) DangerCrimson else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Open task details",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Surface(
                            onClick = onConvertToTask,
                            modifier = Modifier.testTag("note_detail_add_task_btn"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Add as task",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }

    if (showCollectionsSheet) {
        val draftSelection = remember(showCollectionsSheet, itemCollections) {
            mutableStateOf(itemCollections.toSet())
        }
        val knownCollections = remember(allAvailableCollections, itemCollections, draftSelection.value) {
            (allAvailableCollections + itemCollections + draftSelection.value)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase(trLocale) }
                .sortedBy { it.lowercase(trLocale) }
        }

        ModalBottomSheet(
            onDismissRequest = { showCollectionsSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Collections",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newCollectionDraft,
                        onValueChange = { newCollectionDraft = it },
                        placeholder = { Text("New collection name") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("collection_new_input")
                    )
                    Button(
                        onClick = {
                            val clean = newCollectionDraft.trim().replaceFirst(Regex("^koleksiyon:", RegexOption.IGNORE_CASE), "").trim()
                            if (clean.isNotBlank()) {
                                val existingMatch = draftSelection.value.firstOrNull { it.equals(clean, ignoreCase = true) }
                                if (existingMatch == null) {
                                    draftSelection.value = draftSelection.value + clean
                                }
                                newCollectionDraft = ""
                            }
                        },
                        enabled = newCollectionDraft.isNotBlank(),
                        modifier = Modifier.testTag("collection_add_new_btn")
                    ) {
                        Text("Add")
                    }
                }

                if (knownCollections.isEmpty()) {
                    Text(
                        text = "No collections yet. Create one above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        knownCollections.forEach { name ->
                            val isSelected = draftSelection.value.any { it.equals(name, ignoreCase = true) }
                            Surface(
                                onClick = {
                                    draftSelection.value = if (isSelected) {
                                        draftSelection.value.filterNot { it.equals(name, ignoreCase = true) }.toSet()
                                    } else {
                                        draftSelection.value + name
                                    }
                                },
                                shape = CircleShape,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background,
                                border = if (isSelected) null else BorderStroke(
                                    0.75.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .padding(horizontal = 13.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Filled.Check else Icons.Filled.Folder,
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showCollectionsSheet = false }) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onUpdateCollections(draftSelection.value.toList())
                            showCollectionsSheet = false
                        },
                        modifier = Modifier.testTag("collection_save_btn")
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }
}

/**
 * Essential Space-style Task Detail Screen:
 * 1. Clean Task Card (square checkbox + action-oriented task title)
 * 2. DETAILS Card (Date + Time + Repeat status — all directly editable)
 * 3. Floating bottom mini action bar (Bilgi / Sil / Düzenle)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EssentialTaskDetailScreen(
    item: VaultItem,
    onBack: () -> Unit,
    onOpenNoteDetail: () -> Unit,
    onOpenEditor: () -> Unit,
    onToggleTaskComplete: () -> Unit,
    onConvertToNote: () -> Unit = {},
    onUpdateTaskSchedule: (dueMillis: Long?, repeatRule: String?) -> Unit,
    onExportCalendar: () -> Unit,
    onDelete: () -> Unit,
    onSave: (VaultItem) -> Unit = {}
) {
    val context = LocalContext.current
    val trLocale = remember { Locale.ENGLISH }
    val fullDateFmt = remember { SimpleDateFormat("dd MMMM yyyy", trLocale) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", trLocale) }
    val createdFmt = remember { SimpleDateFormat("dd MMM yyyy · HH:mm", trLocale) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showRepeatSheet by remember { mutableStateOf(false) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }

    var locationDraftName by remember { mutableStateOf("") }
    var locationDraftLat by remember { mutableStateOf<Double?>(null) }
    var locationDraftLng by remember { mutableStateOf<Double?>(null) }
    var locationDraftRadius by remember { mutableStateOf(LocationReminderManager.DEFAULT_RADIUS_METERS) }
    var locationStatusHint by remember { mutableStateOf<String?>(null) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            val coords = LocationReminderManager.getLastKnownLocation(context)
            if (coords != null) {
                locationDraftLat = coords.first
                locationDraftLng = coords.second
                locationStatusHint = String.format(
                    Locale.US,
                    "Current location set (%.4f, %.4f)",
                    coords.first,
                    coords.second
                )
            } else {
                locationStatusHint = "No recent GPS fix yet. You can still save the place name."
            }
        } else {
            locationStatusHint = "Location permission denied. You can still save the place name."
        }
    }

    BackHandler { onBack() }

    val dueMillis = item.dueDateMillis
    val todayStart = remember { startOfDayMillis(System.currentTimeMillis()) }
    val tomorrowStart = remember(todayStart) { todayStart + 24L * 60L * 60L * 1000L }
    val isUrgent = dueMillis != null && dueMillis < tomorrowStart && !item.isCompleted

    val dateText = dueMillis?.let { fullDateFmt.format(Date(it)) } ?: "Add date"
    val timeText = dueMillis?.let { timeFmt.format(Date(it)) } ?: "Add time"
    val repeatText = when (val raw = item.repeatRule?.trim()) {
        null, "", "Tekrarlanmaz" -> "Never"
        "Her Gün" -> "Daily"
        "Her Hafta" -> "Weekly"
        "Her Ay" -> "Monthly"
        "Her Yıl" -> "Yearly"
        else -> raw
    }
    val locationText = item.locationName?.takeIf { it.isNotBlank() }
        ?: if (item.locationLat != null && item.locationLng != null) "Pinned place" else "Add place"

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = dueMillis ?: System.currentTimeMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { picked ->
                            val existingCal = Calendar.getInstance().apply {
                                timeInMillis = dueMillis ?: System.currentTimeMillis()
                            }
                            val pickedCal = Calendar.getInstance().apply { timeInMillis = picked }
                            val merged = Calendar.getInstance().apply {
                                set(Calendar.YEAR, pickedCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, pickedCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, pickedCal.get(Calendar.DAY_OF_MONTH))
                                set(Calendar.HOUR_OF_DAY, if (dueMillis != null) existingCal.get(Calendar.HOUR_OF_DAY) else 9)
                                set(Calendar.MINUTE, if (dueMillis != null) existingCal.get(Calendar.MINUTE) else 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            onUpdateTaskSchedule(merged, item.repeatRule)
                        }
                        showDatePicker = false
                    }
                ) { Text("Done") }
            },
            dismissButton = {
                Row {
                    if (dueMillis != null) {
                        TextButton(onClick = {
                            onUpdateTaskSchedule(null, item.repeatRule)
                            showDatePicker = false
                        }) { Text("Clear") }
                    }
                    TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val baseCal = Calendar.getInstance().apply {
            timeInMillis = dueMillis ?: System.currentTimeMillis()
        }
        val timePickerState = rememberTimePickerState(
            initialHour = if (dueMillis != null) baseCal.get(Calendar.HOUR_OF_DAY) else 9,
            initialMinute = if (dueMillis != null) baseCal.get(Calendar.MINUTE) else 0,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Pick time", style = MaterialTheme.typography.titleMedium) },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val updated = Calendar.getInstance().apply {
                            timeInMillis = dueMillis ?: System.currentTimeMillis()
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                        onUpdateTaskSchedule(updated, item.repeatRule)
                        showTimePicker = false
                    }
                ) { Text("Done") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }

    if (showRepeatSheet) {
        ModalBottomSheet(
            onDismissRequest = { showRepeatSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "REPEAT",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                RepeatOptions.forEach { opt ->
                    val active = repeatText == opt
                    Surface(
                        onClick = {
                            onUpdateTaskSchedule(dueMillis, if (opt == "Never") null else opt)
                            showRepeatSheet = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = opt,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            if (active) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showLocationSheet) {
        val hasSavedOrDraftLocation = !item.locationName.isNullOrBlank() ||
            item.locationLat != null ||
            locationDraftName.isNotBlank() ||
            locationDraftLat != null
        val canSaveLocation = locationDraftName.isNotBlank() ||
            (locationDraftLat != null && locationDraftLng != null)

        ModalBottomSheet(
            onDismissRequest = { showLocationSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "LOCATION REMINDER",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = locationDraftName,
                    onValueChange = { locationDraftName = it },
                    label = { Text("Place name") },
                    placeholder = { Text("Market, Home, Office") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("location_name_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickPlaceSuggestions.forEach { suggestion ->
                        val selected = locationDraftName.trim().equals(suggestion, ignoreCase = true)
                        Surface(
                            onClick = { locationDraftName = suggestion },
                            shape = CircleShape,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.background
                            },
                            border = BorderStroke(
                                0.75.dp,
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                }
                            )
                        ) {
                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Surface(
                    onClick = {
                        if (LocationReminderManager.hasLocationPermission(context)) {
                            val coords = LocationReminderManager.getLastKnownLocation(context)
                            if (coords != null) {
                                locationDraftLat = coords.first
                                locationDraftLng = coords.second
                                locationStatusHint = String.format(
                                    Locale.US,
                                    "Current location set (%.4f, %.4f)",
                                    coords.first,
                                    coords.second
                                )
                            } else {
                                locationStatusHint = "No recent GPS fix yet. You can still save the place name."
                            }
                        } else {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("location_use_current_btn"),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(
                        0.75.dp,
                        if (locationDraftLat != null && locationDraftLng != null) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MyLocation,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Use current location",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val subtitle = locationStatusHint ?: if (locationDraftLat != null && locationDraftLng != null) {
                                String.format(Locale.US, "%.4f, %.4f", locationDraftLat, locationDraftLng)
                            } else {
                                "Triggers a local alert when you arrive"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (locationDraftLat != null && locationDraftLng != null) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Location pinned",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "RADIUS",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LocationRadiusOptions.forEach { radiusMeters ->
                            val selected = kotlin.math.abs(locationDraftRadius - radiusMeters) < 1f
                            Surface(
                                onClick = { locationDraftRadius = radiusMeters },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("location_radius_${radiusMeters.toInt()}"),
                                shape = CircleShape,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.background
                                },
                                border = if (selected) null else BorderStroke(
                                    0.75.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${radiusMeters.toInt()}m",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasSavedOrDraftLocation) {
                        TextButton(
                            onClick = {
                                LocationReminderManager.cancelProximityReminder(context, item.id)
                                val cleared = item.copy(
                                    locationName = null,
                                    locationLat = null,
                                    locationLng = null,
                                    locationRadiusMeters = LocationReminderManager.DEFAULT_RADIUS_METERS,
                                    updatedAt = System.currentTimeMillis()
                                )
                                onSave(cleared)
                                showLocationSheet = false
                            },
                            modifier = Modifier.testTag("location_clear_btn")
                        ) {
                            Text("Clear", color = DangerCrimson)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showLocationSheet = false }) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                val resolvedName = locationDraftName.trim().takeIf { it.isNotBlank() }
                                    ?: if (locationDraftLat != null && locationDraftLng != null) "Pinned place" else null
                                val updated = item.copy(
                                    locationName = resolvedName,
                                    locationLat = if (resolvedName != null) locationDraftLat else null,
                                    locationLng = if (resolvedName != null) locationDraftLng else null,
                                    locationRadiusMeters = locationDraftRadius,
                                    updatedAt = System.currentTimeMillis()
                                )
                                if (updated.locationLat != null && updated.locationLng != null) {
                                    LocationReminderManager.registerProximityReminder(context, updated)
                                } else {
                                    LocationReminderManager.cancelProximityReminder(context, item.id)
                                }
                                onSave(updated)
                                showLocationSheet = false
                            },
                            enabled = canSaveLocation,
                            modifier = Modifier.testTag("location_save_btn")
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
    }

    if (showInfoSheet) {
        ModalBottomSheet(
            onDismissRequest = { showInfoSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "TASK INFO",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.8.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!item.aiHeadline.isNullOrBlank()) {
                    Text(
                        text = item.aiHeadline,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = DotDisplayFontFamily,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (item.aiDetailLines.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        item.aiDetailLines.forEach { line ->
                            Text(
                                text = "• $line",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                if (!item.sourceAppName.isNullOrBlank()) {
                    InfoMetaRow("Source app", item.sourceAppName)
                }
                InfoMetaRow("Created", createdFmt.format(Date(item.createdAt)))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = PhosphorGreen,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "AES-256-GCM end-to-end encrypted",
                        style = MaterialTheme.typography.labelMedium,
                        color = PhosphorGreen
                    )
                }
                Surface(
                    onClick = {
                        showInfoSheet = false
                        onExportCalendar()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.background
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Export to device calendar",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("essential_task_detail_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            // Top Minimal Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onBack,
                    modifier = Modifier.testTag("task_detail_back_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Text(
                    text = "TASK",
                    style = MaterialTheme.typography.labelMedium.copy(
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    onClick = onConvertToNote,
                    modifier = Modifier.testTag("task_detail_convert_to_note_btn"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SwapHoriz,
                            contentDescription = "Convert to note",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Convert to note",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Clean Primary Task Card (Title + Square Checkbox)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_detail_header_card"),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EssentialSquareCheckbox(
                            checked = item.isCompleted,
                            onToggle = onToggleTaskComplete,
                            accentColor = if (item.isCompleted) PhosphorGreen else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = item.displayTaskTitle,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 19.sp,
                                lineHeight = 26.sp,
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = if (item.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 8.dp, end = 6.dp)
                        )
                    }
                }

                // 2. DETAILS Card (Date + Time + Repeat status)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_detail_details_card"),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp)
                    ) {
                        Text(
                            text = "DETAILS",
                            style = MaterialTheme.typography.labelMedium.copy(
                                letterSpacing = 1.8.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )

                        TaskDetailMetaRow(
                            icon = Icons.Filled.CalendarMonth,
                            label = "Date",
                            value = dateText,
                            valueColor = if (isUrgent) DangerCrimson else MaterialTheme.colorScheme.onSurface,
                            testTag = "task_detail_date_row",
                            onClick = { showDatePicker = true }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
                        TaskDetailMetaRow(
                            icon = Icons.Filled.Schedule,
                            label = "Time",
                            value = timeText,
                            valueColor = if (isUrgent) DangerCrimson else MaterialTheme.colorScheme.onSurface,
                            testTag = "task_detail_time_row",
                            onClick = { showTimePicker = true }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
                        TaskDetailMetaRow(
                            icon = Icons.Filled.Repeat,
                            label = "Repeat",
                            value = repeatText,
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            testTag = "task_detail_repeat_row",
                            onClick = { showRepeatSheet = true }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
                        TaskDetailMetaRow(
                            icon = Icons.Filled.LocationOn,
                            label = "Location",
                            value = locationText,
                            valueColor = if (!item.locationName.isNullOrBlank() || item.locationLat != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            testTag = "task_detail_location_row",
                            onClick = {
                                locationDraftName = item.locationName.orEmpty()
                                locationDraftLat = item.locationLat
                                locationDraftLng = item.locationLng
                                locationDraftRadius = item.locationRadiusMeters.takeIf { it.isFinite() && it > 0f }
                                    ?: LocationReminderManager.DEFAULT_RADIUS_METERS
                                locationStatusHint = null
                                showLocationSheet = true
                            }
                        )
                    }
                }

                // 3. Subtle Parent Note / Screenshot Link Row (if capture has visual/note context)
                if (item.hasImageAttachment || item.aiDetailLines.isNotEmpty() || item.userNoteText.isNotBlank()) {
                    Surface(
                        onClick = onOpenNoteDetail,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("task_detail_open_parent_note"),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 18.dp, vertical = 15.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "LINKED NOTE & DETAILS",
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = item.displayHeadline,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Open note details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(96.dp))
            }
        }

        // Floating Mini Action Bar at bottom: [ Bilgi ]  [ Sil ]  [ Düzenle ]
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp)
                .testTag("task_detail_floating_action_bar"),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            shadowElevation = 10.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FloatingMiniActionPill(
                    icon = Icons.Outlined.Info,
                    label = "Info",
                    tint = MaterialTheme.colorScheme.onSurface,
                    testTag = "task_action_info",
                    onClick = { showInfoSheet = true }
                )
                FloatingMiniActionPill(
                    icon = Icons.Outlined.Delete,
                    label = "Delete",
                    tint = DangerCrimson,
                    testTag = "task_action_delete",
                    onClick = onDelete
                )
                FloatingMiniActionPill(
                    icon = Icons.Outlined.Edit,
                    label = "Edit",
                    tint = MaterialTheme.colorScheme.onSurface,
                    testTag = "task_action_edit",
                    onClick = onOpenEditor
                )
            }
        }
    }
}

@Composable
private fun TaskDetailMetaRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    valueColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .padding(vertical = 13.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = valueColor
        )
    }
}

@Composable
private fun FloatingMiniActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
        shape = CircleShape,
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = tint
            )
        }
    }
}

@Composable
private fun InfoMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
