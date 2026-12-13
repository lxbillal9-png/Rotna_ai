package com.ratna.app

import android.content.ContentValues
import android.content.Context
import org.json.JSONArray

/**
 * এজেন্ট অ্যাক্টিভিটি-লগ ও এজেন্ট-টাস্ক (পরিকল্পনা/ধাপ/অবস্থা)।
 * গোপনীয়তা: মেসেজের বিষয়বস্তু, ফোন নম্বর, পাসওয়ার্ড ইত্যাদি লগে রাখা হয় না — শুধু কাজের ধরন ও ফল।
 */
object AgentLog {
    class Entry(val id: Long, val ts: Long, val kind: String, val title: String, val detail: String, val status: String)

    private const val MAX_ROWS = 300

    fun add(c: Context, kind: String, title: String, detail: String = "", status: String = "OK") {
        try {
            val db = AgentDb.db(c)
            val cv = ContentValues().apply {
                put("ts", System.currentTimeMillis()); put("kind", kind)
                put("title", title.take(120)); put("detail", detail.take(160)); put("status", status)
            }
            db.insert("agent_log", null, cv)
            db.execSQL("DELETE FROM agent_log WHERE id NOT IN (SELECT id FROM agent_log ORDER BY id DESC LIMIT $MAX_ROWS)")
        } catch (_: Throwable) { }
    }

    fun recent(c: Context, limit: Int = 100, kind: String? = null, status: String? = null): List<Entry> {
        val out = ArrayList<Entry>()
        try {
            val w = ArrayList<String>(); val a = ArrayList<String>()
            if (kind != null) { w.add("kind=?"); a.add(kind) }
            if (status != null) { w.add("status=?"); a.add(status) }
            AgentDb.db(c).query("agent_log", null, if (w.isEmpty()) null else w.joinToString(" AND "),
                if (a.isEmpty()) null else a.toTypedArray(), null, null, "id DESC", limit.toString()).use { cur ->
                while (cur.moveToNext()) out.add(Entry(cur.getLong(0), cur.getLong(1), cur.getString(2), cur.getString(3), cur.getString(4), cur.getString(5)))
            }
        } catch (_: Throwable) { }
        return out
    }

    fun clear(c: Context) { try { AgentDb.db(c).delete("agent_log", null, null) } catch (_: Throwable) { } }

    // ---------------- এজেন্ট-টাস্ক ----------------
    class Task(val id: Long, val goal: String, val steps: List<String>, val current: Int, val status: String, val note: String, val created: Long, val updated: Long)

    private fun readTasks(c: Context, where: String?, args: Array<String>?, limit: Int): List<Task> {
        val out = ArrayList<Task>()
        try {
            AgentDb.db(c).query("agent_tasks", null, where, args, null, null, "updated DESC", limit.toString()).use { cur ->
                while (cur.moveToNext()) {
                    val steps = ArrayList<String>()
                    try { val a = JSONArray(cur.getString(cur.getColumnIndexOrThrow("steps"))); for (i in 0 until a.length()) steps.add(a.getString(i)) } catch (_: Throwable) { }
                    out.add(Task(cur.getLong(cur.getColumnIndexOrThrow("id")), cur.getString(cur.getColumnIndexOrThrow("goal")), steps,
                        cur.getInt(cur.getColumnIndexOrThrow("current_step")), cur.getString(cur.getColumnIndexOrThrow("status")),
                        cur.getString(cur.getColumnIndexOrThrow("note")), cur.getLong(cur.getColumnIndexOrThrow("created")), cur.getLong(cur.getColumnIndexOrThrow("updated"))))
                }
            }
        } catch (_: Throwable) { }
        return out
    }

    fun tasks(c: Context, limit: Int = 50): List<Task> = readTasks(c, null, null, limit)
    fun unfinished(c: Context): List<Task> = readTasks(c, "status IN ('RUNNING','INTERRUPTED','PENDING')", null, 5)

    fun startTask(c: Context, goal: String, steps: List<String>): Long {
        return try {
            val now = System.currentTimeMillis()
            val cv = ContentValues().apply {
                put("goal", goal.take(160)); put("steps", JSONArray(steps.take(12).map { it.take(120) }).toString())
                put("current_step", 0); put("status", "RUNNING"); put("note", ""); put("created", now); put("updated", now)
            }
            val id = AgentDb.db(c).insert("agent_tasks", null, cv)
            add(c, "task", "কাজ শুরু: ${goal.take(60)}", "${steps.size} ধাপ", "PENDING")
            id
        } catch (_: Throwable) { -1L }
    }

    fun updateTask(c: Context, id: Long, step: Int, note: String): Boolean = try {
        val cv = ContentValues().apply { put("current_step", step.coerceAtLeast(0)); put("note", note.take(160)); put("status", "RUNNING"); put("updated", System.currentTimeMillis()) }
        AgentDb.db(c).update("agent_tasks", cv, "id=?", arrayOf(id.toString())) > 0
    } catch (_: Throwable) { false }

    /** status: DONE, FAILED, CANCELLED */
    fun finishTask(c: Context, id: Long, status: String, note: String): Boolean {
        val st = if (status in setOf("DONE", "FAILED", "CANCELLED")) status else "DONE"
        return try {
            val cv = ContentValues().apply { put("status", st); put("note", note.take(160)); put("updated", System.currentTimeMillis()) }
            val ok = AgentDb.db(c).update("agent_tasks", cv, "id=?", arrayOf(id.toString())) > 0
            if (ok) add(c, "task", "কাজ " + (if (st == "DONE") "সম্পন্ন" else if (st == "FAILED") "ব্যর্থ" else "বাতিল"), note, if (st == "DONE") "OK" else if (st == "FAILED") "FAILED" else "PENDING")
            ok
        } catch (_: Throwable) { false }
    }

    /** অ্যাপ নতুন করে চালু হলে আগের চলমান টাস্ক "ব্যাহত" চিহ্নিত — ব্যবহারকারী চাইলে আবার চালানো যায় */
    fun markInterrupted(c: Context) {
        try {
            val cv = ContentValues().apply { put("status", "INTERRUPTED"); put("updated", System.currentTimeMillis()) }
            AgentDb.db(c).update("agent_tasks", cv, "status='RUNNING'", null)
        } catch (_: Throwable) { }
    }

    fun clearTasks(c: Context) { try { AgentDb.db(c).delete("agent_tasks", "status NOT IN ('RUNNING','INTERRUPTED','PENDING')", null) } catch (_: Throwable) { } }

    /** সিস্টেম-প্রম্পটে বসানোর অসমাপ্ত-কাজের তালিকা */
    fun unfinishedPrompt(c: Context): String {
        val l = unfinished(c)
        if (l.isEmpty()) return ""
        return l.joinToString("\n") { t ->
            val stepTxt = if (t.steps.isNotEmpty() && t.current in t.steps.indices) " (পরের ধাপ: ${t.steps[t.current]})" else ""
            "- #${t.id} ${t.goal}$stepTxt [${if (t.status == "INTERRUPTED") "ব্যাহত" else "চলমান"}]"
        }
    }
}
