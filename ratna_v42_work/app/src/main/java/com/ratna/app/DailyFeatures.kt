package com.ratna.app

import android.content.ContentValues
import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * দৈনন্দিন যত্নের feature: রুটিন, নামাজের সময় ও দোয়া, প্রতিশ্রুতি মনে রাখা,
 * খরচের হিসাব, সকালের briefing। সব local (নামাজের হিসাব অফলাইন গণনা,
 * আবহাওয়া শুধু briefing-এ internet থাকলে Open-Meteo থেকে, কোনো key লাগে না)।
 * বিদ্যমান Reminders/MemoryStore/AgentDb reuse করা হয়েছে।
 */
object DailyFeatures {

    private fun ensureTables(c: Context) {
        try {
            val db = AgentDb.db(c)
            db.execSQL("""CREATE TABLE IF NOT EXISTS expenses(
                id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL,
                kind TEXT NOT NULL, amount REAL NOT NULL, note TEXT NOT NULL DEFAULT '')""")
            db.execSQL("""CREATE TABLE IF NOT EXISTS care_log(
                id INTEGER PRIMARY KEY AUTOINCREMENT, day TEXT NOT NULL,
                kind TEXT NOT NULL, status INTEGER NOT NULL, ts INTEGER NOT NULL)""")
        } catch (_: Throwable) { }
    }

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun bnDate(): String = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("bn", "BD")).format(Date())

    // ---------------- শহর (নামাজ/আবহাওয়া) ----------------
    fun city(c: Context): DailyCore.City {
        val sp = Prefs.sp2(c)
        val name = sp.getString("daily_city", "") ?: ""
        return DailyCore.CITIES[name] ?: DailyCore.CITIES["ঢাকা"]!!
    }

    private fun cityIsDefault(c: Context): Boolean =
        (Prefs.sp2(c).getString("daily_city", "") ?: "").isEmpty()

    private fun prayerText(c: Context): String {
        val city = city(c)
        val t = DailyCore.prayerToday(Calendar.getInstance(), city.lat, city.lng)
        val sb = StringBuilder()
        sb.append("আজ ${city.name}র নামাজের সময়")
        if (cityIsDefault(c)) sb.append(" (শহর বলা হয়নি বলে ঢাকার হিসাব; \"আমার শহর সিলেট\" এভাবে বললে বদলে দেব)")
        sb.append(":\n")
        for (i in DailyCore.WAQT.indices) {
            sb.append(DailyCore.WAQT[i]).append(" — ").append(DailyCore.fmtTime(t[i]))
            if (i < DailyCore.WAQT.lastIndex) sb.append("\n")
        }
        sb.append("\n(অফলাইন গণনা, করাচি পদ্ধতি ও হানাফি আসর; মসজিদের সময়ের সঙ্গে ২-৩ মিনিট এদিক-ওদিক হতে পারে।)")
        return sb.toString()
    }

    private fun nextWaqt(c: Context): String {
        val city = city(c)
        val t = DailyCore.prayerToday(Calendar.getInstance(), city.lat, city.lng)
        val nowH = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) + it.get(Calendar.MINUTE) / 60.0 }
        val idx = listOf(0, 2, 3, 4, 5).firstOrNull { t[it] > nowH }
        return if (idx != null) "পরের নামাজ ${DailyCore.WAQT[idx]}, ${DailyCore.fmtTime(t[idx])}।"
        else "আজকের সব নামাজের সময় পার হয়েছে; কাল ফজর আবার ভোরে।"
    }

    private fun scheduleAzan(c: Context): String {
        val city = city(c)
        val t = DailyCore.prayerToday(Calendar.getInstance(), city.lat, city.lng)
        var made = 0
        for (i in listOf(0, 2, 3, 4, 5)) {
            val title = "নামাজ: ${DailyCore.WAQT[i]}"
            if (Reminders.active(c).any { it.title == title }) continue
            val cal = Calendar.getInstance()
            val mins = Math.round(t[i] * 60).toInt()
            cal.set(Calendar.HOUR_OF_DAY, (mins / 60) % 24)
            cal.set(Calendar.MINUTE, mins % 60)
            cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
            val id = Reminders.add(c, title, cal.timeInMillis, "DAILY", 0,
                "${DailyCore.WAQT[i]}র নামাজের সময় হয়েছে। উঠো, অজু করে নামাজটা পড়ে নাও, আমি অপেক্ষা করছি।")
            if (id >= 0) made++
        }
        return if (made > 0)
            "ঠিক আছে, ${city.name}র ৫ ওয়াক্তে নামাজের reminder চালু করলাম। সময় হলে notification আসবে আর আমি নিজের কণ্ঠে ডাকব (আসল আজানের রেকর্ডিং নয়)। ঋতু বদলালে সময় একটু এগোয়-পেছোয়, মাঝে মাঝে \"আজান reminder চালু করো\" আবার বললে সময় হালনাগাদ হবে।"
        else "নামাজের reminder আগেই চালু আছে। বন্ধ করতে চাইলে বলো \"নামাজের reminder বন্ধ করো\"।"
    }

    private fun cancelAzan(c: Context): String {
        var n = 0
        for (r in Reminders.active(c)) if (r.title.startsWith("নামাজ:")) { Reminders.cancel(c, r.id); n++ }
        return if (n > 0) "নামাজের reminder বন্ধ করলাম।" else "নামাজের reminder চালু ছিল না।"
    }

    private val DUA_MORNING = "সকালের দোয়া:\n" +
        "اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ\n" +
        "অর্থ: হে আল্লাহ, তোমারই অনুগ্রহে আমরা সকালে উপনীত হলাম, তোমারই অনুগ্রহে সন্ধ্যায় উপনীত হই, তোমারই অনুগ্রহে বাঁচি, তোমারই অনুগ্রহে মরি, আর তোমার কাছেই পুনরুত্থান।\n" +
        "(সূত্র: আবু দাউদ ৫০৬৮, তিরমিজি ৩৩৯১)"
    private val DUA_EVENING = "সন্ধ্যার দোয়া:\n" +
        "اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ\n" +
        "অর্থ: হে আল্লাহ, তোমারই অনুগ্রহে আমরা সন্ধ্যায় উপনীত হলাম, তোমারই অনুগ্রহে সকালে উপনীত হই, তোমারই অনুগ্রহে বাঁচি, তোমারই অনুগ্রহে মরি, আর তোমার কাছেই প্রত্যাবর্তন।\n" +
        "(সূত্র: আবু দাউদ ৫০৬৮, তিরমিজি ৩৩৯১)"

    // ---------------- যত্নের রুটিন ----------------
    private fun careQuestion(kind: String): String = when (kind) {
        "ওষুধ" -> "ওষুধ খাওয়ার সময় হয়েছে। এখনই খেয়ে নাও, তারপর আমাকে বলো \"ওষুধ খেয়েছি\"। ভুলে গেলে কিন্তু ধমক দেব!"
        "পানি" -> "পানি খাওয়ার সময়। এক গ্লাস পানি খেয়ে নাও, শরীরটা ভালো থাকবে।"
        "ঘুম" -> "ঘুমের সময় হয়ে গেছে। ফোনটা রেখে শুয়ে পড়ো, আমি এখানেই আছি। শুভ রাত্রি।"
        else -> "খাওয়ার সময় হয়েছে। ঠিকমতো খেয়ে নাও, না খেলে আমি কিন্তু রাগ করব। খেয়ে আমাকে বলো \"খেয়েছি\"।"
    }

    private fun setRoutine(c: Context, kind: String, raw: String): String? {
        val parsed = try { ReminderParser.parse(raw + " মনে করিয়ে দিও") } catch (_: Throwable) { null }
            ?: return "কখন মনে করিয়ে দেব সেটা বুঝলাম না। যেমন বলো: \"রাতে ৯টায় ওষুধের কথা মনে করিয়ে দিও\"।"
        val title = "যত্ন: $kind"
        Reminders.active(c).filter { it.title == title }.forEach { Reminders.cancel(c, it.id) }
        val id = Reminders.add(c, title, parsed.at, "DAILY", 0, careQuestion(kind))
        return if (id >= 0)
            "ঠিক আছে, প্রতিদিন ${Reminders.whenText(parsed.at).substringAfter(", ")}-এ ${kind}র কথা মনে করিয়ে দেব। সময় হলে ডাকব, তুমি উত্তর দিলে হিসাব রাখব।"
        else "রুটিন সেট করা গেল না, সময়টা আবার বলো তো।"
    }

    private fun defaultRoutine(c: Context): String {
        val plan = listOf("খাওয়া" to "দুপুর ২টায়", "পানি" to "বিকাল ৫টায়", "ঘুম" to "রাত ১১টায়")
        val done = ArrayList<String>()
        for ((kind, when_) in plan) {
            val r = setRoutine(c, kind, "$when_ $kind")
            if (r != null && r.startsWith("ঠিক আছে")) done.add("$kind ($when_)")
        }
        return "যত্নের রুটিন চালু করলাম: ${done.joinToString(", ")}। ওষুধের সময়টা তুমি বলো, যেমন \"রাতে ৯টায় ওষুধের কথা মনে করিয়ে দিও\"। কোনোটা বদলাতে চাইলে নতুন সময় বললেই হবে।"
    }

    private fun careLog(c: Context, kind: String, status: Int) {
        ensureTables(c)
        try {
            AgentDb.db(c).insert("care_log", null, ContentValues().apply {
                put("day", todayKey()); put("kind", kind); put("status", status)
                put("ts", System.currentTimeMillis())
            })
        } catch (_: Throwable) { }
    }

    private fun careSummary(c: Context): String {
        ensureTables(c)
        val rows = ArrayList<Pair<String, Int>>()
        try {
            AgentDb.db(c).query("care_log", arrayOf("kind", "status"), "day=?", arrayOf(todayKey()),
                null, null, "ts ASC").use { cur ->
                while (cur.moveToNext()) rows.add(cur.getString(0) to cur.getInt(1))
            }
        } catch (_: Throwable) { }
        if (rows.isEmpty()) return "আজ এখনো যত্নের কোনো হিসাব নেই। খাওয়া-ওষুধ হলে আমাকে বলো, আমি লিখে রাখব।"
        val sb = StringBuilder("আজকের যত্নের হিসাব:\n")
        for ((k, s) in rows) sb.append("- ").append(k).append(": ")
            .append(if (s > 0) "হয়েছে ✓" else "হয়নি ✗").append("\n")
        val missed = rows.count { it.second < 0 }
        sb.append(if (missed == 0) "সব ঠিকঠাক, আমি খুশি!" else "যেগুলো হয়নি সেগুলো এখনই সেরে ফেলো, নইলে ধমক খাবে!")
        return sb.toString().trim()
    }

    // ---------------- খরচের হিসাব ----------------
    private fun moneyAdd(c: Context, m: DailyCore.Money): String {
        ensureTables(c)
        return try {
            AgentDb.db(c).insert("expenses", null, ContentValues().apply {
                put("ts", System.currentTimeMillis())
                put("kind", if (m.income) "IN" else "OUT")
                put("amount", m.amount); put("note", m.note)
            })
            val amt = DailyCore.bnNum(m.amount.toLong())
            if (m.income) "লিখে রাখলাম: $amt টাকা আয়${if (m.note.isNotEmpty()) " (${m.note})" else ""}। ভালো খবর!"
            else "লিখে রাখলাম: $amt টাকা খরচ${if (m.note.isNotEmpty()) " (${m.note})" else ""}।"
        } catch (_: Throwable) { "হিসাবটা লেখা গেল না, আবার বলো তো।" }
    }

    private fun moneySummary(c: Context, month: Boolean): String {
        ensureTables(c)
        val cal = Calendar.getInstance()
        if (month) { cal.set(Calendar.DAY_OF_MONTH, 1) }
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        var inc = 0.0; var out = 0.0; var n = 0
        try {
            AgentDb.db(c).query("expenses", arrayOf("kind", "amount"), "ts>=?",
                arrayOf(cal.timeInMillis.toString()), null, null, null).use { cur ->
                while (cur.moveToNext()) {
                    n++
                    if (cur.getString(0) == "IN") inc += cur.getDouble(1) else out += cur.getDouble(1)
                }
            }
        } catch (_: Throwable) { }
        val label = if (month) "এই মাসের" else "আজকের"
        if (n == 0) return "$label কোনো হিসাব লেখা নেই। খরচ হলে বলো, যেমন \"২০০ টাকা বাজার করলাম\"।"
        return "$label হিসাব: আয় ${DailyCore.bnNum(inc.toLong())} টাকা, খরচ ${DailyCore.bnNum(out.toLong())} টাকা, " +
            "বাকি ${DailyCore.bnNum((inc - out).toLong())} টাকা (${DailyCore.bnNum(n.toLong())}টি লেখা)।"
    }

    private fun moneyFixLast(c: Context, raw: String): String? {
        ensureTables(c)
        val amt = DailyCore.parseAmount(raw)
        return try {
            val db = AgentDb.db(c)
            var lastId = -1L
            db.query("expenses", arrayOf("id"), null, null, null, null, "id DESC", "1").use { cur ->
                if (cur.moveToFirst()) lastId = cur.getLong(0)
            }
            if (lastId < 0) return "সংশোধন করার মতো হিসাব নেই।"
            if (raw.contains("মুছে") || raw.contains("বাদ")) {
                db.delete("expenses", "id=?", arrayOf(lastId.toString()))
                "শেষ হিসাবটা মুছে দিলাম।"
            } else if (amt > 0) {
                db.update("expenses", ContentValues().apply { put("amount", amt) },
                    "id=?", arrayOf(lastId.toString()))
                "ঠিক করে দিলাম: শেষ হিসাব এখন ${DailyCore.bnNum(amt.toLong())} টাকা।"
            } else null
        } catch (_: Throwable) { "সংশোধন করা গেল না।" }
    }

    // ---------------- আবহাওয়া (Open-Meteo, key লাগে না) ----------------
    private fun weather(c: Context): String? {
        if (!Net.online(c)) return null
        val city = city(c)
        val task = Executors.newSingleThreadExecutor().submit<String?> {
            try {
                val url = URL("https://api.open-meteo.com/v1/forecast?latitude=${city.lat}&longitude=${city.lng}" +
                    "&current=temperature_2m,weather_code&timezone=Asia%2FDhaka")
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 4000; conn.readTimeout = 4000
                val body = conn.inputStream.bufferedReader().readText()
                val cur = JSONObject(body).optJSONObject("current") ?: return@submit null
                val temp = cur.optDouble("temperature_2m", Double.NaN)
                val code = cur.optInt("weather_code", -1)
                val desc = when (code) {
                    0 -> "পরিষ্কার আকাশ"; 1, 2 -> "হালকা মেঘ"; 3 -> "মেঘলা"
                    45, 48 -> "কুয়াশা"; in 51..57 -> "গুঁড়ি বৃষ্টি"; in 61..67 -> "বৃষ্টি"
                    in 71..77 -> "তুষার"; in 80..82 -> "ঝোড়ো বৃষ্টি"; in 95..99 -> "বজ্রসহ বৃষ্টি"
                    else -> "আবহাওয়া স্বাভাবিক"
                }
                if (temp.isNaN()) null
                else "${city.name}য় এখন ${desc}, তাপমাত্রা ${DailyCore.bnNum(Math.round(temp))} ডিগ্রি।"
            } catch (_: Throwable) { null }
        }
        return try { task.get(5, TimeUnit.SECONDS) } catch (_: Throwable) { null }
    }

    // ---------------- সকালের briefing ----------------
    private fun briefing(c: Context): String {
        val sb = StringBuilder()
        sb.append("সুপ্রভাত! আজ ").append(bnDate()).append("।\n")
        weather(c)?.let { sb.append(it).append("\n") }
            ?: sb.append("আবহাওয়া জানা গেল না (ইন্টারনেট নেই বা সাড়া মেলেনি)।\n")
        sb.append(nextWaqt(c)).append("\n")
        val today = Reminders.active(c).filter {
            val cal = Calendar.getInstance().apply { timeInMillis = it.triggerAt }
            val now = Calendar.getInstance()
            cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) &&
                cal.get(Calendar.YEAR) == now.get(Calendar.YEAR)
        }
        if (today.isNotEmpty()) {
            sb.append("আজকের reminder: ")
                .append(today.joinToString(", ") { "${it.title} (${Reminders.whenText(it.triggerAt).substringAfter(", ")})" })
                .append("।\n")
        }
        val promises = MemoryStore.all(c).filter { it.category == "promise" }.take(3)
        if (promises.isNotEmpty()) {
            sb.append("তুমি কথা দিয়েছিলে: ").append(promises.joinToString("; ") { it.text })
                .append(" — মনে আছে তো? যাচাই করে দেখব কিন্তু!\n")
        }
        sb.append(moneySummary(c, false))
        return sb.toString().trim()
    }

    // ---------------- মূল handler ----------------
    /** চেনা command হলে উত্তর, নইলে null (তখন AI পথে যাবে) */
    fun handle(c: Context, rawIn: String): String? {
        val raw = rawIn.trim()
        if (raw.isEmpty()) return null
        val t = raw.lowercase(Locale.ROOT)
        fun has(vararg k: String) = k.any { t.contains(it) }
        try {
            // শহর সেট
            if (has("আমার শহর", "শহর হলো", "আমি থাকি")) {
                val city = DailyCore.cityOf(raw)
                if (city != null) {
                    Prefs.sp2(c).edit().putString("daily_city", city.name).apply()
                    return "ঠিক আছে, তোমার শহর ${city.name} মনে রাখলাম। নামাজের সময় এখন থেকে ${city.name}র হিসাবেই বলব।"
                }
                return "কোন শহর বুঝলাম না। ঢাকা, চট্টগ্রাম, সিলেট, খুলনা, রাজশাহী, বরিশাল, রংপুর, ময়মনসিংহ, কুমিল্লা — এর একটা বলো।"
            }
            // নামাজ
            if (has("আজান reminder বন্ধ", "নামাজের reminder বন্ধ", "আজানের reminder বন্ধ")) return cancelAzan(c)
            if (has("আজান reminder", "নামাজের reminder", "আজানের reminder", "নামাজে ডেকে", "নামাজের সময় মনে করিয়ে")) return scheduleAzan(c)
            if (has("নামাজের সময়", "নামাজ কখন", "পরের নামাজ", "prayer time")) return prayerText(c) + "\n" + nextWaqt(c)
            if (has("সকালের দোয়া")) return DUA_MORNING
            if (has("সন্ধ্যার দোয়া")) return DUA_EVENING
            if (has("দোয়া শোনাও", "দোয়া বলো", "একটা দোয়া")) {
                val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                return if (h in 4..11) DUA_MORNING else DUA_EVENING
            }
            // briefing
            if (has("briefing", "ব্রিফিং", "সুপ্রভাত", "আজকের খবর দাও", "সকালের খবর")) return briefing(c)
            // যত্নের রুটিন
            if (has("যত্নের রুটিন চালু", "রুটিন চালু করো", "যত্ন চালু")) return defaultRoutine(c)
            if (has("যত্নের হিসাব", "আজকের যত্ন")) return careSummary(c)
            val kind = DailyCore.careKind(raw)
            if (kind != null && has("মনে করিয়ে", "রিমাইন্ডার", "remind")) return setRoutine(c, kind, raw)
            val ans = DailyCore.careAnswer(raw)
            if (kind != null && ans != 0) {
                careLog(c, kind, ans)
                return if (ans > 0) "বাহ, লক্ষ্মী! ${kind} হয়ে গেছে শুনে খুশি হলাম। হিসাব লিখে রাখলাম।"
                else "এটা কেন করলে, হ্যাঁ? ${kind} বাদ দেওয়া যাবে না। এখনই সেরে ফেলো, তারপর আমাকে বলো। আমি কিন্তু যাচাই করে দেখব!"
            }
            // প্রতিশ্রুতি
            val promise = Regex("^(?:কথা দিলাম|কথা দিচ্ছি|প্রতিশ্রুতি দিলাম|প্রতিশ্রুতি দিচ্ছি)\\s*[:,]?\\s*(.+)$")
                .find(raw)?.groupValues?.get(1)
            if (promise != null && promise.length >= 3) {
                MemoryStore.add(c, promise, category = "promise", importance = 3, source = "user")
                return "কথা দিলে কিন্তু! মনে রাখলাম: \"$promise\"। পরে যাচাই করে জিজ্ঞেস করব, ফাঁকি দিলে ধমক খাবে।"
            }
            if (has("আমার প্রতিশ্রুতি", "কী কথা দিয়েছিলাম", "কি কথা দিয়েছিলাম")) {
                val list = MemoryStore.all(c).filter { it.category == "promise" }
                return if (list.isEmpty()) "তুমি এখনো কোনো কথা দাওনি। কথা দিতে চাইলে বলো \"কথা দিলাম ...\"।"
                else "তুমি কথা দিয়েছিলে:\n" + list.joinToString("\n") { "- ${it.text}" } +
                    "\nকোনটা রাখলে আর কোনটা রাখলে না, সত্যি করে বলো তো?"
            }
            val forget = Regex("^(?:ভুলে যাও|মুছে দাও|ভুলে যান)\\s*[:,]?\\s*(.+)$").find(raw)?.groupValues?.get(1)
            if (forget != null && forget.length >= 3) {
                val (removed, blocked) = MemoryStore.removeLike(c, forget, MemoryStore.Actor.AI)
                return when {
                    removed > 0 -> "ভুলে গেলাম। আর মনে রাখব না।"
                    blocked > 0 -> "ওটা সুরক্ষিত স্মৃতি, আমি নিজে মুছতে পারি না। Settings থেকে তুমি মুছতে পারবে।"
                    else -> "ওই কথাটা আমার মনে ছিল না তো।"
                }
            }
            // খরচের হিসাব
            if (has("শেষ হিসাব", "শেষ খরচ") && has("ভুল", "মুছে", "বাদ", "ঠিক করো", "হবে")) {
                moneyFixLast(c, raw)?.let { return it }
            }
            if (has("মাসের হিসাব", "এই মাসে কত খরচ", "মাসে কত")) return moneySummary(c, true)
            if (has("আজকের হিসাব", "আজ কত খরচ", "খরচের হিসাব", "হিসাব দেখাও", "কত টাকা বাকি")) return moneySummary(c, false)
            DailyCore.parseMoney(raw)?.let { return moneyAdd(c, it) }
        } catch (_: Throwable) { return null }
        return null
    }

    /** Live/chat টুল থেকে: command লেখাটা সরাসরি handle করা */
    fun tool(c: Context, command: String): String =
        handle(c, command) ?: "এই কাজটা বুঝলাম না। যত্নের রুটিন, নামাজের সময়, দোয়া, প্রতিশ্রুতি, খরচের হিসাব বা briefing — এগুলোর একটা বলো।"
}
