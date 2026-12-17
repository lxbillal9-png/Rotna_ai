package com.ratna.app

import android.content.Context
import android.os.StatFs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * ইসলামিক download pack ব্যবস্থাপনা (V41):
 * Download / Pause / Resume / Cancel, Progress, Failure Retry (স্বয়ংক্রিয় ৩ বার +
 * হাতে আবার), Integrity Verification (SHA-256 + entry count), Duplicate প্রতিরোধ,
 * কম storage সতর্কবার্তা, অসম্পূর্ণ data সতর্কবার্তা। Pause/Failure-এ আংশিক ফাইল
 * থেকে যায় — Resume-এ Range request দিয়ে বাকিটা নামে (সার্ভার না দিলে শুরু থেকে)।
 * ডাউনলোড শেষে DB-তে ঢোকে, তারপর সম্পূর্ণ অফলাইনে চলে।
 */
object IslamicDownloads {

    enum class Status { IDLE, RUNNING, PAUSED, CANCELLED, FAILED, DONE }

    data class State(
        val pack: String,
        var status: Status = Status.IDLE,
        var doneBytes: Long = 0,
        var totalBytes: Long = 0,
        var doneUnits: Int = 0,
        var totalUnits: Int = 0,
        var message: String = ""
    ) {
        val percent: Int get() = when {
            totalBytes > 0 -> (doneBytes * 100 / totalBytes).toInt().coerceIn(0, 100)
            totalUnits > 0 -> (doneUnits * 100 / totalUnits).coerceIn(0, 100)
            else -> 0
        }
    }

    private class Job(val state: State) {
        @Volatile var pause = false
        @Volatile var cancel = false
    }

    private val jobs = ConcurrentHashMap<String, Job>()
    private val pool = Executors.newCachedThreadPool { r ->
        Thread(r, "Ratna-IslamicDownload").apply { isDaemon = true }
    }
    @Volatile var listener: ((State) -> Unit)? = null

    fun state(pack: String): State? = jobs[pack]?.state
    fun isActive(pack: String): Boolean =
        jobs[pack]?.state?.status.let { it == Status.RUNNING || it == Status.PAUSED }

    private fun emit(st: State) { try { listener?.invoke(st) } catch (_: Throwable) { } }

    private fun packDir(c: Context): File =
        File(c.cacheDir, "islamic_packs").apply { mkdirs() }

    private fun freeBytes(c: Context): Long = try {
        StatFs(c.filesDir.absolutePath).availableBytes
    } catch (_: Throwable) { Long.MAX_VALUE }

    /**
     * pack শুরু করে। ফেরত: null = শুরু হয়েছে; নইলে কারণ (duplicate/storage)।
     * force=true হলে storage সতর্কবার্তা উপেক্ষা করে (ব্যবহারকারী নিশ্চিত করলে)।
     */
    fun start(c: Context, pack: String, force: Boolean = false): String? {
        val existing = jobs[pack]
        if (existing != null && (existing.state.status == Status.RUNNING)) {
            return "এই pack ইতিমধ্যে ডাউনলোড হচ্ছে (duplicate বন্ধ করা হয়েছে)"
        }
        if (existing != null && existing.state.status == Status.PAUSED) {
            resume(c, pack); return null
        }
        val needed = estimatedBytes(pack)
        if (!force && !IslamicCore.storageOk(freeBytes(c), needed)) {
            val freeMb = freeBytes(c) / (1024 * 1024)
            val needMb = needed / (1024 * 1024)
            return "⚠ স্টোরেজ কম: ফাঁকা আছে প্রায় ${freeMb}MB, এই pack-এর জন্য প্রায় ${needMb}MB+ লাগতে পারে। " +
                "তবু ডাউনলোড করতে আবার চাপুন।"
        }
        val job = Job(State(pack, Status.RUNNING, message = "ডাউনলোড শুরু হচ্ছে…"))
        jobs[pack] = job
        emit(job.state)
        val app = c.applicationContext
        pool.execute { runJob(app, job) }
        return null
    }

    fun pause(pack: String) {
        jobs[pack]?.let { if (it.state.status == Status.RUNNING) it.pause = true }
    }

    fun resume(c: Context, pack: String) {
        val job = jobs[pack] ?: run { start(c, pack, force = true); return }
        if (job.state.status == Status.PAUSED || job.state.status == Status.FAILED ||
            job.state.status == Status.CANCELLED) {
            job.pause = false; job.cancel = false
            job.state.status = Status.RUNNING
            job.state.message = "আবার ডাউনলোড হচ্ছে (Resume)…"
            emit(job.state)
            val app = c.applicationContext
            pool.execute { runJob(app, job) }
        }
    }

    fun cancel(c: Context, pack: String) {
        val job = jobs[pack] ?: return
        job.cancel = true
        if (job.state.status == Status.PAUSED || job.state.status == Status.FAILED) {
            deletePartials(c, pack)
            job.state.status = Status.CANCELLED
            job.state.message = "ডাউনলোড বাতিল করা হয়েছে"
            emit(job.state)
        }
    }

    private fun deletePartials(c: Context, pack: String) {
        try {
            val dir = packDir(c)
            val prefixes = listOf(safeName(pack),
                "tafsir-" + safeName(pack.removePrefix("tafsir:")),
                "book-" + safeName(pack.removePrefix("book:")))
            dir.listFiles()?.filter { f -> prefixes.any { f.name.startsWith(it) } }?.forEach {
                if (it.isDirectory) it.deleteRecursively() else it.delete()
            }
        } catch (_: Throwable) { }
    }

    private fun safeName(pack: String): String = pack.replace(Regex("[^A-Za-z0-9._-]"), "_")

    fun estimatedBytes(pack: String): Long {
        val coll = IslamicCore.collIndex(pack)
        if (coll >= 0) {
            return if (IslamicCore.COLL_BYTES[coll] > 0) IslamicCore.COLL_BYTES[coll]
            else 25L * 1024 * 1024 // hadith-api আরবি+বাংলা JSON আনুমানিক
        }
        if (pack.startsWith("tafsir:")) {
            val i = IslamicCore.tafsirIndex(pack.removePrefix("tafsir:"))
            if (i >= 0) return IslamicCore.TAFSIR_MB[i].toLong() * 1024 * 1024
        }
        if (pack.startsWith("book:")) {
            val i = IslamicCore.bookPackIndex(pack.removePrefix("book:"))
            if (i >= 0) return IslamicCore.BOOK_PACK_BYTES[i]
        }
        return 10L * 1024 * 1024
    }

    private class PausedException : Exception()
    private class CancelledException : Exception()

    /**
     * একটি ফাইল নামায় (pause/resume/cancel/retry সহ)। সফল হলে ফাইলটি ফেরত দেয়।
     * আংশিক ফাইল .part হিসেবে থাকে; শেষ হলে আসল নামে বদলে যায়।
     */
    private fun downloadFile(c: Context, job: Job, url: String, destName: String,
                             unitIndex: Int, totalUnits: Int): File {
        val dir = packDir(c)
        val dest = File(dir, destName)
        if (dest.exists() && dest.length() > 0) {
            job.state.doneUnits = unitIndex + 1
            job.state.totalUnits = totalUnits
            emit(job.state)
            return dest
        }
        val part = File(dir, "$destName.part")
        var lastError: Exception? = null
        for (attempt in 1..3) {
            try {
                val existing = if (part.exists()) part.length() else 0L
                val con = URL(url).openConnection() as HttpURLConnection
                con.connectTimeout = 20000
                con.readTimeout = 120000
                con.setRequestProperty("User-Agent", "RatnaAI-IslamicLibrary")
                if (existing > 0) con.setRequestProperty("Range", "bytes=$existing-")
                val code = con.responseCode
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val offset = IslamicCore.resumeOffset(existing, code)
                val total = if (con.contentLengthLong > 0) offset + con.contentLengthLong else 0L
                job.state.totalBytes = total
                job.state.doneBytes = offset
                job.state.doneUnits = unitIndex
                job.state.totalUnits = totalUnits
                job.state.message = "ডাউনলোড হচ্ছে…"
                emit(job.state)
                con.inputStream.use { ins ->
                    FileOutputStream(part, offset > 0).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var lastEmit = 0L
                        while (true) {
                            if (job.cancel) throw CancelledException()
                            if (job.pause) throw PausedException()
                            val read = ins.read(buf)
                            if (read < 0) break
                            out.write(buf, 0, read)
                            job.state.doneBytes += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit > 300) { lastEmit = now; emit(job.state) }
                        }
                    }
                }
                if (part.length() == 0L) throw IllegalStateException("খালি ফাইল এসেছে")
                if (dest.exists()) dest.delete()
                if (!part.renameTo(dest)) {
                    part.copyTo(dest, overwrite = true); part.delete()
                }
                job.state.doneUnits = unitIndex + 1
                emit(job.state)
                return dest
            } catch (e: PausedException) { throw e }
            catch (e: CancelledException) { throw e }
            catch (e: Exception) {
                lastError = e
                if (attempt < 3) {
                    job.state.message = "ব্যর্থ, আবার চেষ্টা হচ্ছে ($attempt/3)…"
                    emit(job.state)
                    Thread.sleep(1500L * attempt)
                }
            }
        }
        throw lastError ?: IllegalStateException("download failed")
    }

    private fun runJob(c: Context, job: Job) {
        val pack = job.state.pack
        try {
            val result = when {
                IslamicCore.collIndex(pack) >= 0 -> runHadith(c, job, pack)
                pack.startsWith("tafsir:") -> runTafsir(c, job, pack.removePrefix("tafsir:"))
                pack.startsWith("book:") -> runBook(c, job, pack.removePrefix("book:"))
                else -> throw IllegalArgumentException("অজানা pack: $pack")
            }
            job.state.status = Status.DONE
            job.state.message = result
            emit(job.state)
        } catch (_: PausedException) {
            job.state.status = Status.PAUSED
            job.state.message = "থামানো আছে (Pause) — Resume চাপলে বাকিটা নামবে"
            emit(job.state)
        } catch (_: CancelledException) {
            deletePartials(c, pack)
            job.state.status = Status.CANCELLED
            job.state.message = "ডাউনলোড বাতিল করা হয়েছে"
            emit(job.state)
        } catch (e: Throwable) {
            job.state.status = Status.FAILED
            job.state.message = "ডাউনলোড ব্যর্থ: ${e.message ?: "অজানা ভুল"} — Retry চাপলে আংশিক ফাইল থেকে আবার শুরু হবে"
            emit(job.state)
        }
    }

    private fun runHadith(c: Context, job: Job, collection: String): String {
        val idx = IslamicCore.collIndex(collection)
        return if (IslamicCore.COLL_SOURCE[idx] == "openiti") {
            val file = downloadFile(c, job, IslamicCore.COLL_URL[idx],
                "${safeName(collection)}.txt", 0, 1)
            val bytes = file.readBytes()
            val checksum = IslamicCore.sha256Hex(bytes)
            val entries = IslamicCore.parseOpenItiHadith(String(bytes, Charsets.UTF_8), collection)
            if (entries.isEmpty()) throw IllegalStateException("পাঠ parse করা গেল না")
            val n = IslamicDb.importOpenItiHadith(c, collection, entries, checksum)
            file.delete()
            val warn = if (IslamicCore.packIncomplete(n, IslamicCore.COLL_COUNT[idx]))
                " ⚠ অসম্পূর্ণ: $n/${IslamicCore.COLL_COUNT[idx]} entry।" else ""
            "${IslamicCore.COLL_BN[idx]} ডাউনলোড শেষ: $n entry (শুধু আরবি; বাংলা অনুবাদ: Not Available)।$warn এখন অফলাইনে চলবে।"
        } else {
            val base = "https://cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions"
            val araFile = downloadFile(c, job, "$base/ara-$collection.min.json",
                "${safeName(collection)}-ara.json", 0, 2)
            val benFile = if (IslamicCore.COLL_HAS_BN[idx]) {
                try {
                    downloadFile(c, job, "$base/ben-$collection.min.json",
                        "${safeName(collection)}-ben.json", 1, 2)
                } catch (e: PausedException) { throw e }
                catch (e: CancelledException) { throw e }
                catch (_: Throwable) { null }
            } else null
            val araBytes = araFile.readBytes()
            val checksum = IslamicCore.sha256Hex(araBytes)
            val n = IslamicDb.importHadithJson(
                c, collection, String(araBytes, Charsets.UTF_8),
                benFile?.readText(Charsets.UTF_8), checksum)
            if (n <= 0) throw IllegalStateException("pack খালি/ভুল")
            araFile.delete(); benFile?.delete()
            val warn = if (IslamicCore.packIncomplete(n, IslamicCore.COLL_COUNT[idx]))
                " ⚠ অসম্পূর্ণ: $n/${IslamicCore.COLL_COUNT[idx]} entry।" else ""
            "${IslamicCore.COLL_BN[idx]} ডাউনলোড শেষ: $n entry।$warn এখন অফলাইনে চলবে।"
        }
    }

    private fun runTafsir(c: Context, job: Job, edition: String): String {
        val idx = IslamicCore.tafsirIndex(edition)
        val name = if (idx >= 0) IslamicCore.TAFSIR_BN[idx] else edition
        val rows = ArrayList<Triple<Int, Int, String>>()
        val checksum: String
        if (idx >= 0 && IslamicCore.TAFSIR_SOURCE[idx] == "spa5k") {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            for (surah in 1..114) {
                if (job.cancel) throw CancelledException()
                if (job.pause) throw PausedException()
                val f = downloadFile(c, job, IslamicCore.tafsirSurahUrl(edition, surah),
                    "tafsir-${safeName(edition)}-$surah.json", surah - 1, 114)
                val bytes = f.readBytes()
                digest.update(bytes)
                val arr = parseTafsirSurahJson(String(bytes, Charsets.UTF_8))
                for ((ayah, text) in arr) rows.add(Triple(surah, ayah, text))
                job.state.doneUnits = surah
                job.state.totalUnits = 114
                job.state.message = "তাফসির নামছে… সূরা $surah/114"
                emit(job.state)
            }
            checksum = digest.digest().joinToString("") { "%02x".format(it) }
            packDir(c).listFiles()?.filter { it.name.startsWith("tafsir-${safeName(edition)}-") }
                ?.forEach { it.delete() }
        } else {
            val file = downloadFile(c, job, "https://api.alquran.cloud/v1/quran/$edition",
                "tafsir-${safeName(edition)}.json", 0, 1)
            val bytes = file.readBytes()
            checksum = IslamicCore.sha256Hex(bytes)
            val surahs = JSONObject(String(bytes, Charsets.UTF_8))
                .optJSONObject("data")?.optJSONArray("surahs")
                ?: throw IllegalStateException("তাফসির pack ভুল")
            for (i in 0 until surahs.length()) {
                val s = surahs.optJSONObject(i) ?: continue
                val sNo = s.optInt("number")
                val ayahs = s.optJSONArray("ayahs") ?: continue
                for (j in 0 until ayahs.length()) {
                    val a = ayahs.optJSONObject(j) ?: continue
                    rows.add(Triple(sNo, a.optInt("numberInSurah"), a.optString("text")))
                }
            }
            file.delete()
        }
        val n = IslamicDb.importTafsir(c, edition, rows, checksum)
        val warn = if (IslamicCore.packIncomplete(n, IslamicCore.TAFSIR_EXPECTED))
            " ⚠ অসম্পূর্ণ: $n/${IslamicCore.TAFSIR_EXPECTED} আয়াতের তাফসির।" else ""
        return "$name ডাউনলোড শেষ: $n আয়াতের তাফসির।$warn এখন অফলাইনে চলবে।"
    }

    /** spa5k প্রতি-সূরা JSON: array অথবা {"ayahs":[...]} — (ayah, text) তালিকা */
    private fun parseTafsirSurahJson(json: String): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        val arr: JSONArray = try {
            JSONArray(json)
        } catch (_: Throwable) {
            JSONObject(json).optJSONArray("ayahs") ?: JSONArray()
        }
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            out.add(e.optInt("ayah") to e.optString("text"))
        }
        return out
    }

    private fun runBook(c: Context, job: Job, bookId: String): String {
        val idx = IslamicCore.bookPackIndex(bookId)
        if (idx < 0) throw IllegalArgumentException("অজানা বই: $bookId")
        val file = downloadFile(c, job, IslamicCore.BOOK_PACK_URL[idx],
            "book-${safeName(bookId)}.txt", 0, 1)
        val bytes = file.readBytes()
        val checksum = IslamicCore.sha256Hex(bytes)
        val chapters = IslamicCore.parseOpenItiBook(String(bytes, Charsets.UTF_8))
        if (chapters.isEmpty()) throw IllegalStateException("বই parse করা গেল না")
        val n = IslamicDb.importBook(c, bookId, chapters, checksum)
        file.delete()
        return "${IslamicCore.BOOK_PACK_BN[idx]} ডাউনলোড শেষ: $n অধ্যায় (শুধু আরবি; বাংলা অনুবাদ: Not Available)। এখন অফলাইনে চলবে।"
    }
}
