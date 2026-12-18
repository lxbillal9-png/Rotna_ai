package com.ratna.app

import android.content.ContentValues
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * স্থায়ী চ্যাট-ইতিহাস (SQLite)। ChatStore = বর্তমান স্ক্রিনের কাজের-কথোপকথন; ChatArchive = চিরস্থায়ী সংগ্রহ।
 * লাইভ ভয়েসের কথা এখানে যায় না (যদি না ব্যবহারকারী "লাইভ ট্রান্সক্রিপ্ট সেভ" চালু করেন)।
 * কোনো কিছু নিজে থেকে মোছা হয় না — মুছতে ব্যবহারকারীকে নিজে করতে হয়।
 */
object ChatArchive {
    class Session(val id: Long, val title: String, val kind: String, val started: Long, val updated: Long, val count: Int)

    private const val GAP_MS = 3 * 60 * 60_000L // ৩ ঘণ্টা চুপ থাকলে নতুন কথোপকথন

    private fun sp(c: Context) = Prefs.sp2(c)

    private fun newSession(c: Context, kind: String, ts: Long): Long {
        val cv = ContentValues().apply { put("title", ""); put("kind", kind); put("started", ts); put("updated", ts); put("msg_count", 0) }
        val id = AgentDb.db(c).insert("chat_sessions", null, cv)
        sp(c).edit().putLong("ar_sid", id).putString("ar_kind", kind).apply()
        return id
    }

    @Synchronized
    private fun currentSession(c: Context, kind: String, ts: Long): Long {
        val sid = sp(c).getLong("ar_sid", 0L)
        val k = sp(c).getString("ar_kind", "chat") ?: "chat"
        val last = sp(c).getLong("ar_last", 0L)
        val ok = sid > 0 && k == kind && ts - last <= GAP_MS && exists(c, sid)
        val id = if (ok) sid else newSession(c, kind, ts)
        sp(c).edit().putLong("ar_last", ts).apply()
        return id
    }

    private fun exists(c: Context, sid: Long): Boolean =
        AgentDb.db(c).rawQuery("SELECT 1 FROM chat_sessions WHERE id=?", arrayOf(sid.toString())).use { it.moveToFirst() }

    /** ChatStore.add থেকে ডাকা হয় (পেছনের থ্রেডে) */
    fun append(c: Context, m: ChatStore.Msg) {
        if (m.text.isBlank() && m.image == null) return
        if (m.live && !AgentPrefs.saveLive(c)) return
        try {
            val kind = if (m.live) "live" else "chat"
            val sid = currentSession(c, kind, m.ts)
            val db = AgentDb.db(c)
            val cv = ContentValues().apply {
                put("session_id", sid); put("role", m.role); put("text", m.text)
                if (m.image != null) put("image", m.image); if (m.uri != null) put("uri", m.uri); put("ts", m.ts)
            }
            db.insert("chat_messages", null, cv)
            db.execSQL("UPDATE chat_sessions SET updated=?, msg_count=msg_count+1 WHERE id=?", arrayOf<Any>(m.ts, sid))
            if (m.role == "user" && m.text.isNotBlank()) {
                db.execSQL("UPDATE chat_sessions SET title=? WHERE id=? AND title=''", arrayOf<Any>(m.text.replace("\n", " ").take(48), sid))
            }
        } catch (_: Throwable) { }
    }

    fun sessions(c: Context, limit: Int = 300): List<Session> {
        val out = ArrayList<Session>()
        try {
            AgentDb.db(c).query("chat_sessions", null, "msg_count>0", null, null, null, "updated DESC", limit.toString()).use { cur ->
                while (cur.moveToNext()) out.add(Session(cur.getLong(cur.getColumnIndexOrThrow("id")), cur.getString(cur.getColumnIndexOrThrow("title")),
                    cur.getString(cur.getColumnIndexOrThrow("kind")), cur.getLong(cur.getColumnIndexOrThrow("started")),
                    cur.getLong(cur.getColumnIndexOrThrow("updated")), cur.getInt(cur.getColumnIndexOrThrow("msg_count"))))
            }
        } catch (_: Throwable) { }
        return out
    }

    fun sessionCount(c: Context): Int = sessions(c, 100000).size

    fun messages(c: Context, sid: Long, limit: Int = 1500): List<ChatStore.Msg> {
        val out = ArrayList<ChatStore.Msg>()
        try {
            AgentDb.db(c).query("chat_messages", null, "session_id=?", arrayOf(sid.toString()), null, null, "ts ASC, id ASC", limit.toString()).use { cur ->
                while (cur.moveToNext()) out.add(ChatStore.Msg(cur.getString(cur.getColumnIndexOrThrow("role")), cur.getString(cur.getColumnIndexOrThrow("text")),
                    cur.getString(cur.getColumnIndexOrThrow("image")), cur.getString(cur.getColumnIndexOrThrow("uri")), cur.getLong(cur.getColumnIndexOrThrow("ts"))))
            }
        } catch (_: Throwable) { }
        return out
    }

    fun delete(c: Context, sid: Long) {
        try {
            val db = AgentDb.db(c)
            db.delete("chat_messages", "session_id=?", arrayOf(sid.toString()))
            db.delete("chat_sessions", "id=?", arrayOf(sid.toString()))
            if (sp(c).getLong("ar_sid", 0L) == sid) sp(c).edit().putLong("ar_sid", 0L).apply()
        } catch (_: Throwable) { }
    }

    fun deleteAll(c: Context) {
        try {
            val db = AgentDb.db(c)
            db.delete("chat_messages", null, null)
            db.delete("chat_sessions", null, null)
            sp(c).edit().putLong("ar_sid", 0L).apply()
        } catch (_: Throwable) { }
    }

    /** পরের বার্তা নতুন কথোপকথনে যাবে */
    fun startNew(c: Context) { sp(c).edit().putLong("ar_sid", 0L).apply() }

    /** পুরোনো কথোপকথন খুলে সেখান থেকেই চালিয়ে যাওয়া: স্ক্রিনের কাজের-কথোপকথনে সেই বার্তাগুলো বসে */
    fun continueSession(c: Context, sid: Long): Boolean {
        val msgs = messages(c, sid)
        if (msgs.isEmpty()) return false
        ChatStore.replaceWorking(c, msgs)
        sp(c).edit().putLong("ar_sid", sid).putString("ar_kind", "chat").putLong("ar_last", System.currentTimeMillis()).apply()
        return true
    }

    /** আপগ্রেডের আগে ChatStore-এ থাকা বার্তাগুলো একবার আর্কাইভে তোলা — কিছু হারায় না */
    fun migrateLegacy(c: Context) {
        val s = sp(c)
        if (s.getBoolean("ar_migrated", false)) return
        try {
            val old = ChatStore.all(c).filter { !it.live && (it.text.isNotBlank() || it.image != null) }
            if (old.isNotEmpty()) {
                val db = AgentDb.db(c)
                val first = old.first().ts
                val cv = ContentValues().apply { put("title", "আগের কথোপকথন (আপগ্রেডের আগে)"); put("kind", "chat"); put("started", first); put("updated", old.last().ts); put("msg_count", old.size) }
                val sid = db.insert("chat_sessions", null, cv)
                db.beginTransaction()
                try {
                    for (m in old) {
                        val x = ContentValues().apply {
                            put("session_id", sid); put("role", m.role); put("text", m.text)
                            if (m.image != null) put("image", m.image); if (m.uri != null) put("uri", m.uri); put("ts", m.ts)
                        }
                        db.insert("chat_messages", null, x)
                    }
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
            }
            s.edit().putBoolean("ar_migrated", true).apply()
        } catch (_: Throwable) { }
    }

    // ---------------- ব্যাকআপ / পুনরুদ্ধার (ফাইলে) ----------------
    fun exportJson(c: Context): JSONObject {
        val arr = JSONArray()
        for (s in sessions(c, 100000)) {
            val ms = JSONArray()
            for (m in messages(c, s.id, 100000)) {
                ms.put(JSONObject().put("r", m.role).put("t", m.text).put("ts", m.ts).apply { if (m.image != null) put("i", m.image); if (m.uri != null) put("u", m.uri) })
            }
            arr.put(JSONObject().put("title", s.title).put("kind", s.kind).put("started", s.started).put("updated", s.updated).put("messages", ms))
        }
        return JSONObject().put("sessions", arr)
    }

    /** মার্জ: একই শুরুর সময়ের কথোপকথন থাকলে বাদ। কতটি কথোপকথন যোগ হলো ফেরত দেয় */
    fun importJson(c: Context, o: JSONObject): Int {
        val arr = o.optJSONArray("sessions") ?: return 0
        val have = sessions(c, 100000).map { it.started }.toHashSet()
        var added = 0
        val db = AgentDb.db(c)
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val started = s.optLong("started")
            val ms = s.optJSONArray("messages") ?: continue
            if (started in have || ms.length() == 0) continue
            db.beginTransaction()
            try {
                val cv = ContentValues().apply { put("title", s.optString("title")); put("kind", s.optString("kind", "chat")); put("started", started); put("updated", s.optLong("updated", started)); put("msg_count", ms.length()) }
                val sid = db.insert("chat_sessions", null, cv)
                for (j in 0 until ms.length()) {
                    val m = ms.optJSONObject(j) ?: continue
                    val x = ContentValues().apply {
                        put("session_id", sid); put("role", m.optString("r")); put("text", m.optString("t")); put("ts", m.optLong("ts"))
                        val im = m.optString("i"); if (im.isNotEmpty()) put("image", im)
                        val u = m.optString("u"); if (u.isNotEmpty()) put("uri", u)
                    }
                    db.insert("chat_messages", null, x)
                }
                db.setTransactionSuccessful(); added++; have.add(started)
            } finally { db.endTransaction() }
        }
        return added
    }
}
