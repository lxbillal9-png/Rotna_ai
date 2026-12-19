package com.ratna.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** ইনকামিং এআই কল: রিং + ভাইব্রেশন + ফুল-স্ক্রিন নোটিফিকেশন; কল চলার সময় ফোরগ্রাউন্ডে ধরে রাখে। */
class AiCallService : Service() {
    companion object {
        const val CH = "ratna_aicall"
        const val ACT_RING = "com.ratna.app.AICALL_RING"
        const val ACT_DECLINE = "com.ratna.app.AICALL_DECLINE"
        const val ACT_ACTIVE = "com.ratna.app.AICALL_ACTIVE"
        const val ACT_END = "com.ratna.app.AICALL_END"
        const val NOTIF_ID = 7771
        const val RING_MS = 45_000L
        @Volatile var ringingId = -1L
        @Volatile var activeId = -1L

        fun ensureChannel(c: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            try {
                val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(NotificationChannel(CH, "রত্নার ইনকামিং কল", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "রত্না নিজে থেকে কল করলে"
                    setSound(null, null)            // রিং আমরা নিজে বাজাই
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                })
            } catch (_: Throwable) { }
        }

        /** Android 14+ এ ফুল-স্ক্রিন ইনটেন্ট অনুমতি ব্যবহারকারী বন্ধ রাখতে পারে */
        fun canFullScreen(c: Context): Boolean {
            if (Build.VERSION.SDK_INT < 34) return true
            return try { (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).canUseFullScreenIntent() } catch (_: Throwable) { true }
        }

        fun ring(c: Context, id: Long, title: String) {
            val i = Intent(c, AiCallService::class.java).setAction(ACT_RING).putExtra("id", id).putExtra("title", title)
            try { ContextCompat.startForegroundService(c, i) } catch (_: Throwable) { fallbackNotify(c, id, title) }
        }

        fun decline(c: Context) { try { c.startService(Intent(c, AiCallService::class.java).setAction(ACT_DECLINE)) } catch (_: Throwable) { } }
        fun active(c: Context, id: Long) { try { ContextCompat.startForegroundService(c, Intent(c, AiCallService::class.java).setAction(ACT_ACTIVE).putExtra("id", id)) } catch (_: Throwable) { } }
        fun end(c: Context) { try { c.startService(Intent(c, AiCallService::class.java).setAction(ACT_END)) } catch (_: Throwable) { } }

        private fun activityIntent(c: Context, id: Long, title: String, answer: Boolean, endCall: Boolean = false) =
            Intent(c, AiCallActivity::class.java).putExtra("id", id).putExtra("title", title)
                .putExtra("answer", answer).putExtra("end", endCall)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        private fun pi(c: Context, req: Int, i: Intent) =
            PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        fun ringNotification(c: Context, id: Long, title: String): Notification {
            ensureChannel(c)
            val full = pi(c, 7701, activityIntent(c, id, title, false))
            val answer = pi(c, 7702, activityIntent(c, id, title, true))
            val decline = PendingIntent.getService(c, 7703, Intent(c, AiCallService::class.java).setAction(ACT_DECLINE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            return NotificationCompat.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("রত্না তোমাকে কল করছে...")
                .setContentText(if (title.isBlank()) "ইনকামিং এআই ভয়েস কল" else title)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true).setAutoCancel(false)
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .addAction(0, "ধরো", answer)
                .addAction(0, "কাটো", decline)
                .setTimeoutAfter(RING_MS + 5_000L)
                .build()
        }

        fun ongoingNotification(c: Context, id: Long, title: String): Notification {
            ensureChannel(c)
            val open = pi(c, 7704, activityIntent(c, id, title, false))
            val endPi = pi(c, 7705, activityIntent(c, id, title, false, true))
            return NotificationCompat.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("রত্নার সাথে কল চলছে")
                .setContentText("ফিরতে ট্যাপ করুন")
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true).setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(0, "কল শেষ", endPi)
                .build()
        }

        /** ফোরগ্রাউন্ড সার্ভিস শুরু করা না গেলে অন্তত ফুল-স্ক্রিন নোটিফিকেশন */
        private fun fallbackNotify(c: Context, id: Long, title: String) {
            try {
                if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) return
                NotificationManagerCompat.from(c).notify(NOTIF_ID, ringNotification(c, id, title))
            } catch (_: SecurityException) { } catch (_: Throwable) { }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private var currentTitle = ""
    private val timeoutRun = Runnable { onRingTimeout() }

    override fun onBind(i: Intent?): IBinder? = null

    private fun fgType(mic: Boolean): Int = when {
        Build.VERSION.SDK_INT >= 30 ->
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or (if (mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
        Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        else -> 0
    }

    private fun goForeground(n: Notification, mic: Boolean) {
        try { ServiceCompat.startForeground(this, NOTIF_ID, n, fgType(mic)) }
        catch (_: Throwable) {
            // মাইক্রোফোন টাইপ অনুমতি ছাড়া ব্যর্থ হতে পারে — শুধু মিডিয়া টাইপে চেষ্টা
            try { ServiceCompat.startForeground(this, NOTIF_ID, n, fgType(false)) } catch (_: Throwable) { stopSelf() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) { stopSelf(); return START_NOT_STICKY }
        when (intent.action) {
            ACT_RING -> {
                val id = intent.getLongExtra("id", -1L)
                val title = intent.getStringExtra("title").orEmpty()
                // startForegroundService-এর পর ৫ সেকেন্ডের মধ্যে startForeground বাধ্যতামূলক — তাই আগে সেটাই
                val busy = activeId >= 0 || (ringingId >= 0 && ringingId != id)
                if (busy) {
                    goForeground(if (activeId >= 0) ongoingNotification(this, activeId, currentTitle) else ringNotification(this, ringingId, currentTitle), activeId >= 0)
                    AiCalls.markResult(this, id, "busy")
                    return START_NOT_STICKY
                }
                if (ringingId == id) { goForeground(ringNotification(this, id, title), false); return START_NOT_STICKY }
                ringingId = id; currentTitle = title
                goForeground(ringNotification(this, id, title), false)
                startRinging()
                main.removeCallbacks(timeoutRun)
                main.postDelayed(timeoutRun, RING_MS)
            }
            ACT_DECLINE -> {
                val id = ringingId
                stopRinging()
                if (id >= 0) AiCalls.markResult(this, id, "declined")
                ringingId = -1
                finishService()
            }
            ACT_ACTIVE -> {
                val id = intent.getLongExtra("id", ringingId)
                stopRinging()
                ringingId = -1; activeId = id
                goForeground(ongoingNotification(this, id, currentTitle), true)
                AiCalls.markResult(this, id, "answered")
            }
            ACT_END -> {
                stopRinging()
                ringingId = -1; activeId = -1
                finishService()
            }
            else -> { if (ringingId < 0 && activeId < 0) stopSelf() }
        }
        return START_NOT_STICKY
    }

    private fun onRingTimeout() {
        val id = ringingId
        if (id < 0) return
        stopRinging()
        ringingId = -1
        AiCalls.markResult(this, id, "missed")
        Notifier.show(this, Notifier.CH_REMIND, 7800 + (id % 90).toInt(), "মিসড কল — রত্না", "তুমি কলটা ধরোনি" + if (currentTitle.isNotBlank()) " ($currentTitle)" else "")
        AgentLog.add(this, "aicall", "মিসড এআই কল", currentTitle.take(40), "FAILED")
        finishService()
    }

    private fun finishService() {
        main.removeCallbacks(timeoutRun)
        try { stopForeground(true) } catch (_: Throwable) { }
        try { NotificationManagerCompat.from(this).cancel(NOTIF_ID) } catch (_: Throwable) { }
        stopSelf()
    }

    private fun startRinging() {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(this, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        } catch (_: Throwable) { }
        try {
            @Suppress("DEPRECATION")
            val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0))
        } catch (_: Throwable) { }
    }

    private fun stopRinging() {
        main.removeCallbacks(timeoutRun)
        try { ringtone?.stop() } catch (_: Throwable) { }
        ringtone = null
        try {
            @Suppress("DEPRECATION")
            val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            v?.cancel()
        } catch (_: Throwable) { }
    }

    override fun onDestroy() {
        stopRinging()
        ringingId = -1; activeId = -1
        super.onDestroy()
    }
}
