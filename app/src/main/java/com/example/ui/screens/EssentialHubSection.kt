package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.calendar.CalendarSyncReport
import com.example.calendar.LocalCalendarSyncManager
import com.example.model.VaultItem
import com.example.model.VaultItemType
import com.example.ui.startOfDayMillis
import com.example.ui.theme.PhosphorGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Calm minimal "For you" tab:
 * - Today's Google Calendar preview (no raw email clutter)
 * - Pending #task Notes & Recent Notes with long-press multi-select support
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EssentialHubSection(
    allSpaceItems: List<VaultItem>,
    selectedIds: Set<String> = emptySet(),
    isSelectionMode: Boolean = false,
    onItemClick: (VaultItem) -> Unit,
    onItemLongPress: (VaultItem) -> Unit = {},
    onToggleTaskComplete: (VaultItem) -> Unit,
    onCreateObject: (VaultItemType) -> Unit,
    onOpenFullCalendar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val trLocale = remember { Locale.forLanguageTag("tr") }
    val timeFmt = remember { SimpleDateFormat("HH:mm", trLocale) }
    val dateFmt = remember { SimpleDateFormat("dd MMM", trLocale) }
    val todayLabelFmt = remember { SimpleDateFormat("d MMMM EEEE", trLocale) }
    val todayStart = remember { startOfDayMillis(System.currentTimeMillis()) }
    val todayEnd = remember(todayStart) { todayStart + 24L * 60L * 60L * 1000L }

    var hasCalPerm by remember { mutableStateOf(LocalCalendarSyncManager.hasCalendarPermission(context)) }
    var syncTick by remember { mutableIntStateOf(0) }
    var todayReport by remember { mutableStateOf(CalendarSyncReport()) }

    val calPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasCalPerm = result[Manifest.permission.READ_CALENDAR] == true ||
            LocalCalendarSyncManager.hasCalendarPermission(context)
        if (hasCalPerm) syncTick++
    }

    LaunchedEffect(hasCalPerm, syncTick) {
        if (!hasCalPerm) {
            todayReport = CalendarSyncReport()
            return@LaunchedEffect
        }
        todayReport = withContext(Dispatchers.IO) {
            LocalCalendarSyncManager.syncRangeReport(context, todayStart, todayEnd)
        }
    }

    val pendingTasks = remember(allSpaceItems) {
        allSpaceItems.filter { it.isTaskNote && !it.isCompleted }
            .sortedBy { it.dueDateMillis ?: Long.MAX_VALUE }
            .take(5)
    }

    val recentNotes = remember(allSpaceItems) {
        allSpaceItems.filter { !it.isDeleted }.take(10)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Minimal Today + Calendar Card
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "For you",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = todayLabelFmt.format(Date(todayStart)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        onClick = onOpenFullCalendar,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CalendarMonth,
                                contentDescription = "Takvim",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Takvim",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (hasCalPerm) PhosphorGreen else MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                                Text(
                                    text = "Takvim",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Surface(
                                onClick = {
                                    if (hasCalPerm) syncTick++
                                    else calPermLauncher.launch(
                                        arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                                    )
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.background
                            ) {
                                Row(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Sync,
                                        contentDescription = "Eşitle",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (hasCalPerm) "Yenile" else "Bağla",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        if (!hasCalPerm) {
                            Text(
                                text = "Google Takvim bağlı değil",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (todayReport.events.isEmpty()) {
                            Text(
                                text = "Bugün etkinlik yok",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            todayReport.events.take(5).forEach { ev ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(ev.calendarColor))
                                    )
                                    Text(
                                        text = if (ev.allDay) "Gün" else timeFmt.format(Date(ev.startMillis)),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = PhosphorGreen
                                    )
                                    Text(
                                        text = ev.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Pending #task Notes
        if (pendingTasks.isNotEmpty()) {
            item {
                Text(
                    text = "#task",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(pendingTasks, key = { "hub_task_${it.id}" }) { task ->
                val isSelected = task.id in selectedIds
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .combinedClickable(
                            onClick = { onItemClick(task) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onItemLongPress(task)
                            }
                        ),
                    shape = RoundedCornerShape(18.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                    border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (isSelectionMode) {
                            SelectionIndicatorBadge(selected = isSelected)
                        } else {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(24.dp)
                                    .clickable { onToggleTaskComplete(task) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (task.isCompleted) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                    contentDescription = "Tamamla",
                                    tint = if (task.isCompleted) PhosphorGreen else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title.ifBlank { "Not" },
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subMeta = listOfNotNull(
                                task.dueDateMillis?.let { dateFmt.format(Date(it)) },
                                task.sourceAppName?.takeIf { it.isNotBlank() }?.let { "Kaynak: $it" }
                            ).joinToString(" · ")
                            if (subMeta.isNotBlank()) {
                                Text(
                                    text = subMeta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Recent Notes (unified tag-based rows)
        if (recentNotes.isNotEmpty()) {
            item {
                Text(
                    text = "Son notlar",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(recentNotes, key = { "hub_obj_${it.id}" }) { note ->
                val isSelected = note.id in selectedIds
                val primaryTag = note.tags.firstOrNull()?.let { "#$it" }
                val trailingLabel = listOfNotNull(
                    note.sourceAppName?.takeIf { it.isNotBlank() },
                    primaryTag
                ).joinToString(" · ")

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .combinedClickable(
                            onClick = { onItemClick(note) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onItemLongPress(note)
                            }
                        ),
                    shape = RoundedCornerShape(18.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                    border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isSelectionMode) {
                                SelectionIndicatorBadge(selected = isSelected)
                            } else {
                                Icon(
                                    imageVector = if (note.isTaskNote) {
                                        if (note.isCompleted) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank
                                    } else {
                                        Icons.Outlined.Description
                                    },
                                    contentDescription = null,
                                    tint = if (note.isTaskNote) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = note.title.ifBlank { "Başlıksız Not" },
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (trailingLabel.isNotBlank()) {
                            Text(
                                text = trailingLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionIndicatorBadge(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Seçili",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
