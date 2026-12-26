package com.inkwell.notes.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.inkwell.notes.data.Reminders

/** A restart drops every alarm, so the tasks are put back on the clock when the phone comes up. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        runCatching { Reminders.rescheduleAll(context, Reminders.tasksOnDisk(context)) }
    }
}
