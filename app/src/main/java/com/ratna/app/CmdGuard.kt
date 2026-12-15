package com.ratna.app

import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * একই কমান্ড দুইবার চলা বন্ধ করে।
 * - একই টুল + একই আর্গুমেন্ট যদি এখনো চলছে, দ্বিতীয় ডাক অপেক্ষা করে প্রথমের ফলই পায় (আবার চলে না)।
 * - সদ্য-শেষ সফল কাজ (অ্যাপ খোলা, মেসেজ/কল পাঠানো ইত্যাদি) ছোট সময়ের মধ্যে আবার এলে আবার চলে না।
 * - ব্যর্থ বা অনুমতি-চাওয়া ফল জমা রাখা হয় না, তাই "হ্যাঁ" বলার পর/ব্যর্থতার পর আবার চেষ্টা ঠিকই চলে।
 * - স্ক্রিন দেখে নেওয়া টুল (read_screen, look_at_screen, tap ইত্যাদির পরের ধাপ) স্বাভাবিকভাবেই বারবার চলতে পারে।
 */
object CmdGuard {
    const val DUP_PREFIX = "[ডুপ্লিকেট — একই কমান্ড এইমাত্র চালানো হয়েছে, আবার চালানো হয়নি] "

    private class Entry(val startAt: Long) {
        val latch = CountDownLatch(1)
        @Volatile var result: String? = null
        @Volatile var endAt = 0L
    }

    /** শেষ হওয়ার পর এই সময় পর্যন্ত একই ডাক ডুপ্লিকেট ধরা হয় */
    private val AFTER_END = mapOf(
        "open_app" to 4000L, "open_url" to 4000L, "open_settings" to 4000L, "youtube_play" to 5000L, "play_music" to 5000L,
        "navigate" to 5000L, "take_photo" to 5000L,
        "send_sms" to 15000L, "send_whatsapp" to 15000L, "call" to 15000L, "whatsapp_call" to 15000L, "whatsapp_open_chat" to 4000L,
        "set_alarm" to 8000L, "set_timer" to 8000L, "create_reminder" to 8000L, "compose_email" to 8000L,
        "uninstall_app" to 8000L, "force_stop_app" to 6000L, "clear_notifications" to 6000L
    )

    /** সমান্তরালে একই মুহূর্তে আসা হুবহু ডাক (শুরু থেকে এই সময়ের মধ্যে) ডুপ্লিকেট */
    private val FROM_START = mapOf(
        "tap" to 700L, "tap_text" to 700L, "tap_xy" to 700L, "double_tap" to 700L, "type_text" to 700L, "scroll" to 700L,
        "swipe" to 700L, "press" to 700L, "pinch" to 700L, "edit_text" to 700L, "media" to 700L, "volume_adjust" to 700L
    )

    private val lock = Any()
    private val recent = HashMap<String, Entry>()

    private fun fresh(e: Entry, name: String, now: Long): Boolean {
        if (e.endAt == 0L) return true // এখনো চলছে
        val after = AFTER_END[name]
        if (after != null) return now - e.endAt < after
        val from = FROM_START[name] ?: return false
        return now - e.startAt < from
    }

    private fun cacheable(r: String) = !r.startsWith("[অনুমতি দরকার") && !Tools.looksFailed(r)

    fun once(name: String, args: JSONObject, exec: () -> String): String {
        val tracked = name in AFTER_END || name in FROM_START
        if (!tracked) return exec()
        val key = name + "|" + args.toString()
        val entry = Entry(System.currentTimeMillis())
        var wait: Entry? = null
        synchronized(lock) {
            val now = System.currentTimeMillis()
            recent.entries.removeAll { now - (if (it.value.endAt == 0L) it.value.startAt else it.value.endAt) > 60_000L }
            val e = recent[key]
            if (e != null && fresh(e, name, now)) wait = e else recent[key] = entry
        }
        val w = wait
        if (w != null) {
            try { w.latch.await(20, TimeUnit.SECONDS) } catch (_: InterruptedException) { }
            val r = w.result
            if (r != null) return DUP_PREFIX + r
            synchronized(lock) { recent[key] = entry } // প্রথমটি সফল হয়নি — আবার চেষ্টা চলবে
        }
        var res: String? = null
        try {
            val r = exec()
            res = r
            return r
        } finally {
            entry.result = if (res != null && cacheable(res)) res else null
            entry.endAt = System.currentTimeMillis()
            if (entry.result == null) synchronized(lock) { if (recent[key] === entry) recent.remove(key) }
            entry.latch.countDown()
        }
    }
}
