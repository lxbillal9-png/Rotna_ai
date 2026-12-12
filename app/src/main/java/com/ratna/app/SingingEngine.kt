package com.ratna.app

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * অনলাইন Singing Engine ক্লায়েন্ট — ElevenLabs Music API (POST /v1/music, স্ট্রিমে /v1/music/stream)।
 * এটি আসল গান-তৈরির (ভোকাল-সহ) সার্ভিস; সাধারণ TTS নয়। কণ্ঠ ও সুর সার্ভারেই তৈরি হয়।
 * API Key ফোনে Keystore-এ এনক্রিপ্ট করা (Prefs.singerKey), কোডে কোনো Key নেই।
 *
 * কেবল composition_plan (music_v1) ব্যবহার হয়: স্টাইল-তালিকা দিয়ে "শুধু একক নারীকণ্ঠ, বাদ্যযন্ত্র/ব্যাকগ্রাউন্ড নেই" চাওয়া হয়,
 * আর লিরিক্স সেকশন ধরে যায়। এটি মডেলকে *অনুরোধ* করে — ১০০% নিশ্চয়তা নয়।
 */
object SingingEngine {

    class Section(val name: String, val lines: List<String>)
    class Plan(val title: String, val sections: List<Section>, val positive: List<String>, val negative: List<String>)

    /** ব্যর্থতার কারণ: kind = key | quota | rate | plan | policy | net | server | other */
    class SingErr(val kind: String, msg: String) : Exception(msg)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(150, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(300, TimeUnit.SECONDS)
            .build()
    }
    private val JSON = "application/json; charset=utf-8".toMediaType()

    /** এক সেকশনের সময় (লাইন × ~৪ সেকেন্ড), API-র সীমা ৩–১২০ সেকেন্ডের মধ্যে */
    private fun durationFor(lines: Int): Int = (lines * 4200).coerceIn(3000, 120000)

    fun buildBody(plan: Plan): JSONObject {
        val secs = JSONArray()
        plan.sections.forEach { s ->
            val lines = JSONArray()
            s.lines.take(30).forEach { lines.put(it.take(200)) }
            secs.put(JSONObject()
                .put("section_name", s.name.take(100).ifBlank { "Verse" })
                .put("positive_local_styles", JSONArray(listOf("solo female voice", "expressive sung vocal")))
                .put("negative_local_styles", JSONArray(listOf("instrumental break", "background music")))
                .put("duration_ms", durationFor(s.lines.size))
                .put("lines", lines))
        }
        val cp = JSONObject()
            .put("positive_global_styles", JSONArray(plan.positive))
            .put("negative_global_styles", JSONArray(plan.negative))
            .put("sections", secs)
        return JSONObject().put("composition_plan", cp).put("model_id", "music_v1")
    }

    /**
     * গান তৈরি করে out ফাইলে লেখে (স্ট্রিম এন্ডপয়েন্ট চালু থাকলে খণ্ড খণ্ড করে নামে)।
     * onProgress(নামা-বাইট) মাঝেমধ্যে ডাকা হয়। ব্যর্থ হলে SingErr ছোঁড়ে।
     */
    fun generate(c: Context, plan: Plan, out: File, onProgress: (Long) -> Unit = {}) {
        val key = Prefs.singerKey(c)
        if (key.isBlank()) throw SingErr("key", "Singing API Key দেওয়া নেই")
        val path = if (Prefs.singerStream(c)) "/v1/music/stream" else "/v1/music"
        val url = Prefs.singerBase(c) + path + "?output_format=mp3_44100_128"
        val req = Request.Builder().url(url)
            .header("xi-api-key", key)
            .header("Accept", "audio/mpeg")
            .post(buildBody(plan).toString().toRequestBody(JSON))
            .build()
        try {
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) {
                    val txt = try { r.body?.string().orEmpty() } catch (_: Exception) { "" }
                    throw describe(r.code, txt)
                }
                val ct = r.body?.contentType()?.toString().orEmpty()
                if (ct.isNotEmpty() && !ct.startsWith("audio") && !ct.contains("octet-stream")) {
                    val txt = try { r.body?.string().orEmpty() } catch (_: Exception) { "" }
                    throw describe(r.code, txt, "সার্ভার অডিও দেয়নি")
                }
                val src = r.body?.source() ?: throw SingErr("server", "সার্ভার খালি উত্তর দিয়েছে")
                out.parentFile?.mkdirs()
                var total = 0L
                var lastReport = 0L
                out.outputStream().use { os ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                        total += n
                        if (total - lastReport > 64 * 1024) { lastReport = total; onProgress(total) }
                    }
                }
                if (total < 8 * 1024) {
                    out.delete()
                    throw SingErr("server", "সার্ভার থেকে খুব ছোট/ভাঙা অডিও এসেছে")
                }
            }
        } catch (e: SingErr) {
            out.delete(); throw e
        } catch (e: IOException) {
            out.delete(); throw SingErr("net", "ইন্টারনেট/সংযোগে সমস্যা বা সময়মতো উত্তর আসেনি")
        }
    }

    /** HTTP ত্রুটি → সোজা বাংলা বার্তা (ElevenLabs-এর detail.status/message দেখে) */
    fun describe(code: Int, body: String, fallback: String = ""): SingErr {
        var status = ""
        var msg = ""
        try {
            val j = JSONObject(body)
            val d = j.opt("detail")
            when (d) {
                is JSONObject -> { status = d.optString("status"); msg = d.optString("message") }
                is String -> msg = d
                is JSONArray -> msg = d.optJSONObject(0)?.optString("msg").orEmpty()
            }
        } catch (_: Exception) { msg = body.take(160) }
        val low = (status + " " + msg).lowercase()
        val tail = msg.take(140).let { if (it.isBlank()) "" else " ($it)" }
        return when {
            low.contains("quota") || low.contains("credit") ->
                SingErr("quota", "Singing API-র কোটা/ক্রেডিট শেষ। প্ল্যান দেখুন বা পরে চেষ্টা করুন।$tail")
            code == 401 || code == 403 && low.contains("key") || low.contains("invalid_api_key") ->
                SingErr("key", "Singing API Key গ্রহণ হয়নি বা Music তৈরির অনুমতি নেই।$tail")
            code == 402 || code == 403 ->
                SingErr("plan", "এই অ্যাকাউন্ট/প্ল্যানে Music API ব্যবহারের অনুমতি নেই (পেইড প্ল্যান লাগতে পারে)।$tail")
            code == 429 ->
                SingErr("rate", "একসাথে অনেক অনুরোধ বা রেট-সীমা। একটু পরে আবার বলুন।$tail")
            code == 400 || low.contains("bad_prompt") || low.contains("copyright") ->
                SingErr("policy", "সার্ভার এই অনুরোধ নীতিমালায় আটকেছে (কপিরাইটযুক্ত নাম/লিরিক্স থাকলে এমন হয়)। মৌলিক কথায় আবার চেষ্টা করা হবে।$tail")
            code == 422 ->
                SingErr("other", "অনুরোধের গঠন সার্ভার নেয়নি$tail")
            code >= 500 ->
                SingErr("server", "Singing সার্ভারে সাময়িক গোলমাল ($code)। একটু পরে আবার চেষ্টা করুন।")
            else -> SingErr("other", (fallback.ifBlank { "গান তৈরি হয়নি" }) + " ($code)$tail")
        }
    }
}
