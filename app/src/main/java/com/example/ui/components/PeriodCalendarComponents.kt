package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.PlannerTask
import com.example.data.TaskCycleLog
import com.example.data.TaskHorizon
import com.example.data.TaskStatus
import com.example.util.CalendarDayCell
import com.example.util.DateTimeUtils

enum class TasksViewMode(val label: String) {
    LIST("List"),
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month")
}

data class PeriodTaskEntry(
    val task: PlannerTask,
    val displayStatus: TaskStatus,
    val isHistoricalOrFuture: Boolean,
    val targetDateKey: String
)

fun buildLogLookup(logs: List<TaskCycleLog>): Map<String, TaskCycleLog> =
    logs.associateBy { "${it.taskId}::${it.cycleKey}" }

fun buildEntriesForDay(
    tasks: List<PlannerTask>,
    logs: List<TaskCycleLog>,
    dayMillis: Long,
    horizonFilter: TaskHorizon? = null
): List<PeriodTaskEntry> {
    val logMap = buildLogLookup(logs)
    val dayKey = DateTimeUtils.dateKey(dayMillis)
    val todayKey = DateTimeUtils.dateKey(System.currentTimeMillis())
    val dayWeekKey = DateTimeUtils.weekKey(dayMillis)
    val dayMonthKey = DateTimeUtils.monthKey(dayMillis)

    val result = mutableListOf<PeriodTaskEntry>()
    for (task in tasks) {
        val h = task.horizonEnum()
        if (horizonFilter != null && h != horizonFilter) continue
        if (!task.isActiveOnDate(dayMillis)) continue

        val targetCycle = when (h) {
            TaskHorizon.DAILY -> dayKey
            TaskHorizon.WEEKLY_WEEKEND -> dayWeekKey
            TaskHorizon.MONTHLY -> dayMonthKey
            TaskHorizon.LONG_TERM, TaskHorizon.LONG_LONG_TERM -> dayKey
        }
        val activeCycle = DateTimeUtils.cycleKeyFor(h, System.currentTimeMillis())
        val isCurrent = activeCycle == null || targetCycle == activeCycle
        val status = when {
            isCurrent -> task.statusEnum()
            else -> logMap["${task.id}::${targetCycle}"]?.statusEnum()
                ?: if (dayKey < todayKey) TaskStatus.NOT_COMPLETED else TaskStatus.PENDING
        }

        result += PeriodTaskEntry(
            task = task,
            displayStatus = status,
            isHistoricalOrFuture = !isCurrent,
            targetDateKey = dayKey
        )
    }

    return result.sortedWith(
        compareBy<PeriodTaskEntry>(
            { it.displayStatus == TaskStatus.COMPLETED },
            { it.task.horizonEnum().ordinal },
            { it.task.scheduledAtMillis ?: Long.MAX_VALUE }
        )
    )
}

fun buildEntriesForWeek(
    tasks: List<PlannerTask>,
    logs: List<TaskCycleLog>,
    anchorMillis: Long,
    horizonFilter: TaskHorizon? = null
): List<PeriodTaskEntry> {
    val logMap = buildLogLookup(logs)
    val weekDays = DateTimeUtils.weekDaysFor(anchorMillis)
    val todayKey = DateTimeUtils.dateKey(System.currentTimeMillis())
    val targetWeekKey = DateTimeUtils.weekKey(anchorMillis)
    val todayWeekKey = DateTimeUtils.weekKey(System.currentTimeMillis())
    val targetMonthKey = DateTimeUtils.monthKey(anchorMillis)

    val result = mutableListOf<PeriodTaskEntry>()
    for (task in tasks) {
        val h = task.horizonEnum()
        if (horizonFilter != null && h != horizonFilter) continue

        val activeDaysInWeek = weekDays.filter { task.isActiveOnDate(it.startMillis) }
        if (activeDaysInWeek.isEmpty()) continue

        val repDateKey = activeDaysInWeek.firstOrNull { it.dateKey == todayKey }?.dateKey
            ?: activeDaysInWeek.first().dateKey
        val activeCycle = DateTimeUtils.cycleKeyFor(h, System.currentTimeMillis())
        val targetCycle = when (h) {
            TaskHorizon.DAILY -> repDateKey
            TaskHorizon.WEEKLY_WEEKEND -> targetWeekKey
            TaskHorizon.MONTHLY -> targetMonthKey
            TaskHorizon.LONG_TERM, TaskHorizon.LONG_LONG_TERM -> repDateKey
        }
        val isCurrent = activeCycle == null ||
            (h == TaskHorizon.WEEKLY_WEEKEND && targetWeekKey == todayWeekKey) ||
            (h == TaskHorizon.MONTHLY && targetMonthKey == DateTimeUtils.monthKey(System.currentTimeMillis())) ||
            (h == TaskHorizon.DAILY && targetWeekKey == todayWeekKey)

        val status = when {
            isCurrent -> task.statusEnum()
            else -> logMap["${task.id}::${targetCycle}"]?.statusEnum()
                ?: if (targetWeekKey < todayWeekKey) TaskStatus.NOT_COMPLETED else TaskStatus.PENDING
        }

        result += PeriodTaskEntry(
            task = task,
            displayStatus = status,
            isHistoricalOrFuture = !isCurrent,
            targetDateKey = repDateKey
        )
    }

    return result.sortedWith(
        compareBy<PeriodTaskEntry>(
            { it.displayStatus == TaskStatus.COMPLETED },
            { it.task.horizonEnum().ordinal },
            { it.task.scheduledAtMillis ?: Long.MAX_VALUE }
        )
    )
}

fun buildEntriesForMonth(
    tasks: List<PlannerTask>,
    logs: List<TaskCycleLog>,
    anchorMillis: Long,
    horizonFilter: TaskHorizon? = null
): List<PeriodTaskEntry> {
    val logMap = buildLogLookup(logs)
    val monthDays = DateTimeUtils.monthGridDaysFor(anchorMillis).filter { it.inCurrentMonth }
    val todayKey = DateTimeUtils.dateKey(System.currentTimeMillis())
    val targetMonthKey = DateTimeUtils.monthKey(anchorMillis)
    val todayMonthKey = DateTimeUtils.monthKey(System.currentTimeMillis())

    val result = mutableListOf<PeriodTaskEntry>()
    for (task in tasks) {
        val h = task.horizonEnum()
        if (horizonFilter != null && h != horizonFilter) continue

        val activeDaysInMonth = monthDays.filter { task.isActiveOnDate(it.startMillis) }
        if (activeDaysInMonth.isEmpty()) continue

        val isCurrent = targetMonthKey == todayMonthKey
        val repDateKey = activeDaysInMonth.firstOrNull { it.dateKey == todayKey }?.dateKey
            ?: activeDaysInMonth.first().dateKey

        val status = when {
            isCurrent -> task.statusEnum()
            else -> logMap["${task.id}::${targetMonthKey}"]?.statusEnum()
                ?: if (targetMonthKey < todayMonthKey) TaskStatus.NOT_COMPLETED else TaskStatus.PENDING
        }

        result += PeriodTaskEntry(
            task = task,
            displayStatus = status,
            isHistoricalOrFuture = !isCurrent,
            targetDateKey = repDateKey
        )
    }

    return result.sortedWith(
        compareBy<PeriodTaskEntry>(
            { it.displayStatus == TaskStatus.COMPLETED },
            { it.task.horizonEnum().ordinal },
            { it.task.scheduledAtMillis ?: Long.MAX_VALUE }
        )
    )
}

fun dotColorForDay(
    dateKey: String,
    tasks: List<PlannerTask>,
    logs: List<TaskCycleLog>
): Color? {
    val dayMillis = DateTimeUtils.parseDateKeyToMillis(dateKey) ?: return null
    val dayLogs = logs.filter { it.dateKey == dateKey }
    val todayKey = DateTimeUtils.dateKey(System.currentTimeMillis())
    val statuses = if (dateKey == todayKey) {
        tasks.filter { it.isActiveOnDate(dayMillis) }.map { it.statusEnum() }
    } else {
        dayLogs.map { it.statusEnum() }
    }

    if (statuses.isEmpty()) {
        val hasActiveTask = tasks.any { it.isActiveOnDate(dayMillis) }
        return if (hasActiveTask) TaskStatus.PENDING.accentColor.copy(alpha = 0.55f) else null
    }
    return when {
        statuses.all { it == TaskStatus.COMPLETED } -> TaskStatus.COMPLETED.accentColor
        statuses.any { it == TaskStatus.NOT_COMPLETED } -> TaskStatus.NOT_COMPLETED.accentColor
        statuses.any { it == TaskStatus.DEFERRED } -> TaskStatus.DEFERRED.accentColor
        statuses.any { it == TaskStatus.COMPLETED } -> TaskStatus.COMPLETED.accentColor.copy(alpha = 0.6f)
        else -> TaskStatus.PENDING.accentColor.copy(alpha = 0.55f)
    }
}

@Composable
fun PeriodNavigatorBar(
    label: String,
    showJumpToToday: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onJumpToToday: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onPrevious,
                modifier = Modifier.testTag("period_prev_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "Previous period"
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                if (showJumpToToday) {
                    TextButton(
                        onClick = onJumpToToday,
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .testTag("period_today_button")
                    ) {
                        Text(
                            text = "Jump to today",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            IconButton(
                onClick = onNext,
                modifier = Modifier.testTag("period_next_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Next period"
                )
            }
        }
    }
}

@Composable
fun WeekCalendarStrip(
    days: List<CalendarDayCell>,
    selectedDateKey: String,
    tasks: List<PlannerTask>,
    logs: List<TaskCycleLog>,
    onSelectDay: (CalendarDayCell) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        days.forEach { cell ->
            val selected = cell.dateKey == selectedDateKey
            val dotColor = dotColorForDay(cell.dateKey, tasks, logs)
            val bgColor = when {
                selected -> MaterialTheme.colorScheme.primary
                cell.isWeekend -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.surfaceContainerLowest
            }
            val textColor = when {
                selected -> MaterialTheme.colorScheme.onPrimary
                else -> MaterialTheme.colorScheme.onSurface
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 64.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgColor)
                    .border(
                        width = if (cell.isToday && !selected) 1.5.dp else 1.dp,
                        color = when {
                            selected -> MaterialTheme.colorScheme.primary
                            cell.isToday -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.outlineVariant
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable { onSelectDay(cell) }
                    .padding(vertical = 8.dp)
                    .testTag("week_day_${cell.dateKey}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = DateTimeUtils.shortDayOfWeekLabel(cell.startMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) textColor.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = cell.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = textColor
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected && dotColor != null) MaterialTheme.colorScheme.secondary
                            else dotColor ?: Color.Transparent
                        )
                )
            }
        }
    }
}

@Composable
fun MonthCalendarGrid(
    days: List<CalendarDayCell>,
    selectedDateKey: String,
    tasks: List<PlannerTask>,
    logs: List<TaskCycleLog>,
    onSelectDay: (CalendarDayCell) -> Unit,
    modifier: Modifier = Modifier
) {
    val weekHeaders = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                weekHeaders.forEachIndexed { idx, label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (idx >= 5) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            days.chunked(7).forEach { week ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    week.forEach { cell ->
                        val selected = cell.dateKey == selectedDateKey
                        val dotColor = if (cell.inCurrentMonth) {
                            dotColorForDay(cell.dateKey, tasks, logs)
                        } else null

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    when {
                                        selected -> MaterialTheme.colorScheme.primary
                                        cell.isToday -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                        else -> Color.Transparent
                                    }
                                )
                                .clickable { onSelectDay(cell) }
                                .testTag("month_day_${cell.dateKey}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = cell.dayOfMonth.toString(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = when {
                                        selected -> MaterialTheme.colorScheme.onPrimary
                                        !cell.inCurrentMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                        cell.isWeekend -> MaterialTheme.colorScheme.secondary
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                selected && dotColor != null -> MaterialTheme.colorScheme.secondary
                                                dotColor != null -> dotColor
                                                else -> Color.Transparent
                                            }
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PeriodSummaryStrip(
    entries: List<PeriodTaskEntry>,
    modifier: Modifier = Modifier
) {
    val done = entries.count { it.displayStatus == TaskStatus.COMPLETED }
    val pending = entries.count { it.displayStatus == TaskStatus.PENDING }
    val missed = entries.count { it.displayStatus == TaskStatus.NOT_COMPLETED }
    val deferred = entries.count { it.displayStatus == TaskStatus.DEFERRED }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SummaryBadge("Done", done, TaskStatus.COMPLETED.accentColor, Modifier.weight(1f))
        SummaryBadge("Pending", pending, TaskStatus.PENDING.accentColor, Modifier.weight(1f))
        SummaryBadge("Missed", missed, TaskStatus.NOT_COMPLETED.accentColor, Modifier.weight(1f))
        SummaryBadge("Defer", deferred, TaskStatus.DEFERRED.accentColor, Modifier.weight(1f))
    }
}

@Composable
private fun SummaryBadge(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.1f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleSmall,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
