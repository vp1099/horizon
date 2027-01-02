package com.example.util

import com.example.data.TaskHorizon
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CalendarDayCell(
    val dateKey: String,
    val dayOfMonth: Int,
    val startMillis: Long,
    val inCurrentMonth: Boolean,
    val isToday: Boolean,
    val isWeekend: Boolean
)

object DateTimeUtils {

    private fun mondayCalendar(millis: Long): Calendar =
        Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
            timeInMillis = millis
        }

    fun dateKey(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    fun monthKey(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        return String.format(Locale.US, "%04d-%02d", y, m)
    }

    fun weekKey(millis: Long): String {
        val cal = mondayCalendar(millis)
        // Compute week-based year cleanly for API 24+
        val month = cal.get(Calendar.MONTH)
        val week = cal.get(Calendar.WEEK_OF_YEAR)
        var year = cal.get(Calendar.YEAR)
        if (month == Calendar.DECEMBER && week == 1) year += 1
        if (month == Calendar.JANUARY && week >= 52) year -= 1
        return String.format(Locale.US, "%04d-W%02d", year, week)
    }

    fun cycleKeyFor(horizon: TaskHorizon, millis: Long = System.currentTimeMillis()): String? =
        when (horizon) {
            TaskHorizon.DAILY -> dateKey(millis)
            TaskHorizon.WEEKLY_WEEKEND -> weekKey(millis)
            TaskHorizon.MONTHLY -> monthKey(millis)
            TaskHorizon.LONG_TERM, TaskHorizon.LONG_LONG_TERM -> null
        }

    fun isSameDay(a: Long, b: Long): Boolean = dateKey(a) == dateKey(b)

    fun isToday(millis: Long): Boolean = isSameDay(millis, System.currentTimeMillis())

    fun isTomorrow(millis: Long): Boolean {
        val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        return isSameDay(millis, tomorrow.timeInMillis)
    }

    fun isWeekend(millis: Long): Boolean {
        val day = Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.DAY_OF_WEEK)
        return day == Calendar.SATURDAY || day == Calendar.SUNDAY
    }

    /** Returns ISO weekday integer: 1 = Monday .. 7 = Sunday. */
    fun isoDayOfWeek(millis: Long): Int {
        val dow = Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.DAY_OF_WEEK)
        return when (dow) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
    }

    fun dayOfMonth(millis: Long): Int =
        Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.DAY_OF_MONTH)

    fun maxDayOfMonth(millis: Long): Int =
        Calendar.getInstance().apply { timeInMillis = millis }.getActualMaximum(Calendar.DAY_OF_MONTH)

    fun parseRepeatDaysCsv(csv: String?): Set<Int> {
        if (csv.isNullOrBlank()) return emptySet()
        return csv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet()
    }

    fun formatRepeatDaysCsv(days: Set<Int>): String? {
        val cleaned = days.filter { it in 1..7 }.sorted()
        return if (cleaned.isEmpty() || cleaned.size == 7) null else cleaned.joinToString(",")
    }

    fun shortWeekdayName(isoDay: Int): String = when (isoDay) {
        1 -> "M"
        2 -> "T"
        3 -> "W"
        4 -> "T"
        5 -> "F"
        6 -> "S"
        else -> "S"
    }

    fun formatRepeatDaysLabel(csv: String?): String {
        val days = parseRepeatDaysCsv(csv)
        if (days.isEmpty() || days.size == 7) return "Every day"
        if (days == setOf(1, 2, 3, 4, 5)) return "Mon–Fri"
        if (days == setOf(6, 7)) return "Sat & Sun"
        val names = mapOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")
        return days.sorted().mapNotNull { names[it] }.joinToString(", ")
    }

    fun formatShortDateKey(dateKey: String): String {
        val millis = parseDateKeyToMillis(dateKey) ?: return dateKey
        return SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis))
    }

    fun formatRangeBadge(startKey: String?, endKey: String?, daysCsv: String?): String {
        val rangePart = when {
            startKey != null && endKey != null -> "${formatShortDateKey(startKey)} – ${formatShortDateKey(endKey)}"
            startKey != null -> "From ${formatShortDateKey(startKey)}"
            endKey != null -> "Until ${formatShortDateKey(endKey)}"
            else -> null
        }
        val daysPart = if (!daysCsv.isNullOrBlank()) formatRepeatDaysLabel(daysCsv) else null
        return listOfNotNull(rangePart, daysPart).joinToString(" · ").ifEmpty { "Repeats" }
    }

    fun parseDateKeyToMillis(key: String): Long? = try {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        fmt.parse(key)?.time
    } catch (_: Exception) {
        null
    }

    /**
     * Advances a previous scheduled timestamp into the current or next active cycle day
     * while preserving the user's chosen hour/minute and respecting optional range/weekday limits.
     * Returns null if the recurring task has passed its repeatEndDateKey.
     */
    fun advanceScheduleToCurrentCycle(
        horizon: TaskHorizon,
        previousScheduledMillis: Long?,
        nowMillis: Long = System.currentTimeMillis(),
        repeatStartDateKey: String? = null,
        repeatEndDateKey: String? = null,
        repeatDaysCsv: String? = null
    ): Long? {
        if (previousScheduledMillis == null) return null
        val prevCal = Calendar.getInstance().apply { timeInMillis = previousScheduledMillis }
        val hour = prevCal.get(Calendar.HOUR_OF_DAY)
        val minute = prevCal.get(Calendar.MINUTE)
        val target = mondayCalendar(nowMillis).apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (repeatStartDateKey != null && dateKey(target.timeInMillis) < repeatStartDateKey) {
            parseDateKeyToMillis(repeatStartDateKey)?.let { startMillis ->
                val startCal = Calendar.getInstance().apply { timeInMillis = startMillis }
                target.set(Calendar.YEAR, startCal.get(Calendar.YEAR))
                target.set(Calendar.MONTH, startCal.get(Calendar.MONTH))
                target.set(Calendar.DAY_OF_MONTH, startCal.get(Calendar.DAY_OF_MONTH))
            }
        }

        val activeDays = parseRepeatDaysCsv(repeatDaysCsv)

        when (horizon) {
            TaskHorizon.DAILY -> {
                if (activeDays.isNotEmpty()) {
                    var found = false
                    for (i in 0..7) {
                        val key = dateKey(target.timeInMillis)
                        if (repeatEndDateKey != null && key > repeatEndDateKey) return null
                        if (isoDayOfWeek(target.timeInMillis) in activeDays) {
                            found = true
                            break
                        }
                        target.add(Calendar.DAY_OF_YEAR, 1)
                    }
                    if (!found) return null
                }
            }
            TaskHorizon.WEEKLY_WEEKEND -> {
                val allowed = if (activeDays.isNotEmpty()) activeDays else setOf(6, 7)
                var found = false
                for (i in 0..7) {
                    val key = dateKey(target.timeInMillis)
                    if (repeatEndDateKey != null && key > repeatEndDateKey) return null
                    if (isoDayOfWeek(target.timeInMillis) in allowed) {
                        found = true
                        break
                    }
                    target.add(Calendar.DAY_OF_YEAR, 1)
                }
                if (!found) return null
            }
            TaskHorizon.MONTHLY -> {
                val maxDay = target.getActualMaximum(Calendar.DAY_OF_MONTH)
                val desiredDay = prevCal.get(Calendar.DAY_OF_MONTH).coerceIn(1, maxDay)
                target.set(Calendar.DAY_OF_MONTH, desiredDay)
            }
            TaskHorizon.LONG_TERM, TaskHorizon.LONG_LONG_TERM -> return previousScheduledMillis
        }

        val resultKey = dateKey(target.timeInMillis)
        if (repeatEndDateKey != null && resultKey > repeatEndDateKey) return null
        return target.timeInMillis
    }

    fun formatGreeting(nowMillis: Long = System.currentTimeMillis()): String {
        val hour = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
        return when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    fun formatTodayHeader(nowMillis: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date(nowMillis))

    fun formatDayHeader(millis: Long): String = when {
        isToday(millis) -> "Today · " + SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis))
        isTomorrow(millis) -> "Tomorrow · " + SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis))
        else -> SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(Date(millis))
    }

    fun formatWeekRangeHeader(anchorMillis: Long): String {
        val start = mondayCalendar(anchorMillis).apply { set(Calendar.DAY_OF_WEEK, Calendar.MONDAY) }
        val end = mondayCalendar(start.timeInMillis).apply { add(Calendar.DAY_OF_YEAR, 6) }
        val fmt = SimpleDateFormat("MMM d", Locale.getDefault())
        return "${fmt.format(start.time)} – ${fmt.format(end.time)}"
    }

    fun formatMonthHeader(anchorMillis: Long): String =
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(anchorMillis))

    fun formatScheduleBadge(millis: Long): String {
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))
        return when {
            isToday(millis) -> "Today · $timeFmt"
            isTomorrow(millis) -> "Tomorrow · $timeFmt"
            else -> {
                val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(millis))
                "$dateFmt · $timeFmt"
            }
        }
    }

    fun formatDateOnly(millis: Long): String = when {
        isToday(millis) -> "Today"
        isTomorrow(millis) -> "Tomorrow"
        else -> SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(Date(millis))
    }

    fun formatTimeOnly(millis: Long): String =
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))

    fun combineDateAndTime(dateMillisUtc: Long, hour: Int, minute: Int): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = dateMillisUtc
        }
        val localCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return localCal.timeInMillis
    }

    fun localMillisToUtcDatePickerMillis(localMillis: Long): Long {
        val localCal = Calendar.getInstance().apply { timeInMillis = localMillis }
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                localCal.get(Calendar.YEAR),
                localCal.get(Calendar.MONTH),
                localCal.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0
            )
        }
        return utcCal.timeInMillis
    }

    fun shortWeekdayLabel(daysAgo: Int): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
        return SimpleDateFormat("EEE", Locale.getDefault()).format(cal.time).take(2)
    }

    fun shortDayOfWeekLabel(millis: Long): String =
        SimpleDateFormat("EEE", Locale.getDefault()).format(Date(millis)).take(2)

    fun dayStartMillis(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun dayStartMillisDaysAgo(daysAgo: Int): Long {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -daysAgo)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun dayEndMillisDaysAgo(daysAgo: Int): Long {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -daysAgo)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis
    }

    fun shiftDays(anchorMillis: Long, days: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = anchorMillis
            add(Calendar.DAY_OF_YEAR, days)
        }.timeInMillis

    fun shiftWeeks(anchorMillis: Long, weeks: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = anchorMillis
            add(Calendar.WEEK_OF_YEAR, weeks)
        }.timeInMillis

    fun shiftMonths(anchorMillis: Long, months: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = anchorMillis
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, months)
        }.timeInMillis

    fun weekDaysFor(anchorMillis: Long): List<CalendarDayCell> {
        val start = mondayCalendar(anchorMillis).apply {
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayKey = dateKey(System.currentTimeMillis())
        return (0..6).map { offset ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = start.timeInMillis
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val key = dateKey(cal.timeInMillis)
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            CalendarDayCell(
                dateKey = key,
                dayOfMonth = cal.get(Calendar.DAY_OF_MONTH),
                startMillis = cal.timeInMillis,
                inCurrentMonth = true,
                isToday = key == todayKey,
                isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
            )
        }
    }

    fun monthGridDaysFor(anchorMillis: Long): List<CalendarDayCell> {
        val monthCal = mondayCalendar(anchorMillis).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val targetMonth = monthCal.get(Calendar.MONTH)
        val firstDayOfWeek = monthCal.get(Calendar.DAY_OF_WEEK)
        // Monday-based offset: Mon=0 .. Sun=6
        val leadingDays = (firstDayOfWeek - Calendar.MONDAY + 7) % 7
        val gridStart = Calendar.getInstance().apply {
            timeInMillis = monthCal.timeInMillis
            add(Calendar.DAY_OF_YEAR, -leadingDays)
        }
        val daysInMonth = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val totalCells = if (leadingDays + daysInMonth > 35) 42 else 35
        val todayKey = dateKey(System.currentTimeMillis())

        return (0 until totalCells).map { offset ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = gridStart.timeInMillis
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val key = dateKey(cal.timeInMillis)
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            CalendarDayCell(
                dateKey = key,
                dayOfMonth = cal.get(Calendar.DAY_OF_MONTH),
                startMillis = cal.timeInMillis,
                inCurrentMonth = cal.get(Calendar.MONTH) == targetMonth,
                isToday = key == todayKey,
                isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
            )
        }
    }
}
