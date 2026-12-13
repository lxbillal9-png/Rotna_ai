package com.ratna.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** AlarmManager বাজলে রিমাইন্ডার দেখায়। */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Reminders.ACTION) return
        val id = i.getLongExtra("id", -1L)
        if (id < 0) return
        val app = c.applicationContext
        val pr = goAsync()
        Thread {
            try { Reminders.fire(app, id) } catch (_: Throwable) { } finally { pr.finish() }
        }.apply { name = "Ratna-Remind"; isDaemon = true; start() }
    }
}
