package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.PlannerTask
import com.example.data.TaskCycleLog
import com.example.data.TaskHorizon
import com.example.data.TaskStatus
import com.example.data.UiState
import com.example.ui.components.MonthCalendarGrid
import com.example.ui.components.PeriodNavigatorBar
import com.example.ui.components.PeriodSummaryStrip
import com.example.ui.components.TaskCard
import com.example.ui.components.TasksViewMode
import com.example.ui.components.WeekCalendarStrip
import com.example.ui.components.buildEntriesForDay
import com.example.ui.components.buildEntriesForMonth
import com.example.ui.components.buildEntriesForWeek
import com.example.util.DateTimeUtils

@Composable
fun TasksScreen(
    tasksState: UiState<List<PlannerTask>>,
    taskLogs: List<TaskCycleLog>,
    selectedHorizon: TaskHorizon?,
    onSelectHorizon: (TaskHorizon?) -> Unit,
    onEditTask: (PlannerTask) -> Unit,
    onStatusChange: (PlannerTask, TaskStatus) -> Unit,
    onHistoricalStatusChange: (PlannerTask, String, TaskStatus) -> Unit,
    onDeleteTask: (PlannerTask) -> Unit,
    modifier: Modifier = Modifier
) {
    var viewMode by remember { mutableStateOf(TasksViewMode.LIST) }
    var selectedStatus by remember { mutableStateOf<TaskStatus?>(null) }
    var anchorMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedDayMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val todayMillis = remember { System.currentTimeMillis() }
    val todayKey = DateTimeUtils.dateKey(todayMillis)
    val selectedDayKey = DateTimeUtils.dateKey(selectedDayMillis)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 10.dp)
            ) {
                Text(
                    text = "Planner",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Browse by list, day, week, or month with automatic cycle history",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TasksViewMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = TasksViewMode.entries.size
                            ),
                            onClick = { viewMode = mode },
                            selected = viewMode == mode,
                            label = {
                                Text(
                                    text = mode.label,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            modifier = Modifier.testTag("view_mode_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            // Horizon filter chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedHorizon == null,
                        onClick = { onSelectHorizon(null) },
                        label = { Text("All") },
                        modifier = Modifier.testTag("filter_horizon_all")
                    )
                }
                items(TaskHorizon.entries, key = { it.name }) { horizon ->
                    FilterChip(
                        selected = selectedHorizon == horizon,
                        onClick = {
                            onSelectHorizon(if (selectedHorizon == horizon) null else horizon)
                        },
                        label = { Text(horizon.shortLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = horizon.accentColor.copy(alpha = 0.16f),
                            selectedLabelColor = horizon.accentColor
                        ),
                        modifier = Modifier.testTag("filter_horizon_${horizon.name.lowercase()}")
                    )
                }
            }

            if (viewMode == TasksViewMode.LIST) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedStatus == null,
                            onClick = { selectedStatus = null },
                            label = { Text("Any status") }
                        )
                    }
                    items(TaskStatus.entries, key = { it.name }) { status ->
                        FilterChip(
                            selected = selectedStatus == status,
                            onClick = {
                                selectedStatus = if (selectedStatus == status) null else status
                            },
                            label = { Text(status.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = status.accentColor.copy(alpha = 0.16f),
                                selectedLabelColor = status.accentColor
                            ),
                            modifier = Modifier.testTag("filter_status_${status.name.lowercase()}")
                        )
                    }
                }
            }

            when (tasksState) {
                is UiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                is UiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp)
                    ) {
                        Text(
                            text = tasksState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                is UiState.Success -> {
                    val allTasks = tasksState.data

                    if (viewMode == TasksViewMode.LIST) {
                        val filtered = allTasks.filter { task ->
                            (selectedHorizon == null || task.horizonEnum() == selectedHorizon) &&
                                (selectedStatus == null || task.statusEnum() == selectedStatus)
                        }
                        if (filtered.isEmpty()) {
                            EmptyFilterMessage(modifier = Modifier.weight(1f))
                        } else {
                            val grouped = if (selectedHorizon == null) {
                                TaskHorizon.entries.mapNotNull { horizon ->
                                    val itemsInHorizon = filtered.filter { it.horizonEnum() == horizon }
                                    if (itemsInHorizon.isEmpty()) null else horizon to itemsInHorizon
                                }
                            } else {
                                listOf(selectedHorizon to filtered)
                            }

                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(
                                    start = 20.dp,
                                    end = 20.dp,
                                    top = 6.dp,
                                    bottom = 104.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                grouped.forEach { (horizon, tasksInGroup) ->
                                    item(key = "header_${horizon.name}") {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp, bottom = 2.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(horizon.accentColor)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = horizon.label,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onBackground,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "${tasksInGroup.size}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    items(tasksInGroup, key = { it.id }) { task ->
                                        TaskCard(
                                            task = task,
                                            onStatusChange = { status -> onStatusChange(task, status) },
                                            onEdit = { onEditTask(task) },
                                            onDelete = { onDeleteTask(task) }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // DAY / WEEK / MONTH CALENDAR & HISTORY VIEW
                        val periodEntries = remember(allTasks, taskLogs, viewMode, anchorMillis, selectedDayMillis, selectedHorizon) {
                            when (viewMode) {
                                TasksViewMode.DAY -> buildEntriesForDay(allTasks, taskLogs, selectedDayMillis, selectedHorizon)
                                TasksViewMode.WEEK -> buildEntriesForWeek(allTasks, taskLogs, anchorMillis, selectedHorizon)
                                TasksViewMode.MONTH -> buildEntriesForMonth(allTasks, taskLogs, anchorMillis, selectedHorizon)
                                TasksViewMode.LIST -> emptyList()
                            }
                        }

                        val selectedDayEntries = remember(allTasks, taskLogs, selectedDayMillis, selectedHorizon) {
                            buildEntriesForDay(allTasks, taskLogs, selectedDayMillis, selectedHorizon)
                        }

                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                start = 20.dp,
                                end = 20.dp,
                                top = 6.dp,
                                bottom = 104.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                when (viewMode) {
                                    TasksViewMode.DAY -> PeriodNavigatorBar(
                                        label = DateTimeUtils.formatDayHeader(selectedDayMillis),
                                        showJumpToToday = selectedDayKey != todayKey,
                                        onPrevious = {
                                            val prev = DateTimeUtils.shiftDays(selectedDayMillis, -1)
                                            selectedDayMillis = prev
                                            anchorMillis = prev
                                        },
                                        onNext = {
                                            val next = DateTimeUtils.shiftDays(selectedDayMillis, 1)
                                            selectedDayMillis = next
                                            anchorMillis = next
                                        },
                                        onJumpToToday = {
                                            val now = System.currentTimeMillis()
                                            selectedDayMillis = now
                                            anchorMillis = now
                                        }
                                    )

                                    TasksViewMode.WEEK -> PeriodNavigatorBar(
                                        label = DateTimeUtils.formatWeekRangeHeader(anchorMillis),
                                        showJumpToToday = DateTimeUtils.weekKey(anchorMillis) != DateTimeUtils.weekKey(todayMillis),
                                        onPrevious = { anchorMillis = DateTimeUtils.shiftWeeks(anchorMillis, -1) },
                                        onNext = { anchorMillis = DateTimeUtils.shiftWeeks(anchorMillis, 1) },
                                        onJumpToToday = {
                                            val now = System.currentTimeMillis()
                                            anchorMillis = now
                                            selectedDayMillis = now
                                        }
                                    )

                                    TasksViewMode.MONTH -> PeriodNavigatorBar(
                                        label = DateTimeUtils.formatMonthHeader(anchorMillis),
                                        showJumpToToday = DateTimeUtils.monthKey(anchorMillis) != DateTimeUtils.monthKey(todayMillis),
                                        onPrevious = { anchorMillis = DateTimeUtils.shiftMonths(anchorMillis, -1) },
                                        onNext = { anchorMillis = DateTimeUtils.shiftMonths(anchorMillis, 1) },
                                        onJumpToToday = {
                                            val now = System.currentTimeMillis()
                                            anchorMillis = now
                                            selectedDayMillis = now
                                        }
                                    )

                                    TasksViewMode.LIST -> Unit
                                }
                            }

                            if (viewMode == TasksViewMode.WEEK) {
                                item {
                                    WeekCalendarStrip(
                                        days = DateTimeUtils.weekDaysFor(anchorMillis),
                                        selectedDateKey = selectedDayKey,
                                        tasks = allTasks,
                                        logs = taskLogs,
                                        onSelectDay = { cell ->
                                            selectedDayMillis = cell.startMillis
                                        }
                                    )
                                }
                            }

                            if (viewMode == TasksViewMode.MONTH) {
                                item {
                                    MonthCalendarGrid(
                                        days = DateTimeUtils.monthGridDaysFor(anchorMillis),
                                        selectedDateKey = selectedDayKey,
                                        tasks = allTasks,
                                        logs = taskLogs,
                                        onSelectDay = { cell ->
                                            selectedDayMillis = cell.startMillis
                                            if (!cell.inCurrentMonth) {
                                                anchorMillis = cell.startMillis
                                            }
                                        }
                                    )
                                }
                            }

                            item {
                                PeriodSummaryStrip(entries = periodEntries)
                            }

                            val displayedList = if (viewMode == TasksViewMode.MONTH) {
                                selectedDayEntries.ifEmpty { periodEntries }
                            } else {
                                periodEntries
                            }

                            item {
                                val sectionTitle = when (viewMode) {
                                    TasksViewMode.DAY -> "Tasks for ${DateTimeUtils.formatDateOnly(selectedDayMillis)}"
                                    TasksViewMode.WEEK -> "This week's tasks"
                                    TasksViewMode.MONTH -> if (selectedDayEntries.isNotEmpty()) {
                                        "Tasks on ${DateTimeUtils.formatDateOnly(selectedDayMillis)}"
                                    } else {
                                        "Tasks in ${DateTimeUtils.formatMonthHeader(anchorMillis)}"
                                    }
                                    TasksViewMode.LIST -> ""
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sectionTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = "${displayedList.size} items",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (displayedList.isEmpty()) {
                                item {
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "No tasks scheduled or repeating in this period.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(24.dp)
                                        )
                                    }
                                }
                            } else {
                                items(displayedList, key = { "${it.task.id}_${it.targetDateKey}_${viewMode.name}" }) { entry ->
                                    TaskCard(
                                        task = entry.task,
                                        statusOverride = entry.displayStatus,
                                        periodTag = if (entry.isHistoricalOrFuture) {
                                            if (entry.targetDateKey < todayKey) "History" else "Upcoming"
                                        } else null,
                                        onStatusChange = { status ->
                                            if (entry.isHistoricalOrFuture) {
                                                onHistoricalStatusChange(entry.task, entry.targetDateKey, status)
                                            } else {
                                                onStatusChange(entry.task, status)
                                            }
                                        },
                                        onEdit = { onEditTask(entry.task) },
                                        onDelete = { onDeleteTask(entry.task) }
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

@Composable
private fun EmptyFilterMessage(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "No tasks match these filters",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Tap the + button below to add a task or clear your filters.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
