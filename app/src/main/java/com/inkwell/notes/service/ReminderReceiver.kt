package com.inkwell.notes.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.inkwell.notes.MainActivity
import com.inkwell.notes.R
import com.inkwell.notes.data.Reminders

/** Fires at the moment a task is due and puts one notification in the shade. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "مهمة" }
        if (id.isEmpty()) return
        // No permission means no notification, and nothing else to do: the alarm has done its job.
        if (!Reminders.notificationsAllowed(context)) return
        Reminders.ensureChannel(context)

        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_ink_check)
            .setContentTitle(title)
            .setContentText("ميعاد المهمة دلوقتي")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()

        runCatching { NotificationManagerCompat.from(context).notify(id.hashCode(), notification) }
    }

    companion object {
        const val EXTRA_ID = "task_id"
        const val EXTRA_TITLE = "task_title"
    }
}
