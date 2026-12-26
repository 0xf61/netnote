package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.calendar.CalendarSyncReport
import com.example.calendar.LocalCalendarSyncManager
import com.example.model.VaultItem
import com.example.model.VaultItemType
import com.example.ui.components.NothingCard
import com.example.ui.startOfDayMillis
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.PhosphorGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    allItems: List<VaultItem>,
    selectedDayMillis: Long,
    onSelectDay: (Long) -> Unit,
    onItemClick: (VaultItem) -> Unit,
    onToggleTaskComplete: (VaultItem) -> Unit,
    onDeleteItem: (VaultItem) -> Unit,
    onAddTaskForDay: (Long) -> Unit,
    onAddNoteForDay: (Long) -> Unit,
    onExportToSystemCalendar: (VaultItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val trLocale = Locale.ENGLISH
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val todayStart = remember { startOfDayMillis(System.currentTimeMillis()) }

    val initialCal = remember(selectedDayMillis) {
        Calendar.getInstance().apply { timeInMillis = selectedDayMillis }
    }
    var visibleYear by remember { mutableIntStateOf(initialCal.get(Calendar.YEAR)) }
    var visibleMonth by remember { mutableIntStateOf(initialCal.get(Calendar.MONTH)) }

    var hasCalPerm by remember { mutableStateOf(LocalCalendarSyncManager.hasCalendarPermission(context)) }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var syncTick by remember { mutableIntStateOf(0) }
    var syncReport by remember { mutableStateOf(CalendarSyncReport()) }
    val deviceMonthEvents = syncReport.events

    val calPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.READ_CALENDAR] == true ||
            LocalCalendarSyncManager.hasCalendarPermission(context)
        hasCalPerm = granted
        if (granted) {
            permissionDeniedOnce = false
            syncTick++
        } else {
            permissionDeniedOnce = true
        }
    }

    LaunchedEffect(hasCalPerm, visibleYear, visibleMonth, syncTick) {
        if (!hasCalPerm) {
            syncReport = CalendarSyncReport()
            return@LaunchedEffect
        }
        val startCal = Calendar.getInstance().apply {
            set(visibleYear, visibleMonth, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = (startCal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
        syncReport = withContext(Dispatchers.IO) {
            LocalCalendarSyncManager.syncRangeReport(context, startCal.timeInMillis, endCal.timeInMillis)
        }
    }

    val dayMarkers = remember(allItems, deviceMonthEvents) {
        val map = mutableMapOf<Long, Triple<Boolean, Boolean, Boolean>>()
        allItems.forEach { item ->
            val dayKey = startOfDayMillis(item.dueDateMillis ?: item.createdAt)
            val prev = map[dayKey] ?: Triple(false, false, false)
            val isTask = item.isTaskNote
            map[dayKey] = Triple(prev.first || isTask, prev.second || !isTask, prev.third)
        }
        deviceMonthEvents.forEach { ev ->
            val dayKey = startOfDayMillis(ev.startMillis)
            val prev = map[dayKey] ?: Triple(false, false, false)
            map[dayKey] = Triple(prev.first, prev.second, true)
        }
        map
    }

    val selectedDayDeviceEvents = remember(deviceMonthEvents, selectedDayMillis) {
        deviceMonthEvents.filter { startOfDayMillis(it.startMillis) == selectedDayMillis }
    }

    val selectedDayItems = remember(allItems, selectedDayMillis) {
        allItems.filter { startOfDayMillis(it.dueDateMillis ?: it.createdAt) == selectedDayMillis }
            .sortedWith(
                compareBy<VaultItem> { it.isCompleted }
                    .thenByDescending { it.isTaskNote }
                    .thenBy { it.dueDateMillis ?: it.createdAt }
            )
    }

    val monthHeaderFmt = remember { SimpleDateFormat("MMMM yyyy", trLocale) }
    val dayTitleFmt = remember { SimpleDateFormat("d MMMM", trLocale) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", trLocale) }

    val displayMonthCal = Calendar.getInstance().apply {
        set(Calendar.YEAR, visibleYear)
        set(Calendar.MONTH, visibleMonth)
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val daysInMonth = displayMonthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDayOffset = (displayMonthCal.get(Calendar.DAY_OF_WEEK) + 5) % 7

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Minimal Top Control Strip (no raw email address!)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = {
                        if (hasCalPerm) {
                            syncTick++
                        } else if (permissionDeniedOnce) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                )
                            }
                        } else {
                            calPermLauncher.launch(
                                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                            )
                        }
                    },
                    modifier = Modifier.testTag("calendar_sync_device"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (hasCalPerm) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(PhosphorGreen)
                            )
                        } else {
                            Icon(
                                Icons.Filled.Sync,
                                contentDescription = "Connect calendar",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = when {
                                hasCalPerm -> "Google"
                                permissionDeniedOnce -> "Permission"
                                else -> "Connect Google"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = {
                            val nowCal = Calendar.getInstance()
                            visibleYear = nowCal.get(Calendar.YEAR)
                            visibleMonth = nowCal.get(Calendar.MONTH)
                            onSelectDay(todayStart)
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }

                    Surface(
                        onClick = {
                            runCatching {
                                context.startActivity(LocalCalendarSyncManager.buildOpenGoogleCalendarIntent(selectedDayMillis))
                            }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(38.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInNew,
                                contentDescription = "Open in calendar",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Calm Monthly Calendar Card
        item {
            var monthSwipeX by remember { mutableFloatStateOf(0f) }
            NothingCard(
                modifier = Modifier.pointerInput(visibleYear, visibleMonth) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (monthSwipeX < -60f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (visibleMonth == 11) {
                                    visibleMonth = 0; visibleYear += 1
                                } else visibleMonth += 1
                            } else if (monthSwipeX > 60f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (visibleMonth == 0) {
                                    visibleMonth = 11; visibleYear -= 1
                                } else visibleMonth -= 1
                            }
                            monthSwipeX = 0f
                        },
                        onHorizontalDrag = { _, d -> monthSwipeX += d }
                    )
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (visibleMonth == 0) {
                                visibleMonth = 11; visibleYear -= 1
                            } else visibleMonth -= 1
                        },
                        modifier = Modifier.testTag("calendar_prev_month")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
                    }

                    Text(
                        text = monthHeaderFmt.format(displayMonthCal.time).replaceFirstChar { it.uppercase(trLocale) },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    IconButton(
                        onClick = {
                            if (visibleMonth == 11) {
                                visibleMonth = 0; visibleYear += 1
                            } else visibleMonth += 1
                        },
                        modifier = Modifier.testTag("calendar_next_month")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                val weekLabels = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
                Row(modifier = Modifier.fillMaxWidth()) {
                    weekLabels.forEach { d ->
                        Text(
                            text = d,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                val totalCells = ((firstDayOffset + daysInMonth + 6) / 7) * 7
                val rows = totalCells / 7
                for (r in 0 until rows) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    ) {
                        for (c in 0 until 7) {
                            val dayNum = r * 7 + c - firstDayOffset + 1
                            if (dayNum in 1..daysInMonth) {
                                val cellCal = Calendar.getInstance().apply {
                                    set(visibleYear, visibleMonth, dayNum, 0, 0, 0)
                                    set(Calendar.MILLISECOND, 0)
                                }
                                val cellMillis = cellCal.timeInMillis
                                val isSelected = cellMillis == selectedDayMillis
                                val isToday = cellMillis == todayStart
                                val markers = dayMarkers[cellMillis]

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .padding(2.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                isToday -> MaterialTheme.colorScheme.surfaceVariant
                                                else -> Color.Transparent
                                            }
                                        )
                                        .clickable { onSelectDay(cellMillis) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = dayNum.toString(),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            color = when {
                                                isSelected -> MaterialTheme.colorScheme.onPrimary
                                                isToday -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                        if (markers != null) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                modifier = Modifier.padding(top = 2.dp)
                                            ) {
                                                if (markers.first) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(4.dp)
                                                            .clip(CircleShape)
                                                            .background(if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary)
                                                    )
                                                }
                                                if (markers.third) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(4.dp)
                                                            .clip(CircleShape)
                                                            .background(if (isSelected) MaterialTheme.colorScheme.onPrimary else PhosphorGreen)
                                                    )
                                                }
                                                if (markers.second && !markers.first && !markers.third) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(4.dp)
                                                            .clip(CircleShape)
                                                            .background(if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                            }
                        }
                    }
                }
            }
        }

        // Day Header + Quick Add Pills
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dayTitleFmt.format(Date(selectedDayMillis)),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { onAddTaskForDay(selectedDayMillis + 10 * 3600_000L) },
                        modifier = Modifier.testTag("calendar_add_task"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(15.dp))
                            Text("Task", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    Surface(
                        onClick = { onAddNoteForDay(selectedDayMillis + 10 * 3600_000L) },
                        modifier = Modifier.testTag("calendar_add_note"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text("Note", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Device / Google Calendar Events (clean, minimal, no email!)
        if (selectedDayDeviceEvents.isNotEmpty()) {
            items(selectedDayDeviceEvents, key = { "dev_${it.eventId}_${it.startMillis}" }) { ev ->
                NothingCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(ev.calendarColor))
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = ev.title,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (ev.allDay) "All day" else "${timeFmt.format(Date(ev.startMillis))} – ${timeFmt.format(Date(ev.endMillis))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = PhosphorGreen
                            )
                        }
                    }
                }
            }
        }

        if (selectedDayItems.isEmpty() && selectedDayDeviceEvents.isEmpty()) {
            item {
                Text(
                    text = "No events scheduled",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        } else if (selectedDayItems.isNotEmpty()) {
            items(selectedDayItems, key = { it.id }) { item ->
                val latestItem by rememberUpdatedState(item)
                val latestToggle by rememberUpdatedState(onToggleTaskComplete)
                val latestExport by rememberUpdatedState(onExportToSystemCalendar)
                val latestDelete by rememberUpdatedState(onDeleteItem)

                val agendaSwipeState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        when (value) {
                            SwipeToDismissBoxValue.StartToEnd -> {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (latestItem.isTaskNote) latestToggle(latestItem)
                                else latestExport(latestItem)
                                false
                            }
                            SwipeToDismissBoxValue.EndToStart -> {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestDelete(latestItem)
                                true
                            }
                            SwipeToDismissBoxValue.Settled -> true
                        }
                    }
                )
                SwipeToDismissBox(
                    state = agendaSwipeState,
                    backgroundContent = {
                        val dir = agendaSwipeState.dismissDirection
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    when (dir) {
                                        SwipeToDismissBoxValue.StartToEnd -> PhosphorGreen.copy(alpha = 0.2f)
                                        SwipeToDismissBoxValue.EndToStart -> DangerCrimson.copy(alpha = 0.22f)
                                        else -> Color.Transparent
                                    }
                                )
                                .padding(horizontal = 20.dp),
                            contentAlignment = if (dir == SwipeToDismissBoxValue.EndToStart) Alignment.CenterEnd else Alignment.CenterStart
                        ) {
                            if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = PhosphorGreen)
                            } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = DangerCrimson)
                            }
                        }
                    }
                ) {
                    NothingCard(onClick = { onItemClick(item) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.isTaskNote) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable { onToggleTaskComplete(item) },
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Icon(
                                        imageVector = if (item.isCompleted) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                        contentDescription = "Complete task",
                                        tint = if (item.isCompleted) PhosphorGreen else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Event,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(end = 10.dp)
                                        .size(18.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = timeFmt.format(Date(item.dueDateMillis ?: item.createdAt)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            IconButton(
                                onClick = { onExportToSystemCalendar(item) },
                                modifier = Modifier.testTag("export_cal_${item.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OpenInNew,
                                    contentDescription = "Export to calendar",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
