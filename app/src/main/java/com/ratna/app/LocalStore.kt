package com.ratna.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** অফলাইন নোট ও টাস্ক (শুধু ফোনে, ফাইলে)। ইন্টারনেট বা এআই লাগে না। */
object LocalStore {
    class Item(val id: Long, val text: String, val done: Boolean, val ts: Long)

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("ratna_local_store", Context.MODE_PRIVATE)

    @Synchronized private fun load(c: Context, kind: String): MutableList<Item> {
        val out = ArrayList<Item>()
        try {
            val a = JSONArray(sp(c).getString(kind, "[]") ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Item(o.optLong("id"), o.optString("t"), o.optBoolean("d"), o.optLong("ts")))
            }
        } catch (_: Exception) { }
        return out
    }

    @Synchronized private fun save(c: Context, kind: String, l: List<Item>) {
        val a = JSONArray()
        l.takeLast(200).forEach { a.put(JSONObject().put("id", it.id).put("t", it.text).put("d", it.done).put("ts", it.ts)) }
        sp(c).edit().putString(kind, a.toString()).apply()
    }

    private fun fmt(ts: Long) = SimpleDateFormat("d MMM, hh:mm a", Locale("bn", "BD")).format(Date(ts))

    fun add(c: Context, kind: String, text: String): String {
        val t = text.trim()
        if (t.isEmpty()) return "লেখা খালি"
        val l = load(c, kind)
        val now = System.currentTimeMillis()
        l.add(Item(now, t.take(500), false, now))
        save(c, kind, l)
        return if (kind == "notes") "নোট সেভ হয়েছে।" else "টাস্ক যোগ হয়েছে।"
    }

    fun list(c: Context, kind: String, onlyOpen: Boolean = false): String {
        val l = load(c, kind).filter { !onlyOpen || !it.done }
        if (l.isEmpty()) return if (kind == "notes") "কোনো নোট নেই।" else "কোনো টাস্ক নেই।"
        return l.takeLast(30).mapIndexed { i, it -> "${i + 1}. ${if (it.done) "✓ " else ""}${it.text} (${fmt(it.ts)})" }.joinToString("\n")
    }

    /** নম্বর (list-এর ক্রম, ১ থেকে) বা লেখার অংশ দিয়ে খোঁজা */
    private fun find(l: List<Item>, ref: String): Item? {
        val n = ref.trim().toIntOrNull()
        val shown = l.takeLast(30)
        if (n != null && n in 1..shown.size) return shown[n - 1]
        return if (ref.isBlank()) null else l.lastOrNull { it.text.contains(ref.trim(), ignoreCase = true) }
    }

    fun done(c: Context, ref: String): String {
        val l = load(c, "tasks")
        val it = find(l, ref) ?: return "এমন টাস্ক পাইনি।"
        save(c, "tasks", l.map { x -> if (x.id == it.id) Item(x.id, x.text, true, x.ts) else x })
        return "টাস্ক সম্পন্ন চিহ্নিত: ${it.text}"
    }

    fun remove(c: Context, kind: String, ref: String): String {
        val l = load(c, kind)
        val it = find(l, ref) ?: return "এমন কিছু পাইনি।"
        save(c, kind, l.filter { x -> x.id != it.id })
        return "মুছে ফেলা হয়েছে: ${it.text}"
    }

    fun count(c: Context, kind: String) = load(c, kind).size
    fun openTasks(c: Context) = load(c, "tasks").count { !it.done }
}
