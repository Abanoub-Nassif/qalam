package com.inkwell.notes.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.inkwell.notes.service.ReminderReceiver
import java.io.File

/**
 * One alarm per open task, fired as a notification at the moment the task is due.
 *
 * The alarm is inexact (`setAndAllowWhileIdle`), which is what a reminder for a note-taking app
 * needs: it never asks for the exact-alarm permission, and the system may move it by a few minutes
 * when the phone is dozing, which is the right trade for a task list.
 */
object Reminders {

    const val CHANNEL = "tasks"

    fun shouldNotify(task: TaskItem, now: Long): Boolean = !task.done && task.dueAt > now

    fun schedule(context: Context, task: TaskItem) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingIntent(context, task)
        if (!shouldNotify(task, System.currentTimeMillis())) {
            alarms.cancel(pending)
            return
        }
        runCatching { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, task.dueAt, pending) }
    }

    fun cancel(context: Context, taskId: String) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        alarms.cancel(pendingIntent(context, TaskItem(id = taskId, title = "")))
    }

    /** Puts every open task back on the clock: after a restart, or after a bulk change. */
    fun rescheduleAll(context: Context, tasks: List<TaskItem>) {
        for (task in tasks) schedule(context, task)
    }

    fun tasksOnDisk(context: Context): List<TaskItem> =
        runCatching { TaskStore(File(context.filesDir, "tasks")).all() }.getOrDefault(emptyList())

    fun notificationsAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "تذكير المهام", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "تنبيه في ميعاد كل مهمة"
            }
        )
    }

    private fun pendingIntent(context: Context, task: TaskItem): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra(ReminderReceiver.EXTRA_ID, task.id)
            .putExtra(ReminderReceiver.EXTRA_TITLE, task.title)
        // The id is the request code, so each task has exactly one alarm that a re-schedule replaces.
        return PendingIntent.getBroadcast(
            context,
            task.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
