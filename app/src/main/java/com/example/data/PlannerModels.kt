package com.example.data

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.HorizonDailyColor
import com.example.ui.theme.HorizonLongLongColor
import com.example.ui.theme.HorizonLongTermColor
import com.example.ui.theme.HorizonMonthlyColor
import com.example.ui.theme.HorizonWeekendColor
import com.example.ui.theme.StatusCompletedColor
import com.example.ui.theme.StatusDeferredColor
import com.example.ui.theme.StatusMissedColor
import com.example.ui.theme.StatusPendingColor
import com.example.util.DateTimeUtils
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class TaskHorizon(
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val accentColor: Color,
    val defaultRepeats: Boolean,
    val repeatLabel: String
) {
    DAILY(
        label = "Daily",
        shortLabel = "Daily",
        subtitle = "Refreshes every day",
        accentColor = HorizonDailyColor,
        defaultRepeats = true,
        repeatLabel = "Repeats every day"
    ),
    WEEKLY_WEEKEND(
        label = "Weekly (Sat/Sun)",
        shortLabel = "Weekend",
        subtitle = "Refreshes every week",
        accentColor = HorizonWeekendColor,
        defaultRepeats = true,
        repeatLabel = "Repeats every weekend"
    ),
    MONTHLY(
        label = "Monthly",
        shortLabel = "Monthly",
        subtitle = "Refreshes every month",
        accentColor = HorizonMonthlyColor,
        defaultRepeats = true,
        repeatLabel = "Repeats every month"
    ),
    LONG_TERM(
        label = "Long Term",
        shortLabel = "Long Term",
        subtitle = "Quarter to 1 year",
        accentColor = HorizonLongTermColor,
        defaultRepeats = false,
        repeatLabel = "Does not auto-repeat"
    ),
    LONG_LONG_TERM(
        label = "Long-Long Term",
        shortLabel = "Vision",
        subtitle = "Multi-year life goals",
        accentColor = HorizonLongLongColor,
        defaultRepeats = false,
        repeatLabel = "Does not auto-repeat"
    );

    fun supportsAutoRepeat(): Boolean =
        this == DAILY || this == WEEKLY_WEEKEND || this == MONTHLY

    companion object {
        fun fromRaw(raw: String?): TaskHorizon =
            entries.firstOrNull { it.name == raw } ?: DAILY
    }
}

enum class TaskStatus(
    val label: String,
    val accentColor: Color
) {
    PENDING("Pending", StatusPendingColor),
    COMPLETED("Complete", StatusCompletedColor),
    NOT_COMPLETED("Not Complete", StatusMissedColor),
    DEFERRED("Deferred", StatusDeferredColor);

    companion object {
        fun fromRaw(raw: String?): TaskStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class TaskPriority(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High");

    companion object {
        fun fromRaw(raw: String?): TaskPriority =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class TaskSource {
    MANUAL,
    AI_PASTED;

    companion object {
        fun fromRaw(raw: String?): TaskSource =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

@Keep
@IgnoreExtraProperties
data class PlannerTask(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val notes: String = "",
    val horizon: String = TaskHorizon.DAILY.name,
    val status: String = TaskStatus.PENDING.name,
    val priority: String = TaskPriority.MEDIUM.name,
    val scheduledAtMillis: Long? = null,
    val reminderEnabled: Boolean = false,
    val repeatEnabled: Boolean = false,
    val repeatStartDateKey: String? = null,
    val repeatEndDateKey: String? = null,
    val repeatDaysCsv: String? = null,
    val currentCycleKey: String? = null,
    val completedAtMillis: Long? = null,
    val source: String = TaskSource.MANUAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun horizonEnum(): TaskHorizon = TaskHorizon.fromRaw(horizon)
    fun statusEnum(): TaskStatus = TaskStatus.fromRaw(status)
    fun priorityEnum(): TaskPriority = TaskPriority.fromRaw(priority)
    fun sourceEnum(): TaskSource = TaskSource.fromRaw(source)
    fun repeatDaysSet(): Set<Int> = DateTimeUtils.parseRepeatDaysCsv(repeatDaysCsv)

    /**
     * Single source of truth for whether this task belongs on [dayMillis].
     * - One-time tasks with a date/time show ONLY on that exact date.
     * - Recurring tasks show ONLY inside [repeatStartDateKey, repeatEndDateKey] and on selected weekdays.
     */
    fun isActiveOnDate(dayMillis: Long): Boolean {
        val targetKey = DateTimeUtils.dateKey(dayMillis)
        val scheduledKey = scheduledAtMillis?.let { DateTimeUtils.dateKey(it) }
        val h = horizonEnum()

        if (!repeatEnabled || !h.supportsAutoRepeat()) {
            return if (scheduledKey != null) {
                scheduledKey == targetKey
            } else {
                val createdKey = createdAt?.toDate()?.time?.let { DateTimeUtils.dateKey(it) }
                h == TaskHorizon.DAILY && targetKey == (createdKey ?: DateTimeUtils.dateKey(System.currentTimeMillis()))
            }
        }

        if (!repeatStartDateKey.isNullOrBlank() && targetKey < repeatStartDateKey) return false
        if (!repeatEndDateKey.isNullOrBlank() && targetKey > repeatEndDateKey) return false

        val activeDays = repeatDaysSet()
        if (activeDays.isNotEmpty() && DateTimeUtils.isoDayOfWeek(dayMillis) !in activeDays) return false

        return when (h) {
            TaskHorizon.DAILY -> true
            TaskHorizon.WEEKLY_WEEKEND -> if (activeDays.isNotEmpty()) true else DateTimeUtils.isWeekend(dayMillis)
            TaskHorizon.MONTHLY -> {
                if (scheduledKey != null) {
                    scheduledKey.takeLast(2) == targetKey.takeLast(2)
                } else {
                    targetKey == repeatStartDateKey || targetKey.endsWith("01")
                }
            }
            TaskHorizon.LONG_TERM, TaskHorizon.LONG_LONG_TERM -> scheduledKey == targetKey
        }
    }

    fun hasDateRangeOrCustomDays(): Boolean =
        !repeatStartDateKey.isNullOrBlank() || !repeatEndDateKey.isNullOrBlank() || !repeatDaysCsv.isNullOrBlank()
}

@Keep
@IgnoreExtraProperties
data class TaskCycleLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val taskId: String = "",
    val title: String = "",
    val horizon: String = TaskHorizon.DAILY.name,
    val cycleKey: String = "",
    val dateKey: String = "",
    val status: String = TaskStatus.PENDING.name,
    val recordedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun horizonEnum(): TaskHorizon = TaskHorizon.fromRaw(horizon)
    fun statusEnum(): TaskStatus = TaskStatus.fromRaw(status)
}

data class ParsedTaskDraft(
    val localId: String,
    val title: String,
    val notes: String,
    val horizon: TaskHorizon,
    val priority: TaskPriority,
    val scheduledAtMillis: Long?,
    val reminderEnabled: Boolean,
    val repeatEnabled: Boolean = scheduledAtMillis == null && horizon.defaultRepeats,
    val repeatStartDateKey: String? = null,
    val repeatEndDateKey: String? = null,
    val repeatDaysCsv: String? = null,
    val selected: Boolean = true
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
