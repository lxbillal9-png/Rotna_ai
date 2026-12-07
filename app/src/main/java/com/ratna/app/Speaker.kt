package com.ratna.app

import android.content.Context
import android.speech.tts.Voice
import android.os.Handler
import android.os.Looper
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Ratna Gemini voice output. Long answers are spoken in short chunks. */
object Speaker {
    var onSpeaking: ((Boolean) -> Unit)? = null
    var onLevel: ((Float) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    /** সব কথা বলা শেষ হলে (ব্যবহারকারী থামালে নয়) ডাকা হয় */
    var onIdle: (() -> Unit)? = null

    private val pending = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var gen = 0
    fun isBusy(): Boolean = pending.get() > 0

    @Volatile private var app: Context? = null
    @Volatile private var stopped = false
    private val queue = LinkedBlockingQueue<String>()
    @Volatile private var worker: Thread? = null
    private val main = Handler(Looper.getMainLooper())

    fun init(ctx: Context) { app = ctx.applicationContext }
    fun voices(): List<Voice> = emptyList()
    fun setVoice(ctx: Context, name: String) { }

    fun speak(ctx: Context, text: String) {
        if (text.isBlank()) return
        init(ctx)
        stopped = false
        pending.incrementAndGet()
        queue.offer(text)
        ensureWorker()
    }

    fun stop() {
        gen++
        pending.set(0)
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
                val text = try { queue.poll(30, TimeUnit.SECONDS) }
                catch (_: InterruptedException) { break }
                if (text == null) {
                    if (queue.isEmpty()) break
                    continue
                }
                val g = gen
                try { process(text, g) }
                catch (e: Exception) {
                    error(e.message?.take(180) ?: "কণ্ঠ তৈরি করা যায়নি")
                } finally { finishOne(g) }
            }
            speaking(false)
            level(0f)
        }.apply {
            name = "Ratna-Gemini-TTS"
            isDaemon = true
            start()
        }
    }

    // ছোট বাক্য আগে পাঠানো হয়, তাই পুরো উত্তরের অডিও তৈরি হওয়া পর্যন্ত অপেক্ষা করতে হয় না।
    private fun finishOne(g: Int) {
        if (g != gen) return
        if (pending.decrementAndGet() <= 0) {
            pending.set(0)
            main.post { onIdle?.invoke() }
        }
    }

    private fun process(text: String, g: Int) {
        fun dead() = stopped || g != gen
        val ctx = app ?: return
        if (dead()) return
        if (!Prefs.sweet(ctx)) {
            error("মধুর কণ্ঠ চালু নেই। সেটিং থেকে মেয়ের মধুর কণ্ঠ বেছে নিন।")
            return
        }
        if (Prefs.apiKey(ctx).isBlank()) {
            error("মধুর কণ্ঠের জন্য Settings-এ Gemini API Key দিন।")
            return
        }

        val chunks = splitForSpeech(text)
        for (chunk in chunks) {
            if (dead()) break
            val pcm = GeminiVoice.fetch(ctx, chunk)
            if (pcm == null || dead()) {
                if (!dead()) error("এই বাক্যের অডিও তৈরি হয়নি। ইন্টারনেট ও Gemini API Key পরীক্ষা করুন।")
                break
            }
            speaking(true)
            try {
                GeminiVoice.play(pcm) { value -> if (!dead()) level(value) }
            } finally {
                level(0f)
                speaking(false)
            }
        }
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
