package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TAG = "SmartPasteParser"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class SmartPasteParser {

    private val taskItemSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short, actionable task title (under 100 chars)"),
            "notes" to Schema.string(description = "Optional extra context from the user's pasted text"),
            "horizon" to Schema.enumeration(
                values = TaskHorizon.entries.map { it.name },
                description = "Time horizon: DAILY for everyday/today, WEEKLY_WEEKEND for Sat/Sun or weekend tasks, MONTHLY for this month, LONG_TERM for 3-12 months, LONG_LONG_TERM for multi-year life goals"
            ),
            "priority" to Schema.enumeration(
                values = TaskPriority.entries.map { it.name },
                description = "Task urgency or importance"
            ),
            "suggestedDate" to Schema.string(
                description = "Optional suggested date in yyyy-MM-dd format if implied or explicitly stated"
            ),
            "suggestedTime" to Schema.string(
                description = "Optional suggested 24-hour time in HH:mm format (e.g. 09:00, 18:30) if mentioned or helpful"
            )
        ),
        optionalProperties = listOf("notes", "suggestedDate", "suggestedTime")
    )

    private val responseSchema = Schema.obj(
        properties = mapOf(
            "tasks" to Schema.array(
                items = taskItemSchema,
                description = "List of distinct actionable tasks segregated from the pasted text"
            )
        )
    )

    private val systemInstructionContent = content("system") {
        text(
            """
            You are a precise life-planner organizer. Read the user's pasted free-form text (notes, brain dump, email, bullet list, or message) and segregate every distinct actionable task into one of these exact horizons:
            - DAILY: everyday habits, today's tasks, urgent chores, work items due within 1-2 days.
            - WEEKLY_WEEKEND: tasks suited for Saturday/Sunday, weekly resets, errands, meal prep, deep cleaning, family/leisure plans.
            - MONTHLY: bills, monthly reviews, appointments, goals due within 1 month.
            - LONG_TERM: quarterly or 1-year milestones (learning a skill, fitness target, savings goal, career move).
            - LONG_LONG_TERM: multi-year life vision (buying a home, retirement, mastering a craft, lifelong health/family vision).

            Extract a clean, concise title for each task. Keep extra context in notes.
            If a date or time is mentioned (like "7am", "Saturday 10:00", "next month"), populate suggestedDate (yyyy-MM-dd) and suggestedTime (HH:mm). For DAILY tasks without an explicit time, suggest a sensible 24-hour time only when strongly implied; otherwise leave suggestedTime omitted.
            Do not invent unrelated tasks. Return every genuine task from the text.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@SmartPasteParser.responseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemInstructionContent
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemInstructionContent
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun parseTextToTasks(rawText: String): Result<List<ParsedTaskDraft>> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please paste some text to organize."))
        }
        val todayStr = SimpleDateFormat("yyyy-MM-dd (EEEE)", Locale.US).format(Date())
        val prompt = "Today's date is $todayStr.\n\nSegregate the following text into tasks:\n\n$trimmed"

        return try {
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("The parser returned an empty response."))
            }

            val root = JSONObject(jsonString)
            val tasksArray = root.optJSONArray("tasks")
                ?: return Result.failure(IllegalStateException("No tasks array found in response."))

            val drafts = mutableListOf<ParsedTaskDraft>()
            for (i in 0 until tasksArray.length()) {
                val obj = tasksArray.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim().take(160)
                if (title.isEmpty()) continue
                val notes = obj.optString("notes", "").trim().take(1000)
                val horizon = TaskHorizon.fromRaw(obj.optString("horizon"))
                val priority = TaskPriority.fromRaw(obj.optString("priority"))
                val dateStr = obj.optString("suggestedDate", "").trim().ifEmpty { null }
                val timeStr = obj.optString("suggestedTime", "").trim().ifEmpty { null }
                val scheduledMillis = resolveScheduledMillis(horizon, dateStr, timeStr)
                drafts += ParsedTaskDraft(
                    localId = UUID.randomUUID().toString(),
                    title = title,
                    notes = notes,
                    horizon = horizon,
                    priority = priority,
                    scheduledAtMillis = scheduledMillis,
                    reminderEnabled = scheduledMillis != null && timeStr != null,
                    selected = true
                )
            }
            Result.success(drafts)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Smart paste parsing timed out", e)
            Result.failure(Exception("Task sorting timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse pasted text into tasks", e)
            Result.failure(e)
        }
    }

    private fun resolveScheduledMillis(
        horizon: TaskHorizon,
        dateStr: String?,
        timeStr: String?
    ): Long? {
        if (dateStr == null && timeStr == null) return null

        val cal = Calendar.getInstance()
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        if (dateStr != null) {
            val parsedDate = try {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr)
            } catch (_: Exception) {
                null
            }
            if (parsedDate != null) {
                val dateCal = Calendar.getInstance().apply { time = parsedDate }
                cal.set(Calendar.YEAR, dateCal.get(Calendar.YEAR))
                cal.set(Calendar.MONTH, dateCal.get(Calendar.MONTH))
                cal.set(Calendar.DAY_OF_MONTH, dateCal.get(Calendar.DAY_OF_MONTH))
            }
        } else if (horizon == TaskHorizon.WEEKLY_WEEKEND) {
            // Jump to upcoming Saturday if not already weekend
            val day = cal.get(Calendar.DAY_OF_WEEK)
            if (day != Calendar.SATURDAY && day != Calendar.SUNDAY) {
                val daysUntilSaturday = Calendar.SATURDAY - day
                cal.add(Calendar.DAY_OF_YEAR, daysUntilSaturday)
            }
        }

        if (timeStr != null) {
            val parts = timeStr.split(":")
            val hour = parts.getOrNull(0)?.toIntOrNull()
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
            if (hour != null && hour in 0..23 && minute in 0..59) {
                cal.set(Calendar.HOUR_OF_DAY, hour)
                cal.set(Calendar.MINUTE, minute)
            }
        } else {
            cal.set(Calendar.HOUR_OF_DAY, 9)
            cal.set(Calendar.MINUTE, 0)
        }

        // If a time-only DAILY suggestion is already in the past today, bump to tomorrow
        if (dateStr == null && horizon == TaskHorizon.DAILY && cal.timeInMillis <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        return cal.timeInMillis
    }
}
