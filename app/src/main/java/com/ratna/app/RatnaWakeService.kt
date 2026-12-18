package com.ratna.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * "হে রত্না" জাগানো: ফোন লক থাকলেও কান পেতে থাকে। নাম শুনলেই লাইভ কথোপকথন চালু করে।
 * (Android-এর on-device SpeechRecognizer দিয়ে; অনলাইন recognition-এ fallback করে না।)
 */
class RatnaWakeService : Service() {

    companion object {
        @Volatile var instance: RatnaWakeService? = null
        fun isRunning() = instance != null
        fun start(ctx: Context) {
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, RatnaWakeService::class.java)) } catch (_: Exception) { }
        }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, RatnaWakeService::class.java)) }
        /** লাইভ কথোপকথন চলার সময় মাইক ছেড়ে দেয়, শেষ হলে আবার শোনে */
        fun pause() { instance?.setPaused(true) }
        fun resume() { instance?.setPaused(false) }

        private val keys = listOf("রত্না", "রতনা", "রত্ না", "ratna", "rotna", "ratnaa")
    }

    private val main = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var paused = false
    private var stopped = false
    private var lock: PowerManager.WakeLock? = null
    private var beepMuted = false
    private var lastTrigger = 0L
    /** শেষ recognizer ঘটনার সময় — watchdog দেখে শোনা আটকে গেছে কিনা */
    @Volatile private var lastActivity = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            Prefs.setWakeWord(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        instance = this
        foreground()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
            Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            RatnaState.system("\"হে রত্না\" চালু হয়নি: মাইক্রোফোনের অনুমতি দিন এবং ফোনে অফলাইন বাংলা ভয়েস প্যাক চালু/ইনস্টল করুন")
            stopSelf()
            return START_NOT_STICKY
        }
        stopped = false
        paused = RatnaLiveService.instance != null
        main.removeCallbacks(watchdogRun)
        main.postDelayed(watchdogRun, 10_000)
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            if (lock == null) lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ratna:wakeword").apply { acquire() }
        } catch (_: Exception) { }
        if (!paused) cycle(0)
        return START_NOT_STICKY
    }

    private fun foreground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("ratna_wake", "হে রত্না", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 20, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 21, Intent(this, RatnaWakeService::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, "ratna_wake")
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("\"হে রত্না\" বললেই জাগবে")
            .setContentText("লক স্ক্রিনেও শুনছে — বন্ধ করতে নিচের বোতাম")
            .setContentIntent(open)
            .addAction(0, "বন্ধ করো", stop)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        try { ServiceCompat.startForeground(this, 21, n, type) } catch (_: Exception) { stopSelf() }
    }

    // ---------------- শোনার চক্র ----------------
    private val cycleRun = Runnable { startListening() }

    /**
     * Watchdog: recognizer মাঝে মাঝে কোনো callback (result/error) না দিয়েই আটকে যায় —
     * তখন "হে রত্না" চিরদিনের জন্য মরে যেত (আগের audit finding)। ২৫ সেকেন্ড কোনো
     * ঘটনা না এলে শোনার চক্র নতুন করে শুরু হয়।
     */
    private val watchdogRun = object : Runnable {
        override fun run() {
            if (stopped) return
            if (!paused && lastActivity > 0 &&
                SystemClock.elapsedRealtime() - lastActivity > 25_000) {
                lastActivity = SystemClock.elapsedRealtime()
                cycle(0)
            }
            main.postDelayed(this, 10_000)
        }
    }

    private fun cycle(delay: Long) {
        main.removeCallbacks(cycleRun)
        main.postDelayed(cycleRun, delay)
    }

    private fun startListening() {
        if (stopped || paused) return
        destroyRec()
        try {
            if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                RatnaState.system("অফলাইন ভয়েস রিকগনিশন এই ফোনে প্রস্তুত নেই; অনলাইন fallback বন্ধ রাখা হয়েছে")
                stopSelf()
                return
            }
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            r.setRecognitionListener(listener)
            rec = r
            muteBeep(true)
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            // আঞ্চলিক ভাষা চালু থাকলে শনাক্তকরণে সেই ভাষার কমান্ড/মূল শব্দের biasing (Android 13+)
            if (Build.VERSION.SDK_INT >= 33) {
                val bias = Regional.sttBiasWords(this)
                if (bias.isNotEmpty()) i.putExtra("android.speech.extra.BIASING_STRINGS", bias)
            }
            lastActivity = SystemClock.elapsedRealtime()
            r.startListening(i)
        } catch (_: Exception) { cycle(3000) }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) { lastActivity = SystemClock.elapsedRealtime() }
        override fun onBeginningOfSpeech() { lastActivity = SystemClock.elapsedRealtime() }
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, b: Bundle?) {}
        override fun onPartialResults(b: Bundle?) { lastActivity = SystemClock.elapsedRealtime(); check(b) }
        override fun onResults(b: Bundle?) { lastActivity = SystemClock.elapsedRealtime(); if (!check(b)) cycle(150) }
        override fun onError(e: Int) {
            lastActivity = SystemClock.elapsedRealtime()
            when (e) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> stopSelf()
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> cycle(150)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> cycle(1500)
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> cycle(4000)
                else -> cycle(1200)
            }
        }
    }

    private fun norm(s: String): String {
        val sb = StringBuilder()
        for (ch in s.lowercase()) {
            val t = Character.getType(ch)
            if (ch.isLetterOrDigit() || t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt()) sb.append(ch)
        }
        return sb.toString()
    }

    private fun check(b: Bundle?): Boolean {
        val l = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return false
        for (t in l) {
            val n = norm(t)
            if (keys.any { n.contains(norm(it)) }) { onWake(); return true }
        }
        return false
    }

    private fun onWake() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTrigger < 4000) return
        lastTrigger = now
        paused = true
        destroyRec()
        muteBeep(false)
        try { ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_ACK, 220) } catch (_: Exception) { }
        try {
            RatnaLiveService.start(this, "ব্যবহারকারী 'হে রত্না' বলে তোমাকে ডেকেছে। শুধু এক-দুই শব্দে সাড়া দাও, যেমন 'জি, বলুন'।")
        } catch (_: Exception) { alertFallback() }
        // শুরু না হলে (ব্যাকগ্রাউন্ড-নিষেধ) নোটিফিকেশন দিয়ে ডাকা + আবার শোনা
        main.postDelayed({
            if (!stopped && RatnaLiveService.instance == null) { alertFallback(); setPaused(false) }
        }, 3000)
    }

    private fun alertFallback() {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel("ratna_wake_alert", "রত্না ডাকছে", NotificationManager.IMPORTANCE_HIGH))
            }
            val pi = PendingIntent.getActivity(this, 22,
                Intent(this, MainActivity::class.java).putExtra("wake", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(this, "ratna_wake_alert")
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("জি, বলুন")
                .setContentText("চাপুন — রত্না শুনতে শুরু করবে")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(22, n)
        } catch (_: Exception) { }
    }

    fun setPaused(p: Boolean) {
        main.post {
            paused = p
            if (p) { destroyRec(); muteBeep(false) } else if (!stopped) cycle(700)
        }
    }

    private fun muteBeep(on: Boolean) {
        if (beepMuted == on) return
        try {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
            beepMuted = on
        } catch (_: Exception) { }
    }

    private fun destroyRec() {
        try { rec?.cancel() } catch (_: Exception) { }
        try { rec?.destroy() } catch (_: Exception) { }
        rec = null
    }

    override fun onDestroy() {
        stopped = true
        main.removeCallbacksAndMessages(null)
        destroyRec()
        muteBeep(false)
        try { lock?.let { if (it.isHeld) it.release() } } catch (_: Exception) { }
        lock = null
        if (instance === this) instance = null
        super.onDestroy()
    }
}
