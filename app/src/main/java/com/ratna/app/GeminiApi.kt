package com.ratna.app

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Key বের করা/যাচাই করা এবং Google থেকে সত্যিকারের লাইভ-মডেলের তালিকা আনা। */
object GeminiApi {

    enum class Kind { OK, BAD_KEY, NET }
    class Check(val kind: Kind, val message: String, val liveModels: List<String>,
                val textModels: List<String> = emptyList(), val imageModels: List<String> = emptyList())

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build()
    }

    private val invisible = Regex("[\\u200B-\\u200D\\uFEFF\\u00A0]")
    private val classic = Regex("AIza[0-9A-Za-z_\\-]{30,}")
    private val tokenChars = Regex("[A-Za-z0-9_\\-.]+")

    /**
     * ক্লিপবোর্ডের লেখা থেকে Key বের করে। আগে শুধু "AIza…" ধরত, তাই নতুন ধরনের Key (যেমন AQ.…)
     * বা Key-র সাথে বাড়তি লেখা/স্পেস/"key=" থাকলে নিত না। এখন সবই নেয়।
     */
    fun extractKey(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.replace(invisible, " ")
        classic.find(s)?.let { return it.value }
        for (tok in s.split(Regex("[\\s\"',;]+"))) {
            var t = tok
            for (pre in listOf("key=", "API_KEY=", "GEMINI_API_KEY=", "GOOGLE_API_KEY=")) {
                if (t.startsWith(pre, ignoreCase = true)) t = t.substring(pre.length)
            }
            val low = t.lowercase()
            if (low.startsWith("http") || low.startsWith("gemini") || low.startsWith("models/")) continue
            if (t.length in 20..400 && tokenChars.matches(t) && t.any { it.isDigit() } && t.any { it.isLetter() }) return t
        }
        return null
    }

    /** Key চালু কিনা দেখে + এই Key দিয়ে কোন কোন মডেল লাইভ (bidiGenerateContent) চালায় তা আনে। ব্যাকগ্রাউন্ড থ্রেডে ডাকুন। */
    fun check(key: String): Check {
        return try {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200")
                .header("x-goog-api-key", key)
                .build()
            http.newCall(req).execute().use { r ->
                val body = r.body?.string().orEmpty()
                if (r.isSuccessful) {
                    val (txt, img) = parseText(body)
                    Check(Kind.OK, "Key ঠিক আছে ✓", parseLive(body), txt, img)
                } else {
                    val msg = try { JSONObject(body).getJSONObject("error").optString("message") } catch (_: Exception) { "" }
                    val bad = r.code == 400 || r.code == 401 || r.code == 403
                    Check(if (bad) Kind.BAD_KEY else Kind.NET,
                        "Google বলছে (${r.code}): ${msg.take(110)}", emptyList())
                }
            }
        } catch (e: Exception) {
            Check(Kind.NET, "ইন্টারনেট সমস্যা: ${(e.message ?: "").take(80)}", emptyList())
        }
    }


    /** OpenRouter Key যাচাই: /models endpoint-এ অনুমতি পরীক্ষা */
    fun checkOpenRouter(key: String): Check = try {
        val req = Request.Builder().url("https://openrouter.ai/api/v1/models")
            .header("Authorization", "Bearer $key")
            .header("HTTP-Referer", "https://ratna.ai")
            .header("X-Title", "Ratna AI").get().build()
        http.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (r.isSuccessful) Check(Kind.OK, "OpenRouter Key ঠিক আছে ✓", emptyList())
            else {
                val msg = try { JSONObject(body).optJSONObject("error")?.optString("message").orEmpty() } catch (_: Exception) { "" }
                val bad = r.code == 401 || r.code == 403
                Check(if (bad) Kind.BAD_KEY else Kind.NET, "OpenRouter বলছে (${r.code}): ${msg.take(100)}", emptyList())
            }
        }
    } catch (e: Exception) {
        Check(Kind.NET, "ইন্টারনেট সমস্যা: ${(e.message ?: "").take(80)}", emptyList())
    }

    /** generateContent চালায় এমন মডেল থেকে: চ্যাটের টেক্সট-মডেল ও ছবির মডেল আলাদা করে সাজানো */
    private fun parseText(body: String): Pair<List<String>, List<String>> {
        val text = ArrayList<String>()
        val image = ArrayList<String>()
        try {
            val arr = JSONObject(body).optJSONArray("models") ?: return Pair(text, image)
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val methods = m.optJSONArray("supportedGenerationMethods") ?: continue
                var gen = false
                for (j in 0 until methods.length()) if (methods.getString(j) == "generateContent") gen = true
                if (!gen) continue
                val name = m.optString("name").removePrefix("models/")
                val l = name.lowercase()
                if (!l.startsWith("gemini")) continue
                if (l.contains("image")) { image.add(name); continue }
                val skip = listOf("tts", "embedding", "live", "audio", "robotics", "computer-use", "aqa", "veo", "imagen", "translate", "vision")
                if (skip.any { l.contains(it) }) continue
                text.add(name)
            }
        } catch (_: Exception) { }
        fun rank(n: String): Int {
            val l = n.lowercase()
            return when {
                l.contains("flash") && !l.contains("lite") -> 0
                l.contains("flash") -> 1
                else -> 2
            }
        }
        return Pair(text.sortedWith(compareBy<String> { rank(it) }.thenByDescending { it }), image.sortedDescending())
    }

    private fun parseLive(body: String): List<String> {
        val live = ArrayList<String>()
        try {
            val arr = JSONObject(body).optJSONArray("models") ?: return live
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val methods = m.optJSONArray("supportedGenerationMethods") ?: continue
                var bidi = false
                for (j in 0 until methods.length()) if (methods.getString(j) == "bidiGenerateContent") bidi = true
                val name = m.optString("name").removePrefix("models/")
                if (bidi && name.isNotEmpty() && !name.contains("translate", true)) live.add(name)
            }
        } catch (_: Exception) { }
        // অডিও-লাইভ মডেল আগে, নতুন সংস্করণ আগে, "thinking" ভারী ভার্সন পরে
        return live.sortedWith(
            compareBy<String>({ !(it.contains("live") || it.contains("native-audio")) }, { it.contains("thinking") })
                .thenByDescending { it }
        )
    }
}
