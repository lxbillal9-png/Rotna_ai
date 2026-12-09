package com.ratna.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sin

/**
 * রত্নার কণ্ঠ।
 * ১) Gemini মধুর কণ্ঠ (আবেগসহ)
 * ২) Gemini ব্যর্থ হলে (লিমিট/নেট) ফোনের নিজস্ব বাংলা TTS — যাতে রত্না কখনো চুপ না হয়ে যায়
 */
object Speaker {
    var onSpeaking: ((Boolean) -> Unit)? = null
    var onLevel: ((Float) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onEmotion: ((Emotion) -> Unit)? = null
    /** সব বলা শেষ হলে (লাইভ মোডে আবার শোনার জন্য) */
    var onDone: (() -> Unit)? = null

    @Volatile private var app: Context? = null
    @Volatile private var stopped = false
    private val queue = LinkedBlockingQueue<Segment>()
    @Volatile private var worker: Thread? = null
    private val main = Handler(Looper.getMainLooper())

    // Gemini ব্যর্থ হলে কিছুক্ষণ ফোনের কণ্ঠ ব্যবহার
    @Volatile private var geminiBlockedUntil = 0L

    // ---- ফোনের নিজস্ব TTS ----
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var ttsBengali = false
    @Volatile private var ttsLatch: CountDownLatch? = null

    fun init(ctx: Context) {
        app = ctx.applicationContext
        ensureTts()
    }

    private fun ensureTts() {
        if (tts != null) return
        val c = app ?: return
        tts = TextToSpeech(c) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
                var r = engine.setLanguage(Locale("bn", "BD"))
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    r = engine.setLanguage(Locale("bn", "IN"))
                }
                ttsBengali = !(r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
                val saved = Prefs.voice(c)
                if (saved.isNotBlank()) {
                    engine.voices?.firstOrNull { it.name == saved }?.let { engine.setVoice(it) }
                }
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { ttsLatch?.countDown() }
                    @Deprecated("old") override fun onError(id: String?) { ttsLatch?.countDown() }
                    override fun onError(id: String?, errorCode: Int) { ttsLatch?.countDown() }
                })
                ttsReady = true
            }
        }
    }

    fun voices(): List<Voice> = try {
        tts?.voices?.filter { it.locale.language == "bn" }?.sortedBy { it.name } ?: emptyList()
    } catch (_: Exception) { emptyList() }

    fun setVoice(ctx: Context, name: String) {
        Prefs.setVoice(ctx, name)
        try { tts?.voices?.firstOrNull { it.name == name }?.let { tts?.setVoice(it) } } catch (_: Exception) {}
    }

    fun speak(ctx: Context, text: String) = speak(ctx, listOf(Segment(Emotion.NEUTRAL, text)))

    fun speak(ctx: Context, segments: List<Segment>) {
        val list = segments.filter { it.text.isNotBlank() }
        if (list.isEmpty()) return
        init(ctx)
        stopped = false
        list.forEach { queue.offer(it) }
        ensureWorker()
    }

    fun stop() {
        stopped = true
        queue.clear()
        GeminiVoice.stop()
        try { tts?.stop() } catch (_: Exception) {}
        ttsLatch?.countDown()
        speaking(false)
        level(0f)
    }

    private fun ensureWorker() {
        if (worker?.isAlive == true) return
        worker = Thread {
            while (!Thread.currentThread().isInterrupted) {
                val seg = try { queue.poll(30, TimeUnit.SECONDS) }
                catch (_: InterruptedException) { break }
                if (seg == null) {
                    if (queue.isEmpty()) break
                    continue
                }
                try { process(seg) }
                catch (e: Exception) {
                    error(e.message?.take(180) ?: "কণ্ঠ তৈরি করা যায়নি")
                }
                if (queue.isEmpty()) {
                    speaking(false)
                    level(0f)
                    if (!stopped) main.post { onDone?.invoke() }
                }
            }
            speaking(false)
            level(0f)
        }.apply {
            name = "Ratna-Voice"
            isDaemon = true
            start()
        }
    }

    private fun process(seg: Segment) {
        val ctx = app ?: return
        if (stopped) return
        main.post { onEmotion?.invoke(seg.emotion) }

        val canGemini = Prefs.sweet(ctx) && Prefs.apiKey(ctx).isNotBlank() &&
            System.currentTimeMillis() > geminiBlockedUntil

        val chunks = splitForSpeech(seg.text)
        var i = 0
        if (canGemini) {
            while (i < chunks.size && !stopped) {
                val pcm = try { GeminiVoice.fetch(ctx, chunks[i], seg.emotion) } catch (e: Exception) { null }
                if (stopped) return
                if (pcm == null) {
                    // লিমিট/নেট সমস্যা: ৯০ সেকেন্ড ফোনের কণ্ঠে চলবে
                    geminiBlockedUntil = System.currentTimeMillis() + 90_000
                    break
                }
                speaking(true)
                GeminiVoice.play(pcm) { v -> if (!stopped) level(v) }
                level(0f)
                i++
            }
            if (i >= chunks.size) return
        }
        // ব্যাকআপ: ফোনের TTS
        while (i < chunks.size && !stopped) {
            if (!speakWithPhone(chunks[i], seg.emotion)) {
                error("কণ্ঠ বাজেনি। সেটিংয়ে Gemini Key দিন, অথবা ফোনে বাংলা TTS ভয়েস ইনস্টল করুন।")
                return
            }
            i++
        }
    }

    /** ফোনের TTS দিয়ে বলে; শেষ হওয়া পর্যন্ত অপেক্ষা করে। মুখ নাড়ার জন্য নকল লেভেল দেয়। */
    private fun speakWithPhone(text: String, emotion: Emotion): Boolean {
        ensureTts()
        var waited = 0
        while (!ttsReady && waited < 3000) { Thread.sleep(100); waited += 100 }
        val engine = tts ?: return false
        if (!ttsReady || !ttsBengali) return false

        val latch = CountDownLatch(1)
        ttsLatch = latch
        engine.setPitch(emotion.pitch)
        engine.setSpeechRate(emotion.rate)
        speaking(true)
        val r = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ratna-" + System.nanoTime())
        if (r != TextToSpeech.SUCCESS) { level(0f); return false }
        val start = System.nanoTime()
        while (!stopped && !latch.await(70, TimeUnit.MILLISECONDS)) {
            val t = (System.nanoTime() - start) / 1e9
            val v = (0.35 + 0.4 * abs(sin(t * 9.0)) + 0.15 * sin(t * 23.0)).toFloat().coerceIn(0.1f, 1f)
            level(v)
        }
        level(0f)
        return true
    }

    private fun splitForSpeech(text: String): List<String> {
        val result = mutableListOf<String>()
        var current = StringBuilder()
        val sentences = text.replace(Regex("\\s+"), " ")
            .split(Regex("(?<=[.!?।])\\s+"))
        for (sentence in sentences) {
            var remaining = sentence.trim()
            while (remaining.isNotEmpty()) {
                val room = 180 - current.length
                if (remaining.length <= room) {
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(remaining)
                    remaining = ""
                } else if (room > 35) {
                    val cut = remaining.lastIndexOf(' ', room).let { if (it > 30) it else room }
                    if (current.isNotEmpty()) {
                        result.add(current.toString())
                        current = StringBuilder()
                    }
                    result.add(remaining.substring(0, cut).trim())
                    remaining = remaining.substring(cut).trim()
                } else {
                    if (current.isNotEmpty()) {
                        result.add(current.toString())
                        current = StringBuilder()
                    } else {
                        val cut = remaining.lastIndexOf(' ', 180).let { if (it > 30) it else 180 }
                        result.add(remaining.substring(0, cut).trim())
                        remaining = remaining.substring(cut).trim()
                    }
                }
            }
            if (current.length >= 120) {
                result.add(current.toString())
                current = StringBuilder()
            }
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result.filter { it.isNotBlank() }
    }

    private fun speaking(value: Boolean) { main.post { onSpeaking?.invoke(value) } }
    private fun level(value: Float) { main.post { onLevel?.invoke(value) } }
    private fun error(value: String) { main.post { onError?.invoke(value) } }
}
