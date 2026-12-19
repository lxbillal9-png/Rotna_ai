package com.ratna.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Google-এর Extended Voice Library (gemini-4-live, ২০০০+ preset voice)। নাম অনুমান করা হয় না:
 * Gemini API-র ListVoices (GET /v1beta/voices?type=prebuilt&gender=…) থেকে আসল তালিকা আনা হয়,
 * ছেলে/মেয়ে আসে API-র gender ফিল্টার থেকেই। ফলাফল ক্যাশ হয়; নতুন কোনো ID এখানে লেখা নেই।
 */
object ExtendedVoices {

    class Voice(val id: String, val gender: VoiceCatalog.Gender, val lang: String, val accent: String, val persona: String)

    private const val CACHE = "extVoices"
    private const val PER_GENDER = 25
    private val main = Handler(Looper.getMainLooper())
    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    }

    fun listUrl(gender: String, lang: String?, size: Int): String =
        "https://generativelanguage.googleapis.com/v1beta/voices?type=prebuilt&gender=$gender&page_size=$size" +
            (if (lang != null) "&language_code=$lang" else "")

    private fun str(o: JSONObject, camel: String, snake: String): String =
        o.optString(camel).ifEmpty { o.optString(snake) }

    /** ListVoices-এর উত্তর থেকে prebuilt কণ্ঠ বের করে; [skip] = মূল ৩০টির নাম (ডুপ্লিকেট এড়াতে) */
    fun parse(body: String, gender: VoiceCatalog.Gender, skip: Set<String>): List<Voice> {
        val out = ArrayList<Voice>()
        try {
            val arr = JSONObject(body).optJSONArray("voices") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val type = o.optString("type")
                if (type.isNotEmpty() && !type.contains("prebuilt", ignoreCase = true)) continue
                val id = o.optString("id").ifEmpty { str(o, "displayName", "display_name") }
                if (id.isEmpty() || id in skip || out.any { it.id == id }) continue
                out.add(Voice(id, gender, str(o, "languageCode", "language_code"), o.optString("accent"), o.optString("persona")))
            }
        } catch (_: Exception) { }
        return out
    }

    fun toJson(list: List<Voice>): String {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("g", if (it.gender == VoiceCatalog.Gender.MALE) "M" else "F")
                .put("lang", it.lang).put("accent", it.accent).put("persona", it.persona))
        }
        return a.toString()
    }

    fun fromJson(s: String): List<Voice> {
        val out = ArrayList<Voice>()
        try {
            val a = JSONArray(s)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Voice(o.getString("id"), if (o.optString("g") == "M") VoiceCatalog.Gender.MALE else VoiceCatalog.Gender.FEMALE,
                    o.optString("lang"), o.optString("accent"), o.optString("persona")))
            }
        } catch (_: Exception) { }
        return out
    }

    fun cached(c: Context): List<Voice> = fromJson(Prefs.sp2(c).getString(CACHE, "") ?: "")
    fun isMale(c: Context, name: String): Boolean = cached(c).any { it.id == name && it.gender == VoiceCatalog.Gender.MALE }

    /** API থেকে আসল তালিকা আনে (ব্যাকগ্রাউন্ড থ্রেড); [onDone] মূল থ্রেডে ডাকা হয়। */
    fun refresh(c: Context, onDone: (Boolean, String) -> Unit) {
        val app = c.applicationContext
        val key = Prefs.apiKey(app)
        if (key.isBlank()) { onDone(false, "আগে API Key দিন"); return }
        Thread {
            var ok = false
            var msg: String
            try {
                val skip = VoiceCatalog.entries.map { it.name }.toSet()
                val all = ArrayList<Voice>()
                for (g in listOf(VoiceCatalog.Gender.FEMALE, VoiceCatalog.Gender.MALE)) {
                    val gs = if (g == VoiceCatalog.Gender.FEMALE) "female" else "male"
                    // বাংলাদেশের বাংলা আগে; না পেলে ভাষা-ফিল্টার ছাড়া
                    var got = fetch(key, listUrl(gs, "bn-BD", PER_GENDER), g, skip)
                    if (got.isEmpty()) got = fetch(key, listUrl(gs, null, PER_GENDER), g, skip)
                    all.addAll(got)
                }
                if (all.isEmpty()) {
                    msg = "API থেকে নতুন কণ্ঠ পাওয়া যায়নি"
                } else {
                    Prefs.sp2(app).edit().putString(CACHE, toJson(all)).apply()
                    ok = true
                    msg = "${all.size}টি নতুন কণ্ঠ এসেছে"
                }
            } catch (e: Exception) {
                msg = e.message ?: "তালিকা আনা গেল না"
            }
            main.post { onDone(ok, msg) }
        }.start()
    }

    private fun fetch(key: String, url: String, g: VoiceCatalog.Gender, skip: Set<String>): List<Voice> {
        val req = Request.Builder().url(url).header("x-goog-api-key", key).build()
        http.newCall(req).execute().use { r ->
            val body = r.body?.string() ?: ""
            if (!r.isSuccessful) throw RuntimeException("Voices API ত্রুটি (${r.code}) — Key/ইন্টারনেট দেখুন")
            return parse(body, g, skip)
        }
    }
}
