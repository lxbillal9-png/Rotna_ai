package com.ratna.app

import android.content.Context
import org.json.JSONObject

/**
 * সরল ফোন-কমান্ডের দ্রুত পথ (বাংলা / Banglish / English): back, home, recents, scroll, read screen,
 * "open X" / "X খোলো" / "X kholo", লিংক খোলা, "click X", "type X", "X-কে কল করো"।
 * পার্সিং PhoneCmdCore-এ (JVM-পরীক্ষাযোগ্য); এখানে আঞ্চলিক রূপান্তর, অ্যাপ সত্যিই আছে কিনা
 * যাচাই আর সফল বার্তা। AI-কে না ডেকে সরাসরি Tools.run চলে — বুঝতে না পারলে null (AI পথ)।
 * ফল সবসময় টুলের সত্য ফল থেকে — সফলতা বানিয়ে বলা হয় না।
 */
object PhoneCmd {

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
        val r = PhoneCmdCore.parse(raw) ?: return null
        return when (r.tool) {
            "press" -> Cmd("press", JSONObject().put("button", r.arg),
                ok(c, when (r.arg) {
                    "back" -> "পেছনে গেলাম।"
                    "home" -> "হোমে এলাম।"
                    else -> "রিসেন্ট দেখাচ্ছি।"
                }))
            "scroll" -> Cmd("scroll", JSONObject().put("direction", r.arg).put("times", 1),
                ok(c, if (r.arg == "down") "নিচে স্ক্রল করলাম।" else "উপরে স্ক্রল করলাম।"))
            "read_screen" -> Cmd("read_screen", JSONObject(), "")
            "open_url" -> Cmd("open_url", JSONObject().put("url", r.arg), ok(c, "লিংক খুলছি।", "opening"))
            "type_text" -> Cmd("type_text", JSONObject().put("text", r.arg), ok(c, "লিখলাম।"))
            "tap_text" -> Cmd("tap_text", JSONObject().put("text", r.arg), ok(c, "ট্যাপ করলাম।"))
            "call" -> Cmd("call", JSONObject().put("to", r.arg), ok(c, "${r.arg}-কে কল করছি।"))
            // অ্যাপ খোলা/বন্ধ: শুধু চেনা অ্যাপ হলেই, নইলে AI পথে যাক (ভুল অ্যাপ নয়)
            "open_app" ->
                if (AppFinder.find(c, r.arg) != null)
                    Cmd("open_app", JSONObject().put("name", r.arg),
                        if (Regional.isActive(c)) Regional.phrase(c, "opening", "${r.arg} খুলছি।") else "${r.arg} খুলছি।")
                else null
            "force_stop_app" ->
                if (AppFinder.find(c, r.arg) != null)
                    Cmd("force_stop_app", JSONObject().put("name", r.arg), ok(c, "${r.arg} বন্ধ করছি।", "closing"))
                else null
            else -> null
        }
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
