package com.ratna.app

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * OpenAI / OpenRouter / লোকাল (OpenAI-সামঞ্জস্যপূর্ণ) এবং Anthropic Claude-এর অ্যাডাপ্টার।
 * শুধু টেক্সট-চ্যাট (ফোন-টুল নেই)। সব ত্রুটি Result-এ পরিষ্কার বাংলা বার্তা হয়ে আসে; টাইমআউট সেটিংস থেকে।
 * API Key কোথাও লগ হয় না।
 */
object ProviderChat {
    class Msg(val role: String, val text: String)
    class Result(val ok: Boolean, val text: String)

    private val JSON = "application/json".toMediaType()
    private const val ANTHROPIC_VERSION = "2023-06-01"

    private fun client(c: Context): OkHttpClient {
        val t = Prefs.providerTimeout(c).toLong()
        return OkHttpClient.Builder()
            .connectTimeout(minOf(t, 20L), TimeUnit.SECONDS)
            .readTimeout(t, TimeUnit.SECONDS)
            .callTimeout(t + 15, TimeUnit.SECONDS)
            .build()
    }

    private fun baseUrl(c: Context, id: Providers.Id): String = when (id) {
        Providers.Id.OPENAI -> "https://api.openai.com/v1"
        Providers.Id.OPENROUTER -> "https://openrouter.ai/api/v1"
        Providers.Id.GROQ -> "https://api.groq.com/openai/v1"
        Providers.Id.ANTHROPIC -> "https://api.anthropic.com/v1"
        Providers.Id.LOCAL -> {
            val u = Prefs.localUrl(c).trim().trimEnd('/')
            val withScheme = if (u.contains("://")) u else "http://$u"
            // শুধু পথ (path) অংশে "/v1" খুঁজি — হোস্টনেমে "v1" থাকলে (যেমন v1server)
            // আগের কোড ভুল করে /v1 যোগ করা বাদ দিত, আর বড় হাতের "HTTP://" দিলে ঠিকানা ভেঙে যেত।
            val path = withScheme.substringAfter("://").substringAfter('/', "")
            if ("/$path".contains("/v1")) withScheme else "$withScheme/v1"
        }
        Providers.Id.GEMINI -> ""
    }

    private fun apiKey(c: Context, id: Providers.Id): String = Prefs.providerKey(c, id.key)

    private fun headers(c: Context, id: Providers.Id, b: Request.Builder): Request.Builder {
        val k = apiKey(c, id)
        if (id == Providers.Id.ANTHROPIC) {
            b.header("x-api-key", k).header("anthropic-version", ANTHROPIC_VERSION)
        } else if (k.isNotBlank()) {
            b.header("Authorization", "Bearer $k")
        }
        if (id == Providers.Id.OPENROUTER) b.header("X-Title", "Ratna AI")
        return b
    }

    private fun errMsg(body: String): String = try {
        val o = JSONObject(body)
        val e = o.opt("error")
        when (e) {
            is JSONObject -> e.optString("message").ifBlank { body.take(160) }
            is String -> e
            else -> body.take(160)
        }
    } catch (_: Exception) { body.take(160) }

    private fun friendly(id: Providers.Id, code: Int, raw: String): String {
        val m = errMsg(raw).take(160)
        return when {
            code == 401 || code == 403 -> "${id.label}: Key গ্রহণ হয়নি বা অনুমতি নেই। সেটিংসে Key যাচাই করুন। ($m)"
            code == 404 -> "${id.label}: মডেল বা ঠিকানা পাওয়া যায়নি — মডেলের নাম/সার্ভারের ঠিকানা দেখুন। ($m)"
            code == 429 -> "${id.label}: ব্যবহারের সীমা/কোটা বা ব্যালেন্স শেষ। একটু পরে চেষ্টা করুন বা অ্যাকাউন্টের বিলিং দেখুন। ($m)"
            code in 500..599 -> "${id.label}: সার্ভারে সমস্যা ($code)। একটু পরে আবার চেষ্টা করুন।"
            else -> "${id.label} বলছে ($code): $m"
        }
    }

    private fun mergeAlternating(msgs: List<Msg>): List<Msg> {
        val out = ArrayList<Msg>()
        for (m in msgs) {
            if (m.text.isBlank()) continue
            if (out.isEmpty() && m.role != "user") continue
            if (out.isNotEmpty() && out.last().role == m.role) {
                val prev = out.removeAt(out.lastIndex)
                out.add(Msg(m.role, prev.text + "\n" + m.text))
            } else out.add(m)
        }
        return out
    }

    /** একবার চ্যাট। msgs-এ role = "user" | "assistant"। */
    fun chat(c: Context, id: Providers.Id, system: String, msgs: List<Msg>, modelOverride: String? = null): Result {
        if (id == Providers.Id.GEMINI) return Result(false, "Gemini আলাদা পথে চলে")
        if (!Providers.configured(c, id)) return Result(false, "${id.label}: ${if (id == Providers.Id.LOCAL) "সার্ভারের ঠিকানা" else "API Key"} দেওয়া নেই।")
        val model = modelOverride ?: Providers.model(c, id)
        if (model.isBlank()) return Result(false, "${id.label}: মডেলের নাম দেওয়া নেই।")
        val m = mergeAlternating(msgs)
        if (m.isEmpty()) return Result(false, "কোনো বার্তা নেই")
        return try {
            if (id == Providers.Id.ANTHROPIC) anthropic(c, model, system, m) else openAiCompat(c, id, model, system, m)
        } catch (e: SocketTimeoutException) {
            Result(false, "${id.label}: সময়মতো উত্তর এল না (${Prefs.providerTimeout(c)} সেকেন্ড)। আবার চেষ্টা করুন বা সেটিংসে টাইমআউট বাড়ান।")
        } catch (e: IOException) {
            Result(false, "${id.label}: সংযোগ হয়নি${if (id == Providers.Id.LOCAL) " — সার্ভার চালু আছে কিনা ও ঠিকানা ঠিক কিনা দেখুন" else " — ইন্টারনেট দেখুন"}।")
        } catch (e: Exception) {
            Result(false, "${id.label}: সমস্যা — ${(e.message ?: e.javaClass.simpleName).take(120)}")
        }
    }

    private fun openAiCompat(c: Context, id: Providers.Id, model: String, system: String, msgs: List<Msg>): Result {
        val arr = JSONArray()
        if (system.isNotBlank()) arr.put(JSONObject().put("role", "system").put("content", system))
        for (m in msgs) arr.put(JSONObject().put("role", m.role).put("content", m.text.take(8000)))
        val body = JSONObject().put("model", model).put("messages", arr).put("stream", false)
        val req = headers(c, id, Request.Builder().url(baseUrl(c, id) + "/chat/completions"))
            .post(body.toString().toRequestBody(JSON)).build()
        client(c).newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) return Result(false, friendly(id, r.code, s))
            val msg = JSONObject(s).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            val content = msg?.opt("content")
            val text = when (content) {
                is String -> content
                is JSONArray -> (0 until content.length()).joinToString("") { content.optJSONObject(it)?.optString("text").orEmpty() }
                else -> ""
            }.trim()
            return if (text.isEmpty()) Result(false, "${id.label}: উত্তর খালি এসেছে") else Result(true, text)
        }
    }

    private fun anthropic(c: Context, model: String, system: String, msgs: List<Msg>): Result {
        val arr = JSONArray()
        for (m in msgs) arr.put(JSONObject().put("role", if (m.role == "user") "user" else "assistant").put("content", m.text.take(8000)))
        val body = JSONObject().put("model", model).put("max_tokens", 2048).put("messages", arr)
        if (system.isNotBlank()) body.put("system", system)
        val req = headers(c, Providers.Id.ANTHROPIC, Request.Builder().url(baseUrl(c, Providers.Id.ANTHROPIC) + "/messages"))
            .post(body.toString().toRequestBody(JSON)).build()
        client(c).newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) return Result(false, friendly(Providers.Id.ANTHROPIC, r.code, s))
            val blocks = JSONObject(s).optJSONArray("content")
            val text = if (blocks == null) "" else (0 until blocks.length()).joinToString("") {
                val b = blocks.getJSONObject(it)
                if (b.optString("type") == "text") b.optString("text") else ""
            }.trim()
            return if (text.isEmpty()) Result(false, "Anthropic Claude: উত্তর খালি এসেছে") else Result(true, text)
        }
    }

    /** মডেল-তালিকা (Key যাচাইও হয়, টোকেন খরচ ছাড়া)। ব্যর্থ হলে Exception নয়, (খালি তালিকা, কারণ) ফেরত। */
    fun listModels(c: Context, id: Providers.Id): Pair<List<String>, String?> {
        if (id == Providers.Id.GEMINI) return emptyList<String>() to "Gemini-র মডেল-তালিকা Gemini-র নিজস্ব সেটিংসে"
        return try {
            val url = baseUrl(c, id) + "/models" + if (id == Providers.Id.ANTHROPIC) "?limit=50" else ""
            val req = headers(c, id, Request.Builder().url(url)).get().build()
            client(c).newCall(req).execute().use { r ->
                val s = r.body?.string().orEmpty()
                if (!r.isSuccessful) return emptyList<String>() to friendly(id, r.code, s)
                val data = JSONObject(s).optJSONArray("data") ?: return emptyList<String>() to "তালিকা পাওয়া যায়নি"
                val l = (0 until data.length()).mapNotNull { data.optJSONObject(it)?.optString("id")?.takeIf { n -> n.isNotBlank() } }
                l to null
            }
        } catch (e: SocketTimeoutException) { emptyList<String>() to "সময় শেষ (টাইমআউট)" }
        catch (e: IOException) { emptyList<String>() to "সংযোগ হয়নি" }
        catch (e: Exception) { emptyList<String>() to (e.message ?: e.javaClass.simpleName).take(100) }
    }

    /** পরীক্ষা চালিয়ে ফল মনে রাখে (ডায়াগনস্টিকে "Tested/Failed" দেখানোর বাস্তব প্রমাণ হিসেবে) */
    fun testAndRecord(c: Context, id: Providers.Id): String {
        val r = test(c, id)
        val ok = !r.contains("✗")
        Prefs.sp2(c).edit().putString("ptest_${id.key}", "${if (ok) "ok" else "fail"}|${System.currentTimeMillis()}").apply()
        return r
    }

    /** শেষ পরীক্ষার ফল: Pair(ok, সময়) অথবা null (কখনো পরীক্ষা হয়নি) */
    fun lastTest(c: Context, id: Providers.Id): Pair<Boolean, Long>? {
        val s = Prefs.sp2(c).getString("ptest_${id.key}", "") ?: ""
        val p = s.split("|")
        if (p.size != 2) return null
        return (p[0] == "ok") to (p[1].toLongOrNull() ?: 0L)
    }

    /** সংযোগ-পরীক্ষা: (১) মডেল-তালিকা/Key (২) ছোট্ট একটা বার্তা। ফল বাংলায়, লাইন ধরে। */
    fun test(c: Context, id: Providers.Id): String {
        val sb = StringBuilder()
        sb.append("${id.label}\n")
        if (id == Providers.Id.GEMINI) {
            val k = Prefs.apiKey(c)
            if (k.isBlank()) return sb.append("Key: ✗ দেওয়া নেই").toString()
            val r = GeminiApi.check(k)
            return sb.append(when (r.kind) {
                GeminiApi.Kind.OK -> "Key: ✓ ঠিক; চ্যাট-মডেল ${r.textModels.size}টি, লাইভ-মডেল ${r.liveModels.size}টি"
                GeminiApi.Kind.BAD_KEY -> "Key: ✗ গ্রহণ হয়নি — ${r.message}"
                GeminiApi.Kind.NET -> "সংযোগ: ✗ ${r.message}"
            }).toString()
        }
        if (!Providers.configured(c, id)) return sb.append(if (id == Providers.Id.LOCAL) "ঠিকানা: ✗ দেওয়া নেই" else "Key: ✗ দেওয়া নেই").toString()
        val (models, why) = listModels(c, id)
        if (why != null) sb.append("সংযোগ/Key: ✗ $why\n") else sb.append("সংযোগ/Key: ✓ ঠিক (মডেল-তালিকা ${models.size}টি)\n")
        if (models.isNotEmpty()) Prefs.sp2(c).edit().putString("pmodels_${id.key}", models.take(60).joinToString(",")).apply()
        val model = Providers.model(c, id)
        if (model.isBlank()) return sb.append("মডেল: ✗ নাম দেওয়া নেই").toString()
        if (why != null && id != Providers.Id.LOCAL) return sb.append("মডেল পরীক্ষা বাদ — আগে সংযোগ ঠিক করুন").toString()
        val r = chat(c, id, "", listOf(Msg("user", "Reply with the single word: ok")))
        sb.append("চ্যাট ($model): ").append(if (r.ok) "✓ উত্তর এসেছে" else "✗ ${r.text}")
        return sb.toString()
    }

    fun cachedModels(c: Context, id: Providers.Id): List<String> =
        (Prefs.sp2(c).getString("pmodels_${id.key}", "") ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }
}
