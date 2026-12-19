package com.ratna.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** নোটিফিকেশন চ্যানেল ও দেখানো */
object Notifier {
    const val CH_REMIND = "ratna_reminders"
    const val CH_AGENT = "ratna_agent"

    fun ensureChannels(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        try {
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CH_REMIND, "রিমাইন্ডার", NotificationManager.IMPORTANCE_HIGH).apply { description = "রত্নার সেট করা রিমাইন্ডার" })
            nm.createNotificationChannel(NotificationChannel(CH_AGENT, "এজেন্টের কাজ", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "ব্যাকগ্রাউন্ডে এজেন্টের করা কাজের ফল" })
        } catch (_: Throwable) { }
    }

    fun enabled(c: Context): Boolean = try { NotificationManagerCompat.from(c).areNotificationsEnabled() } catch (_: Throwable) { false }

    /** দেখাতে পারলে true; নোটিফিকেশন অনুমতি বন্ধ থাকলে false */
    fun show(c: Context, channel: String, id: Int, title: String, text: String): Boolean {
        if (!enabled(c)) return false
        return try {
            ensureChannels(c)
            val open = PendingIntent.getActivity(c, id, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            NotificationManagerCompat.from(c).notify(id, n)
            true
        } catch (_: SecurityException) { false } catch (_: Throwable) { false }
    }
}

/** রিমাইন্ডার: সংরক্ষণ, সময়সূচি (AlarmManager), রিবুটের পর পুনঃসূচি */
object Reminders {
    class Reminder(
        val id: Long, val title: String, val body: String, val triggerAt: Long, val repeat: String,
        val intervalMin: Int, val status: String, val actionPrompt: String, val created: Long, val lastFired: Long
    )

    const val ACTION = "com.ratna.app.REMINDER"
    private const val GRACE_MS = 24 * 60 * 60_000L

    fun whenText(ts: Long): String = SimpleDateFormat("d MMM, hh:mm a", Locale("bn", "BD")).format(Date(ts))

    fun repeatText(r: Reminder): String = when (r.repeat) {
        "DAILY" -> "প্রতিদিন"; "WEEKLY" -> "প্রতি সপ্তাহে"; "MONTHLY" -> "প্রতি মাসে"
        "EVERY_MIN" -> "প্রতি ${r.intervalMin} মিনিটে"; else -> "একবার"
    }

    private fun readAll(c: Context, where: String?, args: Array<String>?): List<Reminder> {
        val out = ArrayList<Reminder>()
        AgentDb.db(c).query("reminders", null, where, args, null, null, "trigger_at ASC").use { cur ->
            while (cur.moveToNext()) {
                out.add(Reminder(cur.getLong(cur.getColumnIndexOrThrow("id")), cur.getString(cur.getColumnIndexOrThrow("title")),
                    cur.getString(cur.getColumnIndexOrThrow("body")), cur.getLong(cur.getColumnIndexOrThrow("trigger_at")),
                    cur.getString(cur.getColumnIndexOrThrow("repeat")), cur.getInt(cur.getColumnIndexOrThrow("interval_min")),
                    cur.getString(cur.getColumnIndexOrThrow("status")), cur.getString(cur.getColumnIndexOrThrow("action_prompt")),
                    cur.getLong(cur.getColumnIndexOrThrow("created")), cur.getLong(cur.getColumnIndexOrThrow("last_fired"))))
            }
        }
        return out
    }

    fun list(c: Context): List<Reminder> = try { readAll(c, null, null) } catch (_: Throwable) { emptyList() }
    fun active(c: Context): List<Reminder> = try { readAll(c, "status='ACTIVE'", null) } catch (_: Throwable) { emptyList() }
    fun get(c: Context, id: Long): Reminder? = try { readAll(c, "id=?", arrayOf(id.toString())).firstOrNull() } catch (_: Throwable) { null }

    /** ফেরত: নতুন রিমাইন্ডারের id, অথবা ব্যর্থ হলে ঋণাত্মক সংখ্যা (-1 = সময় পার, -2 = সংরক্ষণ ব্যর্থ) */
    fun add(c: Context, title: String, triggerAt: Long, repeat: String = "NONE", intervalMin: Int = 0, body: String = "", actionPrompt: String = ""): Long {
        if (triggerAt <= System.currentTimeMillis() - 30_000L) return -1L
        return try {
            val cv = ContentValues().apply {
                put("title", title.trim().ifEmpty { "রিমাইন্ডার" }.take(100)); put("body", body.take(300))
                put("trigger_at", triggerAt); put("repeat", repeat); put("interval_min", intervalMin)
                put("status", "ACTIVE"); put("action_prompt", actionPrompt.take(300)); put("created", System.currentTimeMillis())
            }
            val id = AgentDb.db(c).insert("reminders", null, cv)
            if (id < 0) return -2L
            get(c, id)?.let { if (AgentPrefs.reminders(c)) schedule(c, it) }
            AgentLog.add(c, "reminder", "রিমাইন্ডার তৈরি: ${title.take(50)}", whenText(triggerAt) + " • " + (if (repeat == "NONE") "একবার" else repeat), "OK")
            id
        } catch (_: Throwable) { -2L }
    }

    fun cancel(c: Context, id: Long) {
        try {
            cancelAlarm(c, id)
            val cv = ContentValues().apply { put("status", "CANCELLED") }
            AgentDb.db(c).update("reminders", cv, "id=?", arrayOf(id.toString()))
            AgentLog.add(c, "reminder", "রিমাইন্ডার বাতিল", "", "PENDING")
        } catch (_: Throwable) { }
    }

    fun delete(c: Context, id: Long) {
        try { cancelAlarm(c, id); AgentDb.db(c).delete("reminders", "id=?", arrayOf(id.toString())) } catch (_: Throwable) { }
    }

    fun clearFinished(c: Context) {
        try { AgentDb.db(c).delete("reminders", "status IN ('DONE','CANCELLED','MISSED')", null) } catch (_: Throwable) { }
    }

    // ---------------- সময়সূচি ----------------
    private fun pending(c: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(c, id.toInt(), Intent(c, ReminderReceiver::class.java).setAction(ACTION).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** নির্ভুল (exact) অ্যালার্মের অনুমতি আছে কি */
    fun canExact(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return try { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms() } catch (_: Throwable) { false }
    }

    fun schedule(c: Context, r: Reminder) {
        if (r.status != "ACTIVE") return
        try {
            val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = pending(c, r.id)
            if (canExact(c)) {
                try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.triggerAt, pi) }
                catch (_: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.triggerAt, pi) }
            } else {
                // নির্ভুল-অ্যালার্মের অনুমতি নেই: Android কয়েক মিনিট দেরিতে বাজাতে পারে
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.triggerAt, pi)
            }
        } catch (_: Throwable) { AgentLog.add(c, "reminder", "অ্যালার্ম সেট করা যায়নি", "", "FAILED") }
    }

    fun cancelAlarm(c: Context, id: Long) {
        try { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c, id)) } catch (_: Throwable) { }
    }

    fun cancelAllAlarms(c: Context) { for (r in active(c)) cancelAlarm(c, r.id) }

    /** পরের বাজার সময় (repeat নেই হলে -1) — after-এর পরের প্রথম সময় */
    fun nextAfter(r: Reminder, after: Long): Long {
        if (r.repeat == "NONE") return -1L
        var t = r.triggerAt
        var guard = 0
        while (t <= after && guard < 100000) {
            val cal = Calendar.getInstance().apply { timeInMillis = t }
            when (r.repeat) {
                "DAILY" -> cal.add(Calendar.DAY_OF_YEAR, 1)
                "WEEKLY" -> cal.add(Calendar.DAY_OF_YEAR, 7)
                "MONTHLY" -> cal.add(Calendar.MONTH, 1)
                "EVERY_MIN" -> cal.add(Calendar.MINUTE, r.intervalMin.coerceAtLeast(1))
                else -> return -1L
            }
            t = cal.timeInMillis
            guard++
        }
        return t
    }

    /** বাজার পর: একবারের হলে DONE, নইলে পরের সময় বসানো */
    fun afterFire(c: Context, r: Reminder) {
        val now = System.currentTimeMillis()
        val next = nextAfter(r, now)
        val cv = ContentValues().apply { put("last_fired", now) }
        if (next < 0) cv.put("status", "DONE") else cv.put("trigger_at", next)
        AgentDb.db(c).update("reminders", cv, "id=?", arrayOf(r.id.toString()))
        if (next > 0) get(c, r.id)?.let { schedule(c, it) }
    }

    /** রিমাইন্ডার বাজানো (Receiver থেকে) */
    fun fire(c: Context, id: Long) {
        val r = get(c, id) ?: return
        if (r.status != "ACTIVE") return
        if (!AgentPrefs.reminders(c)) return
        val asks = r.actionPrompt.isNotBlank() && AgentPrefs.on(c, AgentPrefs.background(c)) && Prefs.apiKey(c).isNotBlank() && !Prefs.offlineMode(c)
        val text = if (r.body.isNotBlank()) r.body else if (asks) "রত্না তথ্য আনছে…" else "আপনার রিমাইন্ডার"
        val shown = Notifier.show(c, Notifier.CH_REMIND, 7000 + (r.id % 900).toInt(), r.title, text)
        // যত্ন/নামাজের reminder মধুর কণ্ঠে বলাও হবে (notification-এর পাশাপাশি)
        if (r.title.startsWith("যত্ন:") || r.title.startsWith("নামাজ:")) {
            try { RegionalTts.speak(c, text) { } } catch (_: Throwable) { }
        }
        if (shown) AgentLog.add(c, "reminder", "রিমাইন্ডার বেজেছে: ${r.title.take(50)}", "", "OK")
        else AgentLog.add(c, "reminder", "রিমাইন্ডার দেখানো যায়নি — নোটিফিকেশন অনুমতি বন্ধ", r.title.take(50), "PERMISSION")
        if (asks) AgentWorker.enqueueAsk(c, r.id)
        afterFire(c, r)
    }

    /** রিবুট/টাইম-বদল/আপডেটের পর সব সক্রিয় রিমাইন্ডার আবার বসানো; মিস হওয়াগুলো সামলানো */
    fun rescheduleAll(c: Context) {
        if (!AgentPrefs.reminders(c)) { cancelAllAlarms(c); return }
        val now = System.currentTimeMillis()
        for (r in active(c)) {
            if (r.triggerAt > now) { schedule(c, r); continue }
            if (r.repeat != "NONE") {
                // মিস হওয়া বার ছেড়ে পরের সময়ে
                val next = nextAfter(r, now)
                if (next > 0) {
                    val cv = ContentValues().apply { put("trigger_at", next) }
                    AgentDb.db(c).update("reminders", cv, "id=?", arrayOf(r.id.toString()))
                    get(c, r.id)?.let { schedule(c, it) }
                }
            } else if (now - r.triggerAt <= GRACE_MS) {
                // ফোন বন্ধ থাকায় মিস হয়েছে, ২৪ ঘণ্টার মধ্যে — এখন জানাও
                Notifier.show(c, Notifier.CH_REMIND, 7000 + (r.id % 900).toInt(), r.title, "মিস হওয়া রিমাইন্ডার (${whenText(r.triggerAt)})")
                val cv = ContentValues().apply { put("status", "DONE"); put("last_fired", now) }
                AgentDb.db(c).update("reminders", cv, "id=?", arrayOf(r.id.toString()))
                AgentLog.add(c, "reminder", "মিস হওয়া রিমাইন্ডার পরে জানানো হয়েছে: ${r.title.take(40)}", "", "OK")
            } else {
                val cv = ContentValues().apply { put("status", "MISSED") }
                AgentDb.db(c).update("reminders", cv, "id=?", arrayOf(r.id.toString()))
                AgentLog.add(c, "reminder", "রিমাইন্ডার মিস হয়েছে: ${r.title.take(40)}", whenText(r.triggerAt), "FAILED")
            }
        }
    }
}

/** বাংলা/ইংরেজি স্বাভাবিক বাক্য থেকে রিমাইন্ডারের সময় বের করা (ইন্টারনেট ছাড়াই) */
object ReminderParser {
    class Result(val title: String, val at: Long, val repeat: String)

    private val TRIGGER = Regex("(মনে\\s*করিয়ে\\s*দাও|মনে\\s*করিয়ে\\s*দিও|মনে\\s*করিয়ে\\s*দিবে|মনে\\s*করিয়ে|মনে\\s*করিও|মনে\\s*করাও|রিমাইন্ড|remind\\s+me|reminder)", RegexOption.IGNORE_CASE)
    private val NUM = "(\\d+(?:\\.\\d+)?|আধা|দেড়|সোয়া|এক|দুই|তিন|চার|পাঁচ|ছয়|সাত|আট|নয়|দশ)"
    private val BN_REL = Regex("$NUM\\s*(মিনিট|ঘণ্টা|ঘন্টা|সেকেন্ড)\\s*(?:পরে|পর)")
    private val EN_REL = Regex("in\\s+(\\d+(?:\\.\\d+)?|half\\s+an?|an?)\\s*(minutes?|mins?|hours?|hrs?|seconds?|secs?)", RegexOption.IGNORE_CASE)
    private val EN_REL2 = Regex("(\\d+(?:\\.\\d+)?)\\s*(minutes?|mins?|hours?|hrs?)\\s+(?:later|from\\s+now)", RegexOption.IGNORE_CASE)
    private val CLOCK_BN = Regex("(?:(সকাল|ভোর|দুপুর|বিকাল|বিকেল|সন্ধ্যা|রাত)\\s*)?(?:(সাড়ে|সোয়া|পৌনে)\\s*)?(\\d{1,2})(?::(\\d{2}))?\\s*(?:টা|টায়|টার)")
    private val CLOCK_EN = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)", RegexOption.IGNORE_CASE)
    private val DAY_AFTER = Regex("(?<![\\p{L}\\p{M}])পরশু(?:র)?(?![\\p{L}\\p{M}])|day\\s+after\\s+tomorrow", RegexOption.IGNORE_CASE)
    private val DAY_TOMORROW = Regex("(?<![\\p{L}\\p{M}])(?:আগামীকাল|কালকে|কাল)(?![\\p{L}\\p{M}])|tomorrow", RegexOption.IGNORE_CASE)
    private val DAY_TODAY = Regex("(?<![\\p{L}\\p{M}])আজ(?:কে)?(?![\\p{L}\\p{M}])|today", RegexOption.IGNORE_CASE)
    private val DAILY = Regex("(প্রতিদিন|রোজ|every\\s*day|daily)", RegexOption.IGNORE_CASE)
    private val WEEKLY = Regex("(প্রতি\\s*সপ্তাহ(?:ে)?|every\\s*week|weekly)", RegexOption.IGNORE_CASE)
    private val MONTHLY = Regex("(প্রতি\\s*মাসে?|every\\s*month|monthly)", RegexOption.IGNORE_CASE)
    private val FILLERS = Regex("(?<![\\p{L}\\p{M}])(আমাকে|আমায়|আমার|যেন|যে|তো|একটু|দয়া\\s*করে|please|to|me|that|at|on|tomorrow|today|আজ|কাল|আগামীকাল|পরশু|রাতে|সকালে|বিকেলে|দুপুরে)(?![\\p{L}\\p{M}])", RegexOption.IGNORE_CASE)

    private fun fixDigits(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) sb.append(if (ch in '০'..'৯') ('0' + (ch - '০')) else ch)
        return sb.toString()
    }

    private fun amount(w: String): Double {
        val x = w.lowercase(Locale.ROOT).trim()
        x.toDoubleOrNull()?.let { return it }
        return when {
            x.startsWith("half") -> 0.5
            x == "a" || x == "an" -> 1.0
            x == "আধা" -> 0.5; x == "দেড়" -> 1.5; x == "সোয়া" -> 1.25
            x == "এক" -> 1.0; x == "দুই" -> 2.0; x == "তিন" -> 3.0; x == "চার" -> 4.0; x == "পাঁচ" -> 5.0
            x == "ছয়" -> 6.0; x == "সাত" -> 7.0; x == "আট" -> 8.0; x == "নয়" -> 9.0; x == "দশ" -> 10.0
            else -> 0.0
        }
    }

    private fun unitMinutes(u: String): Double {
        val x = u.lowercase(Locale.ROOT)
        return when {
            x.startsWith("ঘ") || x.startsWith("hour") || x.startsWith("hr") -> 60.0
            x.startsWith("সেকেন্ড") || x.startsWith("sec") -> 1.0 / 60.0
            else -> 1.0
        }
    }

    private fun applyPeriod(h: Int, period: String): Int = when (period) {
        "সকাল", "ভোর" -> if (h == 12) 0 else h
        "দুপুর" -> if (h in 1..5) h + 12 else h
        "বিকাল", "বিকেল", "সন্ধ্যা" -> if (h < 12) h + 12 else h
        "রাত" -> if (h == 12) 0 else if (h in 6..11) h + 12 else h
        else -> h
    }

    fun parse(raw: String, now: Long = System.currentTimeMillis()): Result? {
        var rest = fixDigits(raw).trim()
        if (!TRIGGER.containsMatchIn(rest)) return null

        var repeat = "NONE"
        for ((rg, name) in listOf(DAILY to "DAILY", WEEKLY to "WEEKLY", MONTHLY to "MONTHLY")) {
            if (rg.containsMatchIn(rest)) { repeat = name; rest = rg.replace(rest, " "); break }
        }

        var at = -1L
        val bn = BN_REL.find(rest)
        val en = if (bn == null) (EN_REL.find(rest) ?: EN_REL2.find(rest)) else null
        val rel = bn ?: en
        if (rel != null) {
            val mins = amount(rel.groupValues[1]) * unitMinutes(rel.groupValues[2])
            if (mins <= 0.0) return null
            at = now + (mins * 60_000.0).toLong()
            rest = rest.removeRange(rel.range)
        } else {
            val dayOffset: Int? = when {
                DAY_AFTER.containsMatchIn(rest) -> 2
                DAY_TOMORROW.containsMatchIn(rest) -> 1
                DAY_TODAY.containsMatchIn(rest) -> 0
                else -> null
            }
            var hh = -1; var mm = 0; var ambiguous = false
            val cb = CLOCK_BN.find(rest)
            val ce = if (cb == null) CLOCK_EN.find(rest) else null
            if (cb != null) {
                val period = cb.groupValues[1]; val pre = cb.groupValues[2]
                var h = cb.groupValues[3].toIntOrNull() ?: return null
                var m = cb.groupValues[4].toIntOrNull() ?: 0
                if (h !in 0..24 || m !in 0..59) return null
                when (pre) { "সাড়ে" -> m = 30; "সোয়া" -> m = 15; "পৌনে" -> { h -= 1; m = 45 } }
                if (period.isEmpty()) ambiguous = h in 1..12 else h = applyPeriod(h, period)
                hh = h % 24; mm = m
                rest = rest.removeRange(cb.range)
            } else if (ce != null) {
                var h = ce.groupValues[1].toIntOrNull() ?: return null
                val m = ce.groupValues[2].toIntOrNull() ?: 0
                if (h !in 1..12 || m !in 0..59) return null
                val pm = ce.groupValues[3].lowercase(Locale.ROOT).startsWith("p")
                h = if (pm) (if (h == 12) 12 else h + 12) else (if (h == 12) 0 else h)
                hh = h; mm = m
                rest = rest.removeRange(ce.range)
            }
            if (hh < 0) return null

            fun timeAt(h: Int, plusDays: Int): Long {
                val cal = Calendar.getInstance().apply { timeInMillis = now }
                cal.add(Calendar.DAY_OF_YEAR, plusDays)
                cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, mm); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
                return cal.timeInMillis
            }
            val base = dayOffset ?: 0
            val cands = if (ambiguous && hh in 1..11) listOf(hh, hh + 12) else listOf(hh)
            var best = -1L
            for (h in cands) { val t = timeAt(h, base); if (t > now && (best < 0 || t < best)) best = t }
            if (best < 0) {
                if (dayOffset != null && dayOffset == 0) return null   // "আজ" বলা সময় পার হয়ে গেছে
                best = timeAt(cands.first(), base + 1)
            }
            at = best
            rest = DAY_TODAY.replace(DAY_TOMORROW.replace(DAY_AFTER.replace(rest, " "), " "), " ")
        }
        if (at <= 0L) return null

        var title = TRIGGER.replace(rest, " ")
        title = FILLERS.replace(title, " ")
        title = title.replace(Regex("[,।.!?:;\\-]+"), " ").replace(Regex("\\s+"), " ").trim()
        if (title.isEmpty()) title = "রিমাইন্ডার"
        return Result(title.take(80), at, repeat)
    }
}

/** টাইপ করা কথায় রিমাইন্ডার বোঝা গেলে সরাসরি তৈরি (ইন্টারনেট ছাড়াই)। null = এটা রিমাইন্ডার-কমান্ড নয় */
object AgentLocal {
    fun handle(c: Context, text: String): String? {
        // V43: "রাত ১০টায় আমাকে কল করো" — রত্নার শিডিউল্ড এআই ভয়েস কল (রিমাইন্ডার সুইচের ওপর নির্ভর করে না)
        AiCallParser.handle(c, text)?.let { return it }
        if (!AgentPrefs.on(c, AgentPrefs.reminders(c))) return null
        val r = try { ReminderParser.parse(text) } catch (_: Throwable) { null } ?: return null
        val id = Reminders.add(c, r.title, r.at, r.repeat)
        return when {
            id >= 0 -> "ঠিক আছে, রিমাইন্ডার সেট হয়েছে: \"${r.title}\" — ${Reminders.whenText(r.at)}" +
                (if (r.repeat != "NONE") " (পুনরাবৃত্তি: ${when (r.repeat) { "DAILY" -> "প্রতিদিন"; "WEEKLY" -> "প্রতি সপ্তাহে"; else -> "প্রতি মাসে" }})" else "") +
                (if (!Notifier.enabled(c)) "\nসতর্কতা: নোটিফিকেশনের অনুমতি বন্ধ — AI Agent Settings > Required Permissions থেকে চালু করুন, নইলে রিমাইন্ডার দেখা যাবে না।" else "") +
                (if (!Reminders.canExact(c)) "\nসূক্ষ্ম-সময়ের অ্যালার্মের অনুমতি নেই, তাই কয়েক মিনিট দেরি হতে পারে।" else "")
            id == -1L -> "ওই সময় পার হয়ে গেছে। ভবিষ্যতের সময় বলুন।"
            else -> "রিমাইন্ডার সেভ করা গেল না।"
        }
    }
}
