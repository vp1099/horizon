package com.example.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.PlannerTask
import com.example.data.TaskStatus
import org.json.JSONArray
import org.json.JSONObject

object TaskReminderScheduler {

    const val CHANNEL_ID = "horizon_task_reminders"
    const val EXTRA_TASK_ID = "extra_task_id"
    const val EXTRA_TASK_TITLE = "extra_task_title"
    const val EXTRA_TASK_NOTES = "extra_task_notes"
    const val EXTRA_TASK_HORIZON = "extra_task_horizon"

    private const val TAG = "TaskReminderScheduler"
    private const val PREFS_NAME = "horizon_scheduled_reminders"
    private const val KEY_REMINDERS = "reminders_json"

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                enableVibration(true)
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    fun scheduleReminder(context: Context, task: PlannerTask) {
        val triggerAt = task.scheduledAtMillis ?: return
        if (!task.reminderEnabled || task.statusEnum() != TaskStatus.PENDING || task.id.isBlank()) {
            cancelReminder(context, task.id)
            return
        }
        if (triggerAt <= System.currentTimeMillis()) {
            removeFromCache(context, task.id)
            return
        }

        ensureNotificationChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildReminderPendingIntent(
            context = context,
            taskId = task.id,
            title = task.title,
            notes = task.notes,
            horizonLabel = task.horizonEnum().label
        )

        try {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
            saveToCache(context, task)
        } catch (se: SecurityException) {
            Log.w(TAG, "Exact alarm denied; falling back to inexact Doze-safe alarm", se)
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent
            )
            saveToCache(context, task)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule reminder for task ${task.id}", e)
        }
    }

    fun cancelReminder(context: Context, taskId: String) {
        if (taskId.isBlank()) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val intent = Intent(context, TaskReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager?.cancel(pendingIntent)
        removeFromCache(context, taskId)
    }

    fun syncReminders(context: Context, tasks: List<PlannerTask>) {
        val now = System.currentTimeMillis()
        val cachedIds = readCachedReminders(context).map { it.taskId }.toSet()
        val activeIds = mutableSetOf<String>()

        for (task in tasks) {
            val scheduled = task.scheduledAtMillis
            if (task.reminderEnabled &&
                task.statusEnum() == TaskStatus.PENDING &&
                scheduled != null &&
                scheduled > now &&
                task.id.isNotBlank()
            ) {
                activeIds += task.id
                scheduleReminder(context, task)
            }
        }

        // Cancel stale alarms no longer active
        for (staleId in cachedIds - activeIds) {
            cancelReminder(context, staleId)
        }
    }

    fun rescheduleFromCache(context: Context) {
        val now = System.currentTimeMillis()
        val cached = readCachedReminders(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        ensureNotificationChannel(context)

        val kept = JSONArray()
        for (item in cached) {
            if (item.triggerAtMillis <= now) continue
            val pendingIntent = buildReminderPendingIntent(
                context = context,
                taskId = item.taskId,
                title = item.title,
                notes = item.notes,
                horizonLabel = item.horizonLabel
            )
            try {
                val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    alarmManager.canScheduleExactAlarms()
                } else {
                    true
                }
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        item.triggerAtMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        item.triggerAtMillis,
                        pendingIntent
                    )
                }
                kept.put(item.toJson())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to reschedule reminder on boot: ${item.taskId}", e)
            }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REMINDERS, kept.toString())
            .apply()
    }

    fun showNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        horizonLabel: String
    ) {
        ensureNotificationChannel(context)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_horizon)
            .setContentTitle(title)
            .setContentText(body.ifBlank { "Scheduled $horizonLabel task" })
            .setSubText(horizonLabel)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.ifBlank { "Time to work on your $horizonLabel task." }))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (se: SecurityException) {
            Log.w(TAG, "Notification permission not granted", se)
        }
    }

    private fun buildReminderPendingIntent(
        context: Context,
        taskId: String,
        title: String,
        notes: String,
        horizonLabel: String
    ): PendingIntent {
        val intent = Intent(context, TaskReminderReceiver::class.java).apply {
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TASK_TITLE, title)
            putExtra(EXTRA_TASK_NOTES, notes)
            putExtra(EXTRA_TASK_HORIZON, horizonLabel)
        }
        return PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private data class CachedReminder(
        val taskId: String,
        val title: String,
        val notes: String,
        val horizonLabel: String,
        val triggerAtMillis: Long
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("taskId", taskId)
            put("title", title)
            put("notes", notes)
            put("horizonLabel", horizonLabel)
            put("triggerAtMillis", triggerAtMillis)
        }
    }

    private fun readCachedReminders(context: Context): List<CachedReminder> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_REMINDERS, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { idx ->
                val obj = array.optJSONObject(idx) ?: return@mapNotNull null
                val id = obj.optString("taskId")
                if (id.isBlank()) return@mapNotNull null
                CachedReminder(
                    taskId = id,
                    title = obj.optString("title"),
                    notes = obj.optString("notes"),
                    horizonLabel = obj.optString("horizonLabel", "Daily"),
                    triggerAtMillis = obj.optLong("triggerAtMillis", 0L)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveToCache(context: Context, task: PlannerTask) {
        val trigger = task.scheduledAtMillis ?: return
        val existing = readCachedReminders(context).filter { it.taskId != task.id }
        val updated = existing + CachedReminder(
            taskId = task.id,
            title = task.title,
            notes = task.notes,
            horizonLabel = task.horizonEnum().label,
            triggerAtMillis = trigger
        )
        val array = JSONArray()
        updated.forEach { array.put(it.toJson()) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REMINDERS, array.toString())
            .apply()
    }

    private fun removeFromCache(context: Context, taskId: String) {
        val filtered = readCachedReminders(context).filter { it.taskId != taskId }
        val array = JSONArray()
        filtered.forEach { array.put(it.toJson()) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REMINDERS, array.toString())
            .apply()
    }
}
