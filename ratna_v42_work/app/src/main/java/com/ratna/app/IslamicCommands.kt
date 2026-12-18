package com.ratna.app

import android.content.Context
import android.content.Intent

/**
 * বাংলা ইসলামিক ভয়েস/টেক্সট কমান্ড + RAG (আগে লোকাল DB, তারপর AI)।
 * বিদ্যমান command flow-তে ছোট hook: MainActivity.sendTyped, OfflineBrain, Persona prompt,
 * আর Live Voice-এর জন্য islamic_library টুল (Tools.dispatch)।
 */
object IslamicCommands {

    /**
     * কমান্ড বুঝলে কাজ করে বাংলা জবাব দেয়; না বুঝলে null (তখন আগের AI পথই চলবে)।
     * UI খুলতে হলে Activity context লাগে; service থেকে ডাকলে FLAG_NEW_TASK যোগ হয়।
     */
    fun handle(c: Context, raw: String): String? {
        val cmd = IslamicCore.parse(raw)
        if (cmd.type == IslamicCore.Cmd.NONE) return null
        return when (cmd.type) {
            IslamicCore.Cmd.OPEN_LIBRARY -> {
                openLibrary(c, null, 0, 0, null)
                "ইসলামিক লাইব্রেরি খুলে দিলাম। কুরআন, হাদিস, তাফসির ও তিলাওয়াত এখানে পাবেন।"
            }
            IslamicCore.Cmd.PLAY_SURAH -> {
                IslamicDb.ensureBundled(c)
                val ayah = if (cmd.ayah > 0) cmd.ayah else 1
                IslamicAudio.playSurah(c, cmd.surah, ayah)
                openLibrary(c, "reader", cmd.surah, ayah, null)
                "সূরা ${IslamicCore.SURAH_BN[cmd.surah - 1]} তিলাওয়াত শুরু করলাম" +
                    (if (cmd.ayah > 0) " $ayah নম্বর আয়াত থেকে" else "") +
                    "। ক্বারি: ${IslamicAudio.qariName()}।"
            }
            IslamicCore.Cmd.READ_SURAH -> {
                // রত্নার নিজের নির্বাচিত কণ্ঠে পাঠ (ক্বারির রেকর্ডিং নয়)
                IslamicDb.ensureBundled(c)
                val surah = resolveSurah(cmd.surah)
                if (surah == 0) {
                    "কোন সূরা পড়ব? যেমন বলুন: 'সূরা ফাতিহা বলো' বা 'সূরা ইয়াসিন পড়ে শোনাও'।"
                } else {
                    val startAyah = if (cmd.ayah > 0) cmd.ayah else 1
                    openLibrary(c, "reader", surah, startAyah, null)
                    readSurahAsync(c, surah, startAyah, cmd.mode ?: IslamicCore.VoiceMode.ARABIC)
                    val modeBn = when (cmd.mode) {
                        IslamicCore.VoiceMode.BOTH -> "আরবি ও বাংলা অর্থ দুটোই, আয়াত ধরে ধরে"
                        IslamicCore.VoiceMode.BENGALI -> "বাংলা অর্থ"
                        else -> "আরবি পাঠ"
                    }
                    "সূরা ${IslamicCore.SURAH_BN[surah - 1]} $modeBn পড়ছি" +
                        (if (cmd.ayah > 0) " $startAyah নম্বর আয়াত থেকে" else "") +
                        "। ${backendNote(c)} থামাতে বলুন 'থামো', পরের আয়াতে যেতে 'পরের আয়াত'।"
                }
            }
            IslamicCore.Cmd.READ_MEANING -> {
                IslamicDb.ensureBundled(c)
                val surah = resolveSurah(cmd.surah)
                if (surah == 0) {
                    "কোন সূরার অর্থ শুনতে চান? যেমন বলুন: 'সূরা ফাতিহার বাংলা অর্থ বলো'।"
                } else {
                    val startAyah = if (cmd.surah > 0) 1 else (IslamicAudio.current?.ayah ?: 1)
                    openLibrary(c, "reader", surah, startAyah, null)
                    readSurahAsync(c, surah, startAyah, IslamicCore.VoiceMode.BENGALI)
                    "সূরা ${IslamicCore.SURAH_BN[surah - 1]}-এর বাংলা অর্থ আয়াত ধরে ধরে পড়ছি। ${backendNote(c)}"
                }
            }
            IslamicCore.Cmd.AYAH_MEANING -> {
                IslamicDb.ensureBundled(c)
                val cur = IslamicAudio.current
                val surah = if (cmd.surah > 0) cmd.surah else cur?.surah ?: readerSurah()
                val ayah = if (cmd.ayah > 0) cmd.ayah else cur?.ayah ?: readerAyah()
                if (surah == 0 || ayah == 0) {
                    "কোন আয়াতের অর্থ শুনতে চান? যেমন বলুন: সূরা বাকারা ২৫৫ আয়াতের অর্থ শোনাও।"
                } else {
                    openLibrary(c, "reader", surah, ayah, null)
                    speakMeaningAsync(c, surah, ayah)
                    "সূরা ${IslamicCore.SURAH_BN[surah - 1]} $surah:$ayah আয়াতের অর্থ পড়ছি। ${backendNote(c)}"
                }
            }
            IslamicCore.Cmd.NEXT_AYAH -> {
                if (IslamicVoiceReader.isActive()) { IslamicVoiceReader.nextAyah(); "পরের আয়াত পড়ছি।" }
                else { IslamicAudio.next(c); "পরের আয়াত শোনাচ্ছি।" }
            }
            IslamicCore.Cmd.PREV_AYAH -> {
                if (IslamicVoiceReader.isActive()) { IslamicVoiceReader.prevAyah(); "আগের আয়াত পড়ছি।" }
                else { IslamicAudio.previous(c); "আগের আয়াত শোনাচ্ছি।" }
            }
            IslamicCore.Cmd.STOP_AUDIO -> {
                IslamicVoiceReader.stop()
                IslamicAudio.stop(c)
                "পড়া বন্ধ করে দিলাম।"
            }
            IslamicCore.Cmd.PAUSE_AUDIO -> {
                if (IslamicVoiceReader.pause()) "পাঠ থামিয়ে রেখেছি। আবার শুনতে বলুন 'পড়া চালাও'।"
                else { IslamicAudio.pause(); "থামিয়ে দিলাম। আবার চালাতে বলুন 'পড়া চালাও'।" }
            }
            IslamicCore.Cmd.RESUME_AUDIO -> {
                if (IslamicVoiceReader.resume()) "পাঠ আবার চালিয়ে দিলাম।"
                else { IslamicAudio.resume(c); "আবার চালিয়ে দিলাম।" }
            }
            IslamicCore.Cmd.HADITH -> {
                IslamicDb.ensureBundled(c)
                val coll = cmd.collection
                if (coll != null) {
                    val idx = IslamicCore.collIndex(coll)
                    val count = IslamicDb.hadithCount(c, coll)
                    openLibrary(c, "hadith", 0, 0, coll)
                    if (count > 0) {
                        speakHadithAsync(c, coll, cmd.query, cmd.mode)
                        "${IslamicCore.COLL_BN[idx]} খুলে দিলাম ($count entry আছে)।"
                    } else {
                        "${IslamicCore.COLL_BN[idx]} এখনো ডাউনলোড করা নেই, তাই হাদিস শোনাতে পারছি না। " +
                            "লাইব্রেরি খুলে দিলাম — সেখান থেকে একবার ডাউনলোড করলে অফলাইনে চলবে।"
                    }
                } else {
                    openLibrary(c, "hadith", 0, 0, "nawawi")
                    "হাদিসের পাতা খুলে দিলাম। কোন সংকলন চান বলুন — যেমন 'সহিহ বুখারির হাদিস শোনাও'।"
                }
            }
            IslamicCore.Cmd.OPEN_TAFSIR -> {
                openLibrary(c, "tafsir", cmd.surah, 0, null)
                if (cmd.speak) {
                    val spoken = speakTafsirAsync(c, cmd.surah)
                    if (spoken) "তাফসির পড়ে শোনাচ্ছি (ডাউনলোড করা edition থেকে; বাংলা তাফসির আগে)।"
                    else "তাফসিরের পাতা খুলে দিলাম। এখনো কোনো তাফসির pack ডাউনলোড করা নেই, তাই পড়ে শোনাতে পারছি না — " +
                        "বাংলা তাফসির ইবনে কাসিরসহ কয়েকটি pack পাতা থেকে ডাউনলোড করা যায়।"
                } else {
                    "তাফসিরের পাতা খুলে দিলাম। বাংলা তাফসির ইবনে কাসির, আহসানুল বায়ান, আল-মুখতাসারসহ " +
                        "আরবি ইবনে কাসির/তাবারি pack ডাউনলোড করা যায়।"
                }
            }
            IslamicCore.Cmd.SEARCH -> {
                openLibrary(c, "search", 0, 0, null, cmd.query)
                val found = try { ragContext(c, cmd.query) } catch (_: Throwable) { "" }
                if (found.isBlank())
                    "ইসলামিক লাইব্রেরিতে সার্চ খুলে দিলাম। লোকাল ভান্ডারে এই বিষয়ে সরাসরি উৎস পাওয়া যায়নি — " +
                        "হাদিস/তাফসির pack ডাউনলোড করা থাকলে সার্চে আরো ফল আসবে।"
                else "ইসলামিক লাইব্রেরিতে পাওয়া উৎস:\n$found"
            }
            IslamicCore.Cmd.OPEN_COLLECTION -> {
                IslamicDb.ensureBundled(c)
                val coll = cmd.collection ?: "nawawi"
                val idx = IslamicCore.collIndex(coll)
                val count = IslamicDb.hadithCount(c, coll)
                openLibrary(c, "hadith", 0, 0, coll)
                if (count > 0) "${IslamicCore.COLL_BN[idx]} খুলে দিলাম ($count entry, অফলাইন)।" +
                    if (!IslamicCore.COLL_HAS_BN[idx]) " বাংলা অনুবাদ: Not Available — শুধু আরবি মূল পাঠ আছে।" else ""
                else "${IslamicCore.COLL_BN[idx]} খুলে দিলাম, তবে এটি এখনো ডাউনলোড করা নেই। " +
                    "পাতা থেকে একবার ডাউনলোড করলে অফলাইনে চলবে।" +
                    if (!IslamicCore.COLL_HAS_BN[idx]) " বাংলা অনুবাদ: Not Available — আরবি মূল পাঠই নামবে।" else ""
            }
            IslamicCore.Cmd.NEXT_HADITH -> stepHadith(c, cmd.collection, +1)
            IslamicCore.Cmd.PREV_HADITH -> stepHadith(c, cmd.collection, -1)
            IslamicCore.Cmd.REPEAT -> {
                val last = try { IslamicDb.lastHadith(c) } catch (_: Throwable) { null }
                when {
                    IslamicVoiceReader.isActive() || IslamicVoiceReader.hasLast() -> {
                        IslamicVoiceReader.repeat(c)
                        "আবার পড়ছি: ${IslamicVoiceReader.title()}।"
                    }
                    last != null -> { speakHadith(c, last, null); "আবার শোনাচ্ছি: ${last.titleBn}।" }
                    IslamicAudio.current != null -> { IslamicAudio.replay(c); "আবার তিলাওয়াত শোনাচ্ছি।" }
                    else -> "আগে কিছু পড়া/শোনা হয়নি। বলুন যেমন: 'সূরা ফাতিহা বলো' বা 'রিয়াদুস সালিহিন খুলে দাও'।"
                }
            }
            IslamicCore.Cmd.NONE -> null
        }
    }

    private fun openLibrary(c: Context, page: String?, surah: Int, ayah: Int, collection: String?,
                            query: String? = null) {
        try {
            val i = Intent(c, IslamicLibraryActivity::class.java)
            if (page != null) i.putExtra("page", page)
            if (surah > 0) i.putExtra("surah", surah)
            if (ayah > 0) i.putExtra("ayah", ayah)
            if (collection != null) i.putExtra("collection", collection)
            if (!query.isNullOrBlank()) i.putExtra("query", query)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            c.startActivity(i)
        } catch (_: Throwable) { }
    }

    /** পাঠ কোন কণ্ঠে যাবে তার সৎ বিবরণ (Live নির্বাচিত কণ্ঠ বনাম ফোন-TTS) */
    private fun backendNote(c: Context): String =
        if (RatnaLiveService.isLiveReady())
            "আমার নির্বাচিত Live কণ্ঠে (${Prefs.liveVoice(c)}) পড়ছি।"
        else
            "Live Voice চালু নেই, তাই নির্বাচিত ছেলে/মেয়ে পছন্দ অনুযায়ী ফোনের কণ্ঠে পড়ছি; " +
                "Live চালু করলে আমার নিজের কণ্ঠে শুনবেন।"

    private fun readerSurah(): Int =
        IslamicVoiceReader.currentRef().substringBefore(':').toIntOrNull() ?: 0

    private fun readerAyah(): Int =
        IslamicVoiceReader.currentRef().substringAfter(':', "").toIntOrNull() ?: 0

    /** সূরা নির্দিষ্ট না থাকলে চলমান তিলাওয়াত/পাঠের সূরা */
    private fun resolveSurah(cmdSurah: Int): Int = when {
        cmdSurah in 1..114 -> cmdSurah
        IslamicAudio.current != null -> IslamicAudio.current!!.surah
        else -> readerSurah()
    }

    /** পুরো সূরা (বা নির্দিষ্ট আয়াত থেকে) রত্নার কণ্ঠে আয়াত ধরে ধরে পড়া */
    private fun readSurahAsync(c: Context, surah: Int, startAyah: Int, mode: IslamicCore.VoiceMode) {
        val app = c.applicationContext
        IslamicDb.io.execute {
            if (!IslamicDb.quranReady(app)) IslamicDb.importBundled(app)
            val ayahs = IslamicDb.ayahsOfSurah(app, surah)
                .filter { it.ayah >= startAyah }
            if (ayahs.isEmpty()) {
                RatnaState.system("কুরআনের পাঠ পাওয়া যায়নি, তাই পড়তে পারছি না। লাইব্রেরি খুলে আবার চেষ্টা করুন।")
                return@execute
            }
            IslamicDb.touchRecent(app, "surah", surah.toString(),
                "সূরা ${IslamicCore.SURAH_BN[surah - 1]} ($surah)")
            val intro = "সূরা ${IslamicCore.SURAH_BN[surah - 1]}" +
                (if (startAyah > 1) ", $startAyah নম্বর আয়াত থেকে" else "") + "।"
            val segments = IslamicCore.surahSegments(
                ayahs.map { arrayOf(it.arabic, it.bengali, it.ref) }, mode, intro)
            IslamicVoiceReader.start(app, segments,
                "সূরা ${IslamicCore.SURAH_BN[surah - 1]}")
        }
    }

    private fun speakMeaningAsync(c: Context, surah: Int, ayah: Int) {
        val app = c.applicationContext
        IslamicDb.io.execute {
            if (!IslamicDb.quranReady(app)) IslamicDb.importBundled(app)
            val a = IslamicDb.ayah(app, surah, ayah)
            if (a == null) {
                RatnaState.system("আয়াতটি পাওয়া যায়নি, তাই অর্থ পড়তে পারছি না।")
                return@execute
            }
            IslamicDb.touchRecent(app, "ayah", a.ref, a.titleBn)
            val segments = IslamicCore.surahSegments(
                listOf(arrayOf(a.arabic, a.bengali, a.ref)),
                IslamicCore.VoiceMode.BENGALI, "${a.titleBn}। অর্থ:")
            IslamicVoiceReader.start(app, segments, a.titleBn)
        }
    }

    private fun speakHadithAsync(c: Context, collection: String, query: String,
                                 mode: IslamicCore.VoiceMode?) {
        val app = c.applicationContext
        IslamicDb.io.execute {
            val found = IslamicDb.searchHadith(app, query, collection, 1).firstOrNull()
                ?: IslamicDb.hadithList(app, collection, 1, 0).firstOrNull()
            if (found == null) {
                RatnaState.system("হাদিস পাওয়া যায়নি, তাই পড়তে পারছি না।")
                return@execute
            }
            startHadithReading(app, found, mode)
        }
    }

    private fun speakHadith(c: Context, h: IslamicDb.Hadith, mode: IslamicCore.VoiceMode?) {
        val app = c.applicationContext
        IslamicDb.io.execute { startHadithReading(app, h, mode) }
    }

    private fun startHadithReading(app: Context, h: IslamicDb.Hadith, mode: IslamicCore.VoiceMode?) {
        IslamicDb.touchRecent(app, "hadith", h.ref, h.titleBn)
        val segments = IslamicCore.hadithSegments(
            h.titleBn, IslamicCore.gradeLabelBn(h.grades), h.arabic, h.bengali, mode)
        IslamicVoiceReader.start(app, segments, h.titleBn)
    }

    /** পরের/আগের হাদিস: শেষ পড়া হাদিস থেকে এগোয়/পেছোয় */
    private fun stepHadith(c: Context, collection: String?, dir: Int): String {
        IslamicDb.ensureBundled(c)
        val last = try { IslamicDb.lastHadith(c) } catch (_: Throwable) { null }
        val coll = collection ?: last?.collection
            ?: return "কোন সংকলনের হাদিস? আগে বলুন যেমন: 'রিয়াদুস সালিহিন খুলে দাও' বা 'সহিহ বুখারির হাদিস শোনাও'।"
        val idx = IslamicCore.collIndex(coll)
        val name = if (idx >= 0) IslamicCore.COLL_BN[idx] else coll
        if (IslamicDb.hadithCount(c, coll) == 0) {
            openLibrary(c, "hadith", 0, 0, coll)
            return "$name এখনো ডাউনলোড করা নেই, তাই হাদিস শোনাতে পারছি না। লাইব্রেরি খুলে দিলাম — ডাউনলোড করলে অফলাইনে চলবে।"
        }
        val base = if (last != null && last.collection == coll) last.number else if (dir > 0) 0.0 else Double.MAX_VALUE
        val next = if (dir > 0) IslamicDb.hadithNext(c, coll, base)
            else IslamicDb.hadithPrev(c, coll, base)
        if (next == null) {
            return if (dir > 0) "$name-এর শেষ হাদিসে পৌঁছে গেছেন, পরের হাদিস নেই।"
            else "$name-এর প্রথম হাদিসে আছেন, আগের হাদিস নেই।"
        }
        openLibrary(c, "hadith", 0, 0, coll)
        speakHadith(c, next, null)
        return "${if (dir > 0) "পরের" else "আগের"} হাদিস শোনাচ্ছি: ${next.titleBn}" +
            if (next.bookName.isNotBlank()) " (অধ্যায়: ${next.bookName})" else "" +
            "। মান: ${IslamicCore.gradeLabelBn(next.grades)}।"
    }

    /** ডাউনলোড করা তাফসির থেকে বর্তমান/শেষ আয়াতের তাফসির রত্নার কণ্ঠে শোনায়; না থাকলে false */
    private fun speakTafsirAsync(c: Context, surahHint: Int): Boolean {
        val cur = IslamicAudio.current
        val surah = when {
            surahHint in 1..114 -> surahHint
            cur != null -> cur.surah
            else -> 1
        }
        val ayah = if (cur != null && cur.surah == surah) cur.ayah else 1
        // বাংলা edition আগে
        val found = IslamicCore.TAFSIR_ID.firstNotNullOfOrNull { ed ->
            IslamicDb.tafsir(c, ed, surah, ayah)?.let { ed to it }
        } ?: return false
        val (edition, text) = found
        val name = IslamicCore.TAFSIR_BN[IslamicCore.tafsirIndex(edition)]
        val app = c.applicationContext
        val arabicEdition = edition.startsWith("ar")
        val lang = if (arabicEdition) "ar" else "bn"
        // লম্বা তাফসির অংশে অংশে (প্রায় ৪০০ অক্ষর) — একসঙ্গে পুরোটা নয়
        val chunks = text.take(4000).chunked(400)
        val segments = ArrayList<IslamicCore.VoiceSegment>()
        segments.add(IslamicCore.VoiceSegment("bn",
            "$name। সূরা ${IslamicCore.SURAH_BN[surah - 1]} $surah:$ayah আয়াতের তাফসির:", "", 0))
        chunks.forEachIndexed { i, chunk ->
            segments.add(IslamicCore.VoiceSegment(lang, chunk, "$surah:$ayah", i + 1))
        }
        IslamicVoiceReader.start(app, segments, "তাফসির $surah:$ayah")
        return true
    }

    /**
     * Live Voice টুল (islamic_library)।
     * play_surah = ক্বারির রেকর্ডিং (Library player); read_surah = রত্নার নিজের
     * নির্বাচিত Live কণ্ঠে পাঠ (mode: arabic/bengali/both)। দুটো আলাদা কাজ।
     */
    fun tool(c: Context, action: String, surah: Int, ayah: Int, collection: String,
             query: String, mode: String = ""): String {
        val voiceMode = when (mode.lowercase()) {
            "arabic", "ar" -> IslamicCore.VoiceMode.ARABIC
            "bengali", "bn", "bangla" -> IslamicCore.VoiceMode.BENGALI
            "both" -> IslamicCore.VoiceMode.BOTH
            else -> IslamicCore.voiceModeOf(query)
        }
        return when (action) {
            "open" -> { openLibrary(c, null, 0, 0, null); "ইসলামিক লাইব্রেরি খোলা হয়েছে" }
            "play_surah" -> {
                val s = if (surah in 1..114) surah else IslamicCore.surahByName(query)
                if (s == 0) "কোন সূরা বুঝতে পারিনি"
                else {
                    IslamicDb.ensureBundled(c)
                    IslamicAudio.playSurah(c, s, if (ayah > 0) ayah else 1)
                    openLibrary(c, "reader", s, ayah, null)
                    "সূরা ${IslamicCore.SURAH_BN[s - 1]} তিলাওয়াত শুরু হয়েছে, ক্বারি ${IslamicAudio.qariName()}"
                }
            }
            "read_surah" -> {
                val s = if (surah in 1..114) surah else IslamicCore.surahByName(query)
                if (s == 0) "কোন সূরা বুঝতে পারিনি"
                else {
                    IslamicDb.ensureBundled(c)
                    openLibrary(c, "reader", s, if (ayah > 0) ayah else 1, null)
                    readSurahAsync(c, s, if (ayah > 0) ayah else 1,
                        voiceMode ?: IslamicCore.VoiceMode.ARABIC)
                    "রত্নার নিজের কণ্ঠে পাঠ শুরু হচ্ছে: সূরা ${IslamicCore.SURAH_BN[s - 1]} " +
                        "(${voiceMode ?: IslamicCore.VoiceMode.ARABIC})। আর কিছু বলো না, পাঠ নিজে থেকেই চলবে।"
                }
            }
            "meaning" -> {
                val s = if (surah in 1..114) surah else IslamicCore.surahByName(query)
                if (s == 0) "কোন সূরা/আয়াত বুঝতে পারিনি"
                else if (ayah > 0) {
                    speakMeaningAsync(c, s, ayah)
                    "অর্থ পড়া হচ্ছে: সূরা ${IslamicCore.SURAH_BN[s - 1]} $s:$ayah। আর কিছু বলো না।"
                } else {
                    IslamicDb.ensureBundled(c)
                    readSurahAsync(c, s, 1, IslamicCore.VoiceMode.BENGALI)
                    "সূরা ${IslamicCore.SURAH_BN[s - 1]}-এর বাংলা অর্থ আয়াত ধরে পড়া হচ্ছে। আর কিছু বলো না।"
                }
            }
            "hadith" -> {
                val coll = collection.ifBlank { IslamicCore.collByName(query) ?: "nawawi" }
                val count = IslamicDb.hadithCount(c, coll)
                openLibrary(c, "hadith", 0, 0, coll)
                if (count > 0) {
                    speakHadithAsync(c, coll, query, voiceMode)
                    "হাদিস খোলা হয়েছে: $coll ($count entry)"
                } else "এই সংকলন ($coll) ডাউনলোড করা নেই; লাইব্রেরি খোলা হয়েছে ডাউনলোডের জন্য"
            }
            "next_hadith" -> stepHadith(c, collection.ifBlank { null }, +1)
            "prev_hadith" -> stepHadith(c, collection.ifBlank { null }, -1)
            "repeat" -> {
                val last = try { IslamicDb.lastHadith(c) } catch (_: Throwable) { null }
                when {
                    IslamicVoiceReader.isActive() || IslamicVoiceReader.hasLast() -> {
                        IslamicVoiceReader.repeat(c); "আবার পড়া হচ্ছে: ${IslamicVoiceReader.title()}"
                    }
                    last != null -> { speakHadith(c, last, voiceMode); "আবার শোনানো হচ্ছে: ${last.titleBn}" }
                    else -> { IslamicAudio.replay(c); "আবার তিলাওয়াত" }
                }
            }
            "open_collection" -> {
                val coll = collection.ifBlank { IslamicCore.collByName(query) ?: "nawawi" }
                openLibrary(c, "hadith", 0, 0, coll)
                val count = IslamicDb.hadithCount(c, coll)
                if (count > 0) "সংকলন খোলা হয়েছে: $coll ($count entry)"
                else "সংকলন ($coll) ডাউনলোড করা নেই; লাইব্রেরি খোলা হয়েছে ডাউনলোডের জন্য"
            }
            "tafsir" -> if (speakTafsirAsync(c, surah)) "তাফসির শোনানো হচ্ছে"
                else { openLibrary(c, "tafsir", surah, 0, null); "তাফসির pack ডাউনলোড করা নেই; তাফসির পাতা খোলা হয়েছে" }
            "stop" -> { IslamicVoiceReader.stop(); IslamicAudio.stop(c); "পড়া বন্ধ করা হয়েছে" }
            "pause" -> if (IslamicVoiceReader.pause()) "পাঠ থামিয়ে রাখা হয়েছে"
                else { IslamicAudio.pause(); "তিলাওয়াত থামানো হয়েছে" }
            "resume" -> if (IslamicVoiceReader.resume()) "পাঠ আবার চালু হয়েছে"
                else { IslamicAudio.resume(c); "তিলাওয়াত আবার চালু হয়েছে" }
            "next" -> if (IslamicVoiceReader.isActive()) { IslamicVoiceReader.nextAyah(); "পরের আয়াত পড়া হচ্ছে" }
                else { IslamicAudio.next(c); "পরের আয়াত" }
            "previous" -> if (IslamicVoiceReader.isActive()) { IslamicVoiceReader.prevAyah(); "আগের আয়াত পড়া হচ্ছে" }
                else { IslamicAudio.previous(c); "আগের আয়াত" }
            "search" -> ragContext(c, query).ifBlank { "লোকাল ইসলামিক DB-তে এই বিষয়ে কিছু পাওয়া যায়নি" }
            else -> "অজানা action: $action"
        }
    }
    /** লোকাল DB থেকে reference-সহ উৎস-পাঠ (RAG context); না পেলে খালি */
    fun ragContext(c: Context, query: String): String {
        if (!IslamicCore.isIslamicQuestion(query) && IslamicCore.searchTerms(query).isEmpty()) return ""
        return try {
            if (!IslamicDb.quranReady(c)) {
                IslamicDb.ensureBundled(c)
                return ""
            }
            val sb = StringBuilder()
            val ayahs = IslamicDb.searchAyahs(c, query, 4)
            for (a in ayahs) {
                sb.append("- কুরআন ${a.titleBn} (জুয ${a.juz}): ${a.arabic}\n  বাংলা অর্থ (মুহিউদ্দীন খান): ${a.bengali}\n")
            }
            val hadiths = IslamicDb.searchHadith(c, query, null, 4)
            for (h in hadiths) {
                sb.append("- ${h.titleBn}")
                if (h.bookName.isNotBlank()) sb.append(" (অধ্যায়: ${h.bookName})")
                sb.append(" [মান: ${IslamicCore.gradeLabelBn(h.grades)}")
                if (h.grades.isNotBlank()) sb.append(" — ${h.grades}")
                sb.append("]: ")
                if (h.bengali.isNotBlank()) sb.append(h.bengali.take(600))
                else if (h.arabic.isNotBlank()) sb.append(h.arabic.take(600))
                sb.append("\n")
            }
            val tafsirs = IslamicDb.searchTafsir(c, query, 2)
            for (t in tafsirs) {
                val edName = IslamicCore.tafsirIndex(t.edition)
                    .let { if (it >= 0) IslamicCore.TAFSIR_BN[it] else t.edition }
                sb.append("- তাফসির ($edName) সূরা ${IslamicCore.SURAH_BN[t.surah - 1]} ${t.surah}:${t.ayah}: ")
                    .append(t.text.take(500)).append("\n")
            }
            sb.toString().trim()
        } catch (_: Throwable) { "" }
    }
}

/**
 * RAG: ইসলাম-বিষয়ক প্রশ্নে আগে লোকাল DB থেকে আসল পাঠ খুঁজে AI prompt-এ reference-সহ দেওয়া হয়।
 * DB-তে না থাকলে AI-কে স্পষ্ট বলতে নির্দেশ থাকে যে উৎস পাওয়া যায়নি — আয়াত/হাদিস বানানো নিষেধ।
 */
object IslamicRag {

    /** Persona prompt-এ যোগ করার ব্লক; ইসলামিক প্রশ্ন না হলে খালি */
    fun promptBlock(c: Context): String {
        val lastUser = try {
            ChatStore.recent(c, 6).lastOrNull { it.role == "user" }?.text.orEmpty()
        } catch (_: Throwable) { "" }
        if (lastUser.isBlank() || !IslamicCore.isIslamicQuestion(lastUser)) return ""
        val ctx = IslamicCommands.ragContext(c, lastUser)
        return """

ইসলামিক জ্ঞান-ভান্ডার (Ratna Islamic Library, লোকাল DB):
- ইসলাম-বিষয়ক উত্তরে আগে নিচের লোকাল উৎস ব্যবহার করো এবং প্রতিটি দাবির সঙ্গে সূত্র দাও (সূরা:আয়াত / সংকলন ও হাদিস নম্বর)।
- কুরআনের আয়াত বা হাদিসের পাঠ নিজে বানাবে না; নিচে যা আছে শুধু সেটাই উদ্ধৃত করবে। নিচে উৎস না থাকলে স্পষ্ট বলবে লোকাল ভান্ডারে পাওয়া যায়নি, তারপর সাধারণ জ্ঞান থেকে সতর্কভাবে উত্তর দেবে — বানানো reference দেবে না।
ইসলামিক লাইব্রেরির বই-তালিকা: মিশকাতুল মাসাবিহ, রিয়াদুস সালিহিন, আল-আদাবুল মুফরাদ আরবি মূল পাঠ download pack হিসেবে আছে (বাংলা অনুবাদ Not Available); বাংলা তাফসির ইবনে কাসিরসহ তাফসির pack আছে। কোনো বই অ্যাপে না থাকলে সেটা স্পষ্ট বলবে, আছে বলে দাবি করবে না।
- হাদিসের মান আলাদা করে বলবে: সহিহ / হাসান / দঈফ / অজানা (grading উৎসে না থাকলে অজানা); মতভেদ থাকলে দুই মতই নিরপেক্ষভাবে বলবে, এক পক্ষকে চূড়ান্ত বলে চাপিয়ে দেবে না।
- লোকাল ভান্ডারে উৎস না থাকলে ঠিক এভাবে বলবে: "লোকাল ইসলামিক ভান্ডারে এই বিষয়ে তথ্য পাওয়া যায়নি।" তারপর প্রয়োজনে সাধারণ জ্ঞান থেকে সতর্ক উত্তর দেবে।
- আঞ্চলিক ভাষা চালু থাকলে উত্তর সেই ভাষাতেই দেবে, কিন্তু আরবি পাঠ ও reference অপরিবর্তিত রাখবে।
${if (ctx.isBlank()) "(এই প্রশ্নে লোকাল DB-তে মিল পাওয়া যায়নি — উৎস unavailable বলে স্পষ্ট জানাবে।)" else "লোকাল উৎস:\n$ctx"}
""".trimIndent()
    }
}
