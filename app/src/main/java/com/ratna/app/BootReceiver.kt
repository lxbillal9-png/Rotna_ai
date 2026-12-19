package com.ratna.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val act = i.action
        if (act == Intent.ACTION_BOOT_COMPLETED) {
            try { ContextCompat.startForegroundService(c, Intent(c, RatnaWatchService::class.java)) } catch (_: Exception) { }
        }
        // রিবুট/অ্যাপ-আপডেট/সময়-বদলের পর রিমাইন্ডার আবার বসানো (Android অ্যালার্ম মুছে দেয়)
        if (act == Intent.ACTION_BOOT_COMPLETED || act == Intent.ACTION_MY_PACKAGE_REPLACED ||
            act == Intent.ACTION_TIMEZONE_CHANGED || act == Intent.ACTION_TIME_CHANGED) {
            val app = c.applicationContext
            val pr = goAsync()
            Thread {
                try { Reminders.rescheduleAll(app); AiCalls.rescheduleAll(app); AgentWorker.syncPeriodic(app) } catch (_: Throwable) { } finally { pr.finish() }
            }.apply { isDaemon = true; start() }
        }
    }
}
