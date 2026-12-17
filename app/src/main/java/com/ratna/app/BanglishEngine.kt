package com.ratna.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.Executors

/**
 * Banglish / ধ্বনিভিত্তিক বাংলা বোঝার ইঞ্জিন — Android-সংযোগ অংশ।
 * ভাষা-বিশ্লেষণ [BanglishCore]-এ (বিশুদ্ধ Java, Android ছাড়াই পরীক্ষিত)। এখানে শুধু:
 *   • কন্টাক্ট সূচি তৈরি, অপেক্ষমাণ নিশ্চিতকরণ/ফাঁকা-তথ্য পূরণ
 *   • বিদ্যমান টুল ([Tools]) দিয়ে কাজ চালানো — ActionConfirm/AgentGuard নিরাপত্তা অক্ষুণ্ণ
 *   • নিশ্চিত না হলে AI-কে "হিন্ট" দিয়ে ছেড়ে দেওয়া
 * কোনো নতুন সেটিংস স্ক্রিন বা UI নেই।
 */
object BanglishEngine {
    private class Pending(
        val kind: String,                 // ACTION | GUESS | SLOT_CONTACT | SLOT_TEXT | SLOT_APP | REMINDER | ALARM | TIMER
        val an: BanglishCore.Analysis?,
        val tool: String = "",
        val args: JSONObject? = null
    ) { val at: Long = System.currentTimeMillis() }

    @Volatile private var pending: Pending? = null
    @Volatile private var lastApp: String? = null
    @Volatile private var hint: String? = null
    @Volatile private var hintAt = 0L
    @Volatile private var cIdx: BanglishCore.ContactIndex? = null
    @Volatile private var cAt = 0L

    @Volatile
    var busy: Boolean = false
        private set

    private const val TTL_MS = 80_000L          // ActionConfirm-এর ৯০ সেকেন্ডের আগেই শেষ
    private const val GATE_PREFIX = "[অনুমতি দরকার"
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // ================= বাইরের ব্যবহার =================

    /** অন্য ফাইলের (OfflineBrain, TaskRouter) জন্য: স্বাভাবিক বাংলা রূপ; ব্যর্থ হলে খালি */
    fun bengaliOf(text: String): String = try { BanglishCore.toBengali(text) } catch (_: Throwable) { "" }

    /** AI-ফলব্যাকের জন্য এক-বারের হিন্ট (Persona.chatPrompt টেনে নেয়) */
    fun consumeHint(): String {
        val h = hint
        hint = null
        return if (h != null && System.currentTimeMillis() - hintAt < 120_000L) h else ""
    }

    /**
     * ব্যবহারকারীর বার্তা প্রক্রিয়া করে। done(reply): reply != null হলে স্থানীয়ভাবে সামলানো হয়েছে;
     * null হলে ডাকার জায়গা আগের মতো AI/OfflineBrain পথে যাবে। done মূল থ্রেডে ডাকা হয়।
     * ব্যবহারকারীর বার্তা ChatStore-এ আগে থেকেই থাকতে হবে (ActionConfirm সেখান থেকে "হ্যাঁ" দেখে)।
     */
    fun process(c: Context, text: String, offline: Boolean, done: (String?) -> Unit) {
        val app = c.applicationContext
        busy = true
        exec.execute {
            var reply: String? = null
            try { reply = handle(app, text, offline) } catch (_: Throwable) { reply = null }
            val out = reply
            main.post { busy = false; done(out) }
        }
    }

    // ================= মূল প্রবাহ =================

    private fun handle(c: Context, text: String, offline: Boolean): String? {
        hint = null
        val p = pending
        if (p != null) {
            pending = null
            if (System.currentTimeMillis() - p.at <= TTL_MS) {
                val r = handlePending(c, p, text)
                if (r != null) return r
            }
        }
        // সরল ফোন-কমান্ড (back/home/scroll/read/open/click/type): AI ছাড়াই সরাসরি, একবারেই
        try {
            val cmd = PhoneCmd.parse(c, text)
            if (cmd != null) return runPhoneCmd(c, cmd)
        } catch (_: Throwable) { }
        val a = BanglishCore.analyze(text, contactIndex(c), lastApp)
        // ইন্টারনেট থাকলে খাঁটি ইংরেজি/খাঁটি বাংলা আগের মতোই AI-তে যাবে
        if (!offline && a.pureScript()) return null
        return route(c, a, offline)
    }

    private fun runPhoneCmd(c: Context, cmd: PhoneCmd.Cmd): String {
        if (cmd.tool == "open_app") lastApp = cmd.args.optString("name")
        val r = Tools.run(c, cmd.tool, cmd.args)
        if (cmd.tool == "read_screen") return PhoneCmd.summarizeRead(r)
        if (r.startsWith(CmdGuard.DUP_PREFIX)) return friendly(r.removePrefix(CmdGuard.DUP_PREFIX), cmd.okText)
        return friendly(r, cmd.okText)
    }

    private fun route(c: Context, a: BanglishCore.Analysis, offline: Boolean): String? {
        if (a.intent == BanglishCore.CONVERSATION) {
            if (offline) return cannedReply(c, a)
            setHint(a); return null
        }
        if (a.intent == BanglishCore.UNKNOWN || a.confidence < 0.45) {
            if (!offline) setHint(a)
            return null
        }
        // IMO ইত্যাদিতে সরাসরি কলের API নেই — অনলাইনে AI স্ক্রিন ধরে চেষ্টা করতে পারে
        if (a.intent == BanglishCore.CALL_OTHER && !offline) { setHint(a); return null }
        if (a.missing.isNotEmpty() && a.confidence >= 0.55) return askMissing(a)
        if (a.confidence >= 0.8 && a.missing.isEmpty()) return execute(c, a)
        // মাঝারি নিশ্চিততা: অফলাইনে জিজ্ঞেস করি, অনলাইনে AI-কে দিই
        if (offline) {
            pending = Pending("GUESS", a)
            return "আপনি কি বলছেন: ${describe(a)}? (হ্যাঁ/না)"
        }
        setHint(a)
        return null
    }

    // ================= অপেক্ষমাণ উত্তর =================

    private fun handlePending(c: Context, p: Pending, text: String): String? {
        val yn = BanglishCore.confirmOf(text)
        if (p.kind == "ACTION") {
            if (yn == "YES") {
                val r = Tools.run(c, p.tool, p.args ?: JSONObject())
                if (r.startsWith(GATE_PREFIX)) return "নিশ্চিতকরণ ধরতে পারিনি, তাই কাজটি করা হয়নি। আবার বলুন।"
                return friendly(r, "হয়ে গেছে।")
            }
            if (yn == "NO") return "ঠিক আছে, বাতিল করলাম।"
            return null
        }
        val a = p.an ?: return null
        if (p.kind == "GUESS") {
            if (yn == "YES") return execute(c, a)
            if (yn == "NO") return "ঠিক আছে, বাদ দিলাম।"
            return null
        }
        if (yn == "NO") return "ঠিক আছে, বাদ দিলাম।"
        // ব্যবহারকারী নতুন একটি পূর্ণ কমান্ড দিলে আগেরটা ছেড়ে দিই
        val fresh = BanglishCore.analyze(text, contactIndex(c), lastApp)
        if (fresh.confidence >= 0.8 && fresh.intent != BanglishCore.UNKNOWN && fresh.intent != BanglishCore.CONVERSATION) return null
        val v = text.trim()
        when (p.kind) {
            "SLOT_CONTACT" -> {
                a.slots.remove("rel"); a.slots.remove("number")
                if (v.filter { it.isDigit() }.length >= 7) a.slots["number"] = v else a.slots["contact"] = v
                a.contactForms.clear(); a.contactForms.add(v)
                a.missing.remove("contact")
            }
            "SLOT_TEXT" -> { a.slots["text"] = v; a.missing.remove("text") }
            "SLOT_APP" -> { a.slots["app"] = v; a.missing.remove("app") }
            "REMINDER" -> {
                if (!AgentPrefs.on(c, AgentPrefs.reminders(c))) return reminderOff()
                val bn = BanglishCore.toBengali(text)
                return AgentLocal.handle(c, "$bn মনে করিয়ে দাও")
                    ?: "সময়টা বুঝতে পারিনি। এভাবে বলুন: \"কাল সকাল ৮টায় ওষুধ খেতে\" বা \"১০ মিনিট পরে চা বসাতে\"।"
            }
            "ALARM", "TIMER" -> {
                val timer = p.kind == "TIMER"
                val bn = BanglishCore.toBengali(text)
                return alarmOrTimerFrom(c, bn, timer)
                    ?: (if (timer) "সময়টা বুঝতে পারিনি। যেমন: \"১০ মিনিট\"।" else "সময়টা বুঝতে পারিনি। যেমন: \"কাল সকাল ৭টায়\"।")
            }
            else -> return null
        }
        return if (a.missing.isNotEmpty()) askMissing(a) else execute(c, a)
    }

    private fun askMissing(a: BanglishCore.Analysis): String {
        val m = a.missing[0]
        return when (m) {
            "contact" -> {
                pending = Pending("SLOT_CONTACT", a)
                when (a.intent) {
                    BanglishCore.SEND_MESSAGE -> "কাকে মেসেজ পাঠাব? নামটি বলুন।"
                    BanglishCore.OPEN_CHAT -> "কার চ্যাট খুলব? নামটি বলুন।"
                    else -> "কাকে কল করব? নামটি বলুন।"
                }
            }
            "text" -> {
                pending = Pending("SLOT_TEXT", a)
                when (a.intent) {
                    BanglishCore.SEND_MESSAGE -> "কী লিখে পাঠাব?"
                    BanglishCore.REMEMBER -> "কী মনে রাখব?"
                    else -> "কী লিখব?"
                }
            }
            "app" -> { pending = Pending("SLOT_APP", a); "কোন অ্যাপ? নামটি বলুন।" }
            "level" -> "ভলিউম কত শতাংশ করব? যেমন: \"volume 50 koro\"।"
            else -> "আরেকটু বুঝিয়ে বলবেন?"
        }
    }

    private fun describe(a: BanglishCore.Analysis): String {
        val who = a.slot("contact").ifEmpty { a.slot("number") }
        val app = a.slot("app")
        return when (a.intent) {
            BanglishCore.OPEN_APP -> "$app খুলব"
            BanglishCore.CLOSE_APP -> "$app বন্ধ করব"
            BanglishCore.CALL_PHONE -> "$who-কে ফোন করব"
            BanglishCore.CALL_WHATSAPP -> "$who-কে WhatsApp-এ কল করব"
            BanglishCore.CALL_OTHER -> "$app-তে $who-কে কল করতে চান"
            BanglishCore.OPEN_CHAT -> "$who-এর $app চ্যাট খুলব"
            BanglishCore.SEND_MESSAGE -> "$who-কে মেসেজ পাঠাব"
            BanglishCore.PLAY -> "\"${a.slot("query")}\" চালাব"
            BanglishCore.TORCH -> if (a.slot("on") == "1") "টর্চ জ্বালাব" else "টর্চ নেভাব"
            BanglishCore.VOLUME -> "ভলিউম বদলাব"
            BanglishCore.REMINDER -> "রিমাইন্ডার সেট করব"
            BanglishCore.ALARM -> "অ্যালার্ম সেট করব"
            BanglishCore.TIMER -> "টাইমার চালাব"
            else -> a.bengali
        }
    }

    // ================= কাজ চালানো =================

    private fun execute(c: Context, a: BanglishCore.Analysis): String {
        val ap = a.slot("app")
        if (ap.isNotEmpty() && a.intent != BanglishCore.SEND_MESSAGE) lastApp = ap
        return when (a.intent) {
            BanglishCore.OPEN_APP -> {
                val r = Tools.run(c, "open_app", JSONObject().put("name", ap))
                friendly(r, "$ap খুলছি।")
            }
            BanglishCore.CLOSE_APP -> {
                val r = Tools.run(c, "force_stop_app", JSONObject().put("name", ap))
                friendly(r, "$ap বন্ধ করার চেষ্টা করলাম।")
            }
            BanglishCore.CALL_PHONE -> {
                val (who, err) = resolveWho(c, a)
                if (who == null) err ?: "কাকে কল করব?"
                else gated(c, "call", JSONObject().put("to", who.to), "${who.note}${who.display}-কে ফোন করব?", a)
            }
            BanglishCore.CALL_WHATSAPP -> {
                val (who, err) = resolveWho(c, a)
                val video = a.slot("video") == "1"
                lastApp = "WhatsApp"
                if (who == null) err ?: "কাকে কল করব?"
                else gated(c, "whatsapp_call", JSONObject().put("to", who.to).put("video", video),
                    "${who.note}${who.display}-কে WhatsApp-এ ${if (video) "ভিডিও " else ""}কল করব?", a)
            }
            BanglishCore.CALL_OTHER -> {
                val r = Tools.run(c, "open_app", JSONObject().put("name", ap))
                val who = a.slot("contact").ifEmpty { a.slot("number") }
                if (r.contains("পাইনি") || r.contains("গেল না")) friendly(r, "$ap খোলা গেল না।")
                else "$ap খুলেছি। $ap-তে সরাসরি কল শুরু করা আমার পক্ষে সম্ভব নয় — ${if (who.isNotEmpty()) "$who-কে খুঁজে " else ""}কল বোতাম চাপুন।"
            }
            BanglishCore.OPEN_CHAT -> {
                if (ap != "WhatsApp") {
                    val r = Tools.run(c, "open_app", JSONObject().put("name", ap))
                    "${friendly(r, "$ap খুলেছি।")} $ap-এর নির্দিষ্ট কনভারসেশন সরাসরি খোলা যায় না।"
                } else {
                    val (who, err) = resolveWho(c, a)
                    lastApp = "WhatsApp"
                    if (who == null) err ?: "কার চ্যাট খুলব?"
                    else friendly(Tools.run(c, "whatsapp_open_chat", JSONObject().put("to", who.to)), "${who.display}-এর চ্যাট খুলছি।")
                }
            }
            BanglishCore.SEND_MESSAGE -> sendMessage(c, a)
            BanglishCore.PLAY -> {
                val tool = if (ap == "Spotify") "play_music" else "youtube_play"
                friendly(Tools.run(c, tool, JSONObject().put("query", a.slot("query"))), "চালাচ্ছি।")
            }
            BanglishCore.MEDIA -> friendly(Tools.run(c, "media", JSONObject().put("action", a.slot("action"))), "ঠিক আছে।")
            BanglishCore.TORCH -> friendly(Tools.run(c, "flashlight", JSONObject().put("on", a.slot("on") == "1")), "ঠিক আছে।")
            BanglishCore.VOLUME -> {
                val pct = a.slot("percent")
                if (pct.isNotEmpty()) friendly(Tools.run(c, "set_volume", JSONObject().put("percent", pct.toInt())), "ভলিউম $pct% করলাম।")
                else friendly(Tools.run(c, "volume_adjust", JSONObject().put("direction", a.slot("dir")).put("stream", "music").put("steps", 2)), "ঠিক আছে।")
            }
            BanglishCore.BATTERY -> OfflineBrain.answer(c, "ব্যাটারি কত") ?: "ব্যাটারির তথ্য পেলাম না।"
            BanglishCore.TIME -> OfflineBrain.answer(c, "এখন কয়টা বাজে") ?: "সময় জানা গেল না।"
            BanglishCore.DATE -> OfflineBrain.answer(c, "আজ কত তারিখ") ?: "তারিখ জানা গেল না।"
            BanglishCore.STATUS -> friendly(Tools.run(c, "phone_status", JSONObject()), "ফোনের অবস্থা জানা গেল না।")
            BanglishCore.SETTINGS_PAGE -> friendly(Tools.run(c, "open_settings", JSONObject().put("page", a.slot("page"))), "সেটিংস খুলেছি — ওখান থেকে চালু/বন্ধ করুন।")
            BanglishCore.NOTE_ADD -> friendly(Tools.run(c, "note", JSONObject().put("action", "add").put("text", a.slot("text"))), "নোট করলাম।")
            BanglishCore.TASK_ADD -> friendly(Tools.run(c, "task", JSONObject().put("action", "add").put("text", a.slot("text"))), "টাস্ক যোগ করলাম।")
            BanglishCore.NOTES_LIST -> friendly(Tools.run(c, "note", JSONObject().put("action", "list")), "কোনো নোট নেই।")
            BanglishCore.TASKS_LIST -> friendly(Tools.run(c, "task", JSONObject().put("action", "list")), "কোনো টাস্ক নেই।")
            BanglishCore.REMEMBER -> friendly(Tools.run(c, "remember", JSONObject().put("fact", a.slot("text"))), "মনে রাখলাম।")
            BanglishCore.REMINDER -> reminder(c, a)
            BanglishCore.ALARM -> alarmOrTimerFrom(c, a.slot("reminder"), false) ?: run { pending = Pending("ALARM", a); "অ্যালার্ম কখন বাজবে? যেমন: \"কাল সকাল ৭টায়\"।" }
            BanglishCore.TIMER -> alarmOrTimerFrom(c, a.slot("reminder"), true) ?: run { pending = Pending("TIMER", a); "কত সময়ের টাইমার? যেমন: \"১০ মিনিট\"।" }
            else -> "বুঝতে পারিনি।"
        }
    }

    private fun sendMessage(c: Context, a: BanglishCore.Analysis): String {
        val (who, err) = resolveWho(c, a)
        if (who == null) return err ?: "কাকে পাঠাব?"
        val msg = a.slot("text")
        val ap = a.slot("app")
        return when (ap) {
            "WhatsApp" -> { lastApp = "WhatsApp"; gated(c, "send_whatsapp", JSONObject().put("to", who.to).put("message", msg), "${who.note}${who.display}-কে WhatsApp-এ পাঠাব: \"${msg.take(100)}\"?", a) }
            "SMS" -> gated(c, "send_sms", JSONObject().put("to", who.to).put("message", msg), "${who.note}${who.display}-কে এসএমএস পাঠাব: \"${msg.take(100)}\"?", a)
            else -> "$ap-এ সরাসরি মেসেজ পাঠাতে পারি না — WhatsApp বা এসএমএসে পাঠাতে পারি।"
        }
    }

    /** গেট-যুক্ত টুল: প্রথম কল গেট খোলে ("প্রাইমিং"), ব্যবহারকারী "হ্যাঁ" বললে একই আর্গুমেন্টে আবার চালানো হয় */
    private fun gated(c: Context, tool: String, args: JSONObject, question: String, a: BanglishCore.Analysis?): String {
        val r = Tools.run(c, tool, args)
        if (r.startsWith(GATE_PREFIX)) {
            pending = Pending("ACTION", a, tool, args)
            return "$question (হ্যাঁ/না)"
        }
        return friendly(r, "হয়ে গেছে।")
    }

    // ================= কন্টাক্ট =================

    private class Who(val to: String, val display: String, val note: String = "")

    private fun resolveWho(c: Context, a: BanglishCore.Analysis): Pair<Who?, String?> {
        val num = a.slot("number")
        if (num.isNotEmpty()) return Pair(Who(num, num), null)
        val label = a.slot("contact")
        val forms: List<String> = if (a.contactForms.isEmpty()) listOf(label) else a.contactForms
        val idx = contactIndex(c)
        // অনুমতি নেই/কন্টাক্ট ফাঁকা: নাম হুবহু দিই, টুল নিজেই কারণ জানাবে
        if (idx == null || idx.size() == 0) return Pair(Who(label, label), null)
        val rel: String? = a.slot("rel").let { if (it.isEmpty()) null else it }
        val m = idx.find(forms, rel)
        return when (m.kind) {
            "EXACT" -> Pair(Who(m.names[0], m.names[0]), null)
            "CLOSE" -> Pair(Who(m.names[0], m.names[0], "'$label' নামে হুবহু কন্টাক্ট পাইনি; কাছাকাছি '${m.names[0]}' আছে। "), null)
            "AMBIGUOUS" -> {
                pending = Pending("SLOT_CONTACT", a)
                Pair(null, "একাধিক কন্টাক্ট মিলেছে: ${m.names.joinToString(", ")}। কোনটি? পুরো নামটি লিখুন।")
            }
            else -> Pair(null, "'$label' নামে কন্টাক্ট পাইনি।")
        }
    }

    private fun contactIndex(c: Context): BanglishCore.ContactIndex? {
        val now = System.currentTimeMillis()
        val cached = cIdx
        if (cached != null && now - cAt < 60_000L) return cached
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val names = ArrayList<String>()
        try {
            c.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { cur ->
                while (cur.moveToNext() && names.size < 5000) { val n = cur.getString(0); if (n != null) names.add(n) }
            }
        } catch (_: Exception) { }
        val idx = BanglishCore.ContactIndex(names)
        cIdx = idx; cAt = now
        return idx
    }

    // ================= রিমাইন্ডার / অ্যালার্ম / টাইমার =================

    private fun reminderOff() = "রিমাইন্ডার ফিচার এখন বন্ধ — AI Agent Settings-এ রিমাইন্ডার চালু করলে আমি সেট করে দিতে পারব।"

    private fun reminder(c: Context, a: BanglishCore.Analysis): String {
        if (!AgentPrefs.on(c, AgentPrefs.reminders(c))) return reminderOff()
        val r = AgentLocal.handle(c, a.slot("reminder"))
        if (r != null) return r
        pending = Pending("REMINDER", a)
        return "অবশ্যই! কী নিয়ে আর কখন মনে করিয়ে দেব? যেমন: \"কাল সকাল ৮টায় ওষুধ খেতে\" বা \"১০ মিনিট পরে চা বসাতে\"।"
    }

    private val DUR = Regex("(\\d+(?:\\.\\d+)?|আধা|দেড়)\\s*(মিনিট|ঘণ্টা|ঘন্টা|সেকেন্ড)")

    private fun durationSeconds(bn: String): Int? {
        val m = DUR.find(bn) ?: return null
        val n = when (val v = m.groupValues[1]) { "আধা" -> 0.5; "দেড়" -> 1.5; else -> v.toDoubleOrNull() ?: return null }
        val mult = when (m.groupValues[2]) { "মিনিট" -> 60.0; "সেকেন্ড" -> 1.0; else -> 3600.0 }
        val s = (n * mult).toInt()
        return if (s > 0) s else null
    }

    /** null = সময় বোঝা যায়নি */
    private fun alarmOrTimerFrom(c: Context, bn: String, timer: Boolean): String? {
        if (timer) {
            val sec = durationSeconds(bn) ?: return null
            return friendly(Tools.run(c, "set_timer", JSONObject().put("seconds", sec).put("label", "রত্না")), "টাইমার সেট হয়েছে।")
        }
        val r = try { ReminderParser.parse(if (bn.contains("মনে করিয়ে")) bn else "$bn মনে করিয়ে দাও") } catch (_: Throwable) { null } ?: return null
        val cal = Calendar.getInstance().apply { timeInMillis = r.at }
        val h = cal.get(Calendar.HOUR_OF_DAY)
        val min = cal.get(Calendar.MINUTE)
        val res = Tools.run(c, "set_alarm", JSONObject().put("hour", h).put("minute", min).put("label", "রত্না"))
        return friendly(res, "অ্যালার্ম সেট হয়েছে: ${String.format("%02d:%02d", h, min)}।")
    }

    // ================= উত্তর-ছাঁটাই, কথোপকথন, AI-হিন্ট =================

    private val MODEL_WORDS = listOf("open_app", "look_at_screen", "read_screen", "ব্যবহারকারীকে", "মডেল", "টুল", "চালাও")

    /** টুলের ফলাফল থেকে মডেলের উদ্দেশ্যে লেখা বাক্য বাদ দিয়ে ব্যবহারকারীর উপযোগী করে */
    private fun friendly(r: String, fallback: String): String {
        val parts = r.split("।").map { it.trim() }.filter { it.isNotEmpty() }
        val keep = parts.filter { p -> MODEL_WORDS.none { w -> p.contains(w) } }
        // সব বাক্য ছাঁটা পড়লে এবং ফল ব্যর্থ/অনিশ্চিত হলে কখনোই সফলতার ডিফল্ট বার্তা দেখাবে না
        if (keep.isEmpty()) return if (Tools.looksFailed(r)) "কাজটা করা যায়নি।" else fallback
        val s = keep.joinToString("। ")
        return if (s.last() in "।?!.") s else "$s।"
    }

    private fun cannedReply(c: Context, a: BanglishCore.Analysis): String? = when (a.slot("talk")) {
        "greeting" -> if (a.original.lowercase().contains("salam") || a.original.contains("সালাম") || a.original.contains("আসসালামু"))
            "ওয়া আলাইকুমুস সালাম। " + Regional.phrase(c, "howAreYou", "কেমন আছেন?")
            else Regional.phrase(c, "greeting", "হ্যালো! বলুন, কী করতে পারি?")
        "thanks" -> Regional.phrase(c, "thanks", "আপনাকেও ধন্যবাদ।")
        "howareyou" -> Regional.phrase(c, "iAmWell", "আমি ভালো আছি, ধন্যবাদ।") + " " + Regional.phrase(c, "howAreYou", "আপনি কেমন আছেন?")
        "understand" -> "জি, আপনার কথা বুঝতে পারছি — বাংলা, Banglish বা ইংরেজি, যেভাবে খুশি বলুন।"
        "style" -> if (a.bengali.contains("জোরে")) "ঠিক আছে, জোরে বলছি।" else "ঠিক আছে, আস্তে বলছি।"
        "identity" -> "আমি রত্না, আপনার এআই সহকারী।"
        "doing" -> "আপনার কথার অপেক্ষায় আছি — বলুন, কী করব?"
        "talk" -> "জি, বলুন, শুনছি।"
        "capability" -> "জি — কল, মেসেজ, অ্যাপ খোলা, টর্চ, রিমাইন্ডার এসব করতে পারি। কাকে কল করব বললেই হবে।"
        else -> null
    }

    private fun setHint(a: BanglishCore.Analysis) {
        if (a.pureScript()) return
        val sb = StringBuilder()
        sb.append("\n[স্থানীয় ভাষা-ইঞ্জিনের বিশ্লেষণ — ব্যবহারকারীর সর্বশেষ বার্তা রোমান-বাংলা/মিশ্র লেখা] ")
        sb.append("স্বাভাবিক বাংলা রূপ: «${a.bengali}»।")
        if (a.intent != BanglishCore.UNKNOWN) sb.append(" সম্ভাব্য উদ্দেশ্য: ${a.intent} (${(a.confidence * 100).toInt()}% নিশ্চিত)।")
        if (a.protectedEntities.isNotEmpty()) sb.append(" এই নাম/অ্যাপ/নম্বর হুবহু রাখবে, বদলাবে না: ${a.protectedEntities.joinToString(", ")}।")
        if (a.intent == BanglishCore.CONVERSATION) sb.append(" এটি সাধারণ কথোপকথন — কোনো ফোন-টুল চালাবে না, স্বাভাবিকভাবে উত্তর দাও।")
        if (a.intent == BanglishCore.CALL_OTHER) sb.append(" অ্যাপটি (${a.slot("app")}) খুলে স্ক্রিন দেখে কন্টাক্ট খুঁজে কলের চেষ্টা করতে পারো; কল শুরুর আগে ব্যবহারকারীর স্পষ্ট অনুমতি নাও।")
        hint = sb.toString()
        hintAt = System.currentTimeMillis()
    }
}

/**
 * WhatsApp-এর কল ও নির্দিষ্ট চ্যাট খোলা। কোনো গোপন/অননুমোদিত API নয়:
 *  • চ্যাট: https://wa.me/<নম্বর> (WhatsApp-এর নিজস্ব সরকারি লিংক)
 *  • কল: WhatsApp যে কন্টাক্ট-সারি ফোনের Contacts-এ যোগ করে (voip/video call MIME) সেটি খোলা
 * কন্টাক্ট WhatsApp-এ সিঙ্ক না থাকলে চ্যাট খুলে জানিয়ে দেয়।
 */
object WhatsAppActions {
    private val PKGS = listOf("com.whatsapp", "com.whatsapp.w4b")

    private fun pkg(c: Context): String? {
        val pm = c.packageManager
        for (p in PKGS) { if (pm.getLaunchIntentForPackage(p) != null) return p }
        return null
    }

    fun openChat(c: Context, to: String): String {
        val pk = pkg(c) ?: return "হোয়াটসঅ্যাপ ইনস্টল করা নেই।"
        val (num, who) = Tools.resolve(c, to)
        if (num == null) return who
        val digits = num.filter { it.isDigit() }
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")).setPackage(pk)
        return if (Tools.launchIntent(c, i)) "$who-এর WhatsApp চ্যাট খুলছি।" else "চ্যাট খোলা গেল না।"
    }

    fun call(c: Context, to: String, video: Boolean): String {
        val pk = pkg(c) ?: return "হোয়াটসঅ্যাপ ইনস্টল করা নেই।"
        val (num, who) = Tools.resolve(c, to)
        if (num == null) return who
        val mime = if (video) "vnd.android.cursor.item/vnd.com.whatsapp.video.call" else "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
        val rowId = findCallRow(c, mime, num, who)
        if (rowId != null) {
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://com.android.contacts/data/$rowId"), mime).setPackage(pk)
            if (Tools.launchIntent(c, i)) return "$who-কে WhatsApp-এ ${if (video) "ভিডিও " else ""}কল শুরু করছি।"
        }
        val digits = num.filter { it.isDigit() }
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")).setPackage(pk)
        Tools.launchIntent(c, fallback)
        return "$who-এর WhatsApp থেকে সরাসরি কল চালু করা গেল না — চ্যাট খুলেছি, ওপরের কল বোতাম চাপুন।"
    }

    private fun findCallRow(c: Context, mime: String, num: String, name: String): Long? {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val digits = num.filter { it.isDigit() }
        var byName: Long? = null
        try {
            c.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID, ContactsContract.Data.DISPLAY_NAME, ContactsContract.Data.DATA1),
                "${ContactsContract.Data.MIMETYPE}=?", arrayOf(mime), null
            )?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    val dn = cur.getString(1) ?: ""
                    val d1 = (cur.getString(2) ?: "").substringBefore('@').filter { it.isDigit() }
                    if (digits.length >= 7 && d1.isNotEmpty() && (d1.endsWith(digits.takeLast(9)) || digits.endsWith(d1.takeLast(9)))) return id
                    if (byName == null && dn.equals(name, true)) byName = id
                }
            }
        } catch (_: Exception) { }
        return byName
    }
}
