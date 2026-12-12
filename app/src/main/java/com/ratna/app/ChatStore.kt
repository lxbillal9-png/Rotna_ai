package com.ratna.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** রত্নার স্থায়ী স্মৃতি: ভয়েস ও টেক্সট — সব কথোপকথন এক জায়গায় জমা থাকে (ChatGPT/Gemini-র মতো)। */
object ChatStore {
    class Msg(val role: String, val text: String, val image: String?, val uri: String?, val ts: Long)

    interface Listener { fun onMessage(m: Msg) }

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
                        o.optString("i").ifEmpty { null }, o.optString("u").ifEmpty { null }, o.optLong("ts")))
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
                    .put("i", it.image ?: "").put("u", it.uri ?: "").put("ts", it.ts))
            }
            file(c).writeText(a.toString())
        } catch (_: Exception) { }
    }

    @Synchronized fun all(c: Context): List<Msg> = load(c).toList()

    @Synchronized fun count(c: Context): Int = load(c).size

    fun add(c: Context, role: String, text: String, image: String? = null, uri: String? = null, notify: Boolean = true): Msg {
        // হুবহু Admin PIN কথোপকথনে এলে সংরক্ষণ করা হয় না (প্রোভাইডারকেও পাঠানো হয় না)
        val safe = if (role == "user" && AdminPin.containsPin(text)) "[PIN সংরক্ষণ করা হয়নি]" else text
        val m = Msg(role, safe, image, uri, System.currentTimeMillis())
        synchronized(this) {
            val l = load(c)
            l.add(m)
            while (l.size > MAX) l.removeAt(0)
            save(c)
        }
        if (notify) main.post { listener?.onMessage(m) }
        return m
    }

    @Synchronized fun clear(c: Context) {
        load(c).clear()
        save(c)
        try { File(c.filesDir, "images").deleteRecursively() } catch (_: Exception) { }
    }

    /** মডেলকে দেওয়ার জন্য সাম্প্রতিক কথা (শুধু user/model) */
    fun recent(c: Context, n: Int): List<Msg> = all(c).filter { it.role == "user" || it.role == "model" }.takeLast(n)
}
