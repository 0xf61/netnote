package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.TaskContext
import com.example.ai.TaskContextClassifier
import com.example.model.VaultItem
import com.example.ai.TaskContext
import com.example.ai.TaskContextClassifier
import com.example.model.VaultItemType
import com.example.ui.startOfDayMillis
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.PhosphorGreen
import java.util.Calendar
import java.util.Locale

/**
 * Minimalist Essential Space-style "For You" screen:
 * - Spacious large summary headline at top: "Bugün X görevin var." (dynamic count)
 * - Single clean matte dark "GÖREVLER" card with top-right ">" arrow to view all tasks
 * - Each row: square checkbox on left, action-oriented task title, date/time below (red if today/overdue)
 * - Zero unnecessary card clutter for a calm, focused overview
 */
private enum class QuickTaskDue { NONE, TODAY, TOMORROW }

private fun quickTaskDueMillis(choice: QuickTaskDue): Long? {
    if (choice == QuickTaskDue.NONE) return null
    val cal = Calendar.getInstance()
    when (choice) {
        QuickTaskDue.TODAY -> {
            cal.set(Calendar.HOUR_OF_DAY, 18)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
        }
        QuickTaskDue.TOMORROW -> {
            cal.add(Calendar.DAY_OF_YEAR, 1)
            cal.set(Calendar.HOUR_OF_DAY, 10)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
        }
        QuickTaskDue.NONE -> return null
    }
    return cal.timeInMillis
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EssentialHubSection(
    allSpaceItems: List<VaultItem>,
    selectedIds: Set<String> = emptySet(),
    isSelectionMode: Boolean = false,
    onTaskClick: (VaultItem) -> Unit,
    onItemLongPress: (VaultItem) -> Unit = {},
    onToggleTaskComplete: (VaultItem) -> Unit,
    onCreateObject: (VaultItemType) -> Unit,
    onOpenAllTasks: () -> Unit,
    onOpenAskNetNot: () -> Unit = {},
    onQuickCreateTask: (title: String, dueDateMillis: Long?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val trLocale = remember { Locale.ENGLISH }
    val todayStart = remember { startOfDayMillis(System.currentTimeMillis()) }
    val tomorrowStart = remember(todayStart) { todayStart + 24L * 60L * 60L * 1000L }
    var quickTaskDraft by remember { mutableStateOf("") }
    var quickDueChoice by remember { mutableStateOf(QuickTaskDue.TODAY) }

    fun submitQuickTask() {
        val cleaned = quickTaskDraft.trim()
        if (cleaned.isEmpty()) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onQuickCreateTask(cleaned, quickTaskDueMillis(quickDueChoice))
        quickTaskDraft = ""
    }

    var selectedContext by remember { mutableStateOf<TaskContext?>(null) }

    val pendingTasks = remember(allSpaceItems, selectedContext, tomorrowStart) {
        val raw = allSpaceItems.filter { it.isTaskNote && !it.isCompleted && !it.isDeleted }
        TaskContextClassifier.sortTasksForContext(
            tasks = raw,
            selectedContext = selectedContext,
            tomorrowStartMillis = tomorrowStart
        )
    }

    val todayOrOverdueCount = remember(pendingTasks, tomorrowStart) {
        pendingTasks.count { task ->
            val due = task.dueDateMillis
            due != null && due < tomorrowStart
        }
    }

    val headlineCount = if (todayOrOverdueCount > 0) todayOrOverdueCount else pendingTasks.size
    val heroTitle = when {
        todayOrOverdueCount > 0 -> "You have $todayOrOverdueCount ${if (todayOrOverdueCount == 1) "task" else "tasks"} today."
        pendingTasks.isNotEmpty() -> "You have 0 tasks today."
        else -> "You have 0 tasks today."
    }
    val heroSubtitle = when {
        todayOrOverdueCount > 0 && pendingTasks.size > todayOrOverdueCount ->
            "${pendingTasks.size - todayOrOverdueCount} more upcoming"
        todayOrOverdueCount == 0 && pendingTasks.isNotEmpty() ->
            "$headlineCount upcoming ${if (headlineCount == 1) "task" else "tasks"}"
        else -> null
    }

    val visibleTasks = remember(pendingTasks) { pendingTasks.take(7) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("for_you_minimal_feed"),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // 1. Large, Airy Essential Space Hero Summary Headline
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = heroTitle,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 32.sp,
                        lineHeight = 39.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag("for_you_hero_headline")
                )
                if (heroSubtitle != null) {
                    Text(
                        text = heroSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Surface(
                    onClick = onOpenAskNetNot,
                    modifier = Modifier.testTag("for_you_ask_netnot_chip"),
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
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Ask Notes · Summary",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // 2. Single Clean Matte Dark "GÖREVLER" Card with ">" Header Action
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("for_you_tasks_card"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TASKS",
                            style = MaterialTheme.typography.labelMedium.copy(
                                letterSpacing = 1.9.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(36.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    onClick = onOpenAllTasks
                                )
                                .testTag("for_you_tasks_view_all"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "View all tasks",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    // Zero-GPS GTD Context Switch (All / Home / Outside / Work)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val options: List<Pair<String, TaskContext?>> = listOf(
                            "All" to null,
                            "Home" to TaskContext.HOME,
                            "Outside" to TaskContext.OUTSIDE,
                            "Work" to TaskContext.WORK
                        )
                        options.forEach { (label, ctx) ->
                            val active = selectedContext == ctx
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedContext = ctx
                                },
                                shape = CircleShape,
                                color = if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.background,
                                modifier = Modifier.testTag("for_you_ctx_${label.lowercase(Locale.ENGLISH)}")
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (active) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    if (visibleTasks.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "No pending tasks",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                onClick = { onCreateObject(VaultItemType.TASK) },
                                modifier = Modifier.testTag("for_you_add_task_empty"),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.background
                            ) {
                                Row(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Add task",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(6.dp))
                        visibleTasks.forEachIndexed { index, task ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                            val isSelected = task.id in selectedIds
                            val (dateLabel, isUrgent) = remember(task.dueDateMillis) {
                                formatEssentialTaskDate(task.dueDateMillis, trLocale)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .combinedClickable(
                                        onClick = { onTaskClick(task) },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onItemLongPress(task)
                                        }
                                    )
                                    .padding(vertical = 8.dp)
                                    .testTag("for_you_task_row_${task.id}"),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isSelectionMode) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 10.dp, start = 10.dp, end = 6.dp)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceVariant
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                } else {
                                    EssentialSquareCheckbox(
                                        checked = task.isCompleted,
                                        onToggle = { onToggleTaskComplete(task) },
                                        accentColor = if (task.isCompleted) PhosphorGreen else MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(top = 8.dp, end = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = task.displayTaskTitle,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = FontWeight.Medium,
                                            lineHeight = 22.sp,
                                            textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                        ),
                                        color = if (task.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val taskContext = remember(task.id, task.title, task.content, task.tags, task.ocrText) {
                                        TaskContextClassifier.classify(task)
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (dateLabel.isNotBlank()) {
                                            Text(
                                                text = dateLabel,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = if (isUrgent && !task.isCompleted) FontWeight.SemiBold else FontWeight.Medium
                                                ),
                                                color = if (isUrgent && !task.isCompleted) DangerCrimson else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = if (taskContext == TaskContext.ANYWHERE) "Any" else taskContext.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = if (selectedContext != null && taskContext == selectedContext) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Inline quick-add task input (always visible even when tasks exist)
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("for_you_quick_add_container"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val canSubmit = quickTaskDraft.isNotBlank()
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.background,
                            border = BorderStroke(
                                width = 0.6.dp,
                                color = if (canSubmit) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    if (quickTaskDraft.isEmpty()) {
                                        Text(
                                            text = "Quick add task...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = quickTaskDraft,
                                        onValueChange = { quickTaskDraft = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { submitQuickTask() }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("for_you_quick_add_input")
                                    )
                                }
                                Surface(
                                    onClick = { submitQuickTask() },
                                    enabled = canSubmit,
                                    shape = CircleShape,
                                    color = if (canSubmit) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    },
                                    modifier = Modifier.testTag("for_you_quick_add_submit")
                                ) {
                                    Box(
                                        modifier = Modifier.size(32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = "Add task",
                                            tint = if (canSubmit) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                            },
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                QuickTaskDue.TODAY to "Today",
                                QuickTaskDue.TOMORROW to "Tomorrow"
                            ).forEach { (choice, label) ->
                                val selected = quickDueChoice == choice
                                Surface(
                                    onClick = {
                                        quickDueChoice = if (selected) QuickTaskDue.NONE else choice
                                    },
                                    shape = CircleShape,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.background
                                    },
                                    border = if (selected) {
                                        BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                                    } else {
                                        BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                                    },
                                    modifier = Modifier.testTag("for_you_quick_due_${label.lowercase()}")
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
