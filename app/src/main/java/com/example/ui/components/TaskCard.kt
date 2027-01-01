package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.ScheduleSend
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PlannerTask
import com.example.data.TaskPriority
import com.example.data.TaskSource
import com.example.data.TaskStatus
import com.example.util.DateTimeUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskCard(
    task: PlannerTask,
    onStatusChange: (TaskStatus) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    showQuickStatusBar: Boolean = true,
    statusOverride: TaskStatus? = null,
    periodTag: String? = null
) {
    val horizon = task.horizonEnum()
    val status = statusOverride ?: task.statusEnum()
    val priority = task.priorityEnum()
    var menuExpanded by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = when (status) {
            TaskStatus.COMPLETED -> status.accentColor.copy(alpha = 0.28f)
            TaskStatus.NOT_COMPLETED -> status.accentColor.copy(alpha = 0.35f)
            TaskStatus.DEFERRED -> status.accentColor.copy(alpha = 0.35f)
            TaskStatus.PENDING -> MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(220),
        label = "card_border"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}")
            .clickable { onEdit() },
        shape = MaterialTheme.shapes.medium,
        color = if (status == TaskStatus.COMPLETED) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = if (status == TaskStatus.COMPLETED) 0.dp else 1.dp
    ) {
        Column(modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                // Primary status toggle button (>= 48.dp touch target)
                IconButton(
                    onClick = {
                        val next = if (status == TaskStatus.COMPLETED) TaskStatus.PENDING else TaskStatus.COMPLETED
                        onStatusChange(next)
                    },
                    modifier = Modifier.testTag("task_toggle_${task.id}")
                ) {
                    when (status) {
                        TaskStatus.COMPLETED -> Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(status.accentColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Mark task pending",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        TaskStatus.NOT_COMPLETED -> Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(status.accentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Marked not complete, tap to complete",
                                tint = status.accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        TaskStatus.DEFERRED -> Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(status.accentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = "Marked deferred, tap to complete",
                                tint = status.accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        TaskStatus.PENDING -> Icon(
                            imageVector = Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = "Mark task complete",
                            tint = horizon.accentColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (status == TaskStatus.COMPLETED) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            textDecoration = if (status == TaskStatus.COMPLETED) TextDecoration.LineThrough else null,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (priority == TaskPriority.HIGH && status == TaskStatus.PENDING) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary)
                            )
                        }
                    }

                    if (task.notes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = task.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Horizon pill
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = horizon.accentColor.copy(alpha = 0.13f)
                        ) {
                            Text(
                                text = horizon.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = horizon.accentColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        // Schedule & Reminder pill
                        task.scheduledAtMillis?.let { millis ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (task.reminderEnabled && status == TaskStatus.PENDING) {
                                            Icons.Outlined.NotificationsActive
                                        } else {
                                            Icons.Outlined.AccessTime
                                        },
                                        contentDescription = "Scheduled time",
                                        tint = if (task.reminderEnabled && status == TaskStatus.PENDING) {
                                            MaterialTheme.colorScheme.secondary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = DateTimeUtils.formatScheduleBadge(millis),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // Status badge if not pending
                        if (status != TaskStatus.PENDING) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = status.accentColor.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = status.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = status.accentColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Repeat badge for auto-refreshing horizons
                        if (task.repeatEnabled && horizon.supportsAutoRepeat()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Repeat,
                                        contentDescription = "Auto-repeats every cycle",
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = if (task.hasDateRangeOrCustomDays()) {
                                            DateTimeUtils.formatRangeBadge(
                                                task.repeatStartDateKey,
                                                task.repeatEndDateKey,
                                                task.repeatDaysCsv
                                            )
                                        } else {
                                            when (horizon) {
                                                com.example.data.TaskHorizon.DAILY -> "Daily"
                                                com.example.data.TaskHorizon.WEEKLY_WEEKEND -> "Weekly"
                                                com.example.data.TaskHorizon.MONTHLY -> "Monthly"
                                                else -> "Repeats"
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }

                        // Historical / Upcoming period indicator when browsing past/future cycles
                        if (periodTag != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = periodTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // AI Sorted subtle badge
                        if (task.sourceEnum() == TaskSource.AI_PASTED) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = "Sorted from pasted text",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "Sorted",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("task_menu_${task.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Task options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit task") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Mark Complete") },
                            leadingIcon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onStatusChange(TaskStatus.COMPLETED)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Mark Not Complete") },
                            leadingIcon = { Icon(Icons.Outlined.Cancel, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onStatusChange(TaskStatus.NOT_COMPLETED)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Defer Task") },
                            leadingIcon = { Icon(Icons.Outlined.ScheduleSend, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onStatusChange(TaskStatus.DEFERRED)
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Delete",
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            if (showQuickStatusBar) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusActionPill(
                        label = "Done",
                        selected = status == TaskStatus.COMPLETED,
                        accent = TaskStatus.COMPLETED.accentColor,
                        onClick = {
                            onStatusChange(
                                if (status == TaskStatus.COMPLETED) TaskStatus.PENDING else TaskStatus.COMPLETED
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("status_done_${task.id}")
                    )
                    StatusActionPill(
                        label = "Not done",
                        selected = status == TaskStatus.NOT_COMPLETED,
                        accent = TaskStatus.NOT_COMPLETED.accentColor,
                        onClick = {
                            onStatusChange(
                                if (status == TaskStatus.NOT_COMPLETED) TaskStatus.PENDING else TaskStatus.NOT_COMPLETED
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("status_missed_${task.id}")
                    )
                    StatusActionPill(
                        label = "Defer",
                        selected = status == TaskStatus.DEFERRED,
                        accent = TaskStatus.DEFERRED.accentColor,
                        onClick = {
                            onStatusChange(
                                if (status == TaskStatus.DEFERRED) TaskStatus.PENDING else TaskStatus.DEFERRED
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("status_defer_${task.id}")
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusActionPill(
    label: String,
    selected: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) accent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
