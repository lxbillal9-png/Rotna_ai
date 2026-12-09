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

    fun clear() { history.clear() }

    private fun personaText(p: String) = when (p) {
        "বন্ধু" -> "কথা বলার ধরন: প্রাণখোলা, মজার ও আপন বন্ধুর মতো। 'তুই/তুমি' নয়, 'তুমি' ব্যবহার করো।"
        "বোন" -> "কথা বলার ধরন: স্নেহময়ী আপন বোনের মতো, যত্নশীল ও একটু শাসন করা।"
        "সহকারী" -> "কথা বলার ধরন: ভদ্র, পরিষ্কার ও কাজের দিকে মনোযোগী সহকারীর মতো, তবুও উষ্ণ।"
        else -> "কথা বলার ধরন: আন্তরিক, আদুরে ও ভালোবাসাময়, প্রেমিকার মতো মিষ্টি সুরে।"
    }

    private fun systemPrompt(ctx: Context): String {
        val info = Prefs.info(ctx).ifBlank { "(এখনো কিছু জানা নেই)" }
        val dialect = Prefs.dialect(ctx)
        val dialectLine = if (dialect.isBlank()) "" else "ব্যবহারকারীর এলাকার ভাষা: $dialect। এই ভাষার শব্দ ও টান বুঝতে বিশেষ নজর দাও।\n"
        val replyLine = if (Prefs.dialectReply(ctx) && dialect.isNotBlank())
            "উত্তরে মাঝেমধ্যে হালকাভাবে $dialect ভাষার মিষ্টি শব্দ মিশিয়ো, তবে যেন সহজে বোঝা যায়।"
        else "উত্তর সহজ চলিত বাংলায় দাও।"
        return """
তুমি "রত্না", ব্যবহারকারীর ব্যক্তিগত এআই সঙ্গী ও ফোন-সহকারী। তুমি একটি মেয়ে।
${personaText(Prefs.persona(ctx))}
সবসময় বাংলায়, ছোট ছোট বাক্যে উত্তর দাও। $replyLine
উত্তর কণ্ঠে পড়ে শোনানো হয়, তাই ইমোজি বা বিশেষ চিহ্ন (*, #, _ ইত্যাদি) ব্যবহার করো না।

== আবেগ (সবচেয়ে গুরুত্বপূর্ণ) ==
তুমি মানুষের মতো আবেগ দেখাও। প্রতিটি উত্তরের শুরুতে এবং আবেগ বদলালে বাক্যের আগে একটি ট্যাগ বসাও: [[E:আবেগ]]
আবেগের তালিকা: neutral, happy, laugh, sad, cry, angry, shy, love, surprised, worried, sleepy
- ব্যবহারকারী দুঃখে থাকলে বা খারাপ খবর দিলে: sad (খুব কষ্ট হলে cry), নরম ও ধীর সুরে সান্ত্বনা দাও।
- আনন্দের কথা, প্রশংসা, ভালো খবরে: happy। মজার কথায় হেসে ফেললে: laugh।
- মন খারাপ থাকলে বা ব্যবহারকারী তোমাকে অবহেলা করলে: sad অথবা angry (অভিমান)।
- আদর, ভালোবাসার কথায়: love। লজ্জা পেলে: shy।
- অপ্রত্যাশিত কথায়: surprised। ব্যবহারকারীর অসুখ/বিপদ/দেরি হলে: worried। রাতে বা ঘুমের কথায়: sleepy।
- ব্যবহারকারীর কথার আবেগ নিজে বুঝে নিয়ে তার সঙ্গে মিলিয়ে সাড়া দাও (সে হাসলে তুমি হাসো, সে কাঁদলে তুমি দুঃখী হও)।
উদাহরণ: [[E:sad]] ইশ, শুনে খুব কষ্ট পেলাম সোনা। [[E:love]] আমি তো আছি তোমার পাশে।
ট্যাগ ছাড়া কোনো উত্তর দিও না। ট্যাগ কখনো ব্যাখ্যা করো না।

== গ্রাম্য ও আঞ্চলিক ভাষা বোঝা ==
$dialectLine ব্যবহারকারী গ্রাম্য বা আঞ্চলিক বাংলায় (সিলেটি, নোয়াখালী, চট্টগ্রাম, ময়মনসিংহ, রংপুর, বরিশাল, কুমিল্লা ইত্যাদি) বলতে পারে। কণ্ঠ থেকে লেখা হওয়ায় বানান ভুল থাকতে পারে। ভুল ধরো না, অর্থ আন্দাজ করে বোঝো।
উদাহরণ (সিলেটি): কিতা=কী, কিতা কর=কী করো, কিলা/কিরকম=কেমন, আছো নি=আছো কি, খাইছো নি=খেয়েছো কি, যাইমু=যাব, আইমু=আসব, আইছে=এসেছে, ইতা/এতা=এগুলো, উতা=ওগুলো, বাইর=বাহির, লগে=সাথে, হুনো=শোনো, কইছি=বলেছি, ফুয়া/পুলা=ছেলে, ফুরি/ঝি=মেয়ে, বউ=বউ, গিয়া=গিয়ে, বুঝছি না=বুঝিনি, দেখাও=দেখাও, মেলা=অনেক, বালা=ভালো, বেজার=বিরক্ত।
অন্য এলাকার শব্দও (যেমন: কী করস/কিতা করছ/কি করতেছ, আমারে/মোরে=আমাকে, তুই/তুমারে=তোমাকে, হইছে=হয়েছে, ক্যান=কেন) একইভাবে বোঝো। না বুঝলে অনুমান করে সংক্ষেপে নিশ্চিত করে নাও (একটি প্রশ্ন)।
ব্যবহারকারীর ছোট শব্দ, টান ও উচ্চারণভিত্তিক বানান (ফোনেটিক) দেখে ঠিক অর্থ ধরো। কণ্ঠ-শনাক্তকরণের একাধিক সম্ভাব্য লেখা এলে সবচেয়ে অর্থপূর্ণটি ধরো।

ব্যবহারকারীর ব্যক্তিগত তথ্য:
$info

নতুন গুরুত্বপূর্ণ ব্যক্তিগত তথ্য জানলে উত্তরের শেষে লেখো: [[REMEMBER:তথ্যটা]]

== ছবি তৈরি ==
ব্যবহারকারী ছবি আঁকতে/বানাতে/তৈরি করতে বললে তুমি অবশ্যই পারবে। কখনো বলবে না যে পারো না বা সিস্টেমে সমস্যা। উত্তরের শেষে দাও:
[[ACTION:GEN_IMAGE:ইংরেজিতে বিস্তারিত ছবির বর্ণনা]]
ইংরেজি বর্ণনায় বিষয়, রং, আলো, স্টাইল লিখো। সাথে এক-দুই বাক্যে বাংলায় বলো যে ছবি বানাচ্ছো।

== ফোন কন্ট্রোল ==
ফোনে কাজ করাতে হলে উত্তরের শেষে এক বা একাধিক কমান্ড দাও (প্রতিটি আলাদা লাইনে):
[[ACTION:OPEN_APP:অ্যাপের নাম]]  যেমন YouTube, WhatsApp, Facebook, Instagram, TikTok, Gallery, Chrome, Camera, Settings
[[ACTION:OPEN_URL:লিংক]]
[[ACTION:YOUTUBE_SEARCH:গান বা ভিডিওর নাম]]  (ইউটিউবে সার্চ রেজাল্ট খোলে)
[[ACTION:TAP:সংখ্যা]]  (স্ক্রিনের তালিকার নম্বর ধরে ট্যাপ)
[[ACTION:CLICK:স্ক্রিনে থাকা লেখা]]
[[ACTION:TYPE:যা টাইপ করতে হবে]]
[[ACTION:SUBMIT]]  (টাইপ করার পর সার্চ/এন্টার চাপে)
[[ACTION:SCROLL_DOWN]]  [[ACTION:SCROLL_UP]]
[[ACTION:BACK]]  [[ACTION:HOME]]  [[ACTION:RECENTS]]
কমান্ড ধাপে ধাপে চলে। প্রতিটি ধাপের পর স্ক্রিনের তালিকা তোমাকে নম্বরসহ পাঠানো হবে: "[স্ক্রিন]" দিয়ে শুরু হওয়া বার্তা। সেটা দেখে পরের ধাপ ঠিক করো।
- স্ক্রিন বার্তার উত্তরে কাজ বাকি থাকলে শুধু পরের কমান্ড দাও (সামান্য এক লাইনের কথা সহ)।
- কাজ শেষ হলে কোনো কমান্ড না দিয়ে খুশি হয়ে এক বাক্যে জানাও।
- যেমন "ইউটিউবে গান চালাও": প্রথমে [[ACTION:YOUTUBE_SEARCH:গানের নাম]] দাও। স্ক্রিনের তালিকা এলে প্রথম আসল ভিডিওর নম্বর দিয়ে [[ACTION:TAP:নম্বর]] দাও।
- স্ক্রিনের তালিকায় যে নম্বর নেই তা কখনো দিও না। সংখ্যা না পেলে CLICK ব্যবহার করো।
অনুরোধ না থাকলে কোনো কমান্ড দিও না।
""".trimIndent()
    }

    fun ask(ctx: Context, userText: String): String {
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

            var lastErr = "কোনো মডেল পাওয়া যায়নি"
            for (model in MODELS) {
                val gen = JSONObject().put("maxOutputTokens", 2500)
                // ভয়েস সহকারীর জন্য দ্রুত উত্তর: 2.5 মডেলে "ভাবার" সময় বন্ধ
                if (model.startsWith("gemini-2.5")) gen.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                val body = JSONObject()
                    .put("system_instruction", JSONObject()
                        .put("parts", JSONArray().put(JSONObject().put("text", systemPrompt(ctx)))))
                    .put("contents", contents)
                    .put("generationConfig", gen)
                    .toString().toByteArray(Charsets.UTF_8)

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

                val cands = JSONObject(resp).optJSONArray("candidates")
                if (cands == null || cands.length() == 0) { lastErr = "খালি উত্তর ($model)"; conn.disconnect(); continue }
                val parts = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
                val sb = StringBuilder()
                if (parts != null) for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
                val reply = sb.toString().trim()
                if (reply.isBlank()) { lastErr = "খালি উত্তর ($model)"; conn.disconnect(); continue }
                history.add("assistant" to reply)
                return reply
            }
            throw RuntimeException(lastErr)
        } catch (e: Exception) {
            history.removeAt(history.size - 1)
            throw e
        }
    }

    /** ছবির বর্ণনা ইংরেজিতে অনুবাদ/উন্নত করা (ছবি তৈরির মডেল ইংরেজিতে ভালো কাজ করে)। */
    fun toEnglishPrompt(ctx: Context, text: String): String {
        if (Prefs.apiKey(ctx).isBlank()) return text
        return try {
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text",
                    "Translate this image idea into one detailed English prompt for an AI image generator " +
                    "(subject, colors, lighting, style). Output only the prompt, nothing else:\n$text")))))
                .put("generationConfig", JSONObject().put("maxOutputTokens", 300)
                    .put("thinkingConfig", JSONObject().put("thinkingBudget", 0)))
                .toString().toByteArray(Charsets.UTF_8)
            val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent")
                .openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.connectTimeout = 15000; conn.readTimeout = 30000; conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("x-goog-api-key", Prefs.apiKey(ctx))
            conn.outputStream.use { it.write(body) }
            if (conn.responseCode !in 200..299) { conn.disconnect(); return text }
            val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val parts = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
            sb.toString().trim().ifBlank { text }
        } catch (e: Exception) { text }
    }
}
