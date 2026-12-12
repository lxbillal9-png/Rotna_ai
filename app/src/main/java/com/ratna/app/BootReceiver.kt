package com.ratna.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) {
            try { ContextCompat.startForegroundService(c, Intent(c, RatnaWatchService::class.java)) } catch (_: Exception) { }
        }
    }
}
