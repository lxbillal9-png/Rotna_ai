package com.ratna.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.io.File

/**
 * রত্নার গান-মস্তিষ্ক: Singer Mode, "স্পষ্ট অনুরোধ ছাড়া গান নয়" পাহারা, মৌলিক লিরিক্স (Gemini), অনলাইন Singing Engine, প্লেব্যাক।
 *
 * - Singer Mode বন্ধ (ডিফল্ট) থাকলে কোনো গানের কমান্ডই গৃহীত হয় না।
 * - sing_song টুল শুধু তখনই চলে যখন ব্যবহারকারীর সবশেষ কথা/লেখায় গান-সংক্রান্ত শব্দ আছে (কোডে পাহারা; প্রম্পটের ওপর একা ভরসা নয়)।
 * - Live/চ্যাটের Gemini নিজে গান গায় না; গান শুধু এই পথে, আসল Singing Engine থেকে।
 */
object SingerBrain {

    @Volatile var status: String = "প্রস্তুত"
        private set
    @Volatile var busy = false
        private set
    /** Settings পাতা অবস্থা-বদলে নিজেকে আবার আঁকতে চাইলে এটি সেট করে (মূল থ্রেডে ডাকা হয়) */
    @Volatile var listener: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cancelGen = 0
    @Volatile private var lastServed = ""
    @Volatile private var lastServedAt = 0L

    private fun setStatus(s: String) { status = s; main.post { listener?.invoke() } }

    const val OFF_MSG = "Singer Mode বন্ধ আছে, তাই গান গাওয়া হবে না। ব্যবহারকারীকে ভদ্রভাবে বলো: \"Singer Mode বন্ধ আছে; সেটিংসের গানের সেটিংস থেকে চালু করলে গাইতে পারব।\" নিজে গান গেয়ো না, গুনগুন করো না।"

    private val ASK = Regex(
        "গান|গাও|গাই|গেয়ে|গাইব|গাইতে|গাইবে|সুর|গজল|সংগীত|সঙ্গীত|\\bsing|\\bsong|gaana|\\bgaan\\b|\\bgana\\b|lullaby|ghazal|\\bmelody|\\btune\\b|गाना|गाओ|गीत|गा\\s|गाइए|ग़ज़ल|ग़ज़ल",
        RegexOption.IGNORE_CASE
    )

    private fun norm(t: String) = t.lowercase().replace(Regex("\\s+"), " ").trim()

    /** ব্যবহারকারীর সবশেষ কথা (লাইভ বা চ্যাট — যেটা নতুন) */
    private fun lastUserText(c: Context): String {
        val live = RatnaLiveService.lastUserUtterance
        val liveAt = RatnaLiveService.lastUserUtteranceAt
        val chat = ChatStore.recent(c, 4).lastOrNull { it.role == "user" }
        return if (chat == null || liveAt > chat.ts) live else chat.text
    }

    /** ব্যবহারকারী কি স্পষ্টভাবে গান চেয়েছেন? */
    fun userAsked(c: Context): Boolean = ASK.containsMatchIn(lastUserText(c))

    fun enabled(c: Context) = Prefs.singerEnabled(c)
    fun configured(c: Context) = Prefs.singerKey(c).isNotBlank()

    // ---------------- প্রম্পট ----------------
    fun promptBlock(c: Context): String =
        if (!enabled(c))
            "গান: Singer Mode বন্ধ। কেউ গান গাইতে বললে ভদ্রভাবে বলো যে Singer Mode বন্ধ, সেটিংসের গানের সেটিংস থেকে চালু করলে গাইতে পারবে। কখনো নিজের কণ্ঠে গান গাইবে না, গুনগুন করবে না, কিছু সুর করে পড়বে না।"
        else
            "গান: Singer Mode চালু। ব্যবহারকারী স্পষ্টভাবে গান গাইতে/শোনাতে বললেই এই একই Gemini Live সেশনের AUDIO আউটপুটে সঙ্গে সঙ্গে সরাসরি গাওয়া শুরু করো। কোনো sing_song টুল, ElevenLabs, আলাদা গান-জেনারেশন, ফাইল ডাউনলোড বা পরে প্লেব্যাক ব্যবহার করবে না। বর্তমান Live সেশনে সেট করা voiceName-ই ব্যবহার করবে; অন্য TTS/কণ্ঠে বদলাবে না। গাওয়ার সময় কথা পড়ে শোনাবে না—সুর, তাল, পিচ ও গাওয়ার ভঙ্গিতে গাও; শুধু একক কণ্ঠ, কোনো বাদ্যযন্ত্র বা ব্যাকগ্রাউন্ড মিউজিক নয়। ব্যবহারকারী ভাষা না বললে তার কথার ভাষায় একটি ছোট সম্পূর্ণ মৌলিক গান বানিয়ে সঙ্গে সঙ্গে গাও; ভাষা/বিষয়/মেজাজ বললে তা অনুসরণ করো। নিজে থেকে কখনো গান শুরু করবে না। ব্যবহারকারী 'থামো/স্টপ/বন্ধ করো' বললে সঙ্গে সঙ্গে গান থামিয়ে সংক্ষিপ্তভাবে সাড়া দাও। কোনো পরিচিত কপিরাইটযুক্ত গান হুবহু গাইবে না; চাইলে একই সাধারণ মেজাজে নতুন মৌলিক গান গাও। যদি Live মডেল সুরে গাইতে না পারে, মিথ্যা দাবি করবে না—সোজা জানাবে যে এই সেশনে সরাসরি গান গাওয়া সম্ভব হয়নি।"

    // ---------------- কণ্ঠ-মিল ----------------
    private val VOICE_EN = mapOf(
        "তরুণ" to "youthful", "হালকা-হাওয়ার মতো" to "airy and light", "উষ্ণ" to "warm", "কোমল" to "gentle",
        "নরম" to "soft", "সহজ-সরল" to "simple and natural", "উজ্জ্বল" to "bright", "মসৃণ" to "smooth",
        "দৃঢ়" to "steady", "পরিষ্কার" to "clear", "চনমনে" to "lively", "সামনে-এগোনো" to "forward",
        "বন্ধুত্বপূর্ণ" to "friendly", "প্রাণবন্ত" to "vibrant", "ক্যাজুয়াল" to "casual", "চঞ্চল" to "playful",
        "পরিণত" to "mature", "গম্ভীর" to "deep", "শ্বাসমিশ্রিত" to "breathy"
    )

    /** বর্তমান কথার কণ্ঠের স্বভাব থেকে গানের কণ্ঠের ইংরেজি বর্ণনা (আনুমানিক মিল — একই কণ্ঠ নয়) */
    fun voiceTags(c: Context): List<String> {
        val v = Prefs.voice(c)
        val adj = VOICE_EN[Prefs.VOICE_STYLE[v] ?: ""] ?: "natural"
        val style = when (Prefs.singerStyle(c)) {
            1 -> listOf("bright", "joyful", "lively")
            2 -> listOf("deep", "emotional", "heartfelt")
            else -> listOf("sweet", "gentle", "soft")
        }
        return listOf("$adj female voice") + style
    }

    fun voiceMatchNote(c: Context): String {
        val v = Prefs.voice(c)
        return if (v in Prefs.MALE_VOICES)
            "বর্তমান কণ্ঠ ($v) পুরুষকণ্ঠ; গান নারীকণ্ঠেই হবে — মিলবে না"
        else "বর্তমান কণ্ঠ ($v)-এর স্বভাব অনুযায়ী আনুমানিক মিল — হুবহু একই কণ্ঠ নয়"
    }

    private val BASE_POS = listOf(
        "a cappella", "solo female vocalist", "unaccompanied voice only", "natural human singing",
        "expressive emotional vocal", "accurate pitch and steady rhythm", "intimate dry studio vocal"
    )
    private val NEG = listOf(
        "background music", "instrumental accompaniment", "drums", "percussion", "bass", "guitar", "piano",
        "synthesizer", "strings", "orchestra", "beat", "backing vocals", "choir", "male vocals", "spoken word"
    )

    // ---------------- লিরিক্স (মৌলিক, Gemini দিয়ে) ----------------
    private class Lyrics(val title: String, val language: String, val tags: List<String>, val verse1: List<String>,
                         val chorus: List<String>, val verse2: List<String>, val bridge: List<String>)

    private fun strList(a: org.json.JSONArray?): List<String> {
        if (a == null) return emptyList()
        return (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() }.map { it.take(200) }
    }

    private fun writeLyrics(c: Context, lang: String, genre: String, mood: String, theme: String, strict: Boolean): Lyrics {
        val langRule = if (lang.isBlank())
            "Language: pick ANY one language and country/regional style at random (for example Bengali, Hindi, English, Spanish, Arabic, Japanese, Korean, Tamil, Portuguese), and write the lyrics in that language's native script."
        else "Language: $lang. Write the lyrics in that language's native script (for Bengali use Bengali script)."
        val extra = if (strict) " The previous attempt was rejected by a copyright filter: use only simple, generic, nature/emotion imagery; no proper nouns at all." else ""
        val prompt = """
You are a songwriter. Write ONE completely ORIGINAL song for a solo female vocalist singing a cappella (voice only).
Hard rules: never reproduce, quote, paraphrase or imitate any existing song, its lyrics or title; never mention or imitate any real artist, band or brand; no real people's names. Lines must be short (3 to 8 words), easy to sing, with natural rhyme and feeling.$extra
$langRule
Genre / regional style: ${genre.ifBlank { "choose one that suits the language" }}
Mood: ${mood.ifBlank { "sweet, tender, emotional" }}
Theme: ${theme.ifBlank { "choose a gentle, universal theme" }}
Return ONLY a JSON object, no markdown, exactly with these keys:
{"title": "...", "language": "language name in English", "style_tags": ["4 to 6 short English music-style tags, e.g. folk, soft pop, ghazal-inspired"], "verse1": ["4 lines"], "chorus": ["4 lines"], "verse2": ["4 lines"], "bridge": ["4 lines"]}
""".trimIndent()
        val raw = ChatEngine.generate(c, prompt, json = true)
        val txt = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val j = try { JSONObject(txt) } catch (_: Exception) {
            val a = txt.indexOf('{'); val b = txt.lastIndexOf('}')
            if (a >= 0 && b > a) JSONObject(txt.substring(a, b + 1)) else throw SingingEngine.SingErr("other", "লিরিক্স ঠিকভাবে তৈরি হয়নি")
        }
        val l = Lyrics(j.optString("title"), j.optString("language"), strList(j.optJSONArray("style_tags")).take(6),
            strList(j.optJSONArray("verse1")).take(6), strList(j.optJSONArray("chorus")).take(6),
            strList(j.optJSONArray("verse2")).take(6), strList(j.optJSONArray("bridge")).take(6))
        if (l.verse1.size < 2 || l.chorus.size < 2) throw SingingEngine.SingErr("other", "লিরিক্স অসম্পূর্ণ এসেছে")
        return l
    }

    private fun sectionsFor(c: Context, l: Lyrics): List<SingingEngine.Section> {
        val v1 = SingingEngine.Section("Verse 1", l.verse1)
        val ch = SingingEngine.Section("Chorus", l.chorus)
        val v2 = SingingEngine.Section("Verse 2", l.verse2.ifEmpty { l.verse1 })
        val br = SingingEngine.Section("Bridge", l.bridge.ifEmpty { l.chorus })
        return when (Prefs.singerLength(c)) {
            1 -> listOf(v1, ch, v2, ch)
            2 -> listOf(v1, ch, v2, ch, br, ch)
            else -> listOf(v1, ch)
        }
    }

    private fun userLyricsSections(text: String): List<SingingEngine.Section> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { it.take(200) }
        return lines.chunked(8).take(8).mapIndexed { i, ls -> SingingEngine.Section("Part ${i + 1}", ls) }
    }

    private fun plan(c: Context, title: String, secs: List<SingingEngine.Section>, genreTags: List<String>, langName: String): SingingEngine.Plan {
        val pos = ArrayList<String>(BASE_POS)
        pos.addAll(voiceTags(c))
        pos.addAll(genreTags)
        if (langName.isNotBlank()) pos.add("sung in $langName")
        return SingingEngine.Plan(title, secs, pos.distinct().take(16), NEG)
    }

    // ---------------- বাইরের প্রবেশপথ ----------------
    /** sing_song টুল (Live ও চ্যাট দুই জায়গা থেকে)। সঙ্গে সঙ্গে ফেরে; গান তৈরি হয় ব্যাকগ্রাউন্ড থ্রেডে। */
    fun requestSong(c: Context, a: JSONObject): String {
        if (!enabled(c)) return OFF_MSG
        if (!userAsked(c)) return "ব্যবহারকারী স্পষ্টভাবে গান গাইতে বলেননি, তাই গাওয়া হয়নি। গান শুরু করো না — স্বাভাবিক কথোপকথন চালাও। ব্যবহারকারী চাইলে নিজেই গান চাইবেন।"
        val asked = norm(lastUserText(c))
        if (asked == lastServed && SystemClock.elapsedRealtime() - lastServedAt < 120_000)
            return "এই অনুরোধে গান আগেই দেওয়া হয়েছে। নতুন করে স্পষ্টভাবে বললে তবেই আবার গাইবে।"
        if (SongPlayer.isPlaying()) return "একটি গান এখন বাজছে। আগে থামাতে (stop_singing) হবে, নতুন গান তারপর।"
        if (busy) return "আরেকটি গান তৈরি হচ্ছে, একটু অপেক্ষা করতে বলো।"
        if (!configured(c)) return "Singing Engine-এর API Key দেওয়া নেই। ব্যবহারকারীকে বলো: সেটিংস > গানের সেটিংসে Singing API Key বসাতে হবে। নিজে গান গেয়ো না।"
        if (!AdminSession.online(c)) return "ইন্টারনেট নেই, তাই গান তৈরি সম্ভব নয়। নিজে গান গেয়ো না।"

        var lang = a.optString("language").trim()
        if (lang.isBlank()) lang = Prefs.SINGER_LANG_EN[Prefs.singerLang(c)]
        val genre = a.optString("genre").trim()
        val mood = a.optString("mood").trim()
        val theme = a.optString("theme").trim()
        val ownLyrics = a.optString("lyrics").trim()
        val source = a.optString("lyrics_source").trim().lowercase()
        if (ownLyrics.isNotEmpty() && source != "own" && source != "public_domain")
            return "ব্যবহারকারীর দেওয়া লিরিক্স তাঁর নিজের লেখা না পাবলিক-ডোমেইন — আগে জিজ্ঞেস করে নিশ্চিত হও, তারপর lyrics_source দিয়ে আবার টুল চালাও। কপিরাইটযুক্ত গানের লিরিক্স গাওয়া যাবে না।"

        lastServed = asked; lastServedAt = SystemClock.elapsedRealtime()
        busy = true
        val gen = ++cancelGen
        val app = c.applicationContext
        Thread { produce(app, gen, lang, genre, mood, theme, ownLyrics) }.apply { name = "Ratna-Singer"; isDaemon = true; start() }
        return "গান তৈরি শুরু হয়েছে (প্রায় এক-দুই মিনিট লাগতে পারে)। ব্যবহারকারীকে এক বাক্যে বলো: \"গান তৈরি করছি, একটু অপেক্ষা করুন।\" গান নিজে গেয়ো না, লিরিক্স পড়ে শুনিও না; তৈরি হলে অ্যাপ নিজেই বাজাবে।"
    }

    /** সেটিংসের "পরীক্ষা-গান" — ব্যবহারকারী নিজে বোতাম চেপেছেন, তাই স্পষ্ট অনুরোধ ধরা হয়; তবে Singer Mode ও Key লাগে */
    fun testSong(c: Context): String? {
        if (!enabled(c)) return "আগে Singer Mode চালু করুন।"
        if (!configured(c)) return "আগে Singing API Key দিন।"
        if (!AdminSession.online(c)) return "ইন্টারনেট নেই।"
        if (busy) return "আরেকটি গান তৈরি হচ্ছে।"
        if (SongPlayer.isPlaying()) return "একটি গান বাজছে — আগে থামান।"
        busy = true
        val gen = ++cancelGen
        val app = c.applicationContext
        Thread {
            val secs = listOf(SingingEngine.Section("Verse", listOf("আকাশ জুড়ে নরম আলো", "মনটা আজ হালকা ভালো")))
            finishJob(app, gen, plan(app, "Test", secs, listOf("soft folk"), "Bengali"))
        }.apply { name = "Ratna-Singer-Test"; isDaemon = true; start() }
        return null
    }

    private fun produce(c: Context, gen: Int, lang: String, genre: String, mood: String, theme: String, ownLyrics: String) {
        try {
            if (ownLyrics.isNotEmpty()) {
                // ব্যবহারকারীর নিজের/পাবলিক-ডোমেইন লিরিক্স — যেমন আছে তেমন গাওয়া হয়
                finishJob(c, gen, plan(c, "", userLyricsSections(ownLyrics), if (genre.isNotBlank()) listOf(genre) else emptyList(), lang))
                return
            }
            setStatus("মৌলিক লিরিক্স লেখা হচ্ছে…")
            fun build(strict: Boolean): SingingEngine.Plan {
                val l = writeLyrics(c, lang, genre, mood, theme, strict)
                return plan(c, l.title, sectionsFor(c, l), (listOf(genre) + l.tags).filter { it.isNotBlank() }, l.language.ifBlank { lang })
            }
            val p = build(false)
            if (gen != cancelGen) { cancelled(); return }
            finishJob(c, gen, p, retry = { build(true) })
        } catch (e: SingingEngine.SingErr) {
            fail(c, e.message ?: "গান তৈরি হয়নি")
        } catch (e: ChatEngine.HttpErr) {
            fail(c, "লিরিক্স লিখতে Gemini সাড়া দেয়নি — " + ChatEngine.friendly(e))
        } catch (e: java.io.IOException) {
            fail(c, "ইন্টারনেটে সংযোগ হয়নি")
        } catch (e: Throwable) {
            fail(c, "সমস্যা: " + (e.message ?: e.javaClass.simpleName).take(120))
        }
    }

    /** Singing Engine থেকে গান নামিয়ে বাজায়। policy-ত্রুটিতে retry থাকলে একবার নতুন লিরিক্সে আবার চেষ্টা। */
    private fun finishJob(c: Context, gen: Int, p0: SingingEngine.Plan, retry: (() -> SingingEngine.Plan)? = null): Boolean {
        var p = p0
        var retried = false
        val dir = File(c.cacheDir, "songs").apply { mkdirs() }
        cleanOld(dir)
        val file = File(dir, "song_${System.currentTimeMillis()}.mp3")
        while (true) {
            try {
                setStatus("গান তৈরি হচ্ছে (অনলাইন Singing Engine)…")
                SingingEngine.generate(c, p, file) { b -> setStatus("গান নামছে… ${b / 1024} KB") }
                break
            } catch (e: SingingEngine.SingErr) {
                if (e.kind == "policy" && retry != null && !retried) {
                    retried = true
                    try { p = retry() } catch (_: Throwable) { fail(c, e.message ?: "গান তৈরি হয়নি"); return false }
                    continue
                }
                fail(c, e.message ?: "গান তৈরি হয়নি"); return false
            } catch (e: Throwable) {
                fail(c, "সমস্যা: " + (e.message ?: e.javaClass.simpleName).take(120)); return false
            }
        }
        if (gen != cancelGen) { file.delete(); cancelled(); return false }
        // রত্না নিজে কথা বলছে হলে শেষ হওয়া পর্যন্ত অপেক্ষা (সর্বোচ্চ ২০ সেকেন্ড), যাতে দুই অডিও না মেশে
        var waited = 0
        while (RatnaState.phase == RatnaState.Phase.SPEAKING && !SongPlayer.isPlaying() && waited < 20000) { Thread.sleep(300); waited += 300 }
        if (gen != cancelGen) { file.delete(); cancelled(); return false }
        setStatus("গান বাজছে")
        RatnaState.system("• গান তৈরি — বাজছে (থামাতে অর্বে ছুঁন বা 'থামো' বলুন)")
        SongPlayer.play(c, file) { completed ->
            setStatus(if (completed) "গান শেষ হয়েছে" else "গান থামানো হয়েছে")
            file.delete()
        }
        busy = false
        return true
    }

    private fun cancelled() { setStatus("গান তৈরি বাতিল"); busy = false }

    private fun fail(c: Context, msg: String) {
        setStatus("ব্যর্থ: $msg")
        busy = false
        RatnaState.system("• গান তৈরি হয়নি: $msg")
        RatnaLiveService.instance?.pushText(
            "[গোপন সিস্টেম-নির্দেশ — এটি পড়ে শোনাবে না] গান তৈরি হয়নি: $msg — এক বাক্যে সংক্ষেপে কারণটা ব্যবহারকারীকে জানাও। নিজে গান গেয়ো না, গুনগুনও করো না।"
        )
    }

    private fun cleanOld(dir: File) {
        try { dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(2)?.forEach { it.delete() } } catch (_: Exception) { }
    }

    /** stop_singing টুল / চ্যাটের থামো */
    fun stop(c: Context): String {
        cancelGen++
        val was = SongPlayer.stop()
        val wasBusy = busy
        if (wasBusy) { busy = false; setStatus("গান তৈরি বাতিল") }
        return when {
            was -> "গান থামানো হয়েছে। এখন স্বাভাবিক কথোপকথন চলবে; এক-দুই শব্দে সাড়া দাও (যেমন 'ঠিক আছে')।"
            wasBusy -> "গান তৈরি বাতিল করা হয়েছে।"
            else -> "এখন কোনো গান চলছে না।"
        }
    }
}
