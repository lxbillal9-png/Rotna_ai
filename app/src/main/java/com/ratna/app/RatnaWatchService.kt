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

/** ব্যাকগ্রাউন্ডে জেগে থেকে চার্জ দেওয়া/খোলার খবর কণ্ঠে বলে। */
class RatnaWatchService : Service() {

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (!Prefs.chargeTalk(c)) return
            val bm = c.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED -> Speaker.speak(
                    c.applicationContext,
                    "সোনা, চার্জ দিয়েছ, ধন্যবাদ। এখন আমার একটু আরাম লাগছে। ব্যাটারি এখন $pct শতাংশ।"
                )
                Intent.ACTION_POWER_DISCONNECTED -> Speaker.speak(
                    c.applicationContext,
                    "চার্জ খুলে ফেললে সোনা? ব্যাটারি এখন $pct শতাংশ। দরকার হলে আবার চার্জ দিও।"
                )
            }
        }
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
        }
        registerReceiver(receiver, f)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (e: Exception) { }
        super.onDestroy()
    }
}
