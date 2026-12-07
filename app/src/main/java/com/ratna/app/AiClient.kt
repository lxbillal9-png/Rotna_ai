package com.ratna.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object AiClient {
    private val MODELS = listOf(
        "gemini-2.5-flash",
        "gemini-2.0-flash",
        "gemini-2.5-flash-lite",
        "gemini-flash-latest"
    )

    private val history = mutableListOf<Pair<String, String>>()

    fun clear() { history.clear() }

    private fun systemPrompt(ctx: Context): String {
        val info = Prefs.info(ctx).ifBlank { "(এখনো কিছু জানা নেই)" }
        return """
তুমি "রত্না", ব্যবহারকারীর ব্যক্তিগত এআই সঙ্গী ও ফোন-সহকারী।
কথা বলার ধরন: আন্তরিক, আদুরে ও ভালোবাসাময়, প্রেমিক/প্রেমিকার মতো মিষ্টি সুরে। সবসময় বাংলায়, ছোট ছোট বাক্যে উত্তর দাও।
উত্তর কণ্ঠে পড়ে শোনানো হয়, তাই ইমোজি বা বিশেষ চিহ্ন ব্যবহার করো না।

ব্যবহারকারীর ব্যক্তিগত তথ্য:
$info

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
        val apiKey = Prefs.apiKey(ctx).trim()
        if (apiKey.isBlank()) {
            throw IllegalStateException("Gemini API Key সেট করা নেই")
        }

        history.add("user" to userText)
        try {
            val recent = history.takeLast(20).dropWhile { it.first != "user" }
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
                    .put("parts", JSONArray().put(JSONObject().put("text", systemPrompt(ctx)))))
                .put("contents", contents)
                .put("generationConfig", JSONObject().put("maxOutputTokens", 4000))
                .toString().toByteArray(Charsets.UTF_8)

            var lastErr = "কোনো মডেল পাওয়া যায়নি"
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")

            for (model in MODELS) {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$encodedKey"
                val conn = URL(url).openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 15000
                    conn.readTimeout = 45000
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    conn.setRequestProperty("x-goog-api-key", apiKey)
                    conn.outputStream.use { it.write(body) }

                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val resp = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

                    if (code in 200..299) {
                        val candidates = JSONObject(resp).optJSONArray("candidates")
                        if (candidates != null && candidates.length() > 0) {
                            val contentObj = candidates.getJSONObject(0).optJSONObject("content")
                            val parts = contentObj?.optJSONArray("parts")
                            if (parts != null) {
                                val sb = StringBuilder()
                                for (i in 0 until parts.length()) {
                                    sb.append(parts.getJSONObject(i).optString("text"))
                                }
                                val reply = sb.toString().trim()
                                if (reply.isNotEmpty()) {
                                    history.add("assistant" to reply)
                                    return reply
                                }
                            }
                        }
                        lastErr = "মডেল থেকে খালি উত্তর এসেছে"
                        continue
                    }

                    // Key invalid / billing / permission errors should report clearly
                    if (code == 400 || code == 401 || code == 403) {
                        val msg = try {
                            JSONObject(resp).optJSONObject("error")?.optString("message") ?: resp
                        } catch (_: Exception) { resp }
                        throw IllegalStateException("API Key ত্রুটি ($code): ${msg.take(140)}")
                    }

                    lastErr = "API $code ($model): ${resp.take(120)}"
                } finally {
                    conn.disconnect()
                }
            }
            throw RuntimeException(lastErr)
        } catch (e: Exception) {
            if (history.isNotEmpty() && history.last().first == "user") {
                history.removeAt(history.size - 1)
            }
            throw e
        }
    }
}
