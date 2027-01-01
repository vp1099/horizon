package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TaskReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_ID).orEmpty()
        val title = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_TITLE) ?: "Horizon Reminder"
        val notes = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_NOTES).orEmpty()
        val horizon = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_HORIZON) ?: "Daily"

        TaskReminderScheduler.showNotification(
            context = context,
            notificationId = if (taskId.isNotBlank()) taskId.hashCode() else (System.currentTimeMillis() and 0xFFFF).toInt(),
            title = title,
            body = notes,
            horizonLabel = horizon
        )
    }
}
