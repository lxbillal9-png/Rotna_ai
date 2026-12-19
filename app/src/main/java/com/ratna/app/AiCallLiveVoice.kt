package com.ratna.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Scheduled call-এর জন্য Gemini Live-এর আসল generated voice।
 * V43-final: ব্যবহারকারীর কণ্ঠ এখন কলের শুরু থেকে শেষ পর্যন্ত একটাই AudioRecord থেকে সরাসরি Live সেশনে যায়
 * (Live-এর সার্ভার-সাইড VAD পালা শনাক্ত করে)। Android SpeechRecognizer/Google speech service প্রতি পালায়
 * চালু-বন্ধ হয় না, তাই তার start/stop "টুন" আর বাজার সুযোগ নেই।
 * Half-duplex: রত্না বলার সময় (ও সামান্য পরে) মাইকের ফ্রেম Live-এ পাঠানো হয় না — echo/feedback নেই।
 */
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
        /** ব্যবহারকারীর কথার (Live inputTranscription) চূড়ান্ত লেখা — মূল থ্রেড নয়, ডাকার আগে main-এ পোস্ট করুন */
        fun onUserTranscript(text: String) {}
        fun onLevel(v: Float) {}
        /** মাইক রানটাইমে মরে গেছে — ইঞ্জিন SpeechRecognizer fallback-এ যাবে */
        fun onMicLost() {}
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

    // ---- একটানা মাইক (AudioRecord → Live) ----
    @Volatile private var micOpen = false          // ইঞ্জিন "এখন ব্যবহারকারীর পালা" বললে true
    @Volatile private var micRunning = false
    @Volatile var micActive = false                // মাইক থ্রেড সফলভাবে চালু আছে কি
        private set
    @Volatile var lastVoiceAt = 0L                 // শেষবার স্থানীয়ভাবে কণ্ঠ-শক্তি পাওয়ার সময়
        private set
    @Volatile private var framesSentSinceOpen = false
    private var micThread: Thread? = null
    private var mic: AudioRecord? = null
    private val inputBuf = StringBuilder()

    fun connect() {
        if (Prefs.apiKey(app).isBlank() || !Net.online(app) || Prefs.offlineMode(app)) {
            listener.onError("Gemini Live-এর জন্য ইন্টারনেট ও API Key দরকার")
            return
        }
        val custom = Prefs.model(app)
        val baseModels = (listOf(custom).filter { it.isNotBlank() } + Prefs.liveModels(app) + Prefs.MODELS).distinct()
        val models = if (custom.isBlank()) Prefs.liveModelsFor(Prefs.liveVoice(app), baseModels) else baseModels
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
                micOpen = false                       // রত্না বলা শুরু করলেই মাইক গেট বন্ধ (echo এড়াতে)
                flushUserText()
                turnHadAudio = true
                lastAudioAt = android.os.SystemClock.elapsedRealtime()
                listener.onSpeaking()
                queue.offer(pcm)
            }
            override fun onInputText(t: String) {
                if (closed || t.isEmpty()) return
                synchronized(inputBuf) { inputBuf.append(t) }
            }
            override fun onOutputText(t: String) {
                if (closed || t.isBlank()) return
                micOpen = false
                flushUserText()
                synchronized(turnText) { turnText.append(t) }
                listener.onText(synchronized(turnText) { turnText.toString() })
            }
            override fun onTurnComplete() {
                flushUserText()                       // দেরিতে আসা transcription চাঙ্ক থাকলে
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

    // ---------------- মাইক (একটানা AudioRecord) ----------------
    private fun flushUserText() {
        val t = synchronized(inputBuf) { val x = inputBuf.toString().trim(); inputBuf.setLength(0); x }
        if (t.isNotEmpty()) main.post { if (!closed) listener.onUserTranscript(t) }
    }

    /**
     * কলের শুরুতে একবারই ডাকুন। AudioRecord চালু থাকে পুরো কল জুড়ে; গেট খুললে তবেই Live-এ ফ্রেম যায়।
     * false = মাইক চালু করা যায়নি (অনুমতি/হার্ডওয়্যার) → ইঞ্জিন SpeechRecognizer fallback রাখে।
     */
    fun startMic(): Boolean {
        if (closed) return false
        if (micThread?.isAlive == true) return micActive
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        fun make(source: Int): AudioRecord? = try {
            AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, 3200) * 2)
        } catch (_: Throwable) { null }
        var r = make(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
        if (r == null || r.state != AudioRecord.STATE_INITIALIZED) {
            try { r?.release() } catch (_: Throwable) { }
            r = make(MediaRecorder.AudioSource.MIC)
        }
        if (r == null || r.state != AudioRecord.STATE_INITIALIZED) {
            try { r?.release() } catch (_: Throwable) { }
            return false
        }
        try { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(r.audioSessionId)?.enabled = true } catch (_: Throwable) { }
        try { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(r.audioSessionId)?.enabled = true } catch (_: Throwable) { }
        try { if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(r.audioSessionId)?.enabled = true } catch (_: Throwable) { }
        try { r.startRecording() } catch (_: Throwable) { try { r.release() } catch (_: Throwable) { }; return false }
        if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { try { r.release() } catch (_: Throwable) { }; return false }
        mic = r
        micRunning = true
        micActive = true
        val rec = r
        micThread = Thread {
            val buf = ByteArray(1280) // ৪০ms @16kHz
            var readErrors = 0
            try {
                while (micRunning && !closed && !Thread.currentThread().isInterrupted) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n <= 0) {
                        if (++readErrors >= 50) { micActive = false; main.post { if (!closed) listener.onMicLost() }; break }
                        Thread.sleep(60); continue
                    }
                    readErrors = 0
                    val now = android.os.SystemClock.elapsedRealtime()
                    // রত্নার অডিও বাজছে/সদ্য শেষ হয়েছে — ফ্রেম পাঠাই না (half-duplex, নিজের কণ্ঠ নিজে শোনা নয়)
                    val playing = !queue.isEmpty() || now - lastAudioAt < 900 || (turnHadAudio && !turnDone && lastAudioAt != 0L && now - lastAudioAt < 1500)
                    val c = client
                    if (micOpen && !playing && c != null && c.ready) {
                        val e = rms(buf, n)
                        if (e > 600.0) lastVoiceAt = now
                        main.post { if (!closed) listener.onLevel(((e / 5000.0).toFloat()).coerceIn(0f, 1f)) }
                        c.sendAudio(buf, n)
                        framesSentSinceOpen = true
                    }
                }
            } catch (_: InterruptedException) {
            } catch (_: Throwable) {
                micActive = false
                main.post { if (!closed) listener.onMicLost() }
            } finally {
                micActive = false
                try { rec.stop() } catch (_: Throwable) { }
                try { rec.release() } catch (_: Throwable) { }
            }
        }.apply { name = "Ratna-Call-Mic"; isDaemon = true; start() }
        return true
    }

    private fun rms(b: ByteArray, n: Int): Double {
        var sum = 0.0; var cnt = 0; var i = 0
        while (i + 1 < n) {
            val s = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xff)).toShort().toInt()
            sum += s.toDouble() * s; cnt++; i += 2
        }
        return if (cnt > 0) sqrt(sum / cnt) else 0.0
    }

    /** ইঞ্জিনের "এখন ব্যবহারকারীর পালা" সংকেত। true = নতুন পালা শুরু (গেট খোলে); false = গেট বন্ধ */
    fun setListening(on: Boolean) {
        if (closed) return
        if (on) {
            // নতুন পালার অবস্থা পরিষ্কার; আগের (থামানো) উত্তরের বাকি অডিও যেন না বাজে
            synchronized(turnText) { turnText = StringBuilder() }
            synchronized(inputBuf) { inputBuf.setLength(0) }
            queue.clear()
            turnDone = false
            turnHadAudio = false
            suppressAudio = false
            framesSentSinceOpen = false
            lastVoiceAt = 0L
            micOpen = true
        } else {
            val wasOpen = micOpen
            micOpen = false
            if (wasOpen && framesSentSinceOpen) { framesSentSinceOpen = false; try { client?.sendAudioEnd() } catch (_: Throwable) { } }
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
        micOpen = false
        micRunning = false
        micThread?.interrupt()
        micThread = null
        queue.clear()
        try { client?.close() } catch (_: Throwable) { }
        try { track?.pause(); track?.flush(); track?.release() } catch (_: Throwable) { }
        track = null
        player?.interrupt()
        player = null
    }
}
