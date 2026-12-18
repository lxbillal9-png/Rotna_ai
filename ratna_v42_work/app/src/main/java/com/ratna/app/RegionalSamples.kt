package com.ratna.app

import android.content.Context
import org.json.JSONObject

/** একটি আঞ্চলিক নমুনা। verified কেবল নেটিভ-পর্যালোচনার পর true হতে পারে (source = native_reviewed)। */
data class RegionalSample(
    val id: String,
    val category: String,
    val regional: String,
    val standard: String,
    val english: String,
    val intent: String,
    val altSpellings: List<String>,
    val confidence: String,
    val verificationStatus: String,
    val verified: Boolean,
    val source: String,
    val group: String?,
    val turn: Int?,
    val cmdTool: String?,
    val cmdArgs: JSONObject?
)

class RegionalSampleSet(
    val language: String,
    val samples: List<RegionalSample>,
    val variants: Map<String, String>,
    val sttHints: List<String>
)

/** Context-মুক্ত বিশুদ্ধ যুক্তি — JVM ইউনিট টেস্টে সরাসরি চালানো যায়। */
object RegionalSampleCore {

    private val SPLIT = Regex("[\\s\\p{Punct}।?!,]+")
    private val STOP = setOf("এ", "কে", "র", "না", "তো", "ও", "এর", "যে", "কী", "কি")

    fun parse(json: String): RegionalSampleSet {
        val j = JSONObject(json)
        val vars = HashMap<String, String>()
        j.optJSONObject("variants")?.let { v -> for (k in v.keys()) vars[k] = v.optString(k) }
        val hints = ArrayList<String>()
        j.optJSONArray("stt_hints")?.let { a -> for (i in 0 until a.length()) { val s = a.optString(i); if (s.isNotBlank()) hints.add(s) } }
        val out = ArrayList<RegionalSample>()
        val arr = j.optJSONArray("samples")
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val alts = ArrayList<String>()
            o.optJSONArray("alt_spellings")?.let { a -> for (k in 0 until a.length()) alts.add(a.optString(k)) }
            val cmd = o.optJSONObject("command")
            out.add(RegionalSample(
                id = o.optString("id"), category = o.optString("category"), regional = o.optString("regional"),
                standard = o.optString("standard"), english = o.optString("english"), intent = o.optString("intent"),
                altSpellings = alts, confidence = o.optString("confidence", "low"),
                verificationStatus = o.optString("verification_status", "unverified"),
                verified = o.optBoolean("verified", false), source = o.optString("source"),
                group = if (o.isNull("group")) null else o.optString("group"),
                turn = if (o.isNull("turn")) null else o.optInt("turn"),
                cmdTool = cmd?.optString("tool")?.takeIf { it.isNotBlank() },
                cmdArgs = cmd?.optJSONObject("args")
            ))
        }
        return RegionalSampleSet(j.optString("language"), out, vars, hints)
    }

    fun tokens(text: String): List<String> = text.lowercase().split(SPLIT).filter { it.isNotEmpty() }

    /** বানান-ভেদ (variants) প্রমিত রূপে এনে টোকেন তালিকা দেয় */
    fun normTokens(text: String, variants: Map<String, String>): List<String> =
        tokens(text).map { variants[it] ?: it }

    fun normalize(text: String, variants: Map<String, String>): String = normTokens(text, variants).joinToString(" ")

    /** শব্দ-মিল দিয়ে কাছাকাছি নমুনা (ফোন-কমান্ড বাদে)। কমপক্ষে ২টি অর্থবহ শব্দ মিলতে হবে। */
    fun retrieve(set: RegionalSampleSet, text: String, k: Int): List<RegionalSample> {
        val q = normTokens(text, set.variants).filter { it !in STOP }.toSet()
        if (q.size < 1) return emptyList()
        val scored = ArrayList<Pair<Int, RegionalSample>>()
        for (s in set.samples) {
            if (s.category == "phone") continue
            val st = normTokens(s.regional, set.variants).filter { it !in STOP }.toSet()
            val hit = q.count { it in st }
            if (hit >= 2) scored.add(Pair(hit, s))
        }
        return scored.sortedByDescending { it.first }.map { it.second }.take(k)
    }

    /** কথা হুবহু (বানান-ভেদসহ) কোনো phone-নমুনার সঙ্গে মিললে সেটি */
    fun commandSample(set: RegionalSampleSet, text: String): RegionalSample? {
        val q = normalize(text, set.variants)
        if (q.isEmpty()) return null
        for (s in set.samples) {
            if (s.cmdTool == null) continue
            if (normalize(s.regional, set.variants) == q) return s
            if (s.altSpellings.any { normalize(it, set.variants) == q }) return s
        }
        return null
    }

    fun duplicates(set: RegionalSampleSet): List<String> {
        val seen = HashMap<String, String>(); val dup = ArrayList<String>()
        for (s in set.samples) {
            val n = normalize(s.regional, emptyMap())
            val prev = seen[n]
            if (prev != null) dup.add("${s.id}=$prev") else seen[n] = s.id
        }
        return dup
    }

    fun okTextFor(tool: String, args: JSONObject?): String = when (tool) {
        "open_app" -> (args?.optString("name").orEmpty().ifBlank { "অ্যাপ" }) + " খুলছি।"
        "press" -> when (args?.optString("button")) { "back" -> "পেছনে গেলাম।"; "home" -> "হোমে এলাম।"; else -> "চাপলাম।" }
        "scroll" -> if (args?.optString("direction") == "up") "উপরে স্ক্রল করলাম।" else "নিচে স্ক্রল করলাম।"
        "tap_text" -> "ট্যাপ করলাম।"
        "type_text" -> "লিখলাম।"
        "read_screen" -> ""
        "open_url" -> "লিংক খুলছি।"
        else -> "করছি।"
    }
}

/** অ্যাসেট থেকে লোড + ক্যাশ। কোনো ত্রুটিতে null/খালি — ক্র্যাশ করে না। */
object RegionalSamples {
    private val cache = HashMap<String, RegionalSampleSet>()

    fun load(ctx: Context, id: String): RegionalSampleSet? {
        synchronized(cache) { cache[id]?.let { return it } }
        val set = try {
            ctx.applicationContext.assets.open("regional/samples_$id.json").bufferedReader(Charsets.UTF_8).use { RegionalSampleCore.parse(it.readText()) }
        } catch (_: Throwable) { null }
        if (set != null) synchronized(cache) { cache[id] = set }
        return set
    }

    /** শব্দ-বানান ভেদ + STT-হিন্ট — প্রম্পটে যায় */
    fun sttBlock(ctx: Context, id: String): String = try {
        val set = load(ctx, id)
        if (set == null) "" else {
            val sb = StringBuilder()
            if (set.variants.isNotEmpty()) sb.append("একই শব্দের ভিন্ন বানান/শোনা-রূপ (লেখা = আসল): ")
                .append(set.variants.entries.take(14).joinToString("; ") { it.key + " = " + it.value }).append('\n')
            if (set.sttHints.isNotEmpty()) sb.append("শোনা-বানানের সংকেত: ").append(set.sttHints.joinToString(" ")).append('\n')
            sb.toString().trim()
        }
    } catch (_: Throwable) { "" }

    /** ব্যবহারকারীর শেষ কথার কাছাকাছি পরিচিত (অযাচাইকৃত) নমুনা — বোঝার সহায়ক */
    fun relatedBlock(ctx: Context, id: String, userText: String): String = try {
        val set = load(ctx, id)
        val hits = if (set == null || userText.isBlank()) emptyList() else RegionalSampleCore.retrieve(set, userText, 3)
        if (hits.isEmpty()) "" else
            "[এই কথার কাছাকাছি পরিচিত নমুনা — অযাচাইকৃত, শুধু বোঝার সহায়ক; হুবহু নকল করবে না]: " +
                hits.joinToString(" | ") { it.regional + " ⇒ " + it.standard + " (" + it.intent + ")" }
    } catch (_: Throwable) { "" }

    /**
     * নির্বাচিত আঞ্চলিক ভাষার (Regional.selectedId — sylheti | barishal | chattogram) নমুনায় কথা হুবহু
     * (বানান-ভেদসহ) কোনো phone-নমুনার সঙ্গে মিললে সরাসরি PhoneCmd.Cmd। প্রমিত বাংলা বা না-মিললে null —
     * তখন PhoneCmd আগের পথে (Regional.commandRewrite + নিয়ম) চলে।
     * সফল-বার্তা V38-এর মতোই: dialect-এর তৈরি বাক্যাংশ ("opening"/"done"), না থাকলে প্রমিত বার্তা।
     */
    fun phoneCmdFor(ctx: Context, raw: String): PhoneCmd.Cmd? = try {
        val id = Regional.selectedId(ctx)
        val set = if (RegionalCore.isDialect(id)) load(ctx, id) else null
        val s = if (set == null) null else RegionalSampleCore.commandSample(set, raw)
        val tool = s?.cmdTool
        if (s == null || tool == null) null else {
            val args = JSONObject(s.cmdArgs?.toString() ?: "{}")
            val std = RegionalSampleCore.okTextFor(tool, args)
            val key = if (tool == "open_app" || tool == "open_url") "opening" else "done"
            val text = if (std.isEmpty()) "" else Regional.phrase(ctx, key, std)
            PhoneCmd.Cmd(tool, args, text)
        }
    } catch (_: Throwable) { null }
}
