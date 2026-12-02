package com.ratna.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.random.Random

object Speaker {
    var onSpeaking: ((Boolean) -> Unit)? = null
    var onLevel: ((Float) -> Unit)? = null

    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    private var voiceName = ""
    private val queue = LinkedBlockingQueue<String>()
    private var worker: Thread? = null
    @Volatile private var stopped = false
    @Volatile private var latch: CountDownLatch? = null
    private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())

    fun init(ctx: Context) {
        app = ctx.applicationContext
        if (tts != null) return
        voiceName = Prefs.voice(ctx)
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val t = tts
                if (t != null) {
                    val r = t.setLanguage(Locale("bn", "BD"))
                    if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                        t.setLanguage(Locale.getDefault())
                    }
                    applyVoice()
                    t.setPitch(1.25f)
                    t.setSpeechRate(0.95f)
                    t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) { latch?.countDown() }
                        @Deprecated("deprecated")
                        override fun onError(utteranceId: String?) { latch?.countDown() }
                        override fun onStop(utteranceId: String?, interrupted: Boolean) { latch?.countDown() }
                    })
                    ready = true
                }
            }
        }
    }

    private fun applyVoice() {
        try {
            val v = tts?.voices?.firstOrNull { it.name == voiceName }
            if (v != null) tts?.voice = v
        } catch (e: Exception) { }
    }

    fun voices(): List<android.speech.tts.Voice> {
        return try {
            tts?.voices?.filter { it.locale.language == "bn" }?.sortedBy { it.name } ?: emptyList()
        } catch (e: Exception) { emptyList() }
    }

    fun setVoice(ctx: Context, name: String) {
        voiceName = name
        Prefs.setVoice(ctx, name)
        applyVoice()
    }

    fun speak(ctx: Context, text: String) {
        init(ctx)
        queue.add(text)
        ensureWorker()
    }

    fun stop() {
        stopped = true
        queue.clear()
        GeminiVoice.stop()
        try { tts?.stop() } catch (e: Exception) { }
        latch?.countDown()
    }

    private fun ensureWorker() {
        if (worker?.isAlive == true) return
        worker = Thread {
            while (true) {
                val t = queue.poll(30, TimeUnit.SECONDS)
                if (t == null) { if (queue.isEmpty()) break else continue }
                try { process(t) } catch (e: Exception) { }
            }
        }.also { it.isDaemon = true; it.start() }
    }

    private fun speaking(b: Boolean) { main.post { onSpeaking?.invoke(b) } }
    private fun level(l: Float) { onLevel?.invoke(l) }

    private fun process(text: String) {
        val ctx = app ?: return
        stopped = false
        var done = false
        if (Prefs.sweet(ctx) && Prefs.apiKey(ctx).isNotBlank()) {
            val pcm = GeminiVoice.fetch(ctx, text)
            if (pcm != null && !stopped) {
                speaking(true)
                GeminiVoice.play(pcm) { level(it) }
                done = true
            }
        }
        if (!done && !stopped) deviceSpeak(text)
        level(0f)
        if (queue.isEmpty()) speaking(false)
    }

    private fun deviceSpeak(text: String) {
        var waited = 0
        while (!ready && waited < 40) { Thread.sleep(100); waited++ }
        val tt = tts ?: return
        if (!ready) return
        speaking(true)
        val l = CountDownLatch(1)
        latch = l
        tt.speak(text, TextToSpeech.QUEUE_FLUSH, null, System.nanoTime().toString())
        var n = 0
        val maxN = text.length * 2 + 60
        while (!l.await(110, TimeUnit.MILLISECONDS)) {
            if (stopped || ++n > maxN) { tt.stop(); break }
            level(0.25f + Random.nextFloat() * 0.6f)
        }
    }
}
