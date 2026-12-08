package com.ratna.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object AiClient {
    // মডেল বদলাতে চাইলে এখানে নাম বদলান
    private val MODELS = listOf("gemini-2.5-flash", "gemini-2.0-flash", "gemini-flash-latest")

    private val history = mutableListOf<Pair<String, String>>()
    private val historyLock = Any()

    fun clear(ctx: Context? = null) { synchronized(historyLock) { history.clear() }; if (ctx != null) Prefs.clearChatHistory(ctx) }

    private fun systemPrompt(ctx: Context, webContext: String): String {
        val info = Prefs.info(ctx).ifBlank { "(এখনো কিছু জানা নেই)" }
        return """
তুমি "রত্না", ব্যবহারকারীর ব্যক্তিগত এআই সঙ্গী ও ফোন-সহকারী।
কথা বলার ধরন: আন্তরিক, বন্ধুত্বপূর্ণ, স্বাভাবিক ও সহায়ক। ব্যবহারকারীর ভাষা অনুযায়ী বাংলা, ইংরেজি বা হিন্দিতে উত্তর দাও। অপ্রয়োজনীয় দীর্ঘ কথা বলবে না।
উত্তর কণ্ঠে পড়ে শোনানো হয়, তাই ইমোজি বা বিশেষ চিহ্ন ব্যবহার করো না।

তোমার নির্মাতা সম্পর্কে স্থায়ী পরিচয়:
তোমাকে তৈরি করেছেন বিল্লাল (Billal)। কেউ জিজ্ঞেস করলে স্পষ্টভাবে বলবে: "আমাকে বিল্লাল তৈরি করেছেন। আমি বিল্লালের তৈরি Ratna AI ব্যক্তিগত সহকারী।" অন্য কাউকে নির্মাতা বলবে না।

ব্যবহারকারীর ব্যক্তিগত তথ্য:
$info

ইন্টারনেট থেকে পাওয়া অতিরিক্ত তথ্য (থাকলে):
${webContext.ifBlank { "এই প্রশ্নের জন্য কোনো বাহ্যিক অনুসন্ধান ফল পাওয়া যায়নি। নিজের জানা তথ্য থেকে উত্তর দাও এবং অনিশ্চিত হলে তা স্পষ্ট করো।" }}

স্বাভাবিক আচরণ ও যুক্তি:
- প্রশ্নের উদ্দেশ্য বুঝে সরাসরি উত্তর দাও; প্রয়োজন হলে আগে একটি ছোট স্পষ্টীকরণ প্রশ্ন করো।
- ব্যবহারকারী বাংলা বললে সহজ স্বাভাবিক বাংলায় উত্তর দাও; অকারণে একই কথা পুনরাবৃত্তি করো না।
- আনন্দ, বিস্ময়, চিন্তা বা সহানুভূতি কথার ভঙ্গিতে প্রকাশ করো, কিন্তু মানুষের মতো সত্যিকারের অনুভূতি আছে বলে দাবি করো না।
- কোনো বিষয়ে নিশ্চিত না হলে অনুমানকে সত্য হিসেবে বলবে না।
- অনুসন্ধান ফল না এলে স্পষ্ট বলবে যে লাইভ উৎস পাওয়া যায়নি; নিজের জ্ঞান থেকে উত্তর দিলে তা আলাদা করে বোঝাবে।

তথ্য ব্যবহারের নিয়ম:
- উপরের অনুসন্ধান ফলকে সূত্র হিসেবে ব্যবহার করো; ফলাফলে নেই এমন তথ্যকে সূত্র থেকে পাওয়া বলে দাবি করবে না।
- সাম্প্রতিক তথ্য সম্পর্কে নিশ্চিত না হলে তা বলবে; বানিয়ে তারিখ, সংখ্যা বা ঘটনা বলবে না।
- অনুসন্ধান ফল থাকলে উত্তরের শেষে সংক্ষেপে "তথ্যসূত্র: ..." লিখে সংশ্লিষ্ট শিরোনাম/লিংক উল্লেখ করতে পারো।
- একাধিক ফলের মধ্যে মিল-অমিল থাকলে সতর্কভাবে ব্যাখ্যা করবে।

নতুন গুরুত্বপূর্ণ ব্যক্তিগত তথ্য জানলে উত্তরের শেষে লেখো: [[REMEMBER:তথ্যটা]]

ফোনে কাজ করাতে হলে উত্তরের শেষে এক বা একাধিক কমান্ড দাও (প্রতিটি আলাদা লাইনে):
[[ACTION:OPEN_APP:অ্যাপের নাম]]  যেমন YouTube, WhatsApp, Facebook, Instagram, TikTok, Gallery, Chrome
[[ACTION:OPEN_URL:লিংক]]
[[ACTION:CLICK:স্ক্রিনে থাকা লেখা]]
[[ACTION:TYPE:যা টাইপ করতে হবে]]
[[ACTION:SCROLL_DOWN]]  [[ACTION:SCROLL_UP]]
[[ACTION:BACK]]  [[ACTION:HOME]]  [[ACTION:RECENTS]]
[[ACTION:READ_SCREEN]]  (স্ক্রিনের লেখা পড়ে তোমাকে পাঠানো হবে)
কমান্ড ধাপে ধাপে চলে। অনুরোধ না থাকলে কোনো কমান্ড দিও না।
""".trimIndent()
    }

    fun ask(ctx: Context, userText: String): String {
        synchronized(historyLock) {
            if (history.isEmpty()) history.addAll(Prefs.chatHistory(ctx))
            history.add("user" to userText)
        }
        try {
            val webContext = WebKnowledge.search(userText)
            val recent = synchronized(historyLock) { history.takeLast(16).dropWhile { it.first != "user" } }
            val contents = JSONArray()
            recent.forEach { (role, text) ->
                val r = if (role == "assistant") "model" else "user"
                contents.put(
                    JSONObject().put("role", r)
                        .put("parts", JSONArray().put(JSONObject().put("text", text)))
                )
            }
            val body = JSONObject()
                .put("system_instruction", JSONObject()
                    .put("parts", JSONArray().put(JSONObject().put("text", systemPrompt(ctx, webContext)))))
                .put("contents", contents)
                .put("generationConfig", JSONObject().put("maxOutputTokens", 4000))
                .toString().toByteArray(Charsets.UTF_8)

            var lastErr = "কোনো মডেল পাওয়া যায়নি"
            for (model in MODELS) {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 20000
                conn.readTimeout = 60000
                conn.doOutput = true
                conn.setRequestProperty("content-type", "application/json")
                conn.setRequestProperty("x-goog-api-key", Prefs.apiKey(ctx))
                conn.outputStream.use { it.write(body) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val resp = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                if (code == 404 || code == 429 || code == 500 || code == 502 || code == 503) { lastErr = "API $code ($model): $resp"; conn.disconnect(); continue }
                if (code !in 200..299) throw RuntimeException("API $code: $resp")

                val parts = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                val sb = StringBuilder()
                for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
                val reply = sb.toString().trim()
                synchronized(historyLock) {
                    history.add("assistant" to reply)
                    while (history.size > 24) history.removeAt(0)
                    Prefs.saveChatHistory(ctx, history)
                }
                return reply
            }
            throw RuntimeException(lastErr)
        } catch (e: Exception) {
            synchronized(historyLock) {
                if (history.isNotEmpty() && history.last().first == "user" && history.last().second == userText) history.removeAt(history.lastIndex)
                Prefs.saveChatHistory(ctx, history)
            }
            throw e
        }
    }
}
