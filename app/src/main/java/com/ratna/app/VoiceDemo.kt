package com.ratna.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import org.json.JSONObject

/** কণ্ঠ বাছার পর ছোট্ট একটা নমুনা শোনায় — আসল লাইভ মডেল ও আসল কণ্ঠ দিয়েই। */
object VoiceDemo {

    private const val TEXT =
        "আসসালামু আলাইকুম! আমি রত্না। ধীরে ধীরে, যত্ন করে আপনার সব কাজ আমি সামলে দেব, ইনশাআল্লাহ। বলুন তো, আমার এই মধুর গলাটা আপনার কেমন লাগছে?"

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gen = 0
    private var client: LiveClient? = null
    private var track: AudioTrack? = null

    fun stop() {
        gen++
        try { client?.close() } catch (_: Exception) { }
        client = null
        releaseTrack(track)
        track = null
    }

    private fun releaseTrack(t: AudioTrack?) {
        try { t?.pause(); t?.flush(); t?.release() } catch (_: Exception) { }
    }

    /** onMsg মূল থ্রেডে ডাকা হয় (সমস্যা হলে কারণ জানাতে)। */
    fun play(ctx: Context, voice: String, onMsg: (String) -> Unit) = playCustom(ctx, voice, null, "রত্না", onMsg = onMsg)

    /** Voice Studio-র নমুনা: [text] হুবহু (আঞ্চলিক রূপান্তর ছাড়া), [who] = ডেমোতে বলার নাম */
    fun playCustom(ctx: Context, voice: String, text: String?, who: String, preferModel: String? = null, onMsg: (String) -> Unit) {
        stop()
        val app = ctx.applicationContext
        val key = Prefs.apiKey(app)
        if (key.isBlank()) { onMsg("নমুনা শুনতে আগে API Key দিন"); return }
        val my = gen
        val models = (listOfNotNull(preferModel) + Prefs.liveModels(app).take(2) + Prefs.MODELS).distinct()
        attempt(key, voice, models, 0, my, onMsg, app, text, who)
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

    private fun attempt(key: String, voice: String, models: List<String>, idx: Int, my: Int, onMsg: (String) -> Unit, app: Context, text: String?, who: String) {
        if (gen != my) return
        if (idx >= models.size) { main.post { onMsg("নমুনা চালানো গেল না — Key/ইন্টারনেট দেখুন") }; return }
        var gotAudio = false
        val t = newTrack()
        track = t
        val holder = arrayOfNulls<LiveClient>(1)
        val cl = LiveClient(object : LiveClient.Callback {
            override fun onReady() {
                if (gen != my) return
                val sample = text ?: if (Regional.isActive(app))
                    Regional.phrase(app, "sample", TEXT) else TEXT
                holder[0]?.sendText("এই কথাটা ঠিক এভাবে, বাড়তি কিছু না জুড়ে, আপন মানুষের মতো স্বাভাবিক উষ্ণ গলায় বলো: $sample")
            }
            override fun onAudio(pcm: ByteArray) {
                if (gen != my) return
                gotAudio = true
                try {
                    if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play()
                    t.write(pcm, 0, pcm.size)
                } catch (_: Exception) { }
            }
            override fun onInputText(t: String) {}
            override fun onOutputText(t: String) {}
            override fun onTurnComplete() {
                if (gen != my) return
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
                    attempt(key, voice, models, idx + 1, my, onMsg, app, text, who)
                }
            }
        })
        holder[0] = cl
        client = cl
        cl.connect(key, Persona.buildDemoSetup(app, models[idx], voice, who, text != null))
    }
}
