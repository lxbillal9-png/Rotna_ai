package com.ratna.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ইন্টারনেট না থাকলে (বা নেটওয়ার্ক-ত্রুটিতে) চ্যাটের সীমিত স্থানীয় উত্তর।
 * কোনো এআই মডেল নয় — শুধু ফোনের নিজের তথ্য: সময়, তারিখ, ব্যাটারি, সালাম/ধন্যবাদ, আর অ্যাডমিন ↔ ইউজার মোড বদল।
 * চেনা প্রশ্ন না হলে null ফেরত দেয়, তখন ডাকার জায়গা পরিষ্কার "ইন্টারনেট নেই" বার্তা দেখায়।
 */
object OfflineBrain {

    private fun bn(pattern: String) = SimpleDateFormat(pattern, Locale("bn", "BD")).format(Date())

    private fun battery(c: Context): String? = try {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = (i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        if (lvl < 0) null else "ব্যাটারি এখন ${lvl * 100 / scale}%" + if (charging) ", চার্জ হচ্ছে।" else "।"
    } catch (_: Exception) { null }

    fun answer(c: Context, question: String): String? {
        val t = question.trim().lowercase()
        if (t.isEmpty()) return null
        fun has(vararg k: String) = k.any { t.contains(it) }
        val act = has("যাও", "ফেরো", "ফিরে", "চালু করো", "বদলাও", "করো") && !has("?", "কীভাবে", "কেন", "কেমন")

        return when {
            (has("ইউজার মোড") || has("অ্যাডমিন মোড")) && act ->
                if (!AdminSession.isVerified()) "অ্যাডমিন ফেস-যাচাই এখনো হয়নি, তাই মোড বদলানো যাবে না। ইন্টারনেট চালু করে 'আমার ফেস ডিটেক্ট করো' বলুন।"
                else AdminSession.switchMode(c, if (has("ইউজার মোড")) AdminSession.Mode.USER else AdminSession.Mode.ADMIN)
            has("সময়", "কয়টা বাজে", "কটা বাজে", "what time") -> "এখন সময় ${bn("hh:mm a")}।"
            has("তারিখ", "আজ কী বার", "আজ কি বার", "কত তারিখ", "what date") -> "আজ ${bn("EEEE, d MMMM yyyy")}।"
            has("ব্যাটারি", "চার্জ", "battery") -> battery(c)
            has("আসসালামু", "সালাম") -> "ওয়া আলাইকুমুস সালাম।"
            has("ধন্যবাদ", "thanks", "thank you") -> "আপনাকেও ধন্যবাদ।"
            else -> null
        }
    }

    const val NO_NET = "ইন্টারনেট নেই। ইন্টারনেট ছাড়া শুধু সময়, তারিখ, ব্যাটারি আর মোড-বদলের মতো সীমিত কাজ পারি; বাকি উত্তরের জন্য ইন্টারনেট চালু করে আবার বলুন।"
}
