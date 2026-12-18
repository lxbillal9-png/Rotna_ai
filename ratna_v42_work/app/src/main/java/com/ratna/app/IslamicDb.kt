package com.ratna.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/**
 * ইসলামিক জ্ঞান-ভান্ডারের স্থায়ী লোকাল ডাটাবেস (Android SQLite, নতুন dependency নেই)।
 * আলাদা ফাইল (ratna_islamic.db) — পুরোনো ratna_agent.db একদম ছোঁয়া হয় না, তাই migration-ঝুঁকি নেই।
 *
 * পাঠের উৎস (বিস্তারিত assets/islamic/SOURCES.txt ও REPORT_V40):
 *  - কুরআন আরবি (Uthmani) + বাংলা অনুবাদ (মুহিউদ্দীন খান): AlQuran Cloud থেকে যাচাই করে
 *    APK-তে bundle (114 সূরা, 6236 আয়াত, 30 জুয) — অফলাইনে চলে।
 *  - আরবাইন নববী (42) + ৪০ হাদিসে কুদসি (40, শুধু আরবি): bundle।
 *  - বাকি হাদিস সংকলন ও আরবি তাফসির: download pack (fawazahmed0/hadith-api, Unlicense;
 *    AlQuran Cloud tafsir edition) — ডাউনলোডের পর অফলাইনে চলে। ডাউনলোড না হলে
 *    "নেই" বলে স্পষ্ট দেখানো হয়, ভুয়া পাঠ বানানো হয় না।
 */
class IslamicDb private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx.applicationContext, "ratna_islamic.db", null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS ayahs(
            surah INTEGER NOT NULL, ayah INTEGER NOT NULL, global_no INTEGER NOT NULL,
            juz INTEGER NOT NULL, arabic TEXT NOT NULL, bengali TEXT NOT NULL,
            PRIMARY KEY(surah, ayah))"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ayah_juz ON ayahs(juz, global_no)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS hadith(
            collection TEXT NOT NULL, number REAL NOT NULL,
            book_no INTEGER NOT NULL DEFAULT 0, book_name TEXT NOT NULL DEFAULT '',
            arabic TEXT NOT NULL DEFAULT '', bengali TEXT NOT NULL DEFAULT '',
            grades TEXT NOT NULL DEFAULT '', label TEXT NOT NULL DEFAULT '',
            PRIMARY KEY(collection, number))"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS tafsir(
            edition TEXT NOT NULL, surah INTEGER NOT NULL, ayah INTEGER NOT NULL,
            text TEXT NOT NULL, PRIMARY KEY(edition, surah, ayah))"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS bookmarks(
            id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL,
            ref TEXT NOT NULL, title TEXT NOT NULL, ts INTEGER NOT NULL,
            UNIQUE(kind, ref))"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS recent(
            id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL,
            ref TEXT NOT NULL, title TEXT NOT NULL, ts INTEGER NOT NULL,
            UNIQUE(kind, ref))"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS packs(
            pack TEXT PRIMARY KEY, status TEXT NOT NULL, count INTEGER NOT NULL DEFAULT 0,
            note TEXT NOT NULL DEFAULT '', ts INTEGER NOT NULL DEFAULT 0,
            checksum TEXT NOT NULL DEFAULT '')"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS book_chapters(
            book TEXT NOT NULL, idx INTEGER NOT NULL, title TEXT NOT NULL DEFAULT '',
            text TEXT NOT NULL DEFAULT '', PRIMARY KEY(book, idx))"""
        )
        ensureColumns(db)
        // Full-text search (FTS4) — সব Android-এ নাও থাকতে পারে, তাই ব্যর্থ হলে LIKE দিয়ে চলবে
        try {
            db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS ayah_fts USING fts4(arabic, bengali, content='ayahs')")
            db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS hadith_fts USING fts4(arabic, bengali, content='hadith')")
        } catch (_: Throwable) { }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db) // IF NOT EXISTS + নতুন column — পুরোনো ডেটা (কুরআন/হাদিস/বুকমার্ক) মোছা হয় না
    }

    /** V41 migration: পুরোনো DB-তে নতুন column যোগ (ডেটা অক্ষত) */
    private fun ensureColumns(db: SQLiteDatabase) {
        fun hasColumn(table: String, col: String): Boolean = try {
            db.rawQuery("PRAGMA table_info($table)", null).use { cur ->
                var found = false
                while (cur.moveToNext()) if (cur.getString(1) == col) found = true
                found
            }
        } catch (_: Throwable) { false }
        try {
            if (!hasColumn("hadith", "label"))
                db.execSQL("ALTER TABLE hadith ADD COLUMN label TEXT NOT NULL DEFAULT ''")
            if (!hasColumn("packs", "checksum"))
                db.execSQL("ALTER TABLE packs ADD COLUMN checksum TEXT NOT NULL DEFAULT ''")
        } catch (_: Throwable) { }
    }

    data class Ayah(val surah: Int, val ayah: Int, val global: Int, val juz: Int,
                    val arabic: String, val bengali: String) {
        val ref: String get() = "$surah:$ayah"
        val titleBn: String get() = "সূরা ${IslamicCore.SURAH_BN[surah - 1]} $surah:$ayah"
    }

    data class Hadith(val collection: String, val number: Double, val bookNo: Int,
                      val bookName: String, val arabic: String, val bengali: String,
                      val grades: String, val label: String = "") {
        val collBn: String get() {
            val i = IslamicCore.collIndex(collection)
            return if (i >= 0) IslamicCore.COLL_BN[i] else collection
        }
        val ref: String get() = "$collection:$numberLabel"
        val numberLabel: String get() = label.ifBlank {
            if (number == number.toLong().toDouble()) number.toLong().toString() else number.toString()
        }
        val titleBn: String get() = "$collBn, হাদিস $numberLabel"
    }

    data class Mark(val kind: String, val ref: String, val title: String, val ts: Long)

    companion object {
        const val VERSION = 2
        @Volatile private var inst: IslamicDb? = null
        fun get(c: Context): IslamicDb =
            inst ?: synchronized(this) { inst ?: IslamicDb(c).also { inst = it } }
        fun db(c: Context): SQLiteDatabase = get(c).writableDatabase

        val io = Executors.newSingleThreadExecutor { r ->
            Thread(r, "Ratna-IslamicDb").apply { isDaemon = true }
        }

        // ---------------- bundle import (কুরআন + ছোট হাদিস) ----------------
        @Volatile private var importing = false

        fun quranReady(c: Context): Boolean = try {
            db(c).rawQuery("SELECT COUNT(*) FROM ayahs", null).use {
                it.moveToFirst() && it.getInt(0) == IslamicCore.TOTAL_AYAHS
            }
        } catch (_: Throwable) { false }

        /** ব্যাকগ্রাউন্ডে bundle asset থেকে DB ভরে; শেষ হলে onDone (যেকোনো থ্রেড থেকে) */
        fun ensureBundled(c: Context, onDone: ((Boolean) -> Unit)? = null) {
            val app = c.applicationContext
            if (quranReady(app)) { onDone?.invoke(true); return }
            synchronized(this) {
                if (importing) { onDone?.invoke(false); return }
                importing = true
            }
            io.execute {
                var ok = false
                try {
                    ok = importBundled(app)
                } catch (_: Throwable) { }
                importing = false
                onDone?.invoke(ok)
            }
        }

        /** সরাসরি (blocking) import — ব্যাকগ্রাউন্ড থ্রেড থেকে ডাকতে হবে */
        fun importBundled(c: Context): Boolean {
            val d = db(c)
            if (quranReady(c)) return true
            d.beginTransaction()
            try {
                d.delete("ayahs", null, null)
                var n = 0
                readGzAsset(c, "islamic/quran.tsv.gzip") { line ->
                    val p = line.split('\t')
                    if (p.size >= 6) {
                        val cv = ContentValues().apply {
                            put("surah", p[0].toInt()); put("ayah", p[1].toInt())
                            put("global_no", p[2].toInt()); put("juz", p[3].toInt())
                            put("arabic", p[4]); put("bengali", p[5])
                        }
                        d.insert("ayahs", null, cv); n++
                    }
                }
                if (n != IslamicCore.TOTAL_AYAHS) throw IllegalStateException("quran count $n")
                // bundle হাদিস (নববী + কুদসি) — আগে থেকে থাকলে বদলানো হয় না
                readGzAsset(c, "islamic/hadith_bundled.tsv.gzip") { line ->
                    val p = line.split('\t')
                    if (p.size >= 7) {
                        val cv = ContentValues().apply {
                            put("collection", p[0]); put("number", p[1].toDouble())
                            put("book_no", p[2].toIntOrNull() ?: 0); put("book_name", p[3])
                            put("arabic", p[4]); put("bengali", p[5]); put("grades", p[6])
                        }
                        d.insertWithOnConflict("hadith", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
                    }
                }
                rebuildFts(d)
                setPack(d, "quran", "bundled", n, "114 সূরা, 6236 আয়াত (আরবি+বাংলা)")
                setPack(d, "nawawi", "bundled", 42, "আরবি+বাংলা")
                setPack(d, "qudsi", "bundled", 40, "শুধু আরবি (বাংলা edition নেই)")
                d.setTransactionSuccessful()
                return true
            } finally {
                d.endTransaction()
            }
        }

        // সতর্কতা: bundle asset-এর extension ".gzip" রাখা হয়েছে, ".gz" নয়।
        // AAPT/AGP packaging ".gz" asset নীরবে decompress করে extension ছাড়া
        // (quran.tsv) APK-তে রাখে — তখন assets.open("...tsv.gz") runtime-এ ব্যর্থ হয়।
        // ".gzip" নাম অক্ষত থাকে (aapt পরীক্ষায় প্রমাণিত, REPORT_V41_APK_FIX_BN.txt)।
        private fun readGzAsset(c: Context, path: String, each: (String) -> Unit) {
            c.assets.open(path).use { ins ->
                BufferedReader(InputStreamReader(GZIPInputStream(ins), Charsets.UTF_8)).use { r ->
                    while (true) {
                        val line = r.readLine() ?: break
                        if (line.isNotEmpty()) each(line)
                    }
                }
            }
        }

        private fun rebuildFts(d: SQLiteDatabase) {
            try {
                d.execSQL("INSERT INTO ayah_fts(ayah_fts) VALUES('rebuild')")
                d.execSQL("INSERT INTO hadith_fts(hadith_fts) VALUES('rebuild')")
            } catch (_: Throwable) { }
        }

        fun setPack(d: SQLiteDatabase, pack: String, status: String, count: Int, note: String,
                    checksum: String = "") {
            val cv = ContentValues().apply {
                put("pack", pack); put("status", status); put("count", count)
                put("note", note); put("ts", System.currentTimeMillis()); put("checksum", checksum)
            }
            d.insertWithOnConflict("packs", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }

        fun packStatus(c: Context, pack: String): Triple<String, Int, String>? = try {
            db(c).rawQuery("SELECT status,count,note FROM packs WHERE pack=?", arrayOf(pack)).use {
                if (it.moveToFirst()) Triple(it.getString(0), it.getInt(1), it.getString(2)) else null
            }
        } catch (_: Throwable) { null }

        fun hadithCount(c: Context, collection: String): Int = try {
            db(c).rawQuery("SELECT COUNT(*) FROM hadith WHERE collection=?", arrayOf(collection)).use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
        } catch (_: Throwable) { 0 }

        // ---------------- কুরআন পড়া ----------------
        fun ayahsOfSurah(c: Context, surah: Int): List<Ayah> {
            val out = ArrayList<Ayah>()
            try {
                db(c).rawQuery(
                    "SELECT surah,ayah,global_no,juz,arabic,bengali FROM ayahs WHERE surah=? ORDER BY ayah",
                    arrayOf(surah.toString())
                ).use { cur ->
                    while (cur.moveToNext()) out.add(
                        Ayah(cur.getInt(0), cur.getInt(1), cur.getInt(2), cur.getInt(3),
                            cur.getString(4), cur.getString(5))
                    )
                }
            } catch (_: Throwable) { }
            return out
        }

        fun ayah(c: Context, surah: Int, ayah: Int): Ayah? = try {
            db(c).rawQuery(
                "SELECT surah,ayah,global_no,juz,arabic,bengali FROM ayahs WHERE surah=? AND ayah=?",
                arrayOf(surah.toString(), ayah.toString())
            ).use { cur ->
                if (cur.moveToFirst()) Ayah(cur.getInt(0), cur.getInt(1), cur.getInt(2),
                    cur.getInt(3), cur.getString(4), cur.getString(5)) else null
            }
        } catch (_: Throwable) { null }

        fun ayahByGlobal(c: Context, global: Int): Ayah? = try {
            db(c).rawQuery(
                "SELECT surah,ayah,global_no,juz,arabic,bengali FROM ayahs WHERE global_no=?",
                arrayOf(global.toString())
            ).use { cur ->
                if (cur.moveToFirst()) Ayah(cur.getInt(0), cur.getInt(1), cur.getInt(2),
                    cur.getInt(3), cur.getString(4), cur.getString(5)) else null
            }
        } catch (_: Throwable) { null }

        /** জুযের প্রথম আয়াত */
        fun juzStart(c: Context, juz: Int): Ayah? = try {
            db(c).rawQuery(
                "SELECT surah,ayah,global_no,juz,arabic,bengali FROM ayahs WHERE juz=? ORDER BY global_no LIMIT 1",
                arrayOf(juz.toString())
            ).use { cur ->
                if (cur.moveToFirst()) Ayah(cur.getInt(0), cur.getInt(1), cur.getInt(2),
                    cur.getInt(3), cur.getString(4), cur.getString(5)) else null
            }
        } catch (_: Throwable) { null }

        // ---------------- হাদিস পড়া ----------------
        fun hadithList(c: Context, collection: String, limit: Int = 200, offset: Int = 0): List<Hadith> {
            val out = ArrayList<Hadith>()
            try {
                db(c).rawQuery(
                    "SELECT collection,number,book_no,book_name,arabic,bengali,grades,label FROM hadith " +
                        "WHERE collection=? ORDER BY number LIMIT ? OFFSET ?",
                    arrayOf(collection, limit.toString(), offset.toString())
                ).use { cur -> while (cur.moveToNext()) out.add(readHadith(cur)) }
            } catch (_: Throwable) { }
            return out
        }

        fun hadith(c: Context, collection: String, number: Double): Hadith? = try {
            db(c).rawQuery(
                "SELECT collection,number,book_no,book_name,arabic,bengali,grades,label FROM hadith " +
                    "WHERE collection=? AND number=?",
                arrayOf(collection, number.toString())
            ).use { cur -> if (cur.moveToFirst()) readHadith(cur) else null }
        } catch (_: Throwable) { null }

        private fun readHadith(cur: android.database.Cursor) = Hadith(
            cur.getString(0), cur.getDouble(1), cur.getInt(2), cur.getString(3),
            cur.getString(4), cur.getString(5), cur.getString(6),
            if (cur.columnCount > 7) cur.getString(7).orEmpty() else ""
        )

        fun tafsir(c: Context, edition: String, surah: Int, ayah: Int): String? = try {
            db(c).rawQuery(
                "SELECT text FROM tafsir WHERE edition=? AND surah=? AND ayah=?",
                arrayOf(edition, surah.toString(), ayah.toString())
            ).use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: Throwable) { null }

        fun tafsirCount(c: Context, edition: String): Int = try {
            db(c).rawQuery("SELECT COUNT(*) FROM tafsir WHERE edition=?", arrayOf(edition)).use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
        } catch (_: Throwable) { 0 }

        // ---------------- সার্চ (অফলাইন) ----------------
        /** বাংলা/আরবি শব্দ দিয়ে আয়াত খোঁজে; "2:255" দিলে সরাসরি সেই আয়াত */
        fun searchAyahs(c: Context, query: String, limit: Int = 30): List<Ayah> {
            val q = IslamicCore.latinDigits(query).trim()
            val ref = Regex("^(\\d{1,3})\\s*[:：]\\s*(\\d{1,3})$").find(q)
            if (ref != null) {
                val a = ayah(c, ref.groupValues[1].toInt(), ref.groupValues[2].toInt())
                return if (a != null) listOf(a) else emptyList()
            }
            val terms = IslamicCore.searchTerms(q)
            if (terms.isEmpty()) return emptyList()
            val out = LinkedHashMap<String, Ayah>()
            // আগে FTS, না হলে LIKE
            try {
                val match = terms.joinToString(" ") { "\"" + it.replace("\"", "") + "\"" }
                db(c).rawQuery(
                    "SELECT a.surah,a.ayah,a.global_no,a.juz,a.arabic,a.bengali FROM ayah_fts f " +
                        "JOIN ayahs a ON a.rowid=f.rowid WHERE ayah_fts MATCH ? LIMIT ?",
                    arrayOf(match, limit.toString())
                ).use { cur ->
                    while (cur.moveToNext()) {
                        val a = Ayah(cur.getInt(0), cur.getInt(1), cur.getInt(2), cur.getInt(3),
                            cur.getString(4), cur.getString(5))
                        out[a.ref] = a
                    }
                }
            } catch (_: Throwable) { }
            if (out.isEmpty()) {
                try {
                    val where = terms.joinToString(" OR ") { "(bengali LIKE ? OR arabic LIKE ?)" }
                    val args = ArrayList<String>()
                    terms.forEach { args.add("%$it%"); args.add("%$it%") }
                    args.add(limit.toString())
                    db(c).rawQuery(
                        "SELECT surah,ayah,global_no,juz,arabic,bengali FROM ayahs WHERE $where ORDER BY global_no LIMIT ?",
                        args.toTypedArray()
                    ).use { cur ->
                        while (cur.moveToNext()) {
                            val a = Ayah(cur.getInt(0), cur.getInt(1), cur.getInt(2), cur.getInt(3),
                                cur.getString(4), cur.getString(5))
                            out[a.ref] = a
                        }
                    }
                } catch (_: Throwable) { }
            }
            return out.values.toList()
        }

        fun searchHadith(c: Context, query: String, collection: String? = null, limit: Int = 30): List<Hadith> {
            val terms = IslamicCore.searchTerms(IslamicCore.latinDigits(query))
            if (terms.isEmpty()) return emptyList()
            val out = LinkedHashMap<String, Hadith>()
            try {
                val where = terms.joinToString(" OR ") { "(bengali LIKE ? OR arabic LIKE ? OR book_name LIKE ?)" }
                val args = ArrayList<String>()
                terms.forEach { args.add("%$it%"); args.add("%$it%"); args.add("%$it%") }
                var sql = "SELECT collection,number,book_no,book_name,arabic,bengali,grades,label FROM hadith WHERE ($where)"
                if (collection != null) { sql += " AND collection=?"; args.add(collection) }
                sql += " ORDER BY collection, number LIMIT ?"; args.add(limit.toString())
                db(c).rawQuery(sql, args.toTypedArray()).use { cur ->
                    while (cur.moveToNext()) { val h = readHadith(cur); out[h.ref] = h }
                }
            } catch (_: Throwable) { }
            return out.values.toList()
        }

        // ---------------- বুকমার্ক / সাম্প্রতিক / চালিয়ে পড়া ----------------
        fun toggleBookmark(c: Context, kind: String, ref: String, title: String): Boolean {
            val d = db(c)
            val exists = d.rawQuery("SELECT id FROM bookmarks WHERE kind=? AND ref=?",
                arrayOf(kind, ref)).use { it.moveToFirst() }
            if (exists) {
                d.delete("bookmarks", "kind=? AND ref=?", arrayOf(kind, ref)); return false
            }
            val cv = ContentValues().apply {
                put("kind", kind); put("ref", ref); put("title", title)
                put("ts", System.currentTimeMillis())
            }
            d.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            return true
        }

        fun isBookmarked(c: Context, kind: String, ref: String): Boolean = try {
            db(c).rawQuery("SELECT id FROM bookmarks WHERE kind=? AND ref=?",
                arrayOf(kind, ref)).use { it.moveToFirst() }
        } catch (_: Throwable) { false }

        fun bookmarks(c: Context): List<Mark> = marks(c, "bookmarks", 200)

        fun touchRecent(c: Context, kind: String, ref: String, title: String) {
            try {
                val cv = ContentValues().apply {
                    put("kind", kind); put("ref", ref); put("title", title)
                    put("ts", System.currentTimeMillis())
                }
                db(c).insertWithOnConflict("recent", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            } catch (_: Throwable) { }
        }

        fun recent(c: Context, limit: Int = 30): List<Mark> = marks(c, "recent", limit)

        private fun marks(c: Context, table: String, limit: Int): List<Mark> {
            val out = ArrayList<Mark>()
            try {
                db(c).rawQuery("SELECT kind,ref,title,ts FROM $table ORDER BY ts DESC LIMIT ?",
                    arrayOf(limit.toString())).use { cur ->
                    while (cur.moveToNext()) out.add(Mark(cur.getString(0), cur.getString(1),
                        cur.getString(2), cur.getLong(3)))
                }
            } catch (_: Throwable) { }
            return out
        }

        // ---------------- V41: পরের/আগের হাদিস, তাফসির সার্চ, বই ----------------
        fun hadithNext(c: Context, collection: String, afterNumber: Double): Hadith? = try {
            db(c).rawQuery(
                "SELECT collection,number,book_no,book_name,arabic,bengali,grades,label FROM hadith " +
                    "WHERE collection=? AND number>? ORDER BY number LIMIT 1",
                arrayOf(collection, afterNumber.toString())
            ).use { cur -> if (cur.moveToFirst()) readHadith(cur) else null }
        } catch (_: Throwable) { null }

        fun hadithPrev(c: Context, collection: String, beforeNumber: Double): Hadith? = try {
            db(c).rawQuery(
                "SELECT collection,number,book_no,book_name,arabic,bengali,grades,label FROM hadith " +
                    "WHERE collection=? AND number<? ORDER BY number DESC LIMIT 1",
                arrayOf(collection, beforeNumber.toString())
            ).use { cur -> if (cur.moveToFirst()) readHadith(cur) else null }
        } catch (_: Throwable) { null }

        /** শেষ পড়া হাদিস (recent থেকে) — পরের/আগের/আবার কমান্ডের জন্য */
        fun lastHadith(c: Context): Hadith? {
            val mark = recent(c, 20).firstOrNull { it.kind == "hadith" } ?: return null
            val coll = mark.ref.substringBefore(":")
            val num = mark.ref.substringAfter(":", "").toDoubleOrNull() ?: return null
            return hadith(c, coll, num)
        }

        data class TafsirHit(val edition: String, val surah: Int, val ayah: Int, val text: String)

        fun searchTafsir(c: Context, query: String, limit: Int = 5): List<TafsirHit> {
            val terms = IslamicCore.searchTerms(IslamicCore.latinDigits(query))
            if (terms.isEmpty()) return emptyList()
            val out = ArrayList<TafsirHit>()
            try {
                val where = terms.joinToString(" OR ") { "text LIKE ?" }
                val args = ArrayList<String>()
                terms.forEach { args.add("%$it%") }
                args.add(limit.toString())
                db(c).rawQuery(
                    "SELECT edition,surah,ayah,text FROM tafsir WHERE ($where) ORDER BY edition,surah,ayah LIMIT ?",
                    args.toTypedArray()
                ).use { cur ->
                    while (cur.moveToNext()) out.add(
                        TafsirHit(cur.getString(0), cur.getInt(1), cur.getInt(2), cur.getString(3)))
                }
            } catch (_: Throwable) { }
            return out
        }

        fun bookChapterCount(c: Context, book: String): Int = try {
            db(c).rawQuery("SELECT COUNT(*) FROM book_chapters WHERE book=?", arrayOf(book)).use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
        } catch (_: Throwable) { 0 }

        fun bookChapters(c: Context, book: String, limit: Int = 400): List<Pair<String, String>> {
            val out = ArrayList<Pair<String, String>>()
            try {
                db(c).rawQuery(
                    "SELECT title,text FROM book_chapters WHERE book=? ORDER BY idx LIMIT ?",
                    arrayOf(book, limit.toString())
                ).use { cur -> while (cur.moveToNext()) out.add(cur.getString(0) to cur.getString(1)) }
            } catch (_: Throwable) { }
            return out
        }

        // ---------------- V41: pack import (download manager থেকে) ----------------
        /** OpenITI parse করা entry DB-তে রাখে; ফেরত entry সংখ্যা */
        fun importOpenItiHadith(c: Context, collection: String,
                                entries: List<IslamicCore.OpenItiEntry>, checksum: String): Int {
            val d = db(c)
            var n = 0
            d.beginTransaction()
            try {
                d.delete("hadith", "collection=?", arrayOf(collection))
                for (e in entries) {
                    val cv = ContentValues().apply {
                        put("collection", collection); put("number", e.number)
                        put("book_no", 0); put("book_name", e.chapter)
                        put("arabic", e.arabic); put("bengali", "")
                        put("grades", e.grades); put("label", e.label)
                    }
                    if (d.insertWithOnConflict("hadith", null, cv,
                            SQLiteDatabase.CONFLICT_REPLACE) != -1L) n++
                }
                if (n == 0) throw IllegalStateException("empty pack")
                rebuildFts(d)
                val idx = IslamicCore.collIndex(collection)
                val expected = if (idx >= 0) IslamicCore.COLL_COUNT[idx] else 0
                val note = buildString {
                    append("শুধু আরবি মূল পাঠ (বাংলা অনুবাদ: Not Available) • OpenITI (CC BY-NC-SA 4.0)")
                    if (IslamicCore.packIncomplete(n, expected))
                        append(" • ⚠ অসম্পূর্ণ: $n/$expected entry")
                }
                setPack(d, collection, "downloaded", n, note, checksum)
                d.setTransactionSuccessful()
            } finally { d.endTransaction() }
            return n
        }

        /** hadith-api JSON (আরবি + বাংলা) DB-তে রাখে; ফেরত entry সংখ্যা */
        fun importHadithJson(c: Context, collection: String, araJson: String,
                             benJson: String?, checksum: String): Int {
            val ara = JSONObject(araJson)
            val benByNo = HashMap<Double, String>()
            if (benJson != null) {
                try {
                    JSONObject(benJson).optJSONArray("hadiths")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val h = arr.optJSONObject(i) ?: continue
                            benByNo[h.optDouble("hadithnumber")] = h.optString("text")
                        }
                    }
                } catch (_: Throwable) { }
            }
            val sections = ara.optJSONObject("metadata")?.optJSONObject("sections")
            val arr = ara.optJSONArray("hadiths") ?: return -1
            val d = db(c)
            var n = 0
            d.beginTransaction()
            try {
                d.delete("hadith", "collection=?", arrayOf(collection))
                for (i in 0 until arr.length()) {
                    val h = arr.optJSONObject(i) ?: continue
                    val no = h.optDouble("hadithnumber")
                    val book = h.optJSONObject("reference")?.optInt("book", 0) ?: 0
                    val grades = StringBuilder()
                    h.optJSONArray("grades")?.let { g ->
                        for (j in 0 until g.length()) {
                            val go = g.optJSONObject(j) ?: continue
                            if (grades.isNotEmpty()) grades.append("; ")
                            grades.append(go.optString("name")).append(": ").append(go.optString("grade"))
                        }
                    }
                    val cv = ContentValues().apply {
                        put("collection", collection); put("number", no)
                        put("book_no", book)
                        put("book_name", sections?.optString(book.toString()).orEmpty())
                        put("arabic", h.optString("text"))
                        put("bengali", benByNo[no].orEmpty())
                        put("grades", grades.toString()); put("label", "")
                    }
                    if (d.insertWithOnConflict("hadith", null, cv,
                            SQLiteDatabase.CONFLICT_REPLACE) != -1L) n++
                }
                if (n == 0) throw IllegalStateException("empty pack")
                rebuildFts(d)
                val idx = IslamicCore.collIndex(collection)
                val expected = if (idx >= 0) IslamicCore.COLL_COUNT[idx] else 0
                val note = buildString {
                    append(if (benJson != null) "আরবি+বাংলা" else "শুধু আরবি (বাংলা edition নেই/নামেনি)")
                    if (IslamicCore.packIncomplete(n, expected))
                        append(" • ⚠ অসম্পূর্ণ: $n/$expected entry")
                }
                setPack(d, collection, "downloaded", n, note, checksum)
                d.setTransactionSuccessful()
            } finally { d.endTransaction() }
            return n
        }

        /** তাফসির entry (edition, surah, ayah, text) DB-তে রাখে; ফেরত সংখ্যা */
        fun importTafsir(c: Context, edition: String,
                         rows: List<Triple<Int, Int, String>>, checksum: String): Int {
            val d = db(c)
            var n = 0
            d.beginTransaction()
            try {
                d.delete("tafsir", "edition=?", arrayOf(edition))
                for ((surah, ayah, text) in rows) {
                    if (text.isBlank()) continue
                    val cv = ContentValues().apply {
                        put("edition", edition); put("surah", surah)
                        put("ayah", ayah); put("text", text)
                    }
                    if (d.insertWithOnConflict("tafsir", null, cv,
                            SQLiteDatabase.CONFLICT_REPLACE) != -1L) n++
                }
                if (n == 0) throw IllegalStateException("empty tafsir")
                val note = buildString {
                    append("প্রতি আয়াতের তাফসির")
                    if (IslamicCore.packIncomplete(n, IslamicCore.TAFSIR_EXPECTED))
                        append(" • ⚠ অসম্পূর্ণ: $n/${IslamicCore.TAFSIR_EXPECTED} আয়াত")
                }
                setPack(d, "tafsir:$edition", "downloaded", n, note, checksum)
                d.setTransactionSuccessful()
            } finally { d.endTransaction() }
            return n
        }

        /** OpenITI বইয়ের অধ্যায় DB-তে রাখে; ফেরত অধ্যায় সংখ্যা */
        fun importBook(c: Context, book: String,
                       chapters: List<IslamicCore.BookChapter>, checksum: String): Int {
            val d = db(c)
            var n = 0
            d.beginTransaction()
            try {
                d.delete("book_chapters", "book=?", arrayOf(book))
                chapters.forEachIndexed { i, ch ->
                    val cv = ContentValues().apply {
                        put("book", book); put("idx", i)
                        put("title", ch.title); put("text", ch.text)
                    }
                    if (d.insertWithOnConflict("book_chapters", null, cv,
                            SQLiteDatabase.CONFLICT_REPLACE) != -1L) n++
                }
                if (n == 0) throw IllegalStateException("empty book")
                setPack(d, "book:$book", "downloaded", n,
                    "আরবি মূল পাঠ (বাংলা অনুবাদ: Not Available) • OpenITI (CC BY-NC-SA 4.0)", checksum)
                d.setTransactionSuccessful()
            } finally { d.endTransaction() }
            return n
        }

        // ---------------- download pack (হাদিস / তাফসির) ----------------
        private fun httpGet(url: String): String {
            var last: Exception? = null
            for (attempt in 0..1) {
                try {
                    val con = URL(url).openConnection() as HttpURLConnection
                    con.connectTimeout = 20000; con.readTimeout = 120000
                    con.setRequestProperty("User-Agent", "RatnaAI-IslamicLibrary")
                    if (con.responseCode !in 200..299) throw IllegalStateException("HTTP ${con.responseCode}")
                    return con.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } catch (e: Exception) { last = e }
            }
            throw last ?: IllegalStateException("download failed")
        }

        /**
         * একটি হাদিস সংকলনের আরবি+বাংলা pack নামিয়ে DB-তে রাখে (blocking; ব্যাকগ্রাউন্ড থ্রেডে ডাকুন)।
         * ফেরত: সফল হলে entry সংখ্যা, ব্যর্থ হলে -1 (আগের ডেটা মোছা হয় না)।
         */
        fun downloadHadithPack(c: Context, collection: String): Int {
            val idx = IslamicCore.collIndex(collection)
            if (idx < 0) return -1
            val base = "https://cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions"
            val ara = JSONObject(httpGet("$base/ara-$collection.min.json"))
            val ben = if (IslamicCore.COLL_HAS_BN[idx]) {
                try { JSONObject(httpGet("$base/ben-$collection.min.json")) } catch (_: Exception) { null }
            } else null
            val benByNo = HashMap<Double, String>()
            ben?.optJSONArray("hadiths")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val h = arr.optJSONObject(i) ?: continue
                    benByNo[h.optDouble("hadithnumber")] = h.optString("text")
                }
            }
            val sections = ara.optJSONObject("metadata")?.optJSONObject("sections")
            val arr = ara.optJSONArray("hadiths") ?: return -1
            val d = db(c)
            var n = 0
            d.beginTransaction()
            try {
                d.delete("hadith", "collection=?", arrayOf(collection))
                for (i in 0 until arr.length()) {
                    val h = arr.optJSONObject(i) ?: continue
                    val no = h.optDouble("hadithnumber")
                    val book = h.optJSONObject("reference")?.optInt("book", 0) ?: 0
                    val grades = StringBuilder()
                    h.optJSONArray("grades")?.let { g ->
                        for (j in 0 until g.length()) {
                            val go = g.optJSONObject(j) ?: continue
                            if (grades.isNotEmpty()) grades.append("; ")
                            grades.append(go.optString("name")).append(": ").append(go.optString("grade"))
                        }
                    }
                    val cv = ContentValues().apply {
                        put("collection", collection); put("number", no)
                        put("book_no", book)
                        put("book_name", sections?.optString(book.toString()).orEmpty())
                        put("arabic", h.optString("text"))
                        put("bengali", benByNo[no].orEmpty())
                        put("grades", grades.toString())
                    }
                    if (d.insertWithOnConflict("hadith", null, cv,
                            SQLiteDatabase.CONFLICT_REPLACE) != -1L) n++
                }
                if (n == 0) throw IllegalStateException("empty pack")
                rebuildFts(d)
                setPack(d, collection, "downloaded", n,
                    if (ben != null) "আরবি+বাংলা" else "শুধু আরবি (বাংলা edition নেই/নামেনি)")
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
            return n
        }

        /**
         * আরবি তাফসির pack (AlQuran Cloud edition, যেমন ar.muyassar / ar.qurtubi / ar.jalalayn)।
         * প্রতি আয়াতের তাফসির DB-তে থাকে; ফেরত entry সংখ্যা বা -1।
         */
        fun downloadTafsirPack(c: Context, edition: String): Int {
            val root = JSONObject(httpGet("https://api.alquran.cloud/v1/quran/$edition"))
            val surahs = root.optJSONObject("data")?.optJSONArray("surahs") ?: return -1
            val d = db(c)
            var n = 0
            d.beginTransaction()
            try {
                d.delete("tafsir", "edition=?", arrayOf(edition))
                for (i in 0 until surahs.length()) {
                    val s = surahs.optJSONObject(i) ?: continue
                    val sNo = s.optInt("number")
                    val ayahs = s.optJSONArray("ayahs") ?: continue
                    for (j in 0 until ayahs.length()) {
                        val a = ayahs.optJSONObject(j) ?: continue
                        val cv = ContentValues().apply {
                            put("edition", edition); put("surah", sNo)
                            put("ayah", a.optInt("numberInSurah")); put("text", a.optString("text"))
                        }
                        if (d.insertWithOnConflict("tafsir", null, cv,
                                SQLiteDatabase.CONFLICT_REPLACE) != -1L) n++
                    }
                }
                if (n == 0) throw IllegalStateException("empty tafsir")
                setPack(d, "tafsir:$edition", "downloaded", n, "আরবি তাফসির (প্রতি আয়াত)")
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
            return n
        }
    }
}
