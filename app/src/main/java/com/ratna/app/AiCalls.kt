package com.ratna.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * শিডিউল্ড এআই ভয়েস কল: সংরক্ষণ + AlarmManager সময়সূচি।
 * setAlarmClock ব্যবহার করা হয়: Doze-এও বাজে, আলাদা exact-alarm অনুমতি লাগে না।
 * (স্ট্যাটাস বারে অ্যালার্ম-আইকন দেখা যায়; Android তবুও ব্যাটারি-সেভারে ব্যতিক্রম ঘটাতে পারে — গ্যারান্টি নেই।)
 */
object AiCalls {
    const val ACTION_FIRE = "com.ratna.app.AI_CALL_FIRE"
    private const val REQ_BASE = 0x4100
    private const val LATE_LIMIT_MS = 15 * 60_000L
    private const val DUP_GUARD_MS = 50_000L

    class Call(
        val id: Long, val title: String, val triggerAt: Long, val repeat: String,
        val enabled: Boolean, val created: Long, val lastFired: Long, val lastResult: String
    )

    fun whenText(ts: Long): String = SimpleDateFormat("d MMM, hh:mm a", Locale("bn", "BD")).format(Date(ts))
    fun repeatText(r: String) = when (r) { "DAILY" -> "প্রতিদিন"; "WEEKLY" -> "প্রতি সপ্তাহে"; else -> "একবার" }

    private fun readAll(c: Context, where: String?, args: Array<String>?): List<Call> {
        val out = ArrayList<Call>()
        AgentDb.db(c).query("ai_calls", null, where, args, null, null, "trigger_at ASC").use { cur ->
            while (cur.moveToNext()) {
                out.add(Call(
                    cur.getLong(cur.getColumnIndexOrThrow("id")), cur.getString(cur.getColumnIndexOrThrow("title")),
                    cur.getLong(cur.getColumnIndexOrThrow("trigger_at")), cur.getString(cur.getColumnIndexOrThrow("repeat")),
                    cur.getInt(cur.getColumnIndexOrThrow("enabled")) == 1, cur.getLong(cur.getColumnIndexOrThrow("created")),
                    cur.getLong(cur.getColumnIndexOrThrow("last_fired")), cur.getString(cur.getColumnIndexOrThrow("last_result"))
                ))
            }
        }
        return out
    }

    fun list(c: Context): List<Call> = try { readAll(c, null, null) } catch (_: Throwable) { emptyList() }
    fun get(c: Context, id: Long): Call? = try { readAll(c, "id=?", arrayOf(id.toString())).firstOrNull() } catch (_: Throwable) { null }

    /** after-এর পরের প্রথম বাজার সময় (repeat নেই হলে -1) */
    fun nextAfter(triggerAt: Long, repeat: String, after: Long): Long {
        if (repeat != "DAILY" && repeat != "WEEKLY") return -1L
        var t = triggerAt
        var guard = 0
        while (t <= after && guard < 100000) {
            val cal = Calendar.getInstance().apply { timeInMillis = t }
            cal.add(Calendar.DAY_OF_YEAR, if (repeat == "DAILY") 1 else 7)
            t = cal.timeInMillis
            guard++
        }
        return t
    }

    /** ফেরত: নতুন কলের id; -1 = সময় পার; -2 = সংরক্ষণ ব্যর্থ */
    fun add(c: Context, title: String, triggerAt: Long, repeat: String = "NONE"): Long {
        val now = System.currentTimeMillis()
        var at = triggerAt
        if (at <= now - 30_000L) {
            if (repeat == "NONE") return -1L
            at = nextAfter(at, repeat, now)
        }
        return try {
            val cv = ContentValues().apply {
                put("title", title.trim().take(100)); put("trigger_at", at); put("repeat", repeat)
                put("enabled", 1); put("created", now); put("last_fired", 0L); put("last_result", "")
            }
            val id = AgentDb.db(c).insert("ai_calls", null, cv)
            if (id < 0) return -2L
            get(c, id)?.let { schedule(c, it) }
            AgentLog.add(c, "aicall", "এআই কল শিডিউল: ${title.take(40)}", whenText(at) + " • " + repeatText(repeat), "OK")
            id
        } catch (_: Throwable) { -2L }
    }

    fun update(c: Context, id: Long, title: String, triggerAt: Long, repeat: String): Long {
        val now = System.currentTimeMillis()
        var at = triggerAt
        if (at <= now - 30_000L) {
            if (repeat == "NONE") return -1L
            at = nextAfter(at, repeat, now)
        }
        return try {
            cancelAlarm(c, id)
            val cv = ContentValues().apply {
                put("title", title.trim().take(100)); put("trigger_at", at); put("repeat", repeat)
                put("enabled", 1); put("last_result", "")
            }
            AgentDb.db(c).update("ai_calls", cv, "id=?", arrayOf(id.toString()))
            get(c, id)?.let { schedule(c, it) }
            id
        } catch (_: Throwable) { -2L }
    }

    fun setEnabled(c: Context, id: Long, on: Boolean) {
        try {
            val call = get(c, id) ?: return
            var at = call.triggerAt
            if (on && at <= System.currentTimeMillis()) {
                at = nextAfter(at, call.repeat, System.currentTimeMillis())
                if (at < 0) return // একবারের কল, সময় পার — আবার চালু করতে সময় বদলাতে হবে
            }
            val cv = ContentValues().apply { put("enabled", if (on) 1 else 0); put("trigger_at", at) }
            AgentDb.db(c).update("ai_calls", cv, "id=?", arrayOf(id.toString()))
            if (on) get(c, id)?.let { schedule(c, it) } else cancelAlarm(c, id)
        } catch (_: Throwable) { }
    }

    fun delete(c: Context, id: Long) {
        try { cancelAlarm(c, id); AgentDb.db(c).delete("ai_calls", "id=?", arrayOf(id.toString())) } catch (_: Throwable) { }
    }

    fun markResult(c: Context, id: Long, result: String) {
        try {
            val cv = ContentValues().apply { put("last_result", result) }
            AgentDb.db(c).update("ai_calls", cv, "id=?", arrayOf(id.toString()))
        } catch (_: Throwable) { }
    }

    // ---------------- সময়সূচি ----------------
    private fun pending(c: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(c, REQ_BASE + id.toInt(),
            Intent(c, AiCallReceiver::class.java).setAction(ACTION_FIRE).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(c: Context, call: Call) {
        if (!call.enabled) return
        try {
            val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val show = PendingIntent.getActivity(c, REQ_BASE - 1, Intent(c, AiCallsActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            try {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(call.triggerAt, show), pending(c, call.id))
            } catch (_: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, call.triggerAt, pending(c, call.id))
            }
        } catch (_: Throwable) { AgentLog.add(c, "aicall", "এআই কলের অ্যালার্ম সেট করা যায়নি", "", "FAILED") }
    }

    fun cancelAlarm(c: Context, id: Long) {
        try { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c, id)) } catch (_: Throwable) { }
    }

    /** অ্যালার্ম বাজলে (Receiver থেকে, ব্যাকগ্রাউন্ড থ্রেডে) */
    fun fire(c: Context, id: Long) {
        val call = get(c, id) ?: return
        if (!call.enabled) return
        val now = System.currentTimeMillis()
        // ডুপ্লিকেট প্রতিরোধ: একই কল ৫০ সেকেন্ডের মধ্যে দুইবার নয়
        if (now - call.lastFired < DUP_GUARD_MS) return
        val late = now - call.triggerAt
        if (late > 5_000L) {
            AgentLog.add(c, "aicall", "নির্ধারিত কল দেরিতে ট্রিগার হয়েছে", "নির্ধারিত: ${whenText(call.triggerAt)} • বিলম্ব: ${late / 1000}s", "LATE")
        }
        val next = nextAfter(call.triggerAt, call.repeat, now)
        val cv = ContentValues().apply {
            put("last_fired", now)
            if (next < 0) put("enabled", 0) else put("trigger_at", next)
        }
        AgentDb.db(c).update("ai_calls", cv, "id=?", arrayOf(id.toString()))
        if (late > LATE_LIMIT_MS) {
            markResult(c, id, "missed")
            Notifier.show(c, Notifier.CH_REMIND, 7800 + (id % 90).toInt(), "মিসড কল — রত্না", "${whenText(call.triggerAt)}-এর কলটা ফোন বন্ধ/ব্যস্ত থাকায় ধরা যায়নি")
            if (next > 0) get(c, id)?.let { schedule(c, it) }
            return
        }
        // পরের পুনরাবৃত্তি বসানোর আগে বর্তমান কলটি চালু করো—অ্যালার্ম ফায়ার হওয়ার পর অপ্রয়োজনীয় কাজ কমে।
        markResult(c, id, "ringing")
        AiCallService.ring(c, id, call.title)
        if (next > 0) get(c, id)?.let { schedule(c, it) }
    }

    /** রিবুট/সময়-বদল/অ্যাপ-আপডেটের পর সব কল আবার বসানো */
    fun rescheduleAll(c: Context) {
        val now = System.currentTimeMillis()
        for (call in list(c)) {
            if (!call.enabled) continue
            if (call.triggerAt > now) { schedule(c, call); continue }
            if (call.repeat != "NONE") {
                val next = nextAfter(call.triggerAt, call.repeat, now)
                val cv = ContentValues().apply { put("trigger_at", next) }
                AgentDb.db(c).update("ai_calls", cv, "id=?", arrayOf(call.id.toString()))
                get(c, call.id)?.let { schedule(c, it) }
            } else if (now - call.triggerAt <= LATE_LIMIT_MS && now - call.lastFired >= DUP_GUARD_MS) {
                fire(c, call.id) // ফোন বন্ধ থাকার সামান্য পরেই চালু হয়েছে — এখনই কল দাও
            } else {
                val cv = ContentValues().apply { put("enabled", 0); put("last_result", "missed") }
                AgentDb.db(c).update("ai_calls", cv, "id=?", arrayOf(call.id.toString()))
                Notifier.show(c, Notifier.CH_REMIND, 7800 + (call.id % 90).toInt(), "মিসড কল — রত্না", "${whenText(call.triggerAt)}-এর কলটা ফোন বন্ধ থাকায় হয়নি")
            }
        }
    }

    // ---------------- কথোপকথনের স্মৃতি (চ্যাট মুছলেও থাকে) ----------------
    fun addTurn(c: Context, callId: Long, role: String, text: String) {
        try {
            val cv = ContentValues().apply { put("call_id", callId); put("role", role); put("text", text.take(600)); put("ts", System.currentTimeMillis()) }
            AgentDb.db(c).insert("ai_call_turns", null, cv)
            AgentDb.db(c).execSQL("DELETE FROM ai_call_turns WHERE id NOT IN (SELECT id FROM ai_call_turns ORDER BY id DESC LIMIT 300)")
        } catch (_: Throwable) { }
    }

    /** আগের কলগুলোর শেষ কিছু বাক্য (role, text) */
    fun recentTurns(c: Context, limit: Int = 8): List<Pair<String, String>> = try {
        val out = ArrayList<Pair<String, String>>()
        AgentDb.db(c).rawQuery("SELECT role,text FROM ai_call_turns ORDER BY id DESC LIMIT $limit", null).use { cur ->
            while (cur.moveToNext()) out.add(cur.getString(0) to cur.getString(1))
        }
        out.reversed()
    } catch (_: Throwable) { emptyList() }
}

class AiCallReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != AiCalls.ACTION_FIRE) return
        val id = i.getLongExtra("id", -1L)
        if (id < 0) return
        // AlarmManager already delivered this broadcast at the scheduled instant. Do not
        // enqueue another background thread here; start the ringing foreground service now.
        try { AiCalls.fire(c.applicationContext, id) } catch (_: Throwable) { }
    }
}

/** "রত্না, রাত ১০টায় আমাকে কল করো" — বাংলা/ইংরেজি কথা থেকে কল-শিডিউল (ইন্টারনেট ছাড়াই) */
object AiCallParser {
    private val CALL = Regex("(কল\\s*(?:করো|করবে|করিও|দিও|দাও|দিবে|দিয়ো)|ফোন\\s*(?:করো|করবে|করিও|দিও|দাও)|call\\s+me|ring\\s+me|give\\s+me\\s+a\\s+call)", RegexOption.IGNORE_CASE)
    private val ME = Regex("(আমাকে|আমায়|রত্না(?:কে)?|ratna)", RegexOption.IGNORE_CASE)
    private val CONTACT = Regex("(?<![\\p{L}\\p{M}])[\\p{L}\\p{M}]+কে\\s*(?:একটা\\s*)?(?:কল|ফোন)")

    fun parse(raw: String, now: Long = System.currentTimeMillis()): ReminderParser.Result? {
        if (!CALL.containsMatchIn(raw)) return null
        // অন্য কাউকে ফোন করার কমান্ড (যেমন "আব্বুকে কল করো") এখানে নয়
        if (CONTACT.containsMatchIn(ME.replace(raw, " "))) return null
        val prepared = CALL.replace(ME.replace(raw, " "), " মনে করিয়ে দাও ")
        val r = ReminderParser.parse(prepared, now) ?: return null
        val title = if (r.title == "রিমাইন্ডার") "" else r.title
        val rep = if (r.repeat == "DAILY" || r.repeat == "WEEKLY") r.repeat else "NONE"
        return ReminderParser.Result(title, r.at, rep)
    }

    /** null = এটা কল-শিডিউলের কথা নয় */
    fun handle(c: Context, text: String): String? {
        val r = try { parse(text) } catch (_: Throwable) { null } ?: return null
        val id = AiCalls.add(c, r.title, r.at, r.repeat)
        return when {
            id >= 0 -> "ঠিক আছে, ${AiCalls.whenText(r.at)} আমি নিজেই তোমাকে কল করব" +
                (if (r.repeat != "NONE") " (${AiCalls.repeatText(r.repeat)})" else "") + "।" +
                (if (!Notifier.enabled(c)) "\nসতর্কতা: নোটিফিকেশনের অনুমতি বন্ধ — কল দেখা যাবে না।" else "") +
                (if (!AiCallService.canFullScreen(c)) "\nলক-স্ক্রিনে সরাসরি কল-স্ক্রিন আসার অনুমতি নেই; তখন নোটিফিকেশন দেখবে।" else "")
            id == -1L -> "ওই সময় পার হয়ে গেছে। ভবিষ্যতের সময় বলো।"
            else -> "কল শিডিউল সেভ করা গেল না।"
        }
    }
}
