package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.ParsedTaskDraft
import com.example.data.TaskHorizon
import com.example.util.DateTimeUtils
import com.example.viewmodel.SmartPasteUiState
import java.util.Calendar

private const val SAMPLE_BRAIN_DUMP = """Tomorrow morning at 7am go for a 30 min jog.
Drink 2 liters of water every day and read 20 pages at 9pm.
This Saturday at 10:00am deep clean the kitchen and meal prep for the week.
Pay electricity bill and review monthly budget before the 30th.
Finish my Kotlin certification within the next 6 months.
Buy a quiet home near nature within 5 years."""

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SmartPasteScreen(
    uiState: SmartPasteUiState,
    onParse: (String) -> Unit,
    onUpdateDraft: (String, (ParsedTaskDraft) -> ParsedTaskDraft) -> Unit,
    onRemoveDraft: (String) -> Unit,
    onSaveSelected: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pastedText by remember { mutableStateOf("") }
    var editingScheduleDraft by remember { mutableStateOf<ParsedTaskDraft?>(null) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Smart Sort",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Paste notes, messages, or a brain dump. Horizon automatically segregates tasks into Daily, Weekend, Monthly, Long Term, and Vision horizons with suggested times.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when (uiState) {
                is SmartPasteUiState.Idle, is SmartPasteUiState.Error -> {
                    if (uiState is SmartPasteUiState.Error) {
                        item {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = uiState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = pastedText,
                            onValueChange = { pastedText = it },
                            label = { Text("Paste your tasks or notes here") },
                            placeholder = {
                                Text("e.g. Workout daily at 7am, clean garage this Saturday, pay rent next month, learn Spanish this year...")
                            },
                            minLines = 6,
                            maxLines = 12,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("smart_paste_input")
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { pastedText = SAMPLE_BRAIN_DUMP },
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("smart_paste_sample_button")
                            ) {
                                Text("Try example")
                            }
                            Button(
                                onClick = { onParse(pastedText) },
                                enabled = pastedText.isNotBlank(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("smart_paste_parse_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Organize tasks")
                            }
                        }
                    }
                }

                is SmartPasteUiState.Parsing, is SmartPasteUiState.Saving -> {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = if (uiState is SmartPasteUiState.Parsing) {
                                        "Segregating tasks across horizons..."
                                    } else {
                                        "Saving tasks & scheduling reminders..."
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Detecting daily rituals, weekend plans, monthly bills, and long-term goals.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                is SmartPasteUiState.Review -> {
                    val selectedCount = uiState.drafts.count { it.selected }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Review ${uiState.drafts.size} sorted tasks",
                                style = MaterialTheme.typography.titleLarge
                            )
                            TextButton(onClick = onReset) {
                                Icon(
                                    imageVector = Icons.Outlined.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Start over")
                            }
                        }
                    }

                    items(uiState.drafts, key = { it.localId }) { draft ->
                        DraftTaskCard(
                            draft = draft,
                            onToggleSelected = {
                                onUpdateDraft(draft.localId) { it.copy(selected = !it.selected) }
                            },
                            onChangeHorizon = { horizon ->
                                onUpdateDraft(draft.localId) {
                                    it.copy(
                                        horizon = horizon,
                                        repeatEnabled = it.scheduledAtMillis == null && horizon.defaultRepeats
                                    )
                                }
                            },
                            onToggleRepeat = {
                                onUpdateDraft(draft.localId) {
                                    it.copy(repeatEnabled = !it.repeatEnabled)
                                }
                            },
                            onToggleReminder = {
                                onUpdateDraft(draft.localId) {
                                    if (it.scheduledAtMillis == null) {
                                        editingScheduleDraft = it
                                        it
                                    } else {
                                        it.copy(reminderEnabled = !it.reminderEnabled)
                                    }
                                }
                            },
                            onEditTime = { editingScheduleDraft = draft },
                            onRemove = { onRemoveDraft(draft.localId) }
                        )
                    }

                    item {
                        Button(
                            onClick = {
                                onSaveSelected()
                                pastedText = ""
                            },
                            enabled = selectedCount > 0,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("smart_paste_save_all_button")
                        ) {
                            Text(
                                text = "Add $selectedCount ${if (selectedCount == 1) "task" else "tasks"} to planner",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }

    editingScheduleDraft?.let { draft ->
        DraftScheduleDialog(
            initialMillis = draft.scheduledAtMillis ?: (System.currentTimeMillis() + 3600_000L),
            onDismiss = { editingScheduleDraft = null },
            onConfirm = { newMillis ->
                onUpdateDraft(draft.localId) {
                    it.copy(scheduledAtMillis = newMillis, reminderEnabled = true)
                }
                editingScheduleDraft = null
            },
            onClear = {
                onUpdateDraft(draft.localId) {
                    it.copy(scheduledAtMillis = null, reminderEnabled = false)
                }
                editingScheduleDraft = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftTaskCard(
    draft: ParsedTaskDraft,
    onToggleSelected: () -> Unit,
    onChangeHorizon: (TaskHorizon) -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleReminder: () -> Unit,
    onEditTime: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = 1.dp,
            color = if (draft.selected) draft.horizon.accentColor.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Checkbox(
                    checked = draft.selected,
                    onCheckedChange = { onToggleSelected() }
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 10.dp)
                ) {
                    Text(
                        text = draft.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (draft.notes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = draft.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Remove draft task",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Editable horizon selector chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = 12.dp, top = 4.dp)
            ) {
                TaskHorizon.entries.forEach { h ->
                    val isSelected = draft.horizon == h
                    FilterChip(
                        selected = isSelected,
                        onClick = { onChangeHorizon(h) },
                        label = {
                            Text(
                                text = h.shortLabel,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = h.accentColor.copy(alpha = 0.16f),
                            selectedLabelColor = h.accentColor
                        )
                    )
                }
            }

            // Schedule & notification row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.clickable { onEditTime() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccessTime,
                            contentDescription = "Set time",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = draft.scheduledAtMillis?.let { DateTimeUtils.formatScheduleBadge(it) }
                                ?: "Set reminder time",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (draft.horizon.supportsAutoRepeat()) {
                        Surface(
                            onClick = onToggleRepeat,
                            shape = RoundedCornerShape(10.dp),
                            color = if (draft.repeatEnabled) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Repeat,
                                    contentDescription = "Toggle auto-repeat",
                                    tint = if (draft.repeatEnabled) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (draft.repeatEnabled) "Repeats" else "Once",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (draft.repeatEnabled) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                    IconButton(onClick = onToggleReminder) {
                        Icon(
                            imageVector = if (draft.reminderEnabled && draft.scheduledAtMillis != null) {
                                Icons.Outlined.NotificationsActive
                            } else {
                                Icons.Outlined.NotificationsOff
                            },
                            contentDescription = "Toggle reminder",
                            tint = if (draft.reminderEnabled && draft.scheduledAtMillis != null) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DraftScheduleDialog(
    initialMillis: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    onClear: () -> Unit
) {
    val cal = remember(initialMillis) { Calendar.getInstance().apply { timeInMillis = initialMillis } }
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = DateTimeUtils.localMillisToUtcDatePickerMillis(initialMillis)
    )
    val timeState = rememberTimePickerState(
        initialHour = cal.get(Calendar.HOUR_OF_DAY),
        initialMinute = cal.get(Calendar.MINUTE),
        is24Hour = false
    )
    var stepTime by remember { mutableStateOf(false) }

    if (!stepTime) {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(onClick = { stepTime = true }) {
                    Text("Next: Time")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = onClear) {
                        Text("Clear")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                }
            }
        ) {
            DatePicker(state = dateState)
        }
    } else {
        Dialog(onDismissRequest = onDismiss) {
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
                            .padding(bottom = 14.dp)
                    )
                    TimePicker(state = timeState)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { stepTime = false }) {
                            Text("Back")
                        }
                        Button(onClick = {
                            val utcDate = dateState.selectedDateMillis
                                ?: DateTimeUtils.localMillisToUtcDatePickerMillis(initialMillis)
                            onConfirm(DateTimeUtils.combineDateAndTime(utcDate, timeState.hour, timeState.minute))
                        }) {
                            Text("Save time")
                        }
                    }
                }
            }
        }
    }
}
