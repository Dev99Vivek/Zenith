package com.example.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.database.TaskEntity
import com.example.database.TaskPriority
import com.example.ui.TaskSortMode
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.ZenithEmptyState
import com.example.ui.theme.LocalZenithColors
import com.example.ui.theme.MonoFontFamily
import com.example.utilities.TimeFormatters
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TasksScreen(
    tasks: List<TaskEntity>,
    onCreateTask: () -> Unit,
    onEditTask: (TaskEntity) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onToggleComplete: (TaskEntity) -> Unit,
    onUpdateProgress: (TaskEntity, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedPriorityFilter by remember { mutableStateOf<TaskPriority?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var sortMode by remember { mutableStateOf(TaskSortMode.PRIORITY) }

    val categories = remember(tasks) {
        tasks.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
    }

    val filtered = remember(tasks, searchQuery, selectedPriorityFilter, selectedCategory, sortMode) {
        val q = searchQuery.trim().lowercase()
        tasks.filter { t ->
            val matchesQuery = q.isEmpty() ||
                t.title.lowercase().contains(q) ||
                t.description.lowercase().contains(q) ||
                t.category.lowercase().contains(q) ||
                t.subject.lowercase().contains(q)
            val matchesPriority = selectedPriorityFilter == null || t.priorityLevel == selectedPriorityFilter!!.level
            val matchesCategory = selectedCategory == null || t.category == selectedCategory
            matchesQuery && matchesPriority && matchesCategory
        }.sortedWith(
            when (sortMode) {
                TaskSortMode.PRIORITY -> compareByDescending<TaskEntity> { it.priorityLevel }
                    .thenBy { it.dueDateEpochMs ?: Long.MAX_VALUE }
                TaskSortMode.DUE_DATE -> compareBy<TaskEntity> { it.dueDateEpochMs ?: Long.MAX_VALUE }
                    .thenByDescending { it.priorityLevel }
            }
        )
    }

    val pendingTasks = remember(filtered) { filtered.filter { !it.isCompleted } }
    val completedTasks = remember(filtered) { filtered.filter { it.isCompleted } }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SectionHeader(
                    title = "Tasks",
                    subtitle = "${pendingTasks.size} pending • ${completedTasks.size} completed",
                    trailing = {
                        Button(
                            onClick = onCreateTask,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("tasks_add_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New")
                        }
                    }
                )
            }

            // Search & Filter Controls
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search tasks, subjects, categories...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tasks_search_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = sortMode == TaskSortMode.PRIORITY,
                            onClick = { sortMode = TaskSortMode.PRIORITY },
                            label = { Text("Sort: Priority") },
                            modifier = Modifier.testTag("tasks_sort_priority")
                        )
                        FilterChip(
                            selected = sortMode == TaskSortMode.DUE_DATE,
                            onClick = { sortMode = TaskSortMode.DUE_DATE },
                            label = { Text("Sort: Due Date") },
                            modifier = Modifier.testTag("tasks_sort_due_date")
                        )
                        TaskPriority.entries.forEach { p ->
                            FilterChip(
                                selected = selectedPriorityFilter == p,
                                onClick = {
                                    selectedPriorityFilter = if (selectedPriorityFilter == p) null else p
                                },
                                label = { Text(p.displayName) }
                            )
                        }
                    }

                    if (categories.size > 1) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null },
                                label = { Text("All Categories") }
                            )
                            categories.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                                    label = { Text(cat) }
                                )
                            }
                        }
                    }
                }
            }

            if (pendingTasks.isEmpty() && completedTasks.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        ZenithEmptyState(
                            icon = Icons.Outlined.TaskAlt,
                            title = if (tasks.isEmpty()) "No tasks yet" else "No matching tasks",
                            subtitle = if (tasks.isEmpty()) {
                                "Capture priorities, due dates, subjects, and 0–100% progress."
                            } else {
                                "Try clearing your search or priority filters."
                            },
                            action = if (tasks.isEmpty()) {
                                {
                                    Button(onClick = onCreateTask) {
                                        Text("Create First Task")
                                    }
                                }
                            } else null
                        )
                    }
                }
            }

            // Pending Section
            if (pendingTasks.isNotEmpty()) {
                item {
                    Text(
                        text = "PENDING (${pendingTasks.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(pendingTasks, key = { "pending_${it.id}" }) { task ->
                    TaskItemCard(
                        task = task,
                        onToggleComplete = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleComplete(task)
                        },
                        onUpdateProgress = { progress -> onUpdateProgress(task, progress) },
                        onEdit = { onEditTask(task) },
                        onDelete = { onDeleteTask(task.id) }
                    )
                }
            }

            // Completed Section (displayed separately as required)
            if (completedTasks.isNotEmpty()) {
                item {
                    Text(
                        text = "COMPLETED (${completedTasks.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(completedTasks, key = { "done_${it.id}" }) { task ->
                    TaskItemCard(
                        task = task,
                        onToggleComplete = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleComplete(task)
                        },
                        onUpdateProgress = { progress -> onUpdateProgress(task, progress) },
                        onEdit = { onEditTask(task) },
                        onDelete = { onDeleteTask(task.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskItemCard(
    task: TaskEntity,
    onToggleComplete: () -> Unit,
    onUpdateProgress: (Int) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val priority = TaskPriority.fromLevel(task.priorityLevel)
    val extendedColors = LocalZenithColors.current
    var sliderProgress by remember(task.id, task.progressPercent) {
        mutableIntStateOf(task.progressPercent)
    }

    val (priorityBg, priorityFg) = when (priority) {
        TaskPriority.URGENT -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
        TaskPriority.HIGH -> extendedColors.warningContainer to extendedColors.warning
        TaskPriority.MEDIUM -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        TaskPriority.LOW -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("task_item_card_${task.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            IconButton(
                onClick = onToggleComplete,
                modifier = Modifier.testTag("task_complete_toggle_${task.id}")
            ) {
                Icon(
                    imageVector = if (task.isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (task.isCompleted) "Mark task incomplete" else "Complete task",
                    tint = if (task.isCompleted) extendedColors.success else MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (task.isCompleted) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                if (task.description.isNotBlank()) {
                    Text(
                        text = task.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(priority.displayName, priorityBg, priorityFg)
                    StatusPill(
                        label = task.category,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (task.subject.isNotBlank()) {
                        StatusPill(
                            label = task.subject,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    StatusPill(
                        label = "~${TimeFormatters.formatMinutesHuman(task.estimatedMinutes)}",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    task.dueDateEpochMs?.let { due ->
                        StatusPill(
                            label = "Due ${TimeFormatters.formatEpochDate(due)}",
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            icon = Icons.Outlined.CalendarToday
                        )
                    }
                }
            }

            Row {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("task_edit_${task.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit task",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("task_delete_${task.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Delete task",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Progress",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = sliderProgress.toFloat(),
                onValueChange = { sliderProgress = it.roundToInt().coerceIn(0, 100) },
                onValueChangeFinished = { onUpdateProgress(sliderProgress) },
                valueRange = 0f..100f,
                modifier = Modifier
                    .weight(1f)
                    .testTag("task_progress_slider_${task.id}")
            )
            Text(
                text = "$sliderProgress%",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditorBottomSheet(
    existingTask: TaskEntity?,
    onDismiss: () -> Unit,
    onSave: (
        id: Long,
        title: String,
        description: String,
        priority: TaskPriority,
        dueDateEpochMs: Long?,
        category: String,
        subject: String,
        estimatedMinutes: Int,
        progressPercent: Int,
        isCompleted: Boolean
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember { mutableStateOf(existingTask?.title.orEmpty()) }
    var description by remember { mutableStateOf(existingTask?.description.orEmpty()) }
    var priority by remember {
        mutableStateOf(existingTask?.let { TaskPriority.fromLevel(it.priorityLevel) } ?: TaskPriority.MEDIUM)
    }
    var category by remember { mutableStateOf(existingTask?.category ?: "Deep Work") }
    var subject by remember { mutableStateOf(existingTask?.subject.orEmpty()) }
    var estimatedMinutes by remember { mutableIntStateOf(existingTask?.estimatedMinutes ?: 30) }
    var progressPercent by remember { mutableIntStateOf(existingTask?.progressPercent ?: 0) }
    var dueDateEpochMs by remember { mutableStateOf(existingTask?.dueDateEpochMs) }
    var showDatePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (existingTask == null) "Create Task" else "Edit Task",
                style = MaterialTheme.typography.headlineMedium
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Task title") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("task_editor_title_input")
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Notes / description (optional)") },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Priority",
                style = MaterialTheme.typography.labelLarge
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskPriority.entries.forEach { p ->
                    FilterChip(
                        selected = priority == p,
                        onClick = { priority = p },
                        label = { Text(p.displayName) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dueDateEpochMs?.let { "Due: ${TimeFormatters.formatEpochDate(it)}" } ?: "No due date",
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (dueDateEpochMs != null) {
                        TextButton(onClick = { dueDateEpochMs = null }) { Text("Clear") }
                    }
                    TextButton(onClick = { showDatePicker = true }) { Text("Pick Date") }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Estimated duration", style = MaterialTheme.typography.labelLarge)
                Text(
                    TimeFormatters.formatMinutesHuman(estimatedMinutes),
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = estimatedMinutes.toFloat(),
                onValueChange = { estimatedMinutes = it.roundToInt().coerceIn(5, 240) },
                valueRange = 5f..240f
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Progress", style = MaterialTheme.typography.labelLarge)
                Text(
                    "$progressPercent%",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = progressPercent.toFloat(),
                onValueChange = { progressPercent = it.roundToInt().coerceIn(0, 100) },
                valueRange = 0f..100f
            )

            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(
                            existingTask?.id ?: 0L,
                            title,
                            description,
                            priority,
                            dueDateEpochMs,
                            category,
                            subject,
                            estimatedMinutes,
                            progressPercent,
                            existingTask?.isCompleted ?: (progressPercent >= 100)
                        )
                        onDismiss()
                    }
                },
                enabled = title.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("task_editor_save_button")
            ) {
                Text(if (existingTask == null) "Save Task" else "Update Task")
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = dueDateEpochMs)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        dueDateEpochMs = datePickerState.selectedDateMillis
                        showDatePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
