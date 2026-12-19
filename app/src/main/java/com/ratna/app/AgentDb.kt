package com.ratna.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.concurrent.Executors

/**
 * AI Agent-এর স্থায়ী ডাটাবেস (Android-এর নিজস্ব SQLite; নতুন লাইব্রেরি/কম্পাইলার-প্লাগইন লাগে না)।
 * স্মৃতি, চ্যাট-ইতিহাস, রিমাইন্ডার, এজেন্ট-টাস্ক ও অ্যাক্টিভিটি-লগ এখানে।
 * নতুন ভার্সনে টেবিল বদলাতে চাইলে onUpgrade-এ ধাপে ধাপে মাইগ্রেশন যোগ করতে হবে — পুরোনো ডেটা কখনো DROP করা হয় না।
 */
class AgentDb private constructor(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "ratna_agent.db", null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS memories(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            text TEXT NOT NULL,
            norm TEXT NOT NULL UNIQUE,
            category TEXT NOT NULL DEFAULT 'fact',
            importance INTEGER NOT NULL DEFAULT 2,
            protected INTEGER NOT NULL DEFAULT 0,
            source TEXT NOT NULL DEFAULT 'user',
            context TEXT NOT NULL DEFAULT '',
            created INTEGER NOT NULL,
            updated INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS chat_sessions(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title TEXT NOT NULL DEFAULT '',
            kind TEXT NOT NULL DEFAULT 'chat',
            started INTEGER NOT NULL,
            updated INTEGER NOT NULL,
            msg_count INTEGER NOT NULL DEFAULT 0)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS chat_messages(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            session_id INTEGER NOT NULL,
            role TEXT NOT NULL,
            text TEXT NOT NULL DEFAULT '',
            image TEXT,
            uri TEXT,
            ts INTEGER NOT NULL)""")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_msg_session ON chat_messages(session_id, ts)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS reminders(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title TEXT NOT NULL,
            body TEXT NOT NULL DEFAULT '',
            trigger_at INTEGER NOT NULL,
            repeat TEXT NOT NULL DEFAULT 'NONE',
            interval_min INTEGER NOT NULL DEFAULT 0,
            status TEXT NOT NULL DEFAULT 'ACTIVE',
            action_prompt TEXT NOT NULL DEFAULT '',
            created INTEGER NOT NULL,
            last_fired INTEGER NOT NULL DEFAULT 0)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS agent_tasks(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            goal TEXT NOT NULL,
            steps TEXT NOT NULL DEFAULT '[]',
            current_step INTEGER NOT NULL DEFAULT 0,
            status TEXT NOT NULL DEFAULT 'RUNNING',
            note TEXT NOT NULL DEFAULT '',
            created INTEGER NOT NULL,
            updated INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS agent_log(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            ts INTEGER NOT NULL,
            kind TEXT NOT NULL,
            title TEXT NOT NULL,
            detail TEXT NOT NULL DEFAULT '',
            status TEXT NOT NULL DEFAULT 'OK')""")
        // V43: শিডিউল্ড এআই ভয়েস কল (চ্যাট মুছলেও এগুলো মোছে না — আলাদা টেবিল)
        db.execSQL("""CREATE TABLE IF NOT EXISTS ai_calls(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title TEXT NOT NULL DEFAULT '',
            trigger_at INTEGER NOT NULL,
            repeat TEXT NOT NULL DEFAULT 'NONE',
            enabled INTEGER NOT NULL DEFAULT 1,
            created INTEGER NOT NULL,
            last_fired INTEGER NOT NULL DEFAULT 0,
            last_result TEXT NOT NULL DEFAULT '')""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS ai_call_turns(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            call_id INTEGER NOT NULL,
            role TEXT NOT NULL,
            text TEXT NOT NULL,
            ts INTEGER NOT NULL)""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // ভবিষ্যতের মাইগ্রেশন এখানে: if (oldVersion < 2) { db.execSQL("ALTER TABLE ... ADD COLUMN ...") }
        // বর্তমানে VERSION = 1, তাই কিছু করার নেই। ডেটা মোছা হয় না।
        onCreate(db) // IF NOT EXISTS — নতুন টেবিল যোগ হলে তৈরি হবে, পুরোনোগুলো অক্ষত
    }

    companion object {
        const val VERSION = 2
        @Volatile private var inst: AgentDb? = null
        fun get(c: Context): AgentDb = inst ?: synchronized(this) { inst ?: AgentDb(c).also { inst = it } }
        fun db(c: Context): SQLiteDatabase = get(c).writableDatabase

        /** ডাটাবেস লেখা মূল থ্রেড থেকে সরাতে — একটাই থ্রেড, তাই ক্রম ঠিক থাকে */
        val io = Executors.newSingleThreadExecutor { r -> Thread(r, "Ratna-AgentDb").apply { isDaemon = true } }
    }
}
