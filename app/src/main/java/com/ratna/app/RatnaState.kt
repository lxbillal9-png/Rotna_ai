package com.ratna.app

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

/** লাইভ সেশনের অবস্থা — সার্ভিস লেখে, UI পড়ে। */
object RatnaState {
    enum class Phase { OFF, CONNECTING, LISTENING, THINKING, SPEAKING, MUTED, ERROR }

    interface Listener {
        fun onPhase(phase: Phase, text: String)
        /** who: 0 = ব্যবহারকারী, 1 = রত্না, 2 = সিস্টেম/টুল */
        fun onStream(who: Int, text: String)
        fun onCommit(who: Int)
    }

    @Volatile var phase = Phase.OFF
    @Volatile var status = ""
    @Volatile var level = 0f
    @Volatile var emotion: Emotion = Emotion.NEUTRAL
    @Volatile var emotionAt = 0L

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<Listener>()

    fun add(l: Listener) { listeners.addIfAbsent(l) }
    fun remove(l: Listener) { listeners.remove(l) }

    fun setPhase(p: Phase, text: String = "") {
        phase = p
        status = text
        main.post { listeners.forEach { it.onPhase(p, text) } }
    }
    fun stream(who: Int, text: String) {
        if (who == 0 || who == 1) {
            EmotionDetector.detect(text, who)?.let { emotion = it; emotionAt = android.os.SystemClock.elapsedRealtime() }
        }
        main.post { listeners.forEach { it.onStream(who, text) } }
    }
    fun commit(who: Int) { main.post { listeners.forEach { it.onCommit(who) } } }
    fun system(text: String) { stream(2, text); commit(2) }
}
