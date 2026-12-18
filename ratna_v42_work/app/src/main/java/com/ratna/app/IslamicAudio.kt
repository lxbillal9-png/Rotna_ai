package com.ratna.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * তিলাওয়াত অডিও: আসল ক্বারির রেকর্ডিং Islamic Network CDN থেকে stream হয়
 * (ব্যক্তিগত/শিক্ষামূলক ব্যবহার; ক্বারির নাম UI-তে দেখানো হয়)। কোনো কণ্ঠ-অনুকরণ নয়।
 * ডাউনলোড করা আয়াত filesDir/islamic_audio-তে থাকে — পরে অফলাইনে বাজে।
 * বাংলা অর্থ/হাদিস পড়া হয় ফোনের TTS দিয়ে (RegionalTts) — সেটি ক্বারির কণ্ঠ নয়।
 */
object IslamicAudio {

    data class Track(val surah: Int, val ayah: Int, val global: Int)

    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var queue: List<Track> = emptyList()
    private var index: Int = -1
    @Volatile var qariId: String = IslamicCore.QARI_ID[0]
    @Volatile var speed: Float = 1.0f
    @Volatile var playing: Boolean = false
        private set
    @Volatile var current: Track? = null
        private set
    /** UI হালনাগাদের জন্য (main thread-এ ডাকা হয়) */
    @Volatile var listener: ((Track?, Boolean, String?) -> Unit)? = null

    private fun notifyUi(error: String? = null) {
        val t = current; val p = playing
        main.post { listener?.invoke(t, p, error) }
    }

    fun qariName(): String {
        val i = IslamicCore.QARI_ID.indexOf(qariId)
        return if (i >= 0) IslamicCore.QARI_BN[i] else qariId
    }

    private fun cacheFile(c: Context, global: Int): File =
        File(File(c.filesDir, "islamic_audio/$qariId").apply { mkdirs() }, "$global.mp3")

    fun isDownloaded(c: Context, global: Int): Boolean =
        cacheFile(c, global).let { it.exists() && it.length() > 0 }

    fun downloadedCount(c: Context): Int =
        File(c.filesDir, "islamic_audio/$qariId").listFiles()?.count { it.length() > 0 } ?: 0

    /** সূরার সব আয়াতের তিলাওয়াত পরপর বাজায় (startAyah থেকে) */
    fun playSurah(c: Context, surah: Int, startAyah: Int = 1) {
        val tracks = ArrayList<Track>()
        val count = IslamicCore.ayahCount(surah)
        for (a in startAyah.coerceIn(1, count)..count) {
            tracks.add(Track(surah, a, IslamicCore.globalOf(surah, a)))
        }
        playQueue(c, tracks, 0)
    }

    fun playAyah(c: Context, surah: Int, ayah: Int) {
        playQueue(c, listOf(Track(surah, ayah, IslamicCore.globalOf(surah, ayah))), 0)
    }

    fun playQueue(c: Context, tracks: List<Track>, start: Int) {
        if (tracks.isEmpty()) return
        // ক্বারি তিলাওয়াত শুরু হলে রত্নার কণ্ঠে পাঠ থামে — দুটো একসঙ্গে বাজে না
        IslamicVoiceReader.stop()
        queue = tracks
        startService(c)
        playAt(c.applicationContext, start.coerceIn(0, tracks.lastIndex))
    }

    private fun playAt(app: Context, i: Int) {
        if (i !in queue.indices) { stop(app); return }
        index = i
        val track = queue[i]
        current = track
        releasePlayer()
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            val cached = cacheFile(app, track.global)
            if (cached.exists() && cached.length() > 0) mp.setDataSource(cached.absolutePath)
            else mp.setDataSource(IslamicCore.ayahAudioUrl(qariId, track.global))
            mp.setOnPreparedListener {
                try {
                    if (Build.VERSION.SDK_INT >= 23 && speed != 1.0f) {
                        it.playbackParams = it.playbackParams.setSpeed(speed)
                    }
                } catch (_: Throwable) { }
                it.start()
                playing = true
                IslamicDb.touchRecent(app, "ayah", "${track.surah}:${track.ayah}",
                    "সূরা ${IslamicCore.SURAH_BN[track.surah - 1]} ${track.surah}:${track.ayah}")
                IslamicAudioService.refresh(app)
                notifyUi()
            }
            mp.setOnCompletionListener {
                if (index + 1 < queue.size) playAt(app, index + 1)
                else { playing = false; notifyUi(); IslamicAudioService.refresh(app) }
            }
            mp.setOnErrorListener { _, _, _ ->
                playing = false
                notifyUi("তিলাওয়াত বাজানো গেল না (ইন্টারনেট আছে কিনা দেখুন, বা আগে ডাউনলোড করুন)")
                true
            }
            mp.prepareAsync()
        } catch (_: Throwable) {
            playing = false
            notifyUi("তিলাওয়াত বাজানো গেল না")
        }
    }

    fun pause() {
        try { if (player?.isPlaying == true) player?.pause() } catch (_: Throwable) { }
        playing = false; notifyUi()
    }

    fun resume(c: Context) {
        val mp = player
        if (mp != null && current != null) {
            try { mp.start(); playing = true; notifyUi(); return } catch (_: Throwable) { }
        }
        current?.let { playQueue(c, queue.ifEmpty { listOf(it) }, index.coerceAtLeast(0)) }
    }

    fun toggle(c: Context) = if (playing) pause() else resume(c)

    fun next(c: Context) {
        if (index + 1 < queue.size) playAt(c.applicationContext, index + 1)
        else current?.let {
            val g = it.global + 1
            if (g <= IslamicCore.TOTAL_AYAHS) {
                IslamicDb.io.execute {
                    val a = IslamicDb.ayahByGlobal(c, g)
                    if (a != null) main.post { playSurah(c, a.surah, a.ayah) }
                }
            }
        }
    }

    fun previous(c: Context) {
        if (index > 0) playAt(c.applicationContext, index - 1)
        else current?.let {
            val g = it.global - 1
            if (g >= 1) {
                IslamicDb.io.execute {
                    val a = IslamicDb.ayahByGlobal(c, g)
                    if (a != null) main.post { playAyah(c, a.surah, a.ayah) }
                }
            }
        }
    }

    fun replay(c: Context) {
        if (queue.isNotEmpty() && index in queue.indices) playAt(c.applicationContext, index)
        else current?.let { playAyah(c, it.surah, it.ayah) }
    }

    fun setSpeed(c: Context, s: Float) {
        speed = s.coerceIn(0.5f, 2.0f)
        try {
            val mp = player
            if (mp != null && Build.VERSION.SDK_INT >= 23) {
                val wasPlaying = mp.isPlaying
                mp.playbackParams = mp.playbackParams.setSpeed(speed)
                if (!wasPlaying) mp.pause()
            }
        } catch (_: Throwable) { }
        notifyUi()
    }

    fun stop(c: Context) {
        releasePlayer()
        playing = false
        queue = emptyList(); index = -1
        RegionalTts.stop()
        try { c.stopService(Intent(c, IslamicAudioService::class.java)) } catch (_: Throwable) { }
        notifyUi()
    }

    private fun releasePlayer() {
        try { player?.stop() } catch (_: Throwable) { }
        try { player?.release() } catch (_: Throwable) { }
        player = null
    }

    private fun startService(c: Context) {
        try {
            val i = Intent(c, IslamicAudioService::class.java)
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        } catch (_: Throwable) { }
    }

    /** একটি সূরার সব আয়াতের অডিও ডাউনলোড (blocking; ব্যাকগ্রাউন্ডে ডাকুন)। ফেরত: সফল সংখ্যা */
    fun downloadSurah(c: Context, surah: Int, onProgress: ((Int, Int) -> Unit)? = null): Int {
        val count = IslamicCore.ayahCount(surah)
        var ok = 0
        for (a in 1..count) {
            val g = IslamicCore.globalOf(surah, a)
            val f = cacheFile(c, g)
            if (f.exists() && f.length() > 0) { ok++; onProgress?.invoke(ok, count); continue }
            try {
                val con = URL(IslamicCore.ayahAudioUrl(qariId, g)).openConnection() as HttpURLConnection
                con.connectTimeout = 20000; con.readTimeout = 60000
                con.setRequestProperty("User-Agent", "RatnaAI-IslamicLibrary")
                if (con.responseCode !in 200..299) throw IllegalStateException("HTTP ${con.responseCode}")
                val tmp = File(f.parentFile, "$g.tmp")
                con.inputStream.use { ins -> tmp.outputStream().use { ins.copyTo(it) } }
                if (tmp.length() == 0L || !tmp.renameTo(f)) { tmp.delete(); throw IllegalStateException("save") }
                ok++
            } catch (_: Throwable) { }
            onProgress?.invoke(ok, count)
        }
        return ok
    }
}

/** ব্যাকগ্রাউন্ড তিলাওয়াতের foreground service (নোটিফিকেশনে থামানো/চালানো) */
class IslamicAudioService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "pause" -> IslamicAudio.pause()
            "resume" -> IslamicAudio.resume(this)
            "next" -> IslamicAudio.next(this)
            "stop" -> { IslamicAudio.stop(this); stopSelf(); return START_NOT_STICKY }
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, buildNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, buildNotification())
            }
        } catch (_: Throwable) {
            try { startForeground(NOTIF_ID, buildNotification()) } catch (_: Throwable) { }
        }
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "তিলাওয়াত", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val t = IslamicAudio.current
        val title = if (t != null)
            "সূরা ${IslamicCore.SURAH_BN[t.surah - 1]} — আয়াত ${t.ayah}"
        else "তিলাওয়াত"
        fun act(action: String, code: Int): PendingIntent {
            val i = Intent(this, IslamicAudioService::class.java).setAction(action)
            return PendingIntent.getService(this, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, IslamicLibraryActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText("ক্বারি: ${IslamicAudio.qariName()}")
            .setContentIntent(open)
            .setOngoing(IslamicAudio.playing)
            .addAction(0, if (IslamicAudio.playing) "থামাও" else "চালাও",
                act(if (IslamicAudio.playing) "pause" else "resume", 1))
            .addAction(0, "পরের আয়াত", act("next", 2))
            .addAction(0, "বন্ধ", act("stop", 3))
            .build()
    }

    companion object {
        private const val CHANNEL = "ratna_tilawat"
        private const val NOTIF_ID = 4711
        fun refresh(c: Context) {
            try {
                val i = Intent(c, IslamicAudioService::class.java)
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            } catch (_: Throwable) { }
        }
    }
}
