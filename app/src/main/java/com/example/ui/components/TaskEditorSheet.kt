package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.PlannerTask
import com.example.data.TaskHorizon
import com.example.data.TaskPriority
import com.example.data.TaskStatus
import com.example.util.DateTimeUtils
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditorSheet(
    editingTask: PlannerTask?,
    defaultHorizon: TaskHorizon,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        notes: String,
        horizon: TaskHorizon,
        priority: TaskPriority,
        status: TaskStatus,
        scheduledAtMillis: Long?,
        reminderEnabled: Boolean,
        repeatEnabled: Boolean,
        repeatStartDateKey: String?,
        repeatEndDateKey: String?,
        repeatDaysCsv: String?
    ) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(editingTask) { mutableStateOf(editingTask?.title.orEmpty()) }
    var notes by remember(editingTask) { mutableStateOf(editingTask?.notes.orEmpty()) }
    var horizon by remember(editingTask) {
        mutableStateOf(editingTask?.horizonEnum() ?: defaultHorizon)
    }
    var repeatEnabled by remember(editingTask) {
        mutableStateOf(editingTask?.repeatEnabled ?: defaultHorizon.defaultRepeats)
    }
    var repeatStartDateKey by remember(editingTask) {
        mutableStateOf(editingTask?.repeatStartDateKey)
    }
    var repeatEndDateKey by remember(editingTask) {
        mutableStateOf(editingTask?.repeatEndDateKey)
    }
    var repeatDays by remember(editingTask) {
        mutableStateOf(editingTask?.repeatDaysSet() ?: emptySet())
    }
    var priority by remember(editingTask) {
        mutableStateOf(editingTask?.priorityEnum() ?: TaskPriority.MEDIUM)
    }
    var status by remember(editingTask) {
        mutableStateOf(editingTask?.statusEnum() ?: TaskStatus.PENDING)
    }

    val initialScheduled = editingTask?.scheduledAtMillis
    var hasSchedule by remember(editingTask) { mutableStateOf(initialScheduled != null) }
    var reminderEnabled by remember(editingTask) { mutableStateOf(editingTask?.reminderEnabled ?: true) }

    val defaultCal = remember(editingTask) {
        Calendar.getInstance().apply {
            if (initialScheduled != null) {
                timeInMillis = initialScheduled
            } else {
                add(Calendar.HOUR_OF_DAY, 1)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }
    }

    var selectedUtcDateMillis by remember(editingTask) {
        mutableStateOf(DateTimeUtils.localMillisToUtcDatePickerMillis(defaultCal.timeInMillis))
    }
    var selectedHour by remember(editingTask) { mutableIntStateOf(defaultCal.get(Calendar.HOUR_OF_DAY)) }
    var selectedMinute by remember(editingTask) { mutableIntStateOf(defaultCal.get(Calendar.MINUTE)) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showRangeStartPicker by remember { mutableStateOf(false) }
    var showRangeEndPicker by remember { mutableStateOf(false) }

    val combinedMillis = if (hasSchedule) {
        DateTimeUtils.combineDateAndTime(selectedUtcDateMillis, selectedHour, selectedMinute)
    } else {
        null
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (editingTask == null) "New task" else "Edit task",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row {
                    if (editingTask != null && onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("editor_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = "Delete task",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close editor"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 160) title = it },
                label = { Text("What needs to get done?") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_title_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = notes,
                onValueChange = { if (it.length <= 1000) notes = it },
                label = { Text("Notes (optional)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_notes_input")
            )

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "Time horizon",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TaskHorizon.entries.forEach { item ->
                    val selected = horizon == item
                    FilterChip(
                        selected = selected,
                        onClick = {
                            horizon = item
                            if (editingTask == null) {
                                // Keep one-time schedule when the user picked a specific date & time
                                repeatEnabled = !hasSchedule && item.defaultRepeats
                            } else if (!item.supportsAutoRepeat()) {
                                repeatEnabled = false
                            }
                            if (item == TaskHorizon.WEEKLY_WEEKEND && repeatDays.isEmpty()) {
                                repeatDays = setOf(6, 7)
                            } else if (item == TaskHorizon.DAILY && repeatDays == setOf(6, 7)) {
                                repeatDays = emptySet()
                            }
                        },
                        label = { Text(item.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = item.accentColor.copy(alpha = 0.16f),
                            selectedLabelColor = item.accentColor
                        ),
                        modifier = Modifier.testTag("editor_horizon_${item.name.lowercase()}")
                    )
                }
            }

            if (horizon.supportsAutoRepeat()) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.36f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Repeat,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Repeat automatically",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = if (repeatEnabled) {
                                            when {
                                                repeatStartDateKey != null && repeatEndDateKey != null ->
                                                    "Only ${DateTimeUtils.formatShortDateKey(repeatStartDateKey!!)} – ${DateTimeUtils.formatShortDateKey(repeatEndDateKey!!)}"
                                                repeatStartDateKey != null ->
                                                    "Starting ${DateTimeUtils.formatShortDateKey(repeatStartDateKey!!)}"
                                                repeatEndDateKey != null ->
                                                    "Until ${DateTimeUtils.formatShortDateKey(repeatEndDateKey!!)}"
                                                else -> "${horizon.repeatLabel} & logs history"
                                            }
                                        } else {
                                            "One-time task (won't appear on other days)"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = repeatEnabled,
                                onCheckedChange = { enabled ->
                                    repeatEnabled = enabled
                                    if (enabled && horizon == TaskHorizon.WEEKLY_WEEKEND && repeatDays.isEmpty()) {
                                        repeatDays = setOf(6, 7)
                                    }
                                },
                                modifier = Modifier.testTag("editor_repeat_switch")
                            )
                        }

                        if (repeatEnabled) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Date range (optional)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RangeDateChip(
                                    label = "From",
                                    dateKey = repeatStartDateKey,
                                    onClick = { showRangeStartPicker = true },
                                    onClear = { repeatStartDateKey = null },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("editor_range_start_button")
                                )
                                RangeDateChip(
                                    label = "To",
                                    dateKey = repeatEndDateKey,
                                    onClick = { showRangeEndPicker = true },
                                    onClear = { repeatEndDateKey = null },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("editor_range_end_button")
                                )
                            }

                            if (horizon == TaskHorizon.DAILY || horizon == TaskHorizon.WEEKLY_WEEKEND) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Repeat on days",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val effectiveSelected = if (repeatDays.isEmpty()) {
                                        if (horizon == TaskHorizon.WEEKLY_WEEKEND) setOf(6, 7) else (1..7).toSet()
                                    } else {
                                        repeatDays
                                    }
                                    (1..7).forEach { isoDay ->
                                        val isSelected = isoDay in effectiveSelected
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    val base = if (repeatDays.isEmpty()) effectiveSelected else repeatDays
                                                    val next = if (isoDay in base) {
                                                        if (base.size > 1) base - isoDay else base
                                                    } else {
                                                        base + isoDay
                                                    }
                                                    repeatDays = if (next.size == 7) emptySet() else next
                                                }
                                                .testTag("editor_weekday_$isoDay"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isSelected) MaterialTheme.colorScheme.secondary
                                                        else MaterialTheme.colorScheme.surfaceContainerLowest
                                                    )
                                                    .border(
                                                        width = 1.dp,
                                                        color = if (isSelected) MaterialTheme.colorScheme.secondary
                                                        else MaterialTheme.colorScheme.outlineVariant,
                                                        shape = CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = DateTimeUtils.shortWeekdayName(isoDay),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    color = if (isSelected) MaterialTheme.colorScheme.onSecondary
                                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Task will only appear on days matching this range and schedule.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Priority",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskPriority.entries.forEach { item ->
                    FilterChip(
                        selected = priority == item,
                        onClick = { priority = item },
                        label = { Text(item.label) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (editingTask != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Status",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TaskStatus.entries.forEach { item ->
                        FilterChip(
                            selected = status == item,
                            onClick = { status = item },
                            label = { Text(item.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = item.accentColor.copy(alpha = 0.16f),
                                selectedLabelColor = item.accentColor
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Schedule & notification",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (hasSchedule && combinedMillis != null) {
                                        if (!repeatEnabled || !horizon.supportsAutoRepeat()) {
                                            "Only on ${DateTimeUtils.formatScheduleBadge(combinedMillis)}"
                                        } else {
                                            DateTimeUtils.formatScheduleBadge(combinedMillis)
                                        }
                                    } else {
                                        "No time set"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = hasSchedule,
                            onCheckedChange = { enabled ->
                                hasSchedule = enabled
                                if (enabled && editingTask == null) {
                                    // Setting a specific date & time creates a one-time task for that day by default
                                    repeatEnabled = false
                                }
                            },
                            modifier = Modifier.testTag("editor_schedule_switch")
                        )
                    }

                    if (hasSchedule) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showDatePicker = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_date_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CalendarMonth,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = DateTimeUtils.formatDateOnly(
                                        DateTimeUtils.combineDateAndTime(selectedUtcDateMillis, selectedHour, selectedMinute)
                                    ),
                                    maxLines = 1
                                )
                            }
                            OutlinedButton(
                                onClick = { showTimePicker = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_time_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AccessTime,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = DateTimeUtils.formatTimeOnly(
                                        DateTimeUtils.combineDateAndTime(selectedUtcDateMillis, selectedHour, selectedMinute)
                                    ),
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Push notification at this time",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Switch(
                                checked = reminderEnabled,
                                onCheckedChange = { reminderEnabled = it },
                                modifier = Modifier.testTag("editor_reminder_switch")
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Button(
                onClick = {
                    val effectiveRepeat = repeatEnabled && horizon.supportsAutoRepeat()
                    val daysCsv = if (effectiveRepeat && horizon != TaskHorizon.MONTHLY) {
                        DateTimeUtils.formatRepeatDaysCsv(repeatDays)
                    } else {
                        null
                    }
                    onSave(
                        title,
                        notes,
                        horizon,
                        priority,
                        status,
                        combinedMillis,
                        hasSchedule && reminderEnabled,
                        effectiveRepeat,
                        if (effectiveRepeat) repeatStartDateKey else null,
                        if (effectiveRepeat) repeatEndDateKey else null,
                        daysCsv
                    )
                },
                enabled = title.isNotBlank() && !isSaving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("editor_save_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = if (editingTask == null) "Save task" else "Save changes",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = selectedUtcDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { selectedUtcDateMillis = it }
                    showDatePicker = false
                }) {
                    Text("Set date")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = selectedHour,
            initialMinute = selectedMinute,
            is24Hour = false
        )
        Dialog(onDismissRequest = { showTimePicker = false }) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Pick reminder time",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    )
                    TimePicker(state = timeState)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showTimePicker = false }) {
                            Text("Cancel")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = {
                            selectedHour = timeState.hour
                            selectedMinute = timeState.minute
                            showTimePicker = false
                        }) {
                            Text("Set time")
                        }
                    }
                }
            }
        }
    }
    if (showRangeStartPicker) {
        val initialUtc = repeatStartDateKey
            ?.let { DateTimeUtils.parseDateKeyToMillis(it) }
            ?.let { DateTimeUtils.localMillisToUtcDatePickerMillis(it) }
            ?: selectedUtcDateMillis
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtc)
        DatePickerDialog(
            onDismissRequest = { showRangeStartPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { utc ->
                        val pickedLocal = DateTimeUtils.combineDateAndTime(utc, 12, 0)
                        val key = DateTimeUtils.dateKey(pickedLocal)
                        repeatStartDateKey = key
                        if (repeatEndDateKey != null && repeatEndDateKey!! < key) {
                            repeatEndDateKey = key
                        }
                    }
                    showRangeStartPicker = false
                }) {
                    Text("Set start")
                }
            },
            dismissButton = {
                Row {
                    if (repeatStartDateKey != null) {
                        TextButton(onClick = {
                            repeatStartDateKey = null
                            showRangeStartPicker = false
                        }) {
                            Text("Clear")
                        }
                    }
                    TextButton(onClick = { showRangeStartPicker = false }) {
                        Text("Cancel")
                    }
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showRangeEndPicker) {
        val initialUtc = repeatEndDateKey
            ?.let { DateTimeUtils.parseDateKeyToMillis(it) }
            ?.let { DateTimeUtils.localMillisToUtcDatePickerMillis(it) }
            ?: repeatStartDateKey
                ?.let { DateTimeUtils.parseDateKeyToMillis(it) }
                ?.let { DateTimeUtils.localMillisToUtcDatePickerMillis(it) }
            ?: selectedUtcDateMillis
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtc)
        DatePickerDialog(
            onDismissRequest = { showRangeEndPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { utc ->
                        val pickedLocal = DateTimeUtils.combineDateAndTime(utc, 12, 0)
                        val key = DateTimeUtils.dateKey(pickedLocal)
                        repeatEndDateKey = key
                        if (repeatStartDateKey != null && repeatStartDateKey!! > key) {
                            repeatStartDateKey = key
                        }
                    }
                    showRangeEndPicker = false
                }) {
                    Text("Set end")
                }
            },
            dismissButton = {
                Row {
                    if (repeatEndDateKey != null) {
                        TextButton(onClick = {
                            repeatEndDateKey = null
                            showRangeEndPicker = false
                        }) {
                            Text("Clear")
                        }
                    }
                    TextButton(onClick = { showRangeEndPicker = false }) {
                        Text("Cancel")
                    }
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun RangeDateChip(
    label: String,
    dateKey: String?,
    onClick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = 1.dp,
            color = if (dateKey != null) MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = if (dateKey != null) 0.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    tint = if (dateKey != null) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (dateKey != null) {
                        "$label: ${DateTimeUtils.formatShortDateKey(dateKey)}"
                    } else {
                        "$label date"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (dateKey != null) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (dateKey != null) {
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Clear $label date",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
