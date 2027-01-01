package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ParsedTaskDraft
import com.example.data.PlannerTask
import com.example.data.SmartPasteParser
import com.example.data.TaskCycleLog
import com.example.data.TaskHorizon
import com.example.data.TaskPriority
import com.example.data.TaskRepository
import com.example.data.TaskSource
import com.example.data.TaskStatus
import com.example.data.UiState
import com.example.notifications.TaskReminderScheduler
import com.example.util.DateTimeUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SmartPasteUiState {
    data object Idle : SmartPasteUiState
    data object Parsing : SmartPasteUiState
    data class Review(val drafts: List<ParsedTaskDraft>) : SmartPasteUiState
    data object Saving : SmartPasteUiState
    data class Error(val message: String) : SmartPasteUiState
}

data class HorizonStat(
    val horizon: TaskHorizon,
    val total: Int,
    val completed: Int,
    val pending: Int,
    val notCompleted: Int,
    val deferred: Int
) {
    val completionRate: Float
        get() = if (total == 0) 0f else completed.toFloat() / total.toFloat()
}

data class DayTrendPoint(
    val label: String,
    val completedCount: Int,
    val totalCount: Int
)

data class AnalyticsSummary(
    val totalTasks: Int,
    val completedCount: Int,
    val pendingCount: Int,
    val notCompletedCount: Int,
    val deferredCount: Int,
    val completionRate: Float,
    val aiCreatedCount: Int,
    val scheduledRemindersCount: Int,
    val repeatingCount: Int,
    val loggedHistoryCount: Int,
    val streakDays: Int,
    val byHorizon: List<HorizonStat>,
    val last7Days: List<DayTrendPoint>
)

class PlannerViewModel(
    private val repository: TaskRepository,
    private val parser: SmartPasteParser,
    private val appContext: Context
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var lastRolloverCheckKey: String? = null

    val tasksState: StateFlow<UiState<List<PlannerTask>>> = repository.observeTasks()
        .onEach { tasks ->
            TaskReminderScheduler.syncReminders(appContext, tasks)
            checkAndRolloverIfNeeded(tasks)
        }
        .map<List<PlannerTask>, UiState<List<PlannerTask>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(UiState.Error(rootError.message ?: "Unable to load your tasks right now."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = UiState.Loading
        )

    val taskLogsState: StateFlow<List<TaskCycleLog>> = repository.observeTaskLogs()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    private val _smartPasteState = MutableStateFlow<SmartPasteUiState>(SmartPasteUiState.Idle)
    val smartPasteState: StateFlow<SmartPasteUiState> = _smartPasteState.asStateFlow()

    private val _isSavingTask = MutableStateFlow(false)
    val isSavingTask: StateFlow<Boolean> = _isSavingTask.asStateFlow()

    private fun checkAndRolloverIfNeeded(tasks: List<PlannerTask>) {
        val now = System.currentTimeMillis()
        val todayKey = DateTimeUtils.dateKey(now)
        val hasExpired = tasks.any { task ->
            val h = task.horizonEnum()
            if (!task.repeatEnabled || !h.supportsAutoRepeat()) return@any false
            if (!task.repeatStartDateKey.isNullOrBlank() && todayKey < task.repeatStartDateKey) return@any false
            val active = DateTimeUtils.cycleKeyFor(h, now) ?: return@any false
            val prev = task.currentCycleKey?.takeIf { it.isNotBlank() }
                ?: task.scheduledAtMillis?.let { DateTimeUtils.cycleKeyFor(h, it) }
                ?: task.createdAt?.toDate()?.time?.let { DateTimeUtils.cycleKeyFor(h, it) }
                ?: return@any true
            prev < active
        }
        if (!hasExpired) return

        val sig = "$todayKey:${tasks.size}:${tasks.hashCode()}"
        if (lastRolloverCheckKey == sig) return
        lastRolloverCheckKey = sig

        viewModelScope.launch {
            repository.rolloverExpiredTasks(tasks, now).onSuccess { refreshed ->
                if (refreshed > 0) {
                    _events.tryEmit("Refreshed $refreshed recurring ${if (refreshed == 1) "task" else "tasks"} for the new cycle")
                }
            }
        }
    }

    fun saveTask(
        editingTask: PlannerTask?,
        title: String,
        notes: String,
        horizon: TaskHorizon,
        priority: TaskPriority,
        status: TaskStatus,
        scheduledAtMillis: Long?,
        reminderEnabled: Boolean,
        repeatEnabled: Boolean,
        repeatStartDateKey: String? = null,
        repeatEndDateKey: String? = null,
        repeatDaysCsv: String? = null,
        onComplete: () -> Unit
    ) {
        if (title.isBlank()) {
            _events.tryEmit("Please enter a task title.")
            return
        }
        viewModelScope.launch {
            _isSavingTask.value = true
            try {
                if (editingTask == null) {
                    val result = repository.addTask(
                        title = title,
                        notes = notes,
                        horizon = horizon,
                        priority = priority,
                        scheduledAtMillis = scheduledAtMillis,
                        reminderEnabled = reminderEnabled,
                        repeatEnabled = repeatEnabled,
                        repeatStartDateKey = repeatStartDateKey,
                        repeatEndDateKey = repeatEndDateKey,
                        repeatDaysCsv = repeatDaysCsv,
                        status = status,
                        source = TaskSource.MANUAL
                    )
                    result.fold(
                        onSuccess = { created ->
                            if (created.reminderEnabled && created.scheduledAtMillis != null) {
                                TaskReminderScheduler.scheduleReminder(appContext, created)
                                _events.tryEmit("Task saved & reminder set for ${DateTimeUtils.formatScheduleBadge(created.scheduledAtMillis)}")
                            } else {
                                _events.tryEmit("Task added to ${horizon.label}")
                            }
                            onComplete()
                        },
                        onFailure = { e ->
                            _events.tryEmit(e.localizedMessage ?: "Failed to save task.")
                        }
                    )
                } else {
                    val result = repository.updateTask(
                        taskId = editingTask.id,
                        title = title,
                        notes = notes,
                        horizon = horizon,
                        priority = priority,
                        status = status,
                        scheduledAtMillis = scheduledAtMillis,
                        reminderEnabled = reminderEnabled,
                        repeatEnabled = repeatEnabled,
                        repeatStartDateKey = repeatStartDateKey,
                        repeatEndDateKey = repeatEndDateKey,
                        repeatDaysCsv = repeatDaysCsv,
                        existingCompletedAtMillis = editingTask.completedAtMillis
                    )
                    result.fold(
                        onSuccess = {
                            val effectiveRepeat = repeatEnabled && horizon.supportsAutoRepeat()
                            val updatedTask = editingTask.copy(
                                title = title.trim(),
                                notes = notes.trim(),
                                horizon = horizon.name,
                                priority = priority.name,
                                status = status.name,
                                scheduledAtMillis = scheduledAtMillis,
                                reminderEnabled = reminderEnabled && scheduledAtMillis != null,
                                repeatEnabled = effectiveRepeat,
                                repeatStartDateKey = if (effectiveRepeat) repeatStartDateKey else null,
                                repeatEndDateKey = if (effectiveRepeat) repeatEndDateKey else null,
                                repeatDaysCsv = if (effectiveRepeat) repeatDaysCsv else null
                            )
                            if (updatedTask.reminderEnabled && updatedTask.statusEnum() == TaskStatus.PENDING) {
                                TaskReminderScheduler.scheduleReminder(appContext, updatedTask)
                            } else {
                                TaskReminderScheduler.cancelReminder(appContext, editingTask.id)
                            }
                            val cycleKey = DateTimeUtils.cycleKeyFor(horizon, scheduledAtMillis ?: System.currentTimeMillis())
                            if (cycleKey != null) {
                                val repDateKey = DateTimeUtils.dateKey(scheduledAtMillis ?: System.currentTimeMillis())
                                repository.upsertCycleLog(updatedTask, cycleKey, repDateKey, status)
                            }
                            _events.tryEmit("Task updated")
                            onComplete()
                        },
                        onFailure = { e ->
                            _events.tryEmit(e.localizedMessage ?: "Failed to update task.")
                        }
                    )
                }
            } finally {
                _isSavingTask.value = false
            }
        }
    }

    fun updateTaskStatus(task: PlannerTask, newStatus: TaskStatus) {
        viewModelScope.launch {
            val result = repository.updateTaskStatus(task.id, newStatus)
            result.fold(
                onSuccess = {
                    if (newStatus != TaskStatus.PENDING) {
                        TaskReminderScheduler.cancelReminder(appContext, task.id)
                    } else if (task.reminderEnabled && task.scheduledAtMillis != null) {
                        TaskReminderScheduler.scheduleReminder(appContext, task)
                    }
                    val horizon = task.horizonEnum()
                    val cycleKey = task.currentCycleKey?.takeIf { it.isNotBlank() }
                        ?: DateTimeUtils.cycleKeyFor(horizon, System.currentTimeMillis())
                    if (cycleKey != null) {
                        val repDateKey = when (horizon) {
                            TaskHorizon.DAILY -> cycleKey
                            else -> DateTimeUtils.dateKey(task.scheduledAtMillis ?: System.currentTimeMillis())
                        }
                        repository.upsertCycleLog(task, cycleKey, repDateKey, newStatus)
                    }
                    _events.tryEmit("Marked as ${newStatus.label}")
                },
                onFailure = { e ->
                    _events.tryEmit(e.localizedMessage ?: "Could not update task status.")
                }
            )
        }
    }

    fun updateHistoricalTaskStatus(
        task: PlannerTask,
        dateKey: String,
        newStatus: TaskStatus
    ) {
        val anchorMillis = DateTimeUtils.parseDateKeyToMillis(dateKey) ?: return
        val horizon = task.horizonEnum()
        val activeCycle = DateTimeUtils.cycleKeyFor(horizon, System.currentTimeMillis())
        val targetCycle = DateTimeUtils.cycleKeyFor(horizon, anchorMillis) ?: dateKey

        // If the selected date belongs to the current active cycle, update the live task directly
        if (targetCycle == activeCycle) {
            updateTaskStatus(task, newStatus)
            return
        }

        viewModelScope.launch {
            val result = repository.upsertCycleLog(task, targetCycle, dateKey, newStatus)
            result.fold(
                onSuccess = { _events.tryEmit("Saved ${newStatus.label} for $dateKey") },
                onFailure = { e -> _events.tryEmit(e.localizedMessage ?: "Could not update history.") }
            )
        }
    }

    fun deleteTask(task: PlannerTask) {
        viewModelScope.launch {
            val result = repository.deleteTask(task.id)
            result.fold(
                onSuccess = {
                    TaskReminderScheduler.cancelReminder(appContext, task.id)
                    _events.tryEmit("Task deleted")
                },
                onFailure = { e ->
                    _events.tryEmit(e.localizedMessage ?: "Could not delete task.")
                }
            )
        }
    }

    fun parsePastedText(rawText: String) {
        viewModelScope.launch {
            _smartPasteState.value = SmartPasteUiState.Parsing
            val result = parser.parseTextToTasks(rawText)
            _smartPasteState.value = result.fold(
                onSuccess = { drafts ->
                    if (drafts.isEmpty()) {
                        SmartPasteUiState.Error("No actionable tasks were found in that text. Try pasting a list or paragraph with tasks.")
                    } else {
                        SmartPasteUiState.Review(drafts)
                    }
                },
                onFailure = { e ->
                    SmartPasteUiState.Error(e.localizedMessage ?: "Could not organize the pasted text. Please try again.")
                }
            )
        }
    }

    fun updateDraft(localId: String, transform: (ParsedTaskDraft) -> ParsedTaskDraft) {
        val current = _smartPasteState.value
        if (current is SmartPasteUiState.Review) {
            _smartPasteState.value = SmartPasteUiState.Review(
                current.drafts.map { if (it.localId == localId) transform(it) else it }
            )
        }
    }

    fun removeDraft(localId: String) {
        val current = _smartPasteState.value
        if (current is SmartPasteUiState.Review) {
            val remaining = current.drafts.filterNot { it.localId == localId }
            _smartPasteState.value = if (remaining.isEmpty()) {
                SmartPasteUiState.Idle
            } else {
                SmartPasteUiState.Review(remaining)
            }
        }
    }

    fun saveReviewedDrafts(onSaved: () -> Unit) {
        val current = _smartPasteState.value
        if (current !is SmartPasteUiState.Review) return
        val selected = current.drafts.filter { it.selected && it.title.isNotBlank() }
        if (selected.isEmpty()) {
            _events.tryEmit("Select at least one task to save.")
            return
        }
        viewModelScope.launch {
            _smartPasteState.value = SmartPasteUiState.Saving
            val result = repository.addTasksBatch(selected)
            result.fold(
                onSuccess = { saved ->
                    saved.forEach { task ->
                        if (task.reminderEnabled && task.scheduledAtMillis != null) {
                            TaskReminderScheduler.scheduleReminder(appContext, task)
                        }
                    }
                    _smartPasteState.value = SmartPasteUiState.Idle
                    _events.tryEmit("Saved ${saved.size} organized ${if (saved.size == 1) "task" else "tasks"}")
                    onSaved()
                },
                onFailure = { e ->
                    _smartPasteState.value = SmartPasteUiState.Error(
                        e.localizedMessage ?: "Failed to save parsed tasks."
                    )
                }
            )
        }
    }

    fun resetSmartPaste() {
        _smartPasteState.value = SmartPasteUiState.Idle
    }

    fun sendTestNotification() {
        TaskReminderScheduler.showNotification(
            context = appContext,
            notificationId = 9001,
            title = "Horizon Reminder Check",
            body = "Notifications are working. Your scheduled tasks will alert you right on time.",
            horizonLabel = "Test Alert"
        )
        _events.tryEmit("Test notification sent")
    }

    companion object {
        fun computeAnalytics(
            tasks: List<PlannerTask>,
            logs: List<TaskCycleLog> = emptyList()
        ): AnalyticsSummary {
            val total = tasks.size
            val completed = tasks.count { it.statusEnum() == TaskStatus.COMPLETED }
            val pending = tasks.count { it.statusEnum() == TaskStatus.PENDING }
            val notCompleted = tasks.count { it.statusEnum() == TaskStatus.NOT_COMPLETED }
            val deferred = tasks.count { it.statusEnum() == TaskStatus.DEFERRED }
            val completionRate = if (total == 0) 0f else completed.toFloat() / total.toFloat()
            val aiCount = tasks.count { it.sourceEnum() == TaskSource.AI_PASTED }
            val remindersCount = tasks.count {
                it.reminderEnabled && it.statusEnum() == TaskStatus.PENDING && it.scheduledAtMillis != null
            }
            val repeatingCount = tasks.count { it.repeatEnabled && it.horizonEnum().supportsAutoRepeat() }

            val byHorizon = TaskHorizon.entries.map { horizon ->
                val slice = tasks.filter { it.horizonEnum() == horizon }
                HorizonStat(
                    horizon = horizon,
                    total = slice.size,
                    completed = slice.count { it.statusEnum() == TaskStatus.COMPLETED },
                    pending = slice.count { it.statusEnum() == TaskStatus.PENDING },
                    notCompleted = slice.count { it.statusEnum() == TaskStatus.NOT_COMPLETED },
                    deferred = slice.count { it.statusEnum() == TaskStatus.DEFERRED }
                )
            }

            // Merge live task completions with historical cycle logs per dayKey (deduped by taskId+dateKey)
            val completedKeysByDay = mutableMapOf<String, MutableSet<String>>()
            val totalKeysByDay = mutableMapOf<String, MutableSet<String>>()

            logs.forEach { log ->
                totalKeysByDay.getOrPut(log.dateKey) { mutableSetOf() }.add(log.taskId)
                if (log.statusEnum() == TaskStatus.COMPLETED) {
                    completedKeysByDay.getOrPut(log.dateKey) { mutableSetOf() }.add(log.taskId)
                }
            }
            tasks.forEach { task ->
                val doneAt = task.completedAtMillis
                if (task.statusEnum() == TaskStatus.COMPLETED && doneAt != null) {
                    val key = DateTimeUtils.dateKey(doneAt)
                    completedKeysByDay.getOrPut(key) { mutableSetOf() }.add(task.id)
                    totalKeysByDay.getOrPut(key) { mutableSetOf() }.add(task.id)
                }
                val ref = task.scheduledAtMillis ?: task.createdAt?.toDate()?.time
                if (ref != null) {
                    val key = DateTimeUtils.dateKey(ref)
                    totalKeysByDay.getOrPut(key) { mutableSetOf() }.add(task.id)
                }
            }

            val last7Days = (6 downTo 0).map { daysAgo ->
                val dayStart = DateTimeUtils.dayStartMillisDaysAgo(daysAgo)
                val key = DateTimeUtils.dateKey(dayStart)
                val doneCount = completedKeysByDay[key]?.size ?: 0
                val totCount = maxOf(totalKeysByDay[key]?.size ?: 0, doneCount)
                DayTrendPoint(
                    label = DateTimeUtils.shortWeekdayLabel(daysAgo),
                    completedCount = doneCount,
                    totalCount = totCount
                )
            }

            var streak = 0
            for (daysAgo in 0..90) {
                val dayStart = DateTimeUtils.dayStartMillisDaysAgo(daysAgo)
                val key = DateTimeUtils.dateKey(dayStart)
                val hasDone = (completedKeysByDay[key]?.size ?: 0) > 0
                if (hasDone) {
                    streak++
                } else if (daysAgo > 0) {
                    break
                }
            }

            return AnalyticsSummary(
                totalTasks = total,
                completedCount = completed,
                pendingCount = pending,
                notCompletedCount = notCompleted,
                deferredCount = deferred,
                completionRate = completionRate,
                aiCreatedCount = aiCount,
                scheduledRemindersCount = remindersCount,
                repeatingCount = repeatingCount,
                loggedHistoryCount = logs.size,
                streakDays = streak,
                byHorizon = byHorizon,
                last7Days = last7Days
            )
        }
    }
}
