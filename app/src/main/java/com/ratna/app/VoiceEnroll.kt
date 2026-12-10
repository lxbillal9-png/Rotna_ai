package com.ratna.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.ratna.app.voice.SpeakerEngine

/** নতুন অ্যাডমিন কণ্ঠ-নমুনা থেকে Voice Profile তৈরি (ফাইল বা মাইক) — সব ফোনের ভেতরে, অফলাইনে। */
object VoiceEnroll {
    private val main = Handler(Looper.getMainLooper())

    private fun done(cb: (Boolean, String) -> Unit, ok: Boolean, msg: String) { main.post { cb(ok, msg) } }

    private fun build(ctx: Context, pcm: ShortArray): String {
        val m = SpeakerEngine.enroll(pcm, pcm.size)   // কথা কম হলে IllegalArgumentException (বাংলা বার্তাসহ)
        VoiceProfileStore.save(ctx, m)
        return "নতুন কণ্ঠ-প্রোফাইল তৈরি হয়েছে (কথা ${m.speechSeconds.toInt()} সেকেন্ড)"
    }

    fun fromFile(ctx: Context, uri: Uri, cb: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            try {
                val pcm = AudioDecoder.decode(app, uri)
                done(cb, true, build(app, pcm))
            } catch (e: IllegalArgumentException) {
                done(cb, false, e.message ?: "নমুনা কাজে লাগেনি")
            } catch (e: Throwable) {
                done(cb, false, "ফাইল পড়া যায়নি: ${e.message ?: e.javaClass.simpleName}")
            }
        }.apply { name = "Ratna-Enroll"; isDaemon = true; start() }
    }

    fun fromMic(ctx: Context, seconds: Int, cb: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            done(cb, false, "আগে মাইক্রোফোনের অনুমতি দিন"); return
        }
        if (RatnaLiveService.instance != null) {
            done(cb, false, "রত্না এখন চালু আছে — আগে তাকে বন্ধ করুন, তারপর রেকর্ড করুন"); return
        }
        Thread {
            var rec: AudioRecord? = null
            try {
                val rate = SpeakerEngine.SR
                val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                rec = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096) * 2)
                if (rec.state != AudioRecord.STATE_INITIALIZED) { done(cb, false, "মাইক চালু করা যায়নি"); return@Thread }
                val total = rate * seconds
                val pcm = ShortArray(total)
                var got = 0
                rec.startRecording()
                while (got < total) {
                    val r = rec.read(pcm, got, minOf(2048, total - got))
                    if (r <= 0) break
                    got += r
                }
                rec.stop()
                done(cb, true, build(app, pcm.copyOf(got)))
            } catch (e: IllegalArgumentException) {
                done(cb, false, e.message ?: "নমুনা কাজে লাগেনি")
            } catch (e: Throwable) {
                done(cb, false, "রেকর্ড ব্যর্থ: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                try { rec?.release() } catch (_: Throwable) { }
            }
        }.apply { name = "Ratna-EnrollMic"; isDaemon = true; start() }
    }
}
