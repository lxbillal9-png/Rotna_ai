package com.ratna.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Scheduled call-এর জন্য Gemini Live-এর আসল generated voice; input speech recognition থেকে text হিসেবে যায়। */
class AiCallLiveVoice(
    context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onReady()
        fun onText(text: String)
        fun onSpeaking()
        fun onTurnDone(text: String, audioPlayed: Boolean)
        fun onError(message: String)
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var client: LiveClient? = null
    @Volatile var ready = false
        private set
    @Volatile private var closed = false
    @Volatile private var turnDone = false
    @Volatile private var turnHadAudio = false
    @Volatile private var lastAudioAt = 0L
    @Volatile private var turnText = StringBuilder()
    @Volatile private var suppressAudio = false
    private var track: AudioTrack? = null
    private var player: Thread? = null

    fun connect() {
        if (Prefs.apiKey(app).isBlank() || !Net.online(app) || Prefs.offlineMode(app)) {
            listener.onError("Gemini Live-এর জন্য ইন্টারনেট ও API Key দরকার")
            return
        }
        val custom = Prefs.model(app)
        val models = (listOf(custom).filter { it.isNotBlank() } + Prefs.liveModels(app) + Prefs.MODELS).distinct()
        connectModel(models, 0)
    }

    private fun connectModel(models: List<String>, index: Int) {
        if (closed) return
        if (index >= models.size) {
            listener.onError("Gemini Live-এর কোনো মডেলে সংযোগ হয়নি")
            return
        }
        val model = models[index]
        val c = LiveClient(object : LiveClient.Callback {
            override fun onReady() {
                if (closed) return
                ready = true
                startPlayer()
                listener.onReady()
            }
            override fun onAudio(pcm: ByteArray) {
                if (closed || suppressAudio) return
                turnHadAudio = true
                lastAudioAt = android.os.SystemClock.elapsedRealtime()
                listener.onSpeaking()
                queue.offer(pcm)
            }
            override fun onInputText(t: String) {}
            override fun onOutputText(t: String) {
                if (closed || t.isBlank()) return
                synchronized(turnText) { turnText.append(t) }
                listener.onText(synchronized(turnText) { turnText.toString() })
            }
            override fun onTurnComplete() {
                turnDone = true
                lastAudioAt = android.os.SystemClock.elapsedRealtime()
            }
            override fun onInterrupted() { stopPlayback() }
            override fun onToolCall(id: String, name: String, args: JSONObject) {
                client?.sendToolResponse(id, name, "এই নির্ধারিত কলের কথোপকথনে ফোন-টুল বন্ধ আছে।")
            }
            override fun onToolCancel(ids: List<String>) {}
            override fun onResumeHandle(handle: String) {}
            override fun onGoAway() { client?.close() }
            override fun onClosed(reason: String, wasReady: Boolean) {
                ready = false
                if (!closed && !wasReady) connectModel(models, index + 1)
                else if (!closed) listener.onError("Gemini Live সংযোগ বিচ্ছিন্ন: ${reason.take(100)}")
            }
            override fun onError(message: String) {
                if (!closed) listener.onError("Gemini Live: ${message.take(120)}")
            }
            override fun onGenerationComplete() { /* turnComplete controls playback completion */ }
        })
        client = c
        try {
            val setup = Persona.buildSetup(app, model, false, null)
            setup.put("tools", JSONArray())
            setup.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text",
                Persona.systemPrompt(app) + "\n\nএটি রত্নার নির্ধারিত ফোনকল। স্বাভাবিক, উষ্ণ কথ্য বাংলায় ছোট করে কথা বলো। ব্যবহারকারী যা বলবে তার অর্থ বুঝে সরাসরি উত্তর দেবে। শুধু অভিবাদন দিয়ে থেমে যাবে না; প্রতিটি কথার উত্তর দেবে এবং আলাপ চালিয়ে যাবে। ফোন-টুল ব্যবহার করবে না।"))))
            c.connect(Prefs.apiKey(app), setup)
        } catch (t: Throwable) {
            if (index + 1 < models.size) connectModel(models, index + 1)
            else listener.onError("Gemini Live শুরু করা যায়নি: ${(t.message ?: "ত্রুটি").take(100)}")
        }
    }

    fun sendText(text: String) {
        if (!ready || closed || text.isBlank()) return
        synchronized(turnText) { turnText = StringBuilder() }
        queue.clear()
        turnDone = false
        turnHadAudio = false
        suppressAudio = false
        client?.sendText(text)
    }

    private fun startPlayer() {
        if (player?.isAlive == true) return
        try {
            val rate = 24000
            val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(min, 9600))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track = t
            player = Thread {
                while (!closed) {
                    try {
                        val b = queue.poll(100, TimeUnit.MILLISECONDS)
                        if (b != null && !suppressAudio) {
                            if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play()
                            t.write(b, 0, b.size)
                        }
                        if (turnDone && queue.isEmpty() && android.os.SystemClock.elapsedRealtime() - lastAudioAt > 500) {
                            val text = synchronized(turnText) { turnText.toString().trim() }
                            val audio = turnHadAudio
                            turnDone = false
                            main.post { if (!closed) listener.onTurnDone(text, audio) }
                        }
                    } catch (_: InterruptedException) { break }
                    catch (_: Throwable) { main.post { if (!closed) listener.onError("Live অডিও বাজানো যায়নি") }; break }
                }
            }.apply { name = "Ratna-Call-Live-Audio"; isDaemon = true; start() }
        } catch (t: Throwable) {
            listener.onError("Live অডিও চালু করা যায়নি: ${(t.message ?: "").take(80)}")
        }
    }

    fun stopPlayback() {
        suppressAudio = true
        queue.clear()
        try { track?.pause(); track?.flush() } catch (_: Throwable) { }
    }

    fun close() {
        if (closed) return
        closed = true
        ready = false
        queue.clear()
        try { client?.close() } catch (_: Throwable) { }
        try { track?.pause(); track?.flush(); track?.release() } catch (_: Throwable) { }
        track = null
        player?.interrupt()
        player = null
    }
}
