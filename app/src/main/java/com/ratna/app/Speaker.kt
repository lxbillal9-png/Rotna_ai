package com.ratna.app

import android.content.Context
import android.speech.tts.Voice
import android.os.Handler
import android.os.Looper
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Ratna voice output:
 * - Uses Gemini TTS only.
 * - Does NOT fall back to Android/Google system TextToSpeech.
 * - Keeps the existing callbacks and method signatures used by MainActivity.
 */
object Speaker {
    var onSpeaking: ((Boolean) -> Unit)? = null
    var onLevel: ((Float) -> Unit)? = null

    @Volatile private var app: Context? = null
    @Volatile private var stopped = false

    private val queue = LinkedBlockingQueue<String>()
    private var worker: Thread? = null
    private val main = Handler(Looper.getMainLooper())

    fun init(ctx: Context) {
        app = ctx.applicationContext
    }

    // System voices are intentionally unavailable: Ratna no longer uses phone TTS.
    fun voices(): List<Voice> = emptyList()

    // Kept for compatibility with existing MainActivity code.
    fun setVoice(ctx: Context, name: String) {
        // Gemini voice selection is handled by Prefs.setGVoice().
    }

    fun speak(ctx: Context, text: String) {
        if (text.isBlank()) return
        init(ctx)
        stopped = false
        queue.offer(text)
        ensureWorker()
    }

    fun stop() {
        stopped = true
        queue.clear()
        GeminiVoice.stop()
        speaking(false)
        level(0f)
    }

    private fun ensureWorker() {
        if (worker?.isAlive == true) return

        worker = Thread {
            while (!Thread.currentThread().isInterrupted) {
                val text = try {
                    queue.poll(30, TimeUnit.SECONDS)
                } catch (_: InterruptedException) {
                    break
                }

                if (text == null) {
                    if (queue.isEmpty()) break
                    continue
                }

                try {
                    process(text)
                } catch (_: Exception) {
                    // Keep the app alive if a voice request fails.
                }
            }
            speaking(false)
            level(0f)
        }.apply {
            name = "Ratna-Gemini-TTS"
            isDaemon = true
            start()
        }
    }

    private fun process(text: String) {
        val ctx = app ?: return
        if (stopped) return

        // Gemini TTS is the only voice engine. No Android TTS fallback.
        if (!Prefs.sweet(ctx) || Prefs.apiKey(ctx).isBlank()) {
            speaking(false)
            level(0f)
            return
        }

        val pcm = GeminiVoice.fetch(ctx, text)
        if (pcm == null || stopped) {
            speaking(false)
            level(0f)
            return
        }

        speaking(true)
        try {
            GeminiVoice.play(pcm) { value ->
                if (!stopped) level(value)
            }
        } finally {
            level(0f)
            if (queue.isEmpty() || stopped) speaking(false)
        }
    }

    private fun speaking(value: Boolean) {
        main.post { onSpeaking?.invoke(value) }
    }

    private fun level(value: Float) {
        main.post { onLevel?.invoke(value) }
    }
}
