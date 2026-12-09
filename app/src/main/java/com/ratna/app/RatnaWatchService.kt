package com.ratna.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/** Monitors charger changes and battery levels for Ratna's recorded announcements. */
class RatnaWatchService : Service() {

    private var lastLevel = -1
    private var low15Played = false
    private var low10Played = false
    private var fullAtStartupPlayed = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (!Prefs.chargeTalk(c)) return
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    low15Played = false
                    low10Played = false
                    RatnaAudio.play(c, 2)
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    RatnaAudio.play(c, 7)
                }
                Intent.ACTION_BATTERY_CHANGED -> handleBattery(c, i)
            }
        }
    }

    private fun handleBattery(c: Context, intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level < 0) return
        val pct = (level * 100) / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        if (lastLevel < 0) {
            lastLevel = pct
            if (status == BatteryManager.BATTERY_STATUS_FULL && !fullAtStartupPlayed) {
                RatnaAudio.play(c, 1)
                fullAtStartupPlayed = true
            }
            return
        }

        if (charging) {
            val crossed = listOf(20, 50, 80, 100).firstOrNull { lastLevel < it && pct >= it }
            when (crossed) {
                20 -> RatnaAudio.play(c, 3)
                50 -> RatnaAudio.play(c, 4)
                80 -> RatnaAudio.play(c, 5)
                100 -> RatnaAudio.play(c, 6)
            }
        } else {
            if (pct <= 15 && !low15Played) {
                RatnaAudio.play(c, 8)
                low15Played = true
            }
            if (pct <= 10 && !low10Played) {
                RatnaAudio.play(c, 9)
                low10Played = true
            }
        }
        lastLevel = pct
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("ratna_watch", "রত্না", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
        val n: Notification = NotificationCompat.Builder(this, "ratna_watch")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("রত্না জেগে আছে")
            .setContentText("চার্জ দিলে বা খুললে আমি জানাব")
            .setOngoing(true)
            .build()
        try {
            ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (e: Exception) {
            stopSelf()
            return
        }
        Speaker.init(applicationContext)
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        registerReceiver(receiver, f)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (_: Exception) { }
        RatnaAudio.stop()
        super.onDestroy()
    }
}
