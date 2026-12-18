package com.ratna.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ইন্টারনেট না থাকলে (বা নেটওয়ার্ক-ত্রুটিতে) চ্যাটের সীমিত স্থানীয় উত্তর।
 * কোনো এআই মডেল নয় — শুধু ফোনের নিজের তথ্য: সময়, তারিখ, ব্যাটারি, সালাম/ধন্যবাদ।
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

    private val NOTE_ADD = Regex("^(?:নোট করো|নোট রাখো|নোট লেখো|নোট|note)\\s*[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val TASK_ADD = Regex("^(?:টাস্ক যোগ করো|টাস্ক যোগ|টাস্ক|করণীয়|task add|add task|task)\\s*[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val REMEMBER = Regex("^(?:মনে রাখো|মনে রেখো|remember)\\s*[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val OPEN_EN = Regex("^(?:open|launch)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val OPEN_BN = Regex("^(.+?)\\s+(?:খোলো|খুলো|খুলে দাও|ওপেন করো|চালু করো)$")

    /** ইন্টারনেট ছাড়া চলা নিয়মভিত্তিক স্থানীয় কাজ (কোনো এআই মডেল নয়) */
    fun answer(c: Context, question: String): String? {
        val raw = question.trim()
        val t = raw.lowercase()
        if (t.isEmpty()) return null
        // Banglish/মিশ্র লেখার স্বাভাবিক বাংলা রূপও মিলিয়ে দেখি (নাম/অ্যাপ/সংখ্যা অক্ষত থাকে)
        val tn = BanglishEngine.bengaliOf(raw).lowercase()
        // আঞ্চলিক ভাষা চালু থাকলে প্রমিত রূপেও মিলিয়ে দেখি (যেমন কিতা→কী, আঁই→আমি)
        val rn = Regional.normalize(c, raw).lowercase()
        fun has(vararg k: String) = k.any { t.contains(it) || (tn.isNotEmpty() && tn.contains(it)) || rn.contains(it) }

        // ইসলামিক কমান্ড (অফলাইনেও চলে — কুরআন bundle, তিলাওয়াত ডাউনলোড করা থাকলে)
        IslamicCommands.handle(c, raw)?.let { return it }

        // দৈনন্দিন যত্ন/নামাজ/হিসাব/briefing (অফলাইনেও চলে)
        DailyFeatures.handle(c, raw)?.let { return it }

        // নোট ও টাস্ক
        NOTE_ADD.find(raw)?.let { return LocalStore.add(c, "notes", it.groupValues[1]) }
        TASK_ADD.find(raw)?.let { return LocalStore.add(c, "tasks", it.groupValues[1]) }
        if (has("আমার নোট", "নোট দেখাও", "নোটগুলো") || t == "notes") return LocalStore.list(c, "notes")
        if (has("আমার টাস্ক", "টাস্ক দেখাও", "আমার করণীয়") || t == "tasks") return LocalStore.list(c, "tasks", true)

        // স্থানীয় স্মৃতি
        REMEMBER.find(raw)?.let { Prefs.addMemory(c, it.groupValues[1]); return "মনে রাখলাম।" }
        if (has("কী মনে আছে", "কি মনে আছে", "what do you remember"))
            return Prefs.memory(c).let { if (it.isEmpty()) "এখনো কিছু মনে রাখা নেই।" else it.joinToString("\n") { m -> "- $m" } }

        // অনুমোদিত ফোন-কন্ট্রোল (অফলাইনে চলে)
        if (has("টর্চ", "ফ্ল্যাশলাইট", "flashlight")) {
            val off = has("নেভাও", "নিভাও", "বন্ধ", " off", "off ")
            return Tools.run(c, "flashlight", JSONObject().put("on", !off))
        }
        if (has("ফোনের অবস্থা", "phone status")) return Tools.run(c, "phone_status", JSONObject())
        if (has("র‍্যাম", "র্যাম", "ram ", "স্টোরেজ", "storage"))
            return SelfTools.deviceInfo(c, if (has("স্টোরেজ", "storage")) "storage" else "ram", "")
        val app = OPEN_EN.find(raw)?.groupValues?.get(1) ?: OPEN_BN.find(raw)?.groupValues?.get(1)
            ?: (if (tn.isNotEmpty()) OPEN_BN.find(tn)?.groupValues?.get(1) else null)
            ?: OPEN_BN.find(Regional.commandRewrite(c, raw))?.groupValues?.get(1)
        if (app != null && app.length < 40) return AppFinder.open(c, app)

        // আঞ্চলিক ভাষা চালু থাকলে তথ্যমূলক উত্তরের আগে সেই ভাষার তৈরি বাক্যাংশ;
        // সময়/তারিখ/শতাংশের আঞ্চলিক template অভিধানে নেই বলে মূল তথ্যটুকু প্রমিত রূপে থাকে।
        val frame = if (Regional.isActive(c)) Regional.phrase(c, "ok", "") + " " else ""
        return when {
            has("সময়", "কয়টা বাজে", "কটা বাজে", "what time") -> frame + "এখন সময় ${bn("hh:mm a")}।"
            has("তারিখ", "আজ কী বার", "আজ কি বার", "কত তারিখ", "what date") -> frame + "আজ ${bn("EEEE, d MMMM yyyy")}।"
            has("ব্যাটারি", "চার্জ", "battery") -> battery(c)?.let { frame + it }
            has("কেমন আছ", "কেমন আছেন", "কেমন আছো", "how are you") ->
                Regional.phrase(c, "iAmWell", "আমি ভালো আছি।") + " " + Regional.phrase(c, "howAreYou", "আপনি কেমন আছেন?")
            has("আসসালামু", "সালাম") -> "ওয়া আলাইকুমুস সালাম। " + Regional.phrase(c, "howAreYou", "কেমন আছেন?")
            has("ধন্যবাদ", "thanks", "thank you") -> Regional.phrase(c, "thanks", "আপনাকেও ধন্যবাদ।")
            has("বিদায়", "আল্লাহ হাফেজ", "bye", "goodbye") -> Regional.phrase(c, "bye", "আল্লাহ হাফেজ। আবার কথা হবে।")
            else -> null
        }
    }

    const val NO_NET = "ইন্টারনেট নেই (বা অফলাইন মোড চালু)। এখন শুধু সময়, তারিখ, ব্যাটারি, নোট, টাস্ক, স্মৃতি, অ্যাপ খোলা, টর্চের মতো স্থানীয় কাজ পারি; বাকি উত্তরের জন্য ইন্টারনেট চালু করুন বা সেটিংসে লোকাল এআই-সার্ভার দিন।"
}
