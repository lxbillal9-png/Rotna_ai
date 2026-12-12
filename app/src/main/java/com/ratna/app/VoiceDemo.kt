package com.ratna.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.File
import java.io.FileOutputStream
import android.os.Handler
import android.os.Looper
import org.json.JSONObject

/** কণ্ঠ বাছার পর ছোট্ট একটা নমুনা শোনায় — আসল লাইভ মডেল ও আসল কণ্ঠ দিয়েই। */
object VoiceDemo {

    private const val TEXT =
        "আসসালামু আলাইকুম। আমি রত্না, আপনার ব্যক্তিগত সহকারী। আমি পরিষ্কার ও স্বাভাবিকভাবে কথা বলার চেষ্টা করি। আপনি বাংলায়, হিন্দিতে অথবা ইংরেজিতে কথা বললে আমি সেই ভাষায় উত্তর দিতে পারি। আপনার কথা মন দিয়ে শুনে সহজভাবে সাহায্য করাই আমার কাজ।"

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gen = 0
    private var client: LiveClient? = null
    private var track: AudioTrack? = null
    @Volatile private var sampleCapture: ByteArrayOutputStream? = null
    @Volatile private var sampleContext: Context? = null
    @Volatile private var saveSampleAfterTurn = false

    fun stop() {
        gen++
        try { client?.close() } catch (_: Exception) { }
        client = null
        releaseTrack(track)
        track = null
        sampleCapture = null
        sampleContext = null
        saveSampleAfterTurn = false
    }

    private fun releaseTrack(t: AudioTrack?) {
        try { t?.pause(); t?.flush(); t?.release() } catch (_: Exception) { }
    }

    /** onMsg মূল থ্রেডে ডাকা হয় (সমস্যা হলে কারণ জানাতে)। */
    fun play(ctx: Context, voice: String, onMsg: (String) -> Unit, saveSample: Boolean = false) {
        stop()
        val app = ctx.applicationContext
        val key = Prefs.apiKey(app)
        if (key.isBlank()) { onMsg("নমুনা শুনতে আগে API Key দিন"); return }
        val my = gen
        saveSampleAfterTurn = saveSample
        sampleContext = app
        sampleCapture = if (saveSample) ByteArrayOutputStream() else null
        val models = (Prefs.liveModels(app).take(2) + Prefs.MODELS).distinct()
        attempt(key, voice, models, 0, my, onMsg)
    }

    private fun newTrack(): AudioTrack {
        val rate = 24000
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(min, 4800) * 4)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    /** Gemini Live-এর 24 kHz, mono, PCM-16 আউটপুট WAV হিসেবে Downloads-এ সংরক্ষণ। */
    private fun saveWav(ctx: Context, pcm: ByteArray): String {
        val name = "Ratna_Gemini_Voice_Sample_${System.currentTimeMillis()}.wav"
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/RatnaVoiceSamples")
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("ফাইল তৈরি হয়নি")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        writeWavHeader(out, pcm.size, 24000, 1, 16)
                        out.write(pcm)
                    } ?: throw IllegalStateException("ফাইল লেখা যায়নি")
                } catch (e: Exception) {
                    try { resolver.delete(uri, null, null) } catch (_: Exception) { }
                    throw e
                }
                "Gemini কণ্ঠের নমুনা সংরক্ষিত: Music/RatnaVoiceSamples/$name"
            } else {
                val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "RatnaVoiceSamples")
                if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("ফোল্ডার তৈরি হয়নি")
                val file = File(dir, name)
                FileOutputStream(file).use { out ->
                    writeWavHeader(out, pcm.size, 24000, 1, 16)
                    out.write(pcm)
                }
                "Gemini কণ্ঠের নমুনা সংরক্ষিত: ${file.absolutePath}"
            }
        } catch (e: Exception) {
            "নমুনা সংরক্ষণ ব্যর্থ: ${e.message ?: "অজানা সমস্যা"}"
        }
    }

    private fun writeWavHeader(out: OutputStream, dataSize: Int, sampleRate: Int, channels: Int, bits: Int) {
        val byteRate = sampleRate * channels * bits / 8
        fun ascii(v: String) = out.write(v.toByteArray(Charsets.US_ASCII))
        fun le(v: Int) { out.write(v and 255); out.write((v shr 8) and 255); out.write((v shr 16) and 255); out.write((v shr 24) and 255) }
        fun sh(v: Int) { out.write(v and 255); out.write((v shr 8) and 255) }
        ascii("RIFF"); le(36 + dataSize); ascii("WAVE"); ascii("fmt "); le(16); sh(1); sh(channels)
        le(sampleRate); le(byteRate); sh(channels * bits / 8); sh(bits); ascii("data"); le(dataSize)
    }

    private fun attempt(key: String, voice: String, models: List<String>, idx: Int, my: Int, onMsg: (String) -> Unit) {
        if (gen != my) return
        if (idx >= models.size) { main.post { onMsg("নমুনা চালানো গেল না — Key/ইন্টারনেট দেখুন") }; return }
        var gotAudio = false
        val t = newTrack()
        track = t
        val holder = arrayOfNulls<LiveClient>(1)
        val cl = LiveClient(object : LiveClient.Callback {
            override fun onReady() {
                if (gen != my) return
                holder[0]?.sendText("এই কথাটা ঠিক এভাবে, বাড়তি কিছু না জুড়ে, আপন মানুষের মতো স্বাভাবিক উষ্ণ গলায় বলো: $TEXT")
            }
            override fun onAudio(pcm: ByteArray) {
                if (gen != my) return
                gotAudio = true
                if (saveSampleAfterTurn && gen == my) {
                    try { sampleCapture?.write(pcm) } catch (_: Exception) { }
                }
                try {
                    if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play()
                    t.write(pcm, 0, pcm.size)
                } catch (_: Exception) { }
            }
            override fun onInputText(t: String) {}
            override fun onOutputText(t: String) {}
            override fun onTurnComplete() {
                if (gen != my) return
                if (saveSampleAfterTurn) {
                    val bytes = try { sampleCapture?.toByteArray() ?: ByteArray(0) } catch (_: Exception) { ByteArray(0) }
                    sampleCapture = null
                    saveSampleAfterTurn = false
                    val appCtx = sampleContext
                    Thread {
                        val result = if (appCtx != null && bytes.size >= 240_000) saveWav(appCtx, bytes)
                            else "অডিও নমুনা ৫ সেকেন্ডের কম বা অসম্পূর্ণ হয়েছে। আবার চেষ্টা করুন।"
                        main.post { if (gen == my) onMsg(result) }
                    }.start()
                }
                // বাফারে জমা অডিও বাজা শেষ হতে দিয়ে তারপর বন্ধ
                main.postDelayed({
                    if (gen == my) { try { holder[0]?.close() } catch (_: Exception) { } }
                }, 600)
                main.postDelayed({ if (gen == my) { releaseTrack(t); if (track === t) track = null } }, 9000)
            }
            override fun onInterrupted() {}
            override fun onToolCall(id: String, name: String, args: JSONObject) {}
            override fun onToolCancel(ids: List<String>) {}
            override fun onResumeHandle(handle: String) {}
            override fun onGoAway() {}
            override fun onClosed(reason: String, wasReady: Boolean) {
                if (gen != my) return
                if (!gotAudio) {
                    releaseTrack(t)
                    attempt(key, voice, models, idx + 1, my, onMsg)
                }
            }
        })
        holder[0] = cl
        client = cl
        cl.connect(key, Persona.buildDemoSetup(models[idx], voice))
    }
}
