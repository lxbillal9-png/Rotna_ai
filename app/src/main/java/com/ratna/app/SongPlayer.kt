package com.ratna.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

/**
 * তৈরি-হওয়া গানের ফাইল বাজায় (শুধু রত্নার কণ্ঠ; আলাদা সার্ভিস নেই — অ্যাপের প্রসেসেই MediaPlayer)।
 * বাজার সময় রত্নার অবস্থা SPEAKING (অর্ব নড়ে), শেষ বা থামালে স্বাভাবিক লাইভ কথোপকথনে ফেরে।
 * সব MediaPlayer কাজ মূল থ্রেডে; যেকোনো থ্রেড থেকে ডাকা যায়।
 */
object SongPlayer {
    private val main = Handler(Looper.getMainLooper())
    private var mp: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var am: AudioManager? = null
    private var pulse: Runnable? = null
    private var onEnd: ((Boolean) -> Unit)? = null

    @Volatile private var playing = false
    @Volatile private var token = 0

    fun isPlaying(): Boolean = playing

    /** file বাজাও। onEnd(সম্পূর্ণ-শেষ-হয়েছে?) — থামালে/ব্যর্থ হলে false। */
    fun play(ctx: Context, file: File, onEnd: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        main.post {
            release(false)
            this.onEnd = onEnd
            val my = ++token
            try {
                val a = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am = a
                val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener { ch ->
                        if (ch == AudioManager.AUDIOFOCUS_LOSS) stop()   // অন্য অ্যাপ (ফোনকল ইত্যাদি) নিলে গান থামে
                    }.build()
                focus = req
                a.requestAudioFocus(req)
                val m = MediaPlayer()
                mp = m
                m.setAudioAttributes(attrs)
                try { m.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK) } catch (_: Exception) { }
                m.setDataSource(file.absolutePath)
                m.setOnPreparedListener {
                    if (my != token) return@setOnPreparedListener
                    try { it.start() } catch (e: Exception) { finish(my, false); return@setOnPreparedListener }
                    playing = true
                    RatnaState.setPhase(RatnaState.Phase.SPEAKING, "রত্না গান গাইছে… (ছুঁয়ে থামান)")
                    startPulse(my)
                }
                m.setOnCompletionListener { finish(my, true) }
                m.setOnErrorListener { _, _, _ -> finish(my, false); true }
                m.prepareAsync()
            } catch (e: Exception) {
                finish(token, false)
            }
        }
    }

    /** চলমান গান থামায়। ফেরত: গান চলছিল কিনা */
    fun stop(): Boolean {
        val was = playing
        main.post { finish(token, false) }
        return was
    }

    private fun startPulse(my: Int) {
        val t0 = System.currentTimeMillis()
        val r = object : Runnable {
            override fun run() {
                if (my != token || !playing) return
                val t = (System.currentTimeMillis() - t0) / 1000.0
                // অর্ব নড়ানোর জন্য নরম স্পন্দন (আসল ভলিউম মাপা হয় না)
                RatnaState.level = (0.22 + 0.32 * abs(sin(t * 2.3)) + 0.12 * abs(sin(t * 5.1))).toFloat()
                main.postDelayed(this, 90)
            }
        }
        pulse = r
        main.post(r)
    }

    private fun finish(my: Int, completed: Boolean) {
        if (my != token && !playing && mp == null) return
        val cb = onEnd
        val wasPlaying = playing
        release(true)
        onEnd = null
        try { cb?.invoke(completed) } catch (_: Exception) { }
        if (wasPlaying || completed) RatnaLiveService.songFinished()
    }

    private fun release(abandonFocus: Boolean) {
        playing = false
        pulse?.let { main.removeCallbacks(it) }
        pulse = null
        RatnaState.level = 0f
        try { mp?.setOnCompletionListener(null); mp?.setOnErrorListener(null); mp?.setOnPreparedListener(null) } catch (_: Exception) { }
        try { mp?.stop() } catch (_: Exception) { }
        try { mp?.release() } catch (_: Exception) { }
        mp = null
        if (abandonFocus) {
            try { focus?.let { am?.abandonAudioFocusRequest(it) } } catch (_: Exception) { }
            focus = null
        }
    }
}
