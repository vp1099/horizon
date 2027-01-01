package com.example.data

import android.content.Context
import com.example.R
import com.example.util.DateTimeUtils
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val MAX_TITLE_LENGTH = 160
private const val MAX_NOTES_LENGTH = 1000
private const val MAX_SCHEDULE_MILLIS = 4102444800000L

class TaskRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to access your planner.")

    private fun userTasksCollection(uid: String) =
        db.collection("users").document(uid).collection("tasks")

    private fun userTaskLogsCollection(uid: String) =
        db.collection("users").document(uid).collection("taskLogs")

    private fun logDocumentId(taskId: String, cycleKey: String): String {
        val safeTask = taskId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val safeCycle = cycleKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return "${safeTask}_${safeCycle}".take(128)
    }

    fun observeTasks(): Flow<List<PlannerTask>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/tasks"
        emitAll(
            userTasksCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PlannerTask::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<PlannerTask>(
                            { it.statusEnum() == TaskStatus.COMPLETED },
                            { it.scheduledAtMillis ?: Long.MAX_VALUE },
                            { it.horizonEnum().ordinal },
                            { -(it.createdAt?.toDate()?.time ?: 0L) }
                        )
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTaskLogs(): Flow<List<TaskCycleLog>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/taskLogs"
        emitAll(
            userTaskLogsCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TaskCycleLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.recordedAtMillis }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addTask(
        title: String,
        notes: String,
        horizon: TaskHorizon,
        priority: TaskPriority,
        scheduledAtMillis: Long?,
        reminderEnabled: Boolean,
        repeatEnabled: Boolean = scheduledAtMillis == null && horizon.defaultRepeats,
        repeatStartDateKey: String? = null,
        repeatEndDateKey: String? = null,
        repeatDaysCsv: String? = null,
        status: TaskStatus = TaskStatus.PENDING,
        source: TaskSource = TaskSource.MANUAL
    ): Result<PlannerTask> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(MAX_TITLE_LENGTH)
            require(cleanTitle.isNotEmpty()) { "Task title cannot be empty." }
            val cleanNotes = notes.trim().take(MAX_NOTES_LENGTH)
            val safeSchedule = scheduledAtMillis?.coerceIn(0L, MAX_SCHEDULE_MILLIS)
            val effectiveRepeat = repeatEnabled && horizon.supportsAutoRepeat()
            val cleanStartKey = if (effectiveRepeat) repeatStartDateKey?.trim()?.take(16)?.ifEmpty { null } else null
            val cleanEndKey = if (effectiveRepeat) repeatEndDateKey?.trim()?.take(16)?.ifEmpty { null } else null
            val cleanDaysCsv = if (effectiveRepeat) repeatDaysCsv?.trim()?.take(20)?.ifEmpty { null } else null
            val cycleKey = if (horizon.supportsAutoRepeat()) {
                DateTimeUtils.cycleKeyFor(horizon, safeSchedule ?: System.currentTimeMillis())
            } else {
                null
            }
            val completedAt = if (status == TaskStatus.COMPLETED) System.currentTimeMillis() else null

            val docRef = userTasksCollection(uid).document()
            docPath = docRef.path

            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "title" to cleanTitle,
                "notes" to cleanNotes.ifEmpty { null },
                "horizon" to horizon.name,
                "status" to status.name,
                "priority" to priority.name,
                "scheduledAtMillis" to safeSchedule,
                "reminderEnabled" to (reminderEnabled && safeSchedule != null),
                "repeatEnabled" to effectiveRepeat,
                "repeatStartDateKey" to cleanStartKey,
                "repeatEndDateKey" to cleanEndKey,
                "repeatDaysCsv" to cleanDaysCsv,
                "currentCycleKey" to cycleKey,
                "completedAtMillis" to completedAt,
                "source" to source.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()

            val created = PlannerTask(
                id = docRef.id,
                userId = uid,
                title = cleanTitle,
                notes = cleanNotes,
                horizon = horizon.name,
                status = status.name,
                priority = priority.name,
                scheduledAtMillis = safeSchedule,
                reminderEnabled = reminderEnabled && safeSchedule != null,
                repeatEnabled = effectiveRepeat,
                repeatStartDateKey = cleanStartKey,
                repeatEndDateKey = cleanEndKey,
                repeatDaysCsv = cleanDaysCsv,
                currentCycleKey = cycleKey,
                completedAtMillis = completedAt,
                source = source.name
            )

            if (cycleKey != null && status != TaskStatus.PENDING) {
                val repDateKey = DateTimeUtils.dateKey(safeSchedule ?: System.currentTimeMillis())
                upsertCycleLog(created, cycleKey, repDateKey, status)
            }

            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addTasksBatch(drafts: List<ParsedTaskDraft>): Result<List<PlannerTask>> {
        var basePath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks"
        return try {
            val uid = requireUserId()
            val selected = drafts.filter { it.selected && it.title.isNotBlank() }
            if (selected.isEmpty()) return Result.success(emptyList())
            basePath = "users/$uid/tasks"

            val created = mutableListOf<PlannerTask>()
            val chunks = selected.chunked(400)
            for (chunk in chunks) {
                val batch = db.batch()
                for (draft in chunk) {
                    val cleanTitle = draft.title.trim().take(MAX_TITLE_LENGTH)
                    val cleanNotes = draft.notes.trim().take(MAX_NOTES_LENGTH)
                    val safeSchedule = draft.scheduledAtMillis?.coerceIn(0L, MAX_SCHEDULE_MILLIS)
                    val effectiveRepeat = draft.repeatEnabled && draft.horizon.supportsAutoRepeat()
                    val cleanStartKey = if (effectiveRepeat) draft.repeatStartDateKey?.trim()?.take(16)?.ifEmpty { null } else null
                    val cleanEndKey = if (effectiveRepeat) draft.repeatEndDateKey?.trim()?.take(16)?.ifEmpty { null } else null
                    val cleanDaysCsv = if (effectiveRepeat) draft.repeatDaysCsv?.trim()?.take(20)?.ifEmpty { null } else null
                    val cycleKey = if (draft.horizon.supportsAutoRepeat()) {
                        DateTimeUtils.cycleKeyFor(draft.horizon, safeSchedule ?: System.currentTimeMillis())
                    } else {
                        null
                    }
                    val docRef = userTasksCollection(uid).document()
                    val payload = mutableMapOf<String, Any?>(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "notes" to cleanNotes.ifEmpty { null },
                        "horizon" to draft.horizon.name,
                        "status" to TaskStatus.PENDING.name,
                        "priority" to draft.priority.name,
                        "scheduledAtMillis" to safeSchedule,
                        "reminderEnabled" to (draft.reminderEnabled && safeSchedule != null),
                        "repeatEnabled" to effectiveRepeat,
                        "repeatStartDateKey" to cleanStartKey,
                        "repeatEndDateKey" to cleanEndKey,
                        "repeatDaysCsv" to cleanDaysCsv,
                        "currentCycleKey" to cycleKey,
                        "source" to TaskSource.AI_PASTED.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }
                    batch.set(docRef, payload)
                    created += PlannerTask(
                        id = docRef.id,
                        userId = uid,
                        title = cleanTitle,
                        notes = cleanNotes,
                        horizon = draft.horizon.name,
                        status = TaskStatus.PENDING.name,
                        priority = draft.priority.name,
                        scheduledAtMillis = safeSchedule,
                        reminderEnabled = draft.reminderEnabled && safeSchedule != null,
                        repeatEnabled = effectiveRepeat,
                        repeatStartDateKey = cleanStartKey,
                        repeatEndDateKey = cleanEndKey,
                        repeatDaysCsv = cleanDaysCsv,
                        currentCycleKey = cycleKey,
                        source = TaskSource.AI_PASTED.name
                    )
                }
                batch.commit().await()
            }
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun updateTask(
        taskId: String,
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
        existingCompletedAtMillis: Long?
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks/$taskId"
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank()) { "Task ID is required." }
            val cleanTitle = title.trim().take(MAX_TITLE_LENGTH)
            require(cleanTitle.isNotEmpty()) { "Task title cannot be empty." }
            val cleanNotes = notes.trim().take(MAX_NOTES_LENGTH)
            val safeSchedule = scheduledAtMillis?.coerceIn(0L, MAX_SCHEDULE_MILLIS)
            val effectiveRepeat = repeatEnabled && horizon.supportsAutoRepeat()
            val cleanStartKey = if (effectiveRepeat) repeatStartDateKey?.trim()?.take(16)?.ifEmpty { null } else null
            val cleanEndKey = if (effectiveRepeat) repeatEndDateKey?.trim()?.take(16)?.ifEmpty { null } else null
            val cleanDaysCsv = if (effectiveRepeat) repeatDaysCsv?.trim()?.take(20)?.ifEmpty { null } else null
            val cycleKey = if (horizon.supportsAutoRepeat()) {
                DateTimeUtils.cycleKeyFor(horizon, safeSchedule ?: System.currentTimeMillis())
            } else {
                null
            }
            val completedAt = when (status) {
                TaskStatus.COMPLETED -> existingCompletedAtMillis ?: System.currentTimeMillis()
                else -> null
            }

            val docRef = userTasksCollection(uid).document(taskId)
            docPath = docRef.path
            val updates = mapOf(
                "title" to cleanTitle,
                "notes" to cleanNotes,
                "horizon" to horizon.name,
                "priority" to priority.name,
                "status" to status.name,
                "scheduledAtMillis" to safeSchedule,
                "reminderEnabled" to (reminderEnabled && safeSchedule != null),
                "repeatEnabled" to effectiveRepeat,
                "repeatStartDateKey" to cleanStartKey,
                "repeatEndDateKey" to cleanEndKey,
                "repeatDaysCsv" to cleanDaysCsv,
                "currentCycleKey" to cycleKey,
                "completedAtMillis" to completedAt,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTaskStatus(
        taskId: String,
        newStatus: TaskStatus
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks/$taskId"
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank()) { "Task ID is required." }
            val docRef = userTasksCollection(uid).document(taskId)
            docPath = docRef.path
            val completedAt = if (newStatus == TaskStatus.COMPLETED) {
                System.currentTimeMillis().coerceIn(0L, MAX_SCHEDULE_MILLIS)
            } else {
                null
            }
            docRef.update(
                mapOf(
                    "status" to newStatus.name,
                    "completedAtMillis" to completedAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertCycleLog(
        task: PlannerTask,
        cycleKey: String,
        dateKey: String,
        status: TaskStatus
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/taskLogs"
        return try {
            val uid = requireUserId()
            val logId = logDocumentId(task.id, cycleKey)
            val docRef = userTaskLogsCollection(uid).document(logId)
            docPath = docRef.path
            val recordedAt = System.currentTimeMillis().coerceIn(0L, MAX_SCHEDULE_MILLIS)
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "title" to task.title.trim().take(MAX_TITLE_LENGTH).ifEmpty { "Task" },
                        "horizon" to task.horizonEnum().name,
                        "dateKey" to dateKey.take(16),
                        "status" to status.name,
                        "recordedAtMillis" to recordedAt,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "taskId" to task.id,
                    "title" to task.title.trim().take(MAX_TITLE_LENGTH).ifEmpty { "Task" },
                    "horizon" to task.horizonEnum().name,
                    "cycleKey" to cycleKey.take(32),
                    "dateKey" to dateKey.take(16),
                    "status" to status.name,
                    "recordedAtMillis" to recordedAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Checks all auto-repeating Daily, Weekly (Sat/Sun), and Monthly tasks.
     * When a task's previous cycle is older than today's active cycle:
     * 1. Logs the previous cycle's outcome into /users/{uid}/taskLogs (idempotently).
     * 2. Resets the task to PENDING and advances scheduledAtMillis (preserving reminder time).
     */
    suspend fun rolloverExpiredTasks(
        tasks: List<PlannerTask>,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<Int> {
        var basePath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks"
        return try {
            val uid = requireUserId()
            basePath = "users/$uid/tasks"
            var refreshedCount = 0

            val todayKey = DateTimeUtils.dateKey(nowMillis)
            for (task in tasks) {
                if (task.id.isBlank()) continue
                val horizon = task.horizonEnum()
                if (!task.repeatEnabled || !horizon.supportsAutoRepeat()) continue

                // Do not roll over tasks whose recurrence window has not started yet
                if (!task.repeatStartDateKey.isNullOrBlank() && todayKey < task.repeatStartDateKey) continue

                val activeCycle = DateTimeUtils.cycleKeyFor(horizon, nowMillis) ?: continue
                val previousCycle = task.currentCycleKey?.takeIf { it.isNotBlank() }
                    ?: task.scheduledAtMillis?.let { DateTimeUtils.cycleKeyFor(horizon, it) }
                    ?: task.createdAt?.toDate()?.time?.let { DateTimeUtils.cycleKeyFor(horizon, it) }

                val pastEndDate = !task.repeatEndDateKey.isNullOrBlank() && todayKey > task.repeatEndDateKey

                if (previousCycle == null) {
                    if (pastEndDate) {
                        userTasksCollection(uid).document(task.id).update(
                            mapOf(
                                "repeatEnabled" to false,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    } else {
                        userTasksCollection(uid).document(task.id).update(
                            mapOf(
                                "currentCycleKey" to activeCycle,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    continue
                }

                if (previousCycle < activeCycle) {
                    val outcomeStatus = if (task.statusEnum() == TaskStatus.PENDING) {
                        TaskStatus.NOT_COMPLETED
                    } else {
                        task.statusEnum()
                    }
                    val repDateKey = when (horizon) {
                        TaskHorizon.DAILY -> previousCycle
                        TaskHorizon.WEEKLY_WEEKEND -> task.scheduledAtMillis?.let { DateTimeUtils.dateKey(it) }
                            ?: DateTimeUtils.dateKey(task.completedAtMillis ?: task.createdAt?.toDate()?.time ?: nowMillis)
                        TaskHorizon.MONTHLY -> task.scheduledAtMillis?.let { DateTimeUtils.dateKey(it) }
                            ?: "${previousCycle}-01"
                        TaskHorizon.LONG_TERM, TaskHorizon.LONG_LONG_TERM -> previousCycle
                    }

                    // Write historical log once per task+cycle if within the recurrence end date
                    if (task.repeatEndDateKey.isNullOrBlank() || repDateKey <= task.repeatEndDateKey) {
                        val logId = logDocumentId(task.id, previousCycle)
                        val logRef = userTaskLogsCollection(uid).document(logId)
                        if (!logRef.get().await().exists()) {
                            logRef.set(
                                mapOf(
                                    "userId" to uid,
                                    "taskId" to task.id,
                                    "title" to task.title.trim().take(MAX_TITLE_LENGTH).ifEmpty { "Task" },
                                    "horizon" to horizon.name,
                                    "cycleKey" to previousCycle.take(32),
                                    "dateKey" to repDateKey.take(16),
                                    "status" to outcomeStatus.name,
                                    "recordedAtMillis" to nowMillis.coerceIn(0L, MAX_SCHEDULE_MILLIS),
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                    }

                    val nextScheduled = if (pastEndDate) {
                        null
                    } else {
                        DateTimeUtils.advanceScheduleToCurrentCycle(
                            horizon = horizon,
                            previousScheduledMillis = task.scheduledAtMillis,
                            nowMillis = nowMillis,
                            repeatStartDateKey = task.repeatStartDateKey,
                            repeatEndDateKey = task.repeatEndDateKey,
                            repeatDaysCsv = task.repeatDaysCsv
                        )?.coerceIn(0L, MAX_SCHEDULE_MILLIS)
                    }

                    val rangeEnded = pastEndDate || (task.scheduledAtMillis != null && nextScheduled == null)
                    if (rangeEnded) {
                        // Recurrence range has finished — turn off auto-repeat without resetting past end date
                        userTasksCollection(uid).document(task.id).update(
                            mapOf(
                                "repeatEnabled" to false,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    } else {
                        userTasksCollection(uid).document(task.id).update(
                            mapOf(
                                "status" to TaskStatus.PENDING.name,
                                "currentCycleKey" to activeCycle,
                                "scheduledAtMillis" to nextScheduled,
                                "completedAtMillis" to null,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                        refreshedCount++
                    }
                }
            }
            Result.success(refreshedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(taskId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks/$taskId"
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank()) { "Task ID is required." }
            val docRef = userTasksCollection(uid).document(taskId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
