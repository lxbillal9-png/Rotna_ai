package com.ratna.app

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Tools.run-এর আগে/পরে বসা এজেন্ট-পাহারা:
 * - কল/এসএমএস/হোয়াটসঅ্যাপ পাঠানোর আগে ব্যবহারকারীর সত্যিকারের "হ্যাঁ" কোডে যাচাই (ActionConfirm) — মডেল নিজে ধরে নিতে পারে না।
 * - Smart Automation সুইচ বন্ধ থাকলে স্ক্রিন-নিয়ন্ত্রণের টুল চলে না।
 * - ওয়েব-সার্চ বন্ধ/অফলাইন থাকলে সার্চ না করে মিথ্যা "সার্চ করেছি" বলা আটকানো।
 * - গুরুত্বপূর্ণ কাজের সংক্ষিপ্ত লগ (বিষয়বস্তু/নম্বর ছাড়া)।
 */
object AgentGuard {
    private val AUTOMATION = setOf("tap", "tap_text", "tap_xy", "type_text", "scroll", "swipe", "press", "double_tap", "pinch", "edit_text",
        "read_screen", "look_at_screen", "wait_for_text")
    private val AGENT_TOOLS = setOf("schedule_ai_call", "create_reminder", "list_reminders", "cancel_reminder", "agent_plan", "agent_update", "agent_finish", "agent_status")

    private val LABEL = mapOf(
        "open_app" to "অ্যাপ খোলা", "open_url" to "লিংক খোলা", "send_sms" to "এসএমএস", "send_whatsapp" to "হোয়াটসঅ্যাপ মেসেজ",
        "call" to "ফোন কল", "set_alarm" to "অ্যালার্ম", "set_timer" to "টাইমার", "youtube_play" to "ইউটিউব চালানো", "navigate" to "নেভিগেশন",
        "web_search" to "ওয়েব সার্চ", "generate_image" to "ছবি তৈরি", "compose_email" to "ইমেইল খসড়া", "add_calendar_event" to "ক্যালেন্ডার ইভেন্ট",
        "take_photo" to "ছবি তোলা", "play_music" to "গান চালানো", "create_reminder" to "রিমাইন্ডার",
        "whatsapp_call" to "হোয়াটসঅ্যাপ কল", "whatsapp_open_chat" to "হোয়াটসঅ্যাপ চ্যাট খোলা"
    )

    private val FAIL_WORDS = listOf("ব্যর্থ", "পাইনি", "পারিনি", "চালু নেই", "ত্রুটি", "যায়নি", "অনুমতি", "বন্ধ আছে", "নিশ্চিত নই", "বদলায়নি", "মিলল না")

    /** null = এগোও; নইলে মডেলকে ফেরত দেওয়ার বার্তা */
    fun pre(c: Context, name: String, a: JSONObject): String? {
        if (name in AGENT_TOOLS && !AgentPrefs.enabled(c)) {
            return "AI Agent বন্ধ আছে (সেটিংস > AI Agent Settings থেকে চালু করা যায়) — তাই কাজটি করা হয়নি।"
        }
        if (name in AUTOMATION && !AgentPrefs.automation(c)) {
            AgentLog.add(c, "automation", "স্ক্রিন-নিয়ন্ত্রণ আটকানো হয়েছে (Smart Automation বন্ধ)", name, "PERMISSION")
            return "স্মার্ট অটোমেশন বন্ধ আছে — ব্যবহারকারী AI Agent Settings > Smart Automation থেকে চালু না করলে স্ক্রিন-নিয়ন্ত্রণ করা যাবে না। কাজটি করা হয়নি।"
        }
        if (name == "web_search") {
            if (!Prefs.webSearch(c)) return "ইন্টারনেট সার্চ বন্ধ আছে (AI Agent Settings > Web Intelligence)। সার্চ করা হয়নি — তাই 'সার্চ করেছি' বলবে না; জানা থাকলে নিজের জ্ঞান থেকে বলো এবং স্পষ্ট জানাও যে এটা তাজা তথ্য নয়।"
            if (Prefs.offlineMode(c)) return "অফলাইন মোড চালু — সার্চ করা হয়নি। 'সার্চ করেছি' বলবে না; ব্যবহারকারীকে জানাও।"
        }
        when (name) {
            "send_sms", "send_whatsapp" -> {
                val to = a.optString("to"); val msg = a.optString("message")
                val label = if (name == "send_sms") "এসএমএস" else "হোয়াটসঅ্যাপ মেসেজ"
                val r = ActionConfirm.gate(c, "$name:${to.trim().lowercase()}:${msg.hashCode()}", "$to-কে $label পাঠাব? বার্তা: \"${msg.take(100)}\"")
                if (r != null) AgentLog.add(c, "automation", "$label পাঠানোর অনুমতি চাওয়া হয়েছে", "", "PENDING")
                return r
            }
            "whatsapp_call" -> {
                val to = a.optString("to"); val video = a.optBoolean("video")
                val r = ActionConfirm.gate(c, "wacall:${to.trim().lowercase()}:$video", "$to-কে WhatsApp-এ ${if (video) "ভিডিও " else ""}কল করব?")
                if (r != null) AgentLog.add(c, "automation", "WhatsApp কলের অনুমতি চাওয়া হয়েছে", "", "PENDING")
                return r
            }
            "call" -> {
                val to = a.optString("to")
                val r = ActionConfirm.gate(c, "call:${to.trim().lowercase()}", "$to-কে ফোন করব?")
                if (r != null) AgentLog.add(c, "automation", "ফোন কলের অনুমতি চাওয়া হয়েছে", "", "PENDING")
                return r
            }
        }
        return null
    }

    fun post(c: Context, name: String, result: String) {
        val label = LABEL[name] ?: return
        if (!AgentPrefs.enabled(c)) return
        val failed = if (name == "web_search") (result.startsWith("সার্চ ব্যর্থ") || result.startsWith("কিছু পাইনি") || result.startsWith("কী খুঁজব"))
                     else FAIL_WORDS.any { result.contains(it) }
        val perm = result.contains("অনুমতি") || result.contains("অ্যাক্সেসিবিলিটি") || result.contains("চালু নেই")
        if (!failed) AgentLog.add(c, "automation", "$label সম্পন্ন", "", "OK")
        else AgentLog.add(c, "automation", "$label ব্যর্থ", if (perm) "অনুমতি/সেটিংসের সমস্যা" else "কাজ হয়নি", if (perm) "PERMISSION" else "FAILED")
    }
}

/** মডেলের ডাকা এজেন্ট-টুল: রিমাইন্ডার, টাস্ক-পরিকল্পনা, স্মৃতি */
object AgentTools {
    fun run(c: Context, name: String, a: JSONObject): String? = when (name) {
        "schedule_ai_call" -> scheduleAiCall(c, a)
        "create_reminder" -> createReminder(c, a)
        "list_reminders" -> listReminders(c)
        "cancel_reminder" -> cancelReminder(c, a)
        "agent_plan" -> plan(c, a)
        "agent_update" -> update(c, a)
        "agent_finish" -> finish(c, a)
        "agent_status" -> status(c)
        else -> null
    }

    // ---------------- স্মৃতি ----------------
    fun remember(c: Context, a: JSONObject): String {
        val fact = a.optString("fact")
        val cat = a.optString("category").ifBlank { "fact" }
        val imp = if (a.optBoolean("important", false)) 3 else 2
        return when (MemoryStore.add(c, fact, cat, imp, "tool", "কথোপকথন থেকে (AI)", MemoryStore.Actor.AI)) {
            MemoryStore.R.ADDED -> { AgentLog.add(c, "memory", "নতুন স্মৃতি সেভ (AI টুল)", cat, "OK"); "মনে রাখলাম" }
            MemoryStore.R.UPDATED -> "আগের তথ্যটা হালনাগাদ করলাম"
            MemoryStore.R.DUPLICATE -> "এটা আগেই মনে আছে"
            MemoryStore.R.PROTECTED_SKIP -> "এই বিষয়ে একটি সুরক্ষিত স্মৃতি আছে — আমি সেটা বদলাতে পারি না। মালিককে AI Agent Settings থেকে নিজে বদলাতে হবে।"
            MemoryStore.R.REJECTED -> "এটা সেভ করিনি — পাসওয়ার্ড/OTP/পিন/লম্বা নম্বর বা খুব ছোট লেখা আমি মনে রাখি না।"
        }
    }

    fun forget(c: Context, a: JSONObject): String {
        val (del, skipped) = MemoryStore.removeLike(c, a.optString("text"), MemoryStore.Actor.AI)
        return when {
            del > 0 && skipped > 0 -> "ভুলে গেলাম ($del টি)। আরও $skipped টি সুরক্ষিত স্মৃতি আমি মুছতে পারি না — মালিককে নিজে আনলক করে মুছতে হবে।"
            del > 0 -> { AgentLog.add(c, "memory", "স্মৃতি মোছা হয়েছে (AI টুল)", "$del টি", "OK"); "ভুলে গেলাম" }
            skipped > 0 -> "এটি সুরক্ষিত স্মৃতি — আমি মুছতে পারি না। মালিককে AI Agent Settings থেকে ফোনের স্ক্রিন-লক দিয়ে আনলক করে মুছতে হবে।"
            else -> "এমন কিছু মনে ছিল না"
        }
    }

    // ---------------- রিমাইন্ডার ----------------
    private fun parseDateTime(s: String): Long {
        if (s.isBlank()) return -1L
        for (p in listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss")) {
            try {
                val f = SimpleDateFormat(p, Locale.US).apply { isLenient = false }
                val d = f.parse(s.trim())
                if (d != null) return d.time
            } catch (_: Exception) { }
        }
        return -1L
    }

    private fun scheduleAiCall(c: Context, a: JSONObject): String {
        val mins = a.optDouble("in_minutes", 0.0)
        val at = if (mins > 0.0) System.currentTimeMillis() + (mins * 60_000.0).toLong() else parseDateTime(a.optString("datetime"))
        if (at < 0) return "সময় বুঝতে পারিনি। datetime দাও 'yyyy-MM-dd HH:mm' (২৪ ঘণ্টা) ফরম্যাটে, অথবা in_minutes দাও। কল শিডিউল হয়নি।"
        val rep = when (a.optString("repeat", "none").lowercase()) { "daily" -> "DAILY"; "weekly" -> "WEEKLY"; else -> "NONE" }
        val id = AiCalls.add(c, a.optString("title").trim(), at, rep)
        if (id == -1L) return "ওই সময় পার হয়ে গেছে। কল শিডিউল হয়নি — ভবিষ্যতের সময় জিজ্ঞেস করো।"
        if (id < 0) return "কল শিডিউল সেভ করা গেল না।"
        // AiCalls.add পুরোনো পুনরাবৃত্ত সময়কে পরবর্তী বৈধ সময়ে এগিয়ে নিতে পারে;
        // নিশ্চিত করা সময়টাই ব্যবহারকারীকে দেখাও।
        val scheduledAt = AiCalls.get(c, id)?.triggerAt ?: at
        val sb = StringBuilder("এআই কল #$id শিডিউল হয়েছে: ${AiCalls.whenText(scheduledAt)}")
        if (rep != "NONE") sb.append(" (${AiCalls.repeatText(rep)})")
        if (!Notifier.enabled(c)) sb.append(". সতর্কতা: নোটিফিকেশনের অনুমতি বন্ধ — কল দেখা যাবে না, ব্যবহারকারীকে অনুমতি দিতে বলো।")
        if (!AiCallService.canFullScreen(c)) sb.append(". লক-স্ক্রিনে ফুল-স্ক্রিন কলের অনুমতি বন্ধ; তখন শুধু নোটিফিকেশন আসবে।")
        return sb.toString()
    }

    private fun createReminder(c: Context, a: JSONObject): String {
        if (!AgentPrefs.reminders(c)) return "রিমাইন্ডার ফিচার বন্ধ (AI Agent Settings > Smart Reminder থেকে চালু করা যায়) — সেট করা হয়নি।"
        val title = a.optString("title").trim()
        if (title.isEmpty()) return "রিমাইন্ডারের বিষয় বলো"
        val mins = a.optDouble("in_minutes", 0.0)
        val at = if (mins > 0.0) System.currentTimeMillis() + (mins * 60_000.0).toLong() else parseDateTime(a.optString("datetime"))
        if (at < 0) return "সময় বুঝতে পারিনি। datetime দাও 'yyyy-MM-dd HH:mm' (২৪ ঘণ্টা) ফরম্যাটে, অথবা in_minutes দাও। রিমাইন্ডার সেট হয়নি।"
        val rep = when (a.optString("repeat", "none").lowercase()) {
            "daily" -> "DAILY"; "weekly" -> "WEEKLY"; "monthly" -> "MONTHLY"
            "every_n_minutes", "interval", "every_min" -> "EVERY_MIN"; else -> "NONE"
        }
        val interval = a.optInt("interval_minutes", 0)
        if (rep == "EVERY_MIN" && interval < 1) return "interval_minutes (কত মিনিট পরপর) দাও। রিমাইন্ডার সেট হয়নি।"
        val id = Reminders.add(c, title, at, rep, interval, "", a.optString("ask_prompt"))
        if (id == -1L) return "ওই সময় পার হয়ে গেছে। রিমাইন্ডার সেট হয়নি — ভবিষ্যতের সময় জিজ্ঞেস করো।"
        if (id < 0) return "রিমাইন্ডার সেভ করা গেল না।"
        val sb = StringBuilder("রিমাইন্ডার #$id সেট হয়েছে: $title — ${Reminders.whenText(at)}")
        if (rep != "NONE") sb.append(" (পুনরাবৃত্তি)")
        if (!Notifier.enabled(c)) sb.append(". সতর্কতা: নোটিফিকেশনের অনুমতি বন্ধ, তাই বাজলে দেখা যাবে না — ব্যবহারকারীকে অনুমতি দিতে বলো।")
        if (!Reminders.canExact(c)) sb.append(". নির্ভুল-অ্যালার্মের অনুমতি নেই, কয়েক মিনিট দেরি হতে পারে।")
        return sb.toString()
    }

    private fun listReminders(c: Context): String {
        val l = Reminders.active(c)
        if (l.isEmpty()) return "কোনো সক্রিয় রিমাইন্ডার নেই।"
        return l.take(20).joinToString("\n") { "#${it.id} ${it.title} — ${Reminders.whenText(it.triggerAt)} (${Reminders.repeatText(it)})" }
    }

    private fun cancelReminder(c: Context, a: JSONObject): String {
        val id = a.optLong("id", -1L)
        val text = a.optString("text").trim()
        val act = Reminders.active(c)
        val hit = act.firstOrNull { it.id == id } ?: (if (text.isNotEmpty()) act.firstOrNull { it.title.contains(text, ignoreCase = true) } else null)
            ?: return "এমন সক্রিয় রিমাইন্ডার পাইনি।"
        Reminders.cancel(c, hit.id)
        return "রিমাইন্ডার বাতিল: ${hit.title}"
    }

    // ---------------- টাস্ক-পরিকল্পনা ----------------
    private fun planOff(c: Context): String? =
        if (!AgentPrefs.taskPlanning(c)) "এজেন্ট টাস্ক-পরিকল্পনা বন্ধ (AI Agent Settings > Advanced AI Agent) — সরাসরি কাজ করো।" else null

    private fun plan(c: Context, a: JSONObject): String {
        planOff(c)?.let { return it }
        val goal = a.optString("goal").trim()
        if (goal.isEmpty()) return "কাজের লক্ষ্য বলো"
        val steps = a.optString("steps").split("|", "\n").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(goal) }
        val id = AgentLog.startTask(c, goal, steps)
        if (id < 0) return "পরিকল্পনা সেভ করা গেল না — তবু কাজ চালিয়ে যাও।"
        return "পরিকল্পনা #$id সেভ হয়েছে (${steps.size} ধাপ)। ধাপ ধরে এগোও; প্রতিটি ধাপের পর agent_update(id=$id, step=পরের ধাপের নম্বর, note), শেষে agent_finish(id=$id, status=DONE বা FAILED, note)। সংবেদনশীল ধাপের আগে ব্যবহারকারীর অনুমতি নাও।"
    }

    private fun update(c: Context, a: JSONObject): String {
        planOff(c)?.let { return it }
        return if (AgentLog.updateTask(c, a.optLong("id", -1L), a.optInt("step", 0), a.optString("note"))) "ধাপ হালনাগাদ হয়েছে" else "এই নম্বরের টাস্ক পাইনি"
    }

    private fun finish(c: Context, a: JSONObject): String {
        planOff(c)?.let { return it }
        return if (AgentLog.finishTask(c, a.optLong("id", -1L), a.optString("status", "DONE").uppercase(), a.optString("note"))) "টাস্ক শেষ চিহ্নিত হয়েছে" else "এই নম্বরের টাস্ক পাইনি"
    }

    private fun status(c: Context): String {
        planOff(c)?.let { return it }
        val t = AgentLog.unfinishedPrompt(c)
        val r = Reminders.active(c).size
        return (if (t.isEmpty()) "অসমাপ্ত কোনো এজেন্ট-টাস্ক নেই।" else "অসমাপ্ত টাস্ক:\n$t") + "\nসক্রিয় রিমাইন্ডার: $r টি।"
    }
}
