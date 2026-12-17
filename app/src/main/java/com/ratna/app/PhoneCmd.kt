package com.ratna.app

import android.content.Context
import org.json.JSONObject

/**
 * সরল ফোন-কমান্ডের দ্রুত পথ (বাংলা / Banglish / English): back, home, recents, scroll, read screen,
 * "open X" / "X খোলো" / "X kholo", লিংক খোলা, "click X", "type X"।
 * AI-কে না ডেকে সরাসরি Tools.run চালায় — তাই দ্রুত এবং বাড়তি কথা ছাড়া। বুঝতে না পারলে null (আগের AI পথে যায়)।
 * ফল সবসময় টুলের সত্য ফল থেকে — সফলতা বানিয়ে বলা হয় না।
 */
object PhoneCmd {

    private val FILLERS = setOf("koro", "করো", "kore", "করে", "dao", "দাও", "den", "দিন", "din", "please", "pls", "plz", "ektu", "একটু",
        "jao", "যাও", "tumi", "তুমি", "ratna", "রত্না", "ar", "আর")
    private val BACK = setOf("back", "go back", "press back", "peche", "pechone", "peche jao", "pechone jao", "পেছনে", "পেছনে যাও", "পিছনে যাও",
        "পিছনে", "ফিরে যাও", "ব্যাক", "back jao", "পিছে")
    private val HOME = setOf("home", "go home", "press home", "home screen", "হোম", "হোম স্ক্রিন", "হোমে যাও", "হোমে", "home e", "home screen e",
        "হোম এ", "হোম স্ক্রিনে")
    private val RECENTS = setOf("recents", "recent apps", "recent", "রিসেন্ট", "রিসেন্ট অ্যাপ", "রিসেন্ট অ্যাপস")
    private val SCROLL_DOWN = setOf("scroll down", "scroll", "scroll niche", "niche scroll", "নিচে স্ক্রল", "নিচে নামো", "স্ক্রল", "নিচে", "niche",
        "scroll nich", "স্ক্রল ডাউন")
    private val SCROLL_UP = setOf("scroll up", "upore scroll", "scroll upore", "উপরে স্ক্রল", "উপরে", "upore", "স্ক্রল আপ", "উপরে ওঠো")
    private val READ = setOf("read screen", "read the screen", "screen read", "screen poro", "screen por", "স্ক্রিন পড়ো", "স্ক্রিন পড়",
        "স্ক্রিনে কী আছে", "স্ক্রিনে কি আছে", "screen e ki ache", "screen e ki", "screen dekho", "স্ক্রিন দেখো")
    private val OPEN_PRE = setOf("open", "launch", "ওপেন")
    private val OPEN_POST = setOf("kholo", "khulo", "kholen", "kholun", "খোলো", "খুলো", "খুলুন", "খুলে", "ওপেন", "open", "opn", "খুল")
    private val CLICK_W = setOf("click", "tap", "ক্লিক", "ট্যাপ", "চাপ", "chap", "tip", "টিপ")
    private val NAME_BLOCK = setOf("chat", "er", "ke", "theke", "এর", "কে", "চ্যাট", "call", "কল", "me", "e", "te")

    private fun norm(raw: String): List<String> {
        val t = raw.lowercase().replace(Regex("[\\p{Punct}।?!,]+"), " ").trim()
        val toks = t.split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        while (toks.isNotEmpty() && toks.last() in FILLERS) toks.removeAt(toks.size - 1)
        while (toks.isNotEmpty() && toks.first() in setOf("ratna", "রত্না", "please", "pls", "plz", "hey", "ei", "এই")) toks.removeAt(0)
        return toks
    }

    private val URL_RE = Regex("^(https?://)?[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?$", RegexOption.IGNORE_CASE)

    /** রূপান্তরিত কমান্ড: tool + args + সফল হলে ডিফল্ট বার্তা */
    class Cmd(val tool: String, val args: JSONObject, val okText: String, val label: String = "")

    /** সফল বার্তা: আঞ্চলিক ভাষা চালু থাকলে সেই ভাষার তৈরি বাক্যাংশ, নইলে আগের প্রমিত বার্তা */
    private fun ok(c: Context, fallback: String, key: String = "done"): String =
        if (Regional.isActive(c)) Regional.phrase(c, key, fallback) else fallback

    fun parse(c: Context, rawIn: String): Cmd? {
        if (rawIn.isBlank() || rawIn.length > 120) return null
        // নির্বাচিত আঞ্চলিক ভাষার নমুনার সঙ্গে হুবহু (বানান-ভেদসহ) মিললে সরাসরি কমান্ড
        if (Regional.isActive(c)) RegionalSamples.phoneCmdFor(c, rawIn)?.let { return it }
        // আঞ্চলিক নির্দেশ (সিলেটি/বরিশাল/চট্টগ্রাম) → প্রমিত কমান্ড বাক্য; অ্যাপের নাম অক্ষত থাকে
        val raw = Regional.commandRewrite(c, rawIn)
        val toks = norm(raw)
        if (toks.isEmpty()) return null
        val joined = toks.joinToString(" ")

        if (joined in BACK) return Cmd("press", JSONObject().put("button", "back"), ok(c, "পেছনে গেলাম।"))
        if (joined in HOME) return Cmd("press", JSONObject().put("button", "home"), ok(c, "হোমে এলাম।"))
        if (joined in RECENTS) return Cmd("press", JSONObject().put("button", "recents"), ok(c, "রিসেন্ট দেখাচ্ছি।"))
        if (joined in SCROLL_DOWN) return Cmd("scroll", JSONObject().put("direction", "down").put("times", 1), ok(c, "নিচে স্ক্রল করলাম।"))
        if (joined in SCROLL_UP) return Cmd("scroll", JSONObject().put("direction", "up").put("times", 1), ok(c, "উপরে স্ক্রল করলাম।"))
        if (joined in READ) return Cmd("read_screen", JSONObject(), "")

        // লিংক: "youtube.com kholo", "open https://..."
        val rawToks = raw.trim().split(Regex("\\s+"))
        val urlTok = rawToks.firstOrNull { URL_RE.matches(it.trim('.', ',', '!', '?', '।')) }
        if (urlTok != null && (toks.firstOrNull() in OPEN_PRE || toks.lastOrNull() in OPEN_POST || rawToks.size == 1)) {
            return Cmd("open_url", JSONObject().put("url", urlTok.trim('.', ',', '!', '?', '।')), ok(c, "লিংক খুলছি।", "opening"))
        }

        // টাইপ: "type hello world"
        if (toks.size >= 2 && toks[0] == "type") {
            val idx = raw.lowercase().indexOf("type")
            val text = raw.substring(idx + 4).trim()
            if (text.isNotEmpty()) return Cmd("type_text", JSONObject().put("text", text), ok(c, "লিখলাম।"))
        }

        // ক্লিক: "click Send" / "Send e click koro"
        if (toks.size in 2..4 && toks[0] in CLICK_W) {
            val target = toks.drop(1).joinToString(" ")
            if (target !in setOf("back", "home")) return Cmd("tap_text", JSONObject().put("text", target), ok(c, "ট্যাপ করলাম।"))
        }
        if (toks.size in 2..5 && toks.last() in CLICK_W) {
            var rest = toks.dropLast(1)
            while (rest.isNotEmpty() && rest.last() in setOf("e", "এ", "te", "তে", "ta", "টা", "টি")) rest = rest.dropLast(1)
            if (rest.isNotEmpty()) return Cmd("tap_text", JSONObject().put("text", rest.joinToString(" ")), ok(c, "ট্যাপ করলাম।"))
        }

        // অ্যাপ বন্ধ: "X বন্ধ করো" — শুধু চেনা অ্যাপ হলেই, ফল টুলের সত্য ফল থেকে
        if (toks.size >= 3 && toks.takeLast(2) == listOf("বন্ধ", "করো")) {
            val nm = toks.dropLast(2).joinToString(" ")
            if (nm.isNotEmpty() && toks.dropLast(2).none { it in NAME_BLOCK } && AppFinder.find(c, nm) != null)
                return Cmd("force_stop_app", JSONObject().put("name", nm), ok(c, "$nm বন্ধ করছি।", "closing"))
        }

        // অ্যাপ খোলা
        var name: List<String>? = null
        if (toks.size >= 2 && toks.first() in OPEN_PRE) name = toks.drop(1)
        else if (toks.size >= 2 && toks.last() in OPEN_POST) name = toks.dropLast(1)
        if (name != null && name.isNotEmpty() && name.size <= 3 && name.none { it in NAME_BLOCK }) {
            val nm = name.joinToString(" ")
            if (AppFinder.find(c, nm) != null) return Cmd("open_app", JSONObject().put("name", nm), if (Regional.isActive(c)) Regional.phrase(c, "opening", "$nm খুলছি।") else "$nm খুলছি।")
        }
        return null
    }

    /** read_screen-এর বড় তালিকা থেকে ব্যবহারকারীর জন্য ছোট সারাংশ; ফাঁকা/ব্যর্থ হলে সৎ ব্যর্থতা */
    fun summarizeRead(result: String): String {
        if (result.startsWith("স্ক্রিন পড়া যায়নি") || result.startsWith("অ্যাক্সেসিবিলিটি চালু নেই") || result.startsWith("স্মার্ট অটোমেশন বন্ধ")) {
            return "স্ক্রিন পড়া যায়নি — " + result.substringAfter("— ", result).substringBefore("।").take(120) + "।"
        }
        val app = Regex("^অ্যাপ: (\\S+)", RegexOption.MULTILINE).find(result)?.groupValues?.get(1).orEmpty()
        val labels = Regex("^\\[\\d+\\] \"(.*?)\"", RegexOption.MULTILINE).findAll(result).map { it.groupValues[1] }.distinct().take(12).toList()
        if (labels.isEmpty()) return "স্ক্রিন পড়া যায়নি — কোনো লেখা পাওয়া যায়নি।"
        return "স্ক্রিনে ($app) দেখা যাচ্ছে: " + labels.joinToString(" | ") + "।"
    }
}
