package com.ratna.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * বর্তমান "কাজের-কথোপকথন": স্ক্রিনে যা দেখা যায় এবং মডেলকে প্রসঙ্গ হিসেবে যা দেওয়া হয়।
 * লাইভ ভয়েসের বার্তায় live = true — লাইভ সেশন শেষে এগুলো এখান থেকে মুছে যায় (সেটিং চালু থাকলে)।
 * স্থায়ী সংগ্রহ আলাদা: ChatArchive (চ্যাট-ইতিহাস) ও MemoryStore (স্মৃতি)।
 */
object ChatStore {
    class Msg(val role: String, val text: String, val image: String?, val uri: String?, val ts: Long, val live: Boolean = false)

    interface Listener {
        fun onMessage(m: Msg)
        /** কাজের-কথোপকথন বদলে গেছে (লাইভ কথা মোছা, নতুন কথোপকথন ইত্যাদি) — স্ক্রিন নতুন করে আঁকতে হবে */
        fun onReset() {}
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile var listener: Listener? = null
    private var cache: MutableList<Msg>? = null
    private const val MAX = 500

    private fun file(c: Context) = File(c.filesDir, "ratna_chat.json")

    @Synchronized private fun load(c: Context): MutableList<Msg> {
        cache?.let { return it }
        val l = ArrayList<Msg>()
        try {
            val f = file(c)
            if (f.exists()) {
                val a = JSONArray(f.readText())
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    l.add(Msg(o.optString("r"), o.optString("t"),
                        o.optString("i").ifEmpty { null }, o.optString("u").ifEmpty { null }, o.optLong("ts"), o.optBoolean("l", false)))
                }
            }
        } catch (_: Exception) { }
        cache = l
        return l
    }

    @Synchronized private fun save(c: Context) {
        try {
            val a = JSONArray()
            load(c).forEach {
                a.put(JSONObject().put("r", it.role).put("t", it.text)
                    .put("i", it.image ?: "").put("u", it.uri ?: "").put("ts", it.ts).put("l", it.live))
            }
            file(c).writeText(a.toString())
        } catch (_: Exception) { }
    }

    @Synchronized fun all(c: Context): List<Msg> = load(c).toList()

    @Synchronized fun count(c: Context): Int = load(c).size

    fun add(c: Context, role: String, text: String, image: String? = null, uri: String? = null, notify: Boolean = true, live: Boolean = false): Msg {
        // হুবহু Admin PIN কথোপকথনে এলে সংরক্ষণ করা হয় না (প্রোভাইডারকেও পাঠানো হয় না)
        val safe = if (role == "user" && AdminPin.containsPin(text)) "[PIN সংরক্ষণ করা হয়নি]" else text
        val m = Msg(role, safe, image, uri, System.currentTimeMillis(), live)
        synchronized(this) {
            val l = load(c)
            l.add(m)
            while (l.size > MAX) l.removeAt(0)
            save(c)
        }
        // স্থায়ী চ্যাট-ইতিহাস ও স্বয়ংক্রিয় স্মৃতি — পেছনের থ্রেডে, এর কোনো ব্যর্থতা চ্যাট থামায় না
        val app = c.applicationContext
        try {
            AgentDb.io.execute { try { ChatArchive.append(app, m) } catch (_: Throwable) { } }
            if (role == "user" && safe.isNotBlank() && !safe.startsWith("[PIN")) {
                MemoryStore.autoFromUserText(app, safe, live)
                if (!live) MemoryStore.noteChatUserMessage(app, safe)
            }
        } catch (_: Throwable) { }
        if (notify) main.post { listener?.onMessage(m) }
        return m
    }

    /** আপগ্রেডের পরে বর্তমান কাজের-কথোপকথনের স্ক্রিন-ক্লিয়ার: ছবি-ফাইল ও স্থায়ী ইতিহাস অক্ষত থাকে */
    @Synchronized fun clearWorking(c: Context) {
        load(c).clear()
        save(c)
        main.post { listener?.onReset() }
    }

    /** শুধু লাইভ-কথা মোছে। কতটি মুছল ফেরত দেয় */
    @Synchronized fun clearLive(c: Context): Int {
        val l = load(c)
        val before = l.size
        l.removeAll { it.live }
        val n = before - l.size
        if (n > 0) { save(c); main.post { listener?.onReset() } }
        return n
    }

    @Synchronized fun replaceWorking(c: Context, msgs: List<Msg>) {
        val l = load(c)
        l.clear()
        l.addAll(msgs.takeLast(MAX))
        save(c)
        main.post { listener?.onReset() }
    }

    /** সংকেত: AI-র clear_chat টুল ও পুরোনো "ইতিহাস মুছো" — এখন শুধু স্ক্রিন/কাজের-কথোপকথন মোছে; স্থায়ী ইতিহাস ChatArchive-এ থেকে যায় */
    @Synchronized fun clear(c: Context) {
        clearWorking(c)
    }

    /** মডেলকে দেওয়ার জন্য সাম্প্রতিক কথা (শুধু user/model) */
    fun recent(c: Context, n: Int): List<Msg> = all(c).filter { it.role == "user" || it.role == "model" }.takeLast(n)
}
