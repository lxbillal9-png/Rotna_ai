package com.ratna.app

import android.content.ContentValues
import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * স্থায়ী স্মার্ট স্মৃতি (SQLite)। অ্যাপ বন্ধ বা ফোন রিস্টার্টের পরেও থাকে।
 * - ডুপ্লিকেট/প্রায়-ডুপ্লিকেট আটকায়, পাসওয়ার্ড/OTP/লম্বা নম্বর জাতীয় সংবেদনশীল লেখা সেভ করে না।
 * - "সুরক্ষিত" (Protected) স্মৃতি AI নিজে মুছতে/বদলাতে পারে না; মালিককে ফোনের স্ক্রিন-লক দিয়ে আনলক করতে হয়।
 * - প্রতিটি বদল/মোছার আগে অ্যাপের ভেতরে ব্যাকআপ-ফাইল রাখে (শেষ ১০টি)।
 */
object MemoryStore {
    class Mem(
        val id: Long, val text: String, val category: String, val importance: Int,
        val isProtected: Boolean, val source: String, val context: String, val created: Long, val updated: Long
    )

    enum class Actor { OWNER, AI }
    enum class R { ADDED, UPDATED, DUPLICATE, PROTECTED_SKIP, REJECTED }

    private const val MAX_ITEMS = 2000
    private const val UNLOCK_MS = 3 * 60_000L
    @Volatile private var unlockedUntil = 0L

    // ---------------- মালিকের আনলক ----------------
    fun unlock() { unlockedUntil = SystemClock.elapsedRealtime() + UNLOCK_MS }
    fun lock() { unlockedUntil = 0L }
    fun isUnlocked(): Boolean = SystemClock.elapsedRealtime() < unlockedUntil
    fun unlockLeftSec(): Long = maxOf(0L, (unlockedUntil - SystemClock.elapsedRealtime()) / 1000)

    /** এই স্মৃতিতে আসলেই লক কার্যকর কিনা */
    private fun locked(c: Context, m: Mem) = m.isProtected && AgentPrefs.lockEnabled(c)

    /** actor এই স্মৃতি বদলাতে/মুছতে পারবে কিনা */
    fun canChange(c: Context, m: Mem, actor: Actor): Boolean {
        if (!locked(c, m)) return true
        return actor == Actor.OWNER && isUnlocked()
    }

    // ---------------- সাহায্যকারী ----------------
    private fun fixDigits(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) sb.append(if (ch in '০'..'৯') ('0' + (ch - '০')) else ch)
        return sb.toString()
    }

    fun norm(s: String): String =
        fixDigits(s).lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), "")

    private val SENSITIVE_WORDS = Regex(
        "(otp|ওটিপি|password|পাসওয়ার্ড|পাসওর্ড|passcode|cvv|এটিএম|atm\\s*pin|card\\s*number|কার্ড\\s*নম্বর|কার্ড\\s*নাম্বার|passport|পাসপোর্ট|এনআইডি|পিন\\s*(নম্বর|নাম্বার|কোড))",
        RegexOption.IGNORE_CASE
    )
    private val LONG_NUMBER = Regex("\\d[\\d\\s-]{7,}\\d")

    fun isSensitive(text: String): Boolean {
        val t = fixDigits(text)
        if (SENSITIVE_WORDS.containsMatchIn(t)) return true
        if (LONG_NUMBER.containsMatchIn(t)) return true
        return try { AdminPin.containsPin(text) } catch (_: Throwable) { false }
    }

    private fun fmtDate(ts: Long) = SimpleDateFormat("d MMM yyyy, hh:mm a", Locale("bn", "BD")).format(Date(ts))

    private fun readAll(c: Context): List<Mem> {
        val out = ArrayList<Mem>()
        AgentDb.db(c).query("memories", null, null, null, null, null, "protected DESC, importance DESC, updated DESC").use { cur ->
            val iId = cur.getColumnIndexOrThrow("id"); val iT = cur.getColumnIndexOrThrow("text")
            val iCat = cur.getColumnIndexOrThrow("category"); val iImp = cur.getColumnIndexOrThrow("importance")
            val iP = cur.getColumnIndexOrThrow("protected"); val iS = cur.getColumnIndexOrThrow("source")
            val iCx = cur.getColumnIndexOrThrow("context"); val iCr = cur.getColumnIndexOrThrow("created")
            val iU = cur.getColumnIndexOrThrow("updated")
            while (cur.moveToNext()) {
                out.add(Mem(cur.getLong(iId), cur.getString(iT), cur.getString(iCat), cur.getInt(iImp), cur.getInt(iP) == 1,
                    cur.getString(iS), cur.getString(iCx), cur.getLong(iCr), cur.getLong(iU)))
            }
        }
        return out
    }

    // ---------------- পড়া ----------------
    @Synchronized fun all(c: Context): List<Mem> = try { readAll(c) } catch (_: Throwable) { emptyList() }
    fun count(c: Context): Int = all(c).size
    fun protectedCount(c: Context): Int = all(c).count { it.isProtected }
    fun texts(c: Context): List<String> = all(c).map { it.text }

    private fun tokens(s: String): Set<String> =
        fixDigits(s).lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.length >= 2 }.toSet()

    /** প্রশ্নের সাথে মিলিয়ে সবচেয়ে প্রাসঙ্গিক স্মৃতি */
    fun relevant(c: Context, query: String, limit: Int = 25): List<Mem> {
        val list = all(c)
        if (list.size <= limit) return list
        val q = tokens(query)
        val now = System.currentTimeMillis()
        val scored = list.map { m ->
            val overlap = if (q.isEmpty()) 0 else tokens(m.text).count { it in q }
            val ageDays = ((now - m.updated) / 86_400_000L).coerceAtMost(365L)
            val score = overlap * 5.0 + m.importance * 2.0 + (if (m.isProtected) 3.0 else 0.0) + (1.0 - ageDays / 365.0)
            m to score
        }
        return scored.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    /** সিস্টেম-প্রম্পটে বসানোর লেখা */
    fun promptText(c: Context, query: String, limit: Int = 25): String {
        val l = try { relevant(c, query, limit) } catch (_: Throwable) { emptyList() }
        if (l.isEmpty()) return "(এখনো কিছু জানা নেই)"
        return l.joinToString("\n") { "- ${it.text}" + (if (it.isProtected) " [সুরক্ষিত]" else "") }
    }

    // ---------------- লেখা ----------------
    @Synchronized
    fun add(c: Context, text: String, category: String = "fact", importance: Int = 2,
            source: String = "user", context: String = "", actor: Actor = Actor.AI): R {
        val t = text.trim().replace(Regex("\\s+"), " ").take(300)
        if (t.length < 3) return R.REJECTED
        if (isSensitive(t)) return R.REJECTED
        val n = norm(t)
        if (n.length < 3) return R.REJECTED
        return try {
            val db = AgentDb.db(c)
            val existing = readAll(c)
            if (existing.size >= MAX_ITEMS) return R.REJECTED
            val now = System.currentTimeMillis()
            val exact = existing.firstOrNull { norm(it.text) == n }
            if (exact != null) {
                val cv = ContentValues().apply { put("updated", now); if (importance > exact.importance) put("importance", importance.coerceIn(1, 3)) }
                db.update("memories", cv, "id=?", arrayOf(exact.id.toString()))
                return R.DUPLICATE
            }
            if (n.length >= 10) {
                for (m in existing) {
                    val mn = norm(m.text)
                    if (mn.length < 10) continue
                    if (mn.contains(n)) return R.DUPLICATE
                    if (n.contains(mn)) {
                        if (!canChange(c, m, actor)) return R.PROTECTED_SKIP
                        backup(c, "update")
                        val cv = ContentValues().apply {
                            put("text", t); put("norm", n); put("updated", now)
                            put("importance", maxOf(importance, m.importance).coerceIn(1, 3))
                        }
                        db.update("memories", cv, "id=?", arrayOf(m.id.toString()))
                        return R.UPDATED
                    }
                }
            }
            val prot = if (AgentPrefs.autoProtectNew(c) && AgentPrefs.lockEnabled(c)) 1 else 0
            val cv = ContentValues().apply {
                put("text", t); put("norm", n); put("category", category); put("importance", importance.coerceIn(1, 3))
                put("protected", prot); put("source", source)
                put("context", (if (context.isBlank()) fmtDate(now) else fmtDate(now) + " • " + context).take(200))
                put("created", now); put("updated", now)
            }
            val id = db.insertWithOnConflict("memories", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE)
            if (id == -1L) R.DUPLICATE else R.ADDED
        } catch (_: Throwable) { R.REJECTED }
    }

    @Synchronized
    fun edit(c: Context, id: Long, newText: String, actor: Actor): Boolean {
        val t = newText.trim().replace(Regex("\\s+"), " ").take(300)
        if (t.length < 3 || isSensitive(t)) return false
        val m = all(c).firstOrNull { it.id == id } ?: return false
        if (!canChange(c, m, actor)) return false
        return try {
            backup(c, "edit")
            val cv = ContentValues().apply { put("text", t); put("norm", norm(t)); put("updated", System.currentTimeMillis()) }
            AgentDb.db(c).update("memories", cv, "id=?", arrayOf(id.toString())) > 0
        } catch (_: Throwable) { false }
    }

    @Synchronized
    fun remove(c: Context, id: Long, actor: Actor): Boolean {
        val m = all(c).firstOrNull { it.id == id } ?: return false
        if (!canChange(c, m, actor)) return false
        return try {
            backup(c, "delete")
            AgentDb.db(c).delete("memories", "id=?", arrayOf(id.toString())) > 0
        } catch (_: Throwable) { false }
    }

    /** টেক্সটের অংশ দিয়ে মোছা (AI-র forget টুল)। সুরক্ষিত স্মৃতি কখনো মোছে না। প্রথম = মোছা হয়েছে, দ্বিতীয় = সুরক্ষিত বলে বাদ */
    @Synchronized
    fun removeLike(c: Context, part: String, actor: Actor): Pair<Int, Int> {
        val p = part.trim()
        if (p.isEmpty()) return 0 to 0
        var del = 0; var skipped = 0
        val hits = all(c).filter { it.text.contains(p, ignoreCase = true) }
        if (hits.isEmpty()) return 0 to 0
        try { backup(c, "forget") } catch (_: Throwable) { }
        for (m in hits) {
            if (!canChange(c, m, actor)) { skipped++; continue }
            if (AgentDb.db(c).delete("memories", "id=?", arrayOf(m.id.toString())) > 0) del++
        }
        return del to skipped
    }

    /** সুরক্ষিত বাদে বাকি সব মোছে */
    @Synchronized
    fun clearUnprotected(c: Context): Int {
        return try {
            backup(c, "clear")
            val lockOn = AgentPrefs.lockEnabled(c)
            if (lockOn) AgentDb.db(c).delete("memories", "protected=0", null)
            else AgentDb.db(c).delete("memories", null, null)
        } catch (_: Throwable) { 0 }
    }

    /** সুরক্ষা চালু করা যেকোনো সময় নিরাপদ; বন্ধ করতে মালিকের আনলক লাগে */
    @Synchronized
    fun setProtected(c: Context, id: Long, on: Boolean, actor: Actor): Boolean {
        if (actor != Actor.OWNER) return false
        val m = all(c).firstOrNull { it.id == id } ?: return false
        if (!on && locked(c, m) && !isUnlocked()) return false
        return try {
            val cv = ContentValues().apply { put("protected", if (on) 1 else 0); put("updated", System.currentTimeMillis()) }
            AgentDb.db(c).update("memories", cv, "id=?", arrayOf(id.toString())) > 0
        } catch (_: Throwable) { false }
    }

    @Synchronized
    fun protectAll(c: Context): Int = try {
        val cv = ContentValues().apply { put("protected", 1) }
        AgentDb.db(c).update("memories", cv, "protected=0", null)
    } catch (_: Throwable) { 0 }

    // ---------------- ব্যাকআপ ও পুনরুদ্ধার ----------------
    private fun backupDir(c: Context) = File(c.filesDir, "agent_backup").apply { mkdirs() }

    fun exportJson(c: Context): JSONObject {
        val a = JSONArray()
        for (m in all(c)) {
            a.put(JSONObject().put("text", m.text).put("category", m.category).put("importance", m.importance)
                .put("protected", m.isProtected).put("source", m.source).put("context", m.context)
                .put("created", m.created).put("updated", m.updated))
        }
        return JSONObject().put("v", 1).put("type", "ratna-memory").put("exported", System.currentTimeMillis()).put("items", a)
    }

    @Synchronized
    fun backup(c: Context, reason: String): Boolean {
        return try {
            if (count(c) == 0) return true
            val dir = backupDir(c)
            val f = File(dir, "memory_${System.currentTimeMillis()}_$reason.json")
            f.writeText(exportJson(c).toString())
            val files = dir.listFiles { x -> x.name.startsWith("memory_") }?.sortedBy { it.name } ?: emptyList()
            if (files.size > 10) files.take(files.size - 10).forEach { it.delete() }
            true
        } catch (_: Throwable) { false }
    }

    fun backupFiles(c: Context): List<File> =
        (backupDir(c).listFiles { x -> x.name.startsWith("memory_") }?.sortedBy { it.name } ?: emptyList())

    /** JSON থেকে মার্জ — শুধু যা নেই তা যোগ হয়; কিছু মোছা বা বদলানো হয় না। কতটি যোগ হলো ফেরত দেয় */
    @Synchronized
    fun importJson(c: Context, o: JSONObject): Int {
        val a = o.optJSONArray("items") ?: return 0
        val have = all(c).map { norm(it.text) }.toHashSet()
        var added = 0
        val db = AgentDb.db(c)
        for (i in 0 until a.length()) {
            val x = a.optJSONObject(i) ?: continue
            val t = x.optString("text").trim()
            val n = norm(t)
            if (t.length < 3 || n.length < 3 || n in have) continue
            val now = System.currentTimeMillis()
            val cv = ContentValues().apply {
                put("text", t.take(300)); put("norm", n); put("category", x.optString("category", "fact"))
                put("importance", x.optInt("importance", 2).coerceIn(1, 3)); put("protected", if (x.optBoolean("protected")) 1 else 0)
                put("source", "restore"); put("context", x.optString("context")); put("created", x.optLong("created", now)); put("updated", x.optLong("updated", now))
            }
            if (db.insertWithOnConflict("memories", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE) != -1L) { added++; have.add(n) }
        }
        return added
    }

    fun restoreLatest(c: Context): Int {
        val f = backupFiles(c).lastOrNull() ?: return -1
        return try { importJson(c, JSONObject(f.readText())) } catch (_: Throwable) { -1 }
    }

    // ---------------- পুরোনো স্মৃতি স্থানান্তর ----------------
    fun migrateLegacy(c: Context) {
        val sp = Prefs.sp2(c)
        if (sp.getBoolean("ag_mem_migrated", false)) return
        try {
            val s = sp.getString("memory", "[]") ?: "[]"
            val a = JSONArray(s)
            for (i in 0 until a.length()) add(c, a.getString(i), source = "legacy", context = "আগের সংস্করণ থেকে", actor = Actor.OWNER)
            sp.edit().putBoolean("ag_mem_migrated", true).apply()
        } catch (_: Throwable) { }
    }

    // ---------------- স্বয়ংক্রিয় শনাক্তকরণ (স্থানীয় নিয়ম) ----------------
    private class Hit(val text: String, val cat: String, val imp: Int)

    private val EXPLICIT = Regex(
        "^\\s*(?:(?:এটা|এইটা|এই\\s*কথাটা)\\s*)?(?:মনে\\s*রাখো|মনে\\s*রেখো|মনে\\s*রাখবে|remember(?:\\s+that)?)\\s*[,:।\\-]?\\s*(.+)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val NAME = Regex("(আমার\\s+নাম|my\\s+name\\s+is|call\\s+me)\\s+\\S", RegexOption.IGNORE_CASE)
    private val PREF = Regex(
        "(পছন্দ\\s*করি|ভালোবাসি|ভালো\\s*লাগে|ভালো\\s*লাগে\\s*না|পছন্দ\\s*না|ঘৃণা\\s*করি|i\\s+(like|love|hate|prefer|enjoy|dislike)\\s|my\\s+favou?rite)",
        RegexOption.IGNORE_CASE
    )
    private val INSTR = Regex("(সবসময়|সব\\s*সময়|এখন\\s*থেকে|কখনো|কখনও|from\\s+now\\s+on|always|never)", RegexOption.IGNORE_CASE)
    private val ADDRESSED = Regex("(তুমি|তোমাকে|তোমার|রত্না|\\byou\\b|\\byour\\b)", RegexOption.IGNORE_CASE)
    private val PERSONAL = Regex(
        "(আমার\\s+(বাসা|বাড়ি|ঠিকানা|জন্ম|জন্মদিন|বয়স|চাকরি|পেশা|স্ত্রী|বউ|স্বামী|ছেলে|মেয়ে|বাবা|মা|ভাই|বোন|বন্ধু|কুকুর|বিড়াল)|আমি\\s+.{0,40}(থাকি|কাজ\\s*করি|পড়ি|চাকরি\\s*করি|ব্যবসা\\s*করি)|\\bi\\s+(live|work|study)\\b|my\\s+(wife|husband|son|daughter|mother|father|brother|sister|birthday|job)\\b)",
        RegexOption.IGNORE_CASE
    )
    private val Q_WORDS = setOf("কি", "কী", "কেন", "কিভাবে", "কীভাবে", "কোথায়", "কখন", "কত", "কে", "কার", "কোনটা", "কোনটি")

    private fun isQuestion(s: String): Boolean {
        if (s.contains('?') || s.contains('？')) return true
        val last = s.trim().trimEnd('।', '.', '!').split(Regex("\\s+")).lastOrNull().orEmpty()
        return last in Q_WORDS
    }

    private fun extract(text: String): List<Hit> {
        val hits = ArrayList<Hit>()
        val ex = EXPLICIT.find(text.trim())
        if (ex != null) {
            val f = ex.groupValues[1].trim()
            if (f.length >= 4) hits.add(Hit(f.take(250), "instruction", 3))
            return hits
        }
        for (raw in text.split(Regex("[।.!?\\n]+"))) {
            val s = raw.trim()
            if (s.length < 8 || s.length > 200) continue
            if (isQuestion(s)) continue
            when {
                NAME.containsMatchIn(s) -> hits.add(Hit(s, "personal", 3))
                INSTR.containsMatchIn(s) && ADDRESSED.containsMatchIn(s) -> hits.add(Hit(s, "instruction", 3))
                PERSONAL.containsMatchIn(s) -> hits.add(Hit(s, "personal", 2))
                PREF.containsMatchIn(s) -> hits.add(Hit(s, "preference", 2))
            }
            if (hits.size >= 3) break
        }
        return hits
    }

    /** ব্যবহারকারীর প্রতিটি বার্তা থেকে (পেছনের থ্রেডে) দরকারি তথ্য ধরা */
    fun autoFromUserText(c: Context, text: String, live: Boolean) {
        if (!AgentPrefs.on(c, AgentPrefs.autoMemory(c))) return
        if (AdminSession.restricted(c)) return
        AgentDb.io.execute {
            try {
                val where = if (live) "লাইভ ভয়েস" else "চ্যাট"
                for (h in extract(text)) {
                    val r = add(c, h.text, h.cat, h.imp, if (live) "auto-live" else "auto-chat", where, Actor.AI)
                    if (r == R.ADDED) AgentLog.add(c, "memory", "নতুন স্মৃতি সেভ (স্বয়ংক্রিয়)", h.cat, "OK")
                }
            } catch (_: Throwable) { }
        }
    }

    // টেক্সট-চ্যাটে প্রতি ৬টি ব্যবহারকারী-বার্তায় একবার Gemini-র বাছাই
    private val recentChatUser = ArrayList<String>()
    private var chatUserCount = 0

    @Synchronized
    fun noteChatUserMessage(c: Context, text: String) {
        recentChatUser.add(text)
        while (recentChatUser.size > 12) recentChatUser.removeAt(0)
        chatUserCount++
        if (chatUserCount % 6 == 0) aiExtractAsync(c, recentChatUser.toList(), false)
    }

    // ---------------- Gemini দিয়ে বাছাই (API ব্যবহার করে) ----------------
    fun aiExtractAsync(c: Context, userTexts: List<String>, live: Boolean) {
        val app = c.applicationContext
        if (!AgentPrefs.on(app, AgentPrefs.autoMemory(app)) || !AgentPrefs.aiExtract(app)) return
        if (Prefs.apiKey(app).isBlank() || Prefs.offlineMode(app)) return
        if (AdminSession.restricted(app)) return
        val safe = userTexts.map { it.trim() }.filter { it.length >= 6 && !isSensitive(it) }.takeLast(12)
        if (safe.size < 2) return
        Thread {
            try {
                val prompt = "নিচে একজন ব্যবহারকারীর কিছু বার্তা। শুধু স্থায়ী ও দরকারি তথ্য (নাম, পরিবার, পছন্দ-অপছন্দ, রুটিন, কাজ, ঠিকানার ধরন, স্থায়ী নির্দেশ) বাছো। " +
                    "ছোটখাটো আলাপ, প্রশ্ন, সাময়িক কথা, পাসওয়ার্ড/OTP/পিন/নম্বর বাদ দাও। সর্বোচ্চ ৫টি। " +
                    "শুধু JSON অ্যারে দাও, যেমন [{\"text\":\"ব্যবহারকারীর নাম বিল্লাল\",\"category\":\"personal\",\"importance\":3}]। " +
                    "category: personal, preference, instruction, fact। importance: ১-৩। কিছু না থাকলে []।\n\nবার্তা:\n" +
                    safe.joinToString("\n") { "- $it" }
                val out = ChatEngine.generate(app, prompt, json = true)
                val clean = out.replace("```json", "").replace("```", "").trim()
                val arr: JSONArray = if (clean.startsWith("[")) JSONArray(clean) else JSONObject(clean).optJSONArray("items") ?: JSONArray()
                val where = if (live) "লাইভ ভয়েস (AI বাছাই)" else "চ্যাট (AI বাছাই)"
                for (i in 0 until minOf(5, arr.length())) {
                    val o = arr.optJSONObject(i) ?: continue
                    val r = add(app, o.optString("text"), o.optString("category", "fact").ifBlank { "fact" }, o.optInt("importance", 2), "auto-ai", where, Actor.AI)
                    if (r == R.ADDED) AgentLog.add(app, "memory", "নতুন স্মৃতি সেভ (AI বাছাই)", o.optString("category"), "OK")
                }
            } catch (_: Throwable) { /* নেট/কোটা সমস্যা — চুপচাপ বাদ; স্থানীয় নিয়ম আগেই কাজ করেছে */ }
        }.apply { name = "Ratna-MemAI"; isDaemon = true; start() }
    }
}
