package com.ratna.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.SocketTimeoutException
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * টেক্সট-চ্যাটের মস্তিষ্ক (Gemini REST): প্রশ্নোত্তর, কোড, ইন্টারনেট সার্চ, ছবি বানানো,
 * আর ফোন-কন্ট্রোল টুল — সব এক কথোপকথনে। স্মৃতি জমা থাকে ChatStore-এ।
 */
object ChatEngine {

    class HttpErr(val code: Int, msg: String) : Exception(msg)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            .build()
    }
    private val streamHttp: OkHttpClient by lazy {
        http.newBuilder().readTimeout(45, TimeUnit.SECONDS).callTimeout(240, TimeUnit.SECONDS).build()
    }
    private val main = Handler(Looper.getMainLooper())

    /** উত্তর আসতে থাকলে (শব্দে শব্দে) মূল থ্রেডে ডাকা হয়। খালি লেখা = নতুন ধাপ শুরু। */
    @Volatile var onPartial: ((String) -> Unit)? = null
    @Volatile private var thinkingOff = true

    private fun emit(t: String) { main.post { onPartial?.invoke(t) } }

    // বর্তমান নতুন Flash মডেল আগে; Key-এর models.list থেকে পাওয়া মডেলও fallback-এ থাকবে।
    // পুরোনো 2.5/3.5 নাম শুধু Google-এর তালিকায় থাকলে শেষের fallback হিসেবে আসবে।
    private val TEXT_MODELS = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite")
    private val IMAGE_MODELS = listOf("gemini-2.5-flash-image", "gemini-3.1-flash-image")
    private val HIDE = setOf("stop_assistant", "write_in_chat")

    @Volatile var busy = false
        private set

    // ---------------- HTTP ----------------
    private fun post(key: String, model: String, body: JSONObject): JSONObject {
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", key)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val m = try { JSONObject(s).getJSONObject("error").optString("message") } catch (_: Exception) { s.take(200) }
                throw HttpErr(r.code, m)
            }
            JSONObject(s)
        }
    }

    private class Turn(val text: String, val calls: List<JSONObject>, val why: String)

    private fun streamOnce(key: String, model: String, body: JSONObject): Turn {
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse")
            .header("x-goog-api-key", key)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return streamHttp.newCall(req).execute().use { r ->
            if (!r.isSuccessful) {
                val s = r.body?.string().orEmpty()
                val m = try { JSONObject(s).getJSONObject("error").optString("message") } catch (_: Exception) { s.take(200) }
                throw HttpErr(r.code, m)
            }
            val src = r.body?.source() ?: throw Exception("খালি উত্তর এসেছে")
            val sb = StringBuilder()
            val calls = ArrayList<JSONObject>()
            var why = ""
            while (true) {
                val line = src.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val js = line.removePrefix("data:").trim()
                if (js.isEmpty() || js == "[DONE]") continue
                val o = try { JSONObject(js) } catch (_: Exception) { continue }
                val cand = o.optJSONArray("candidates")?.optJSONObject(0)
                val parts = cand?.optJSONObject("content")?.optJSONArray("parts")
                if (parts != null) for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    if (p.optJSONObject("functionCall") != null) calls.add(p)
                    else if (p.has("text") && !p.optBoolean("thought")) {
                        sb.append(p.optString("text"))
                        emit(sb.toString())
                    }
                }
                val fr = cand?.optString("finishReason").orEmpty()
                if (fr.isNotEmpty()) why = fr
                val br = o.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                if (br.isNotEmpty()) why = br
            }
            Turn(sb.toString(), calls, why)
        }
    }

    /** স্ট্রিম ব্যর্থ হলে সাধারণ (নন-স্ট্রিম) অনুরোধে একই উত্তর আনা */
    private fun plainTurn(key: String, model: String, body: JSONObject): Turn {
        val res = post(key, model, body)
        val cand = res.optJSONArray("candidates")?.optJSONObject(0)
        val parts = cand?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        val calls = ArrayList<JSONObject>()
        if (parts != null) for (i in 0 until parts.length()) {
            val p = parts.getJSONObject(i)
            if (p.optJSONObject("functionCall") != null) calls.add(p)
            else if (p.has("text") && !p.optBoolean("thought")) sb.append(p.optString("text"))
        }
        val why = res.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            .ifEmpty { cand?.optString("finishReason").orEmpty() }
        if (sb.isNotEmpty()) emit(sb.toString())
        return Turn(sb.toString(), calls, why)
    }

    @Volatile private var toolsBroken = false

    /** চ্যাটের জন্য চেষ্টার মডেল-তালিকা: আগে কাজ করা → Key দিয়ে Google থেকে পাওয়া → জানা নাম */
    private fun textModelList(c: Context): List<String> {
        var found = Prefs.textModels(c)
        if (found.isEmpty()) {
            val r = GeminiApi.check(Prefs.apiKey(c))
            if (r.kind == GeminiApi.Kind.OK) {
                if (r.textModels.isNotEmpty()) Prefs.setTextModels(c, r.textModels)
                if (r.imageModels.isNotEmpty()) Prefs.setImageModels(c, r.imageModels)
                if (r.liveModels.isNotEmpty()) Prefs.setLiveModels(c, r.liveModels)
                found = r.textModels
            } else if (r.kind == GeminiApi.Kind.BAD_KEY) {
                throw HttpErr(403, "API Key গ্রহণ হয়নি — " + r.message)
            }
        }
        // stale saved model যেন নতুন মডেলগুলোর আগে দীর্ঘ সময় আটকে না রাখে।
        return (listOf(Prefs.textModel(c)) + TEXT_MODELS + found.take(12))
            .filter { it.isNotBlank() }.distinct()
    }

    private fun nextTurn(c: Context, body: JSONObject): Turn {
        val key = Prefs.apiKey(c)
        val pref = Prefs.textModel(c)
        val models = textModelList(c)
        var last: Exception? = null
        for (m in models) {
            // একই 404/429 মডেলে তিনবার অপেক্ষা নয়: একবার ব্যর্থ হলেই পরের মডেল।
            emit("")
                if (thinkingOff) {
                    body.put("generationConfig", JSONObject().put("thinkingConfig", JSONObject().put("thinkingBudget", 0)))
                } else body.remove("generationConfig")
                if (toolsBroken) body.remove("tools")
                try {
                    val t = try {
                        streamOnce(key, m, body)
                    } catch (e: HttpErr) {
                        throw e
                    } catch (e: SocketTimeoutException) {
                        throw e
                    } catch (e: Exception) {
                        plainTurn(key, m, body)       // স্ট্রিমে গোলমাল — সাধারণ পদ্ধতিতে
                    }
                    if (m != pref) Prefs.setTextModel(c, m)
                    return t
                } catch (e: HttpErr) {
                    last = HttpErr(e.code, "[$m] ${e.message}")
                    val msg = (e.message ?: "").lowercase()
                    if (e.code == 400 && msg.contains("thinking") && thinkingOff) { thinkingOff = false; continue }
                    val modelProblem = e.code == 404 || e.code == 429 || e.code >= 500 ||
                        msg.contains("is not found") || msg.contains("not supported for")
                    if (modelProblem) break                       // পরের মডেলে
                    if (e.code == 400 && body.has("tools") && !toolsBroken) {
                        // টুলের তালিকা নিয়ে আপত্তি — টুল ছাড়া অন্তত উত্তর দিই
                        toolsBroken = true
                        RatnaState.system("টুল ছাড়া উত্তর দিচ্ছি (Google আপত্তি জানিয়েছে: ${(e.message ?: "").take(90)})")
                        continue
                    }
                    throw last as HttpErr
                } catch (e: SocketTimeoutException) {
                    last = e
                    break
                }
        }
        throw last ?: Exception("চলার মতো মডেল পাওয়া যায়নি")
    }

    private fun callText(c: Context, body: JSONObject): JSONObject {
        val key = Prefs.apiKey(c)
        val pref = Prefs.textModel(c)
        var last: Exception? = null
        for (m in textModelList(c)) {
            try {
                val r = post(key, m, body)
                if (m != pref) Prefs.setTextModel(c, m)
                return r
            } catch (e: HttpErr) {
                last = e
                val msg = (e.message ?: "").lowercase()
                val modelProblem = e.code == 404 || e.code == 429 || e.code >= 500 ||
                    msg.contains("is not found") || msg.contains("not supported for")
                if (!modelProblem) throw e
            }
        }
        throw last ?: Exception("চলার মতো মডেল পাওয়া যায়নি")
    }

    fun friendly(e: HttpErr): String {
        val m = (e.message ?: "").take(150)
        return when {
            e.code == 429 -> "Google-এর ব্যবহারের সীমা ছুঁয়েছে (বিনামূল্যের কোটা)। একটু পরে চেষ্টা করুন। ($m)"
            e.code == 400 && m.contains("API key", true) -> "API Key কাজ করছে না। সেটিংসে Key যাচাই করুন।"
            e.code == 401 || e.code == 403 -> "API Key গ্রহণ হয়নি বা অনুমতি নেই। সেটিংসে Key যাচাই করুন। ($m)"
            else -> "Google বলছে (${e.code}): $m"
        }
    }

    private fun declarations(): JSONArray {
        val src = Persona.toolDeclarations()
        val out = JSONArray()
        for (i in 0 until src.length()) {
            val o = src.getJSONObject(i)
            if (o.optString("name") !in HIDE) out.put(o)
        }
        return out
    }

    /** টুল ছাড়া এক-দফা লেখা তৈরি (সংক্ষিপ্ত লেখা)। ব্যর্থ হলে HttpErr/IOException ছোঁড়ে। json=true হলে JSON উত্তর চায়। */
    fun generate(c: Context, prompt: String, json: Boolean = false): String {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val res = callText(c, body)
        val parts = res.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) for (i in 0 until parts.length()) {
            val p = parts.getJSONObject(i)
            if (p.has("text") && !p.optBoolean("thought")) sb.append(p.optString("text"))
        }
        return sb.toString().trim()
    }

    // ---------------- পাবলিক ----------------
    /** ব্যবহারকারীর বার্তা ChatStore-এ আগেই থাকতে হবে। onDone মূল থ্রেডে ডাকা হয় (null = সফল)। */
    fun runAsync(c: Context, onDone: ((String?) -> Unit)? = null) {
        val app = c.applicationContext
        if (busy) {
            onDone?.let { cb -> main.post { cb("আগের উত্তর এখনো আসছে, একটু অপেক্ষা করুন") } }
            return
        }
        val route = TaskRouter.choose(app, lastUserText(app))
        if (route.provider == null) {
            // ইন্টারনেট নেই/অফলাইন মোড: স্থানীয় সীমিত উত্তর, নইলে পরিষ্কার বার্তা (অনর্থক রিট্রাই/ঝুলে থাকা নয়)
            val local = OfflineBrain.answer(app, lastUserText(app))
            if (local != null) ChatStore.add(app, "model", local, notify = true)
            onDone?.let { cb -> main.post { cb(if (local != null) null else Regional.noNet(app)) } }
            return
        }
        if (route.provider != Providers.Id.GEMINI) {
            busy = true
            val id: Providers.Id = route.provider!!
            Thread {
                val err: String? = try { runProvider(app, id) } catch (e: Throwable) { "সমস্যা: ${(e.message ?: e.javaClass.simpleName).take(160)}" } finally { busy = false }
                onDone?.let { cb -> main.post { cb(err) } }
            }.apply { name = "Ratna-Chat-P"; isDaemon = true; start() }
            return
        }
        if (Prefs.apiKey(app).isBlank()) {
            onDone?.let { cb -> main.post { cb("আগে সেটিংসে Gemini API Key দিন (অথবা অন্য প্রোভাইডার বাছুন)") } }
            return
        }
        busy = true
        Thread {
            var err: String? = try {
                run(app)
            } catch (e: HttpErr) {
                val local = OfflineBrain.answer(app, lastUserText(app))
                if (local != null) { ChatStore.add(app, "model", local, notify = true); null }
                else friendly(e)
            } catch (e: SocketTimeoutException) {
                "Google থেকে সময়মতো উত্তর এল না। ইন্টারনেট দেখে আবার চেষ্টা করুন।"
            } catch (e: java.io.IOException) {
                // DNS/সংযোগ/SSL ত্রুটি — নেটওয়ার্ক মাঝপথে গেলে
                val local = OfflineBrain.answer(app, lastUserText(app))
                if (local != null) { ChatStore.add(app, "model", local, notify = true); null }
                else "ইন্টারনেটে সংযোগ হয়নি। সংযোগ দেখে আবার চেষ্টা করুন।"
            } catch (e: Throwable) {
                "সমস্যা: ${(e.message ?: e.javaClass.simpleName).take(160)}"
            } finally {
                busy = false
            }
            onDone?.let { cb -> main.post { cb(err) } }
        }.apply { name = "Ratna-Chat"; isDaemon = true; start() }
    }

    /** Gemini ছাড়া অন্য প্রোভাইডারে টেক্সট-চ্যাট (ফোন-টুল ছাড়া)। null = সফল */
    private fun runProvider(c: Context, id: Providers.Id): String? {
        val msgs = ChatStore.recent(c, 24).map {
            ProviderChat.Msg(if (it.role == "user") "user" else "assistant",
                if (it.text.isBlank() && it.image != null) "[ছবি তৈরি করা হয়েছিল]"
                else if (it.role == "user") Regional.annotateInput(c, it.text) else it.text)
        }
        val r = ProviderChat.chat(c, id, Persona.chatPrompt(c), msgs)
        if (!r.ok) {
            // API error হলেও আঞ্চলিক/অফলাইন fallback: স্থানীয় উত্তর থাকলে সেটাই (dialect বজায় থাকে)
            val local = OfflineBrain.answer(c, lastUserText(c))
            if (local != null) { ChatStore.add(c, "model", local, notify = true); return null }
            return r.text
        }
        val t = clean(r.text)
        if (t.isEmpty()) return "উত্তর আসেনি। আবার চেষ্টা করুন।"
        ChatStore.add(c, "model", t, notify = true)
        return null
    }

    /** ভয়েস থেকে লম্বা লেখা/কোড চ্যাটে লিখতে দেওয়া (write_in_chat টুল)। */
    fun sendAsync(c: Context, request: String) {
        val app = c.applicationContext
        ChatStore.add(app, "user", request, notify = true)
        runAsync(app) { err -> if (err != null) RatnaState.system(err) }
    }

    private fun lastUserText(c: Context): String =
        ChatStore.recent(c, 4).lastOrNull { it.role == "user" }?.text.orEmpty()

    private fun norm(t: String) = t.lowercase().replace(Regex("[\\s\\p{Punct}।]+"), "")

    private val LEAK_MARK = Regex("\\[(গোপন সিস্টেম-নির্দেশ|আত্ম-বিশ্লেষণ রিপোর্ট)[^\\]]*\\]")
    private val INTERNAL = listOf("self_analysis", "ratna_settings", "device_info", "improvement_plan", "bluetooth_control", "systemInstruction")

    /** ভেতরের নির্দেশ/টুলের নাম ভুল করে উত্তরে এসে গেলে বাদ দেয় */
    private fun clean(t: String): String =
        t.replace(LEAK_MARK, "").lines().filterNot { l -> INTERNAL.any { l.contains(it) } }.joinToString("\n").trim()

    // ---------------- মূল লুপ ----------------
    private fun run(c: Context): String? {
        val contents = JSONArray()
        var lastRole = ""
        val hist = ChatStore.recent(c, 24)
        for ((idx, m) in hist.withIndex()) {
            val role = if (m.role == "user") "user" else "model"
            var txt = if (m.text.isBlank() && m.image != null) "[ছবি তৈরি করা হয়েছিল]" else m.text
            if (role == "user") txt = Regional.annotateInput(c, txt)
            if (txt.isBlank()) continue
            if (contents.length() == 0 && role != "user") continue
            // আগের ব্যর্থ/অনুত্তরিত বার্তা নতুন বার্তার সঙ্গে মিশে গেলে মডেল পুরনো প্রশ্নের উত্তরই বারবার দিত — তাই চিহ্নিত করে আলাদা রাখি
            if (role == "user" && idx < hist.lastIndex && hist.drop(idx + 1).firstOrNull()?.role == "user") {
                txt = "[আগের বার্তা — উত্তর দেওয়া হয়নি]: " + txt
            }
            // ব্যবহারকারীর দেওয়া ছবি (সবশেষ বার্তায়) Gemini vision-এ পাঠানো
            val imgPart = if (role == "user" && idx == hist.lastIndex && m.image != null) {
                try {
                    val bytes = java.io.File(m.image).readBytes()
                    if (bytes.isNotEmpty() && bytes.size < 4_000_000)
                        JSONObject().put("inlineData", JSONObject()
                            .put("mimeType", "image/jpeg")
                            .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP)))
                    else null
                } catch (_: Throwable) { null }
            } else null
            if (role == lastRole && imgPart == null) {
                val prev = contents.getJSONObject(contents.length() - 1)
                val p = prev.getJSONArray("parts").getJSONObject(0)
                p.put("text", p.optString("text") + "\n" + txt.take(6000))
            } else {
                val parts = JSONArray().put(JSONObject().put("text", txt.take(6000)))
                if (imgPart != null) parts.put(imgPart)
                contents.put(JSONObject().put("role", role).put("parts", parts))
                lastRole = role
            }
        }
        if (contents.length() == 0) return "কোনো বার্তা নেই"

        val sys = JSONObject().put("parts", JSONArray().put(JSONObject().put("text", Persona.chatPrompt(c))))
        val tools = JSONArray().put(JSONObject().put("functionDeclarations", declarations()))

        val userTexts = hist.filter { it.role == "user" }.map { norm(it.text) }
        val lastModel = hist.lastOrNull { it.role == "model" }?.text?.let { norm(it) }.orEmpty()
        // ব্যবহারকারী নিজে একই প্রশ্ন দুইবার করলে একই উত্তর স্বাভাবিক; নইলে হুবহু পুনরাবৃত্তি আটকাই
        val newQuestion = userTexts.size < 2 || userTexts[userTexts.lastIndex] != userTexts[userTexts.lastIndex - 1]
        var dupRetried = false
        var step = 0
        while (step++ < 14) {
            val body = JSONObject().put("systemInstruction", sys).put("contents", contents).put("tools", tools)
            emit("")
            val turn = nextTurn(c, body)
            if (turn.calls.isEmpty()) {
                val t = clean(turn.text.trim())
                if (t.isEmpty()) return "উত্তর আসেনি (${turn.why.ifEmpty { "অজানা কারণ" }})। আবার চেষ্টা করুন।"
                if (!dupRetried && newQuestion && t.length > 25 && lastModel.isNotEmpty() && norm(t) == lastModel) {
                    dupRetried = true
                    contents.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", t))))
                    contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text",
                        "[গোপন নির্দেশ — এ নিয়ে কিছু বলো না] এই উত্তরটি আগের উত্তরের হুবহু একই। ব্যবহারকারীর সবশেষ বার্তার জন্য আলাদা, সরাসরি প্রাসঙ্গিক উত্তর দাও; আগেরটা পুনরাবৃত্তি করো না।")))) 
                    continue
                }
                ChatStore.add(c, "model", t, notify = true)
                return null
            }
            val parts = JSONArray()
            if (turn.text.isNotBlank()) parts.put(JSONObject().put("text", turn.text))
            turn.calls.forEach { parts.put(it) }
            val calls = turn.calls.map { it.getJSONObject("functionCall") }

            contents.put(JSONObject().put("role", "model").put("parts", parts))
            val respParts = JSONArray()
            val extra = JSONArray()
            for (fc in calls) {
                val name = fc.optString("name")
                val args = fc.optJSONObject("args") ?: JSONObject()
                val result = try {
                    if (name == "look_at_screen") {
                        val r = RatnaAccess.instance?.lookMarked()
                        if (r == null) "স্ক্রিনশট নেওয়া যায়নি — read_screen ব্যবহার করো"
                        else {
                            extra.put(JSONObject().put("inlineData", JSONObject()
                                .put("mimeType", "image/jpeg").put("data", Base64.encodeToString(r.first, Base64.NO_WRAP))))
                            r.second
                        }
                    } else Tools.run(c, name, args)
                } catch (e: Exception) { "ত্রুটি: ${e.message}" }
                Tools.logLine(name, result)?.let { RatnaState.system(it) }
                val fr = JSONObject().put("name", name).put("response", JSONObject().put("result", result))
                if (fc.has("id")) fr.put("id", fc.optString("id"))
                respParts.put(JSONObject().put("functionResponse", fr))
            }
            for (i in 0 until extra.length()) respParts.put(extra.getJSONObject(i))
            contents.put(JSONObject().put("role", "user").put("parts", respParts))
        }
        return "অনেক ধাপ হয়ে গেছে, তাই থামলাম। আবার বলুন।"
    }

    // ---------------- ইন্টারনেট সার্চ ----------------
    fun webSearch(c: Context, query: String): String {
        if (query.isBlank()) return "কী খুঁজব বলো"
        return try {
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text",
                        "ইন্টারনেট থেকে তাজা ও নির্ভরযোগ্য তথ্য খুঁজে বাংলায় সংক্ষেপে (তারিখ/সংখ্যা সহ) জানাও: $query")))))
                .put("tools", JSONArray().put(JSONObject().put("googleSearch", JSONObject())))
            val res = callText(c, body)
            val cand = res.optJSONArray("candidates")?.optJSONObject(0)
            val parts = cand?.optJSONObject("content")?.optJSONArray("parts")
            val sb = StringBuilder()
            if (parts != null) for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
            val chunks = cand?.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
            if (chunks != null && chunks.length() > 0) {
                sb.append("\nসূত্র: ")
                for (i in 0 until minOf(3, chunks.length())) {
                    val w = chunks.getJSONObject(i).optJSONObject("web")
                    val t = w?.optString("title").orEmpty()
                    val u = w?.optString("uri").orEmpty()
                    if (t.isNotEmpty() || u.isNotEmpty()) sb.append(t).append(if (u.isNotEmpty()) " ($u)" else "").append("; ")
                }
            }
            sb.toString().trim().take(3500).ifEmpty { "কিছু পাইনি" }
        } catch (e: HttpErr) { "সার্চ ব্যর্থ: ${friendly(e)}" } catch (e: Exception) { "সার্চ ব্যর্থ: ${e.message}" }
    }

    // ---------------- ছবি বানানো ----------------
    private val imgHttp: OkHttpClient by lazy {
        http.newBuilder().readTimeout(100, TimeUnit.SECONDS).callTimeout(130, TimeUnit.SECONDS).build()
    }

    private fun saveImage(c: Context, bytes: ByteArray, mime: String): String {
        val ext = if (mime.contains("jpeg") || mime.contains("jpg")) "jpg" else "png"
        val stamp = System.currentTimeMillis()
        val dir = File(c.filesDir, "images").apply { mkdirs() }
        val f = File(dir, "img_$stamp.$ext")
        f.writeBytes(bytes)
        val uri = saveToGallery(c, bytes, if (mime.startsWith("image")) mime.substringBefore(';') else "image/png", "Ratna_$stamp.$ext")
        ChatStore.add(c, "model", "", f.absolutePath, uri, notify = true)
        return "ছবি তৈরি হয়েছে এবং চ্যাটে দেখানো হয়েছে" + if (uri != null) " (গ্যালারির Pictures/Ratna ফোল্ডারেও সেভ)" else ""
    }

    /** বিনা-চাবির বিকল্প ছবি-সার্ভিস: Gemini-র ছবির মডেল না চললে (ফ্রি Key-তে সাধারণত চলে না) এটা দিয়ে বানানো */
    private fun fallbackImage(c: Context, prompt: String): String? {
        val seed = (System.currentTimeMillis() % 100000).toInt()
        val q = Uri.encode(prompt.take(600))
        val urls = listOf(
            "https://image.pollinations.ai/prompt/$q?width=1024&height=1024&nologo=true&seed=$seed",
            "https://image.pollinations.ai/prompt/$q?width=768&height=768&nologo=true&model=turbo&seed=$seed"
        )
        for (u in urls) {
            try {
                val req = Request.Builder().url(u).header("User-Agent", "Mozilla/5.0").build()
                val res = imgHttp.newCall(req).execute()
                res.use { r ->
                    val ct = r.body?.contentType()?.toString().orEmpty()
                    val bytes = r.body?.bytes() ?: ByteArray(0)
                    if (r.isSuccessful && ct.startsWith("image") && bytes.size > 4000) return saveImage(c, bytes, ct)
                }
            } catch (_: Exception) { }
        }
        return null
    }

    fun generateImage(c: Context, prompt: String): String {
        if (prompt.isBlank()) return "কী ছবি বানাব বলো"
        val key = Prefs.apiKey(c)
        if (key.isBlank()) return "API Key নেই"
        try { if (Prefs.imageModels(c).isEmpty()) textModelList(c) } catch (_: Exception) { }
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))
        var lastErr = "ছবি আসেনি"
        for (m in (Prefs.imageModels(c).take(3) + IMAGE_MODELS).distinct()) {
            try {
                val res = post(key, m, body)
                val parts = res.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                if (parts != null) for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    val inl = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data") ?: continue
                    val d = inl.optString("data")
                    if (d.isEmpty()) continue
                    val mime = inl.optString("mimeType").ifEmpty { inl.optString("mime_type") }.ifEmpty { "image/png" }
                    return saveImage(c, Base64.decode(d, Base64.DEFAULT), mime)
                }
                lastErr = "মডেল ছবি দেয়নি"
            } catch (e: HttpErr) {
                lastErr = "[$m] ${e.code}: ${(e.message ?: "").take(120)}"
            } catch (e: Exception) {
                lastErr = e.message ?: "ত্রুটি"
            }
        }
        // Gemini-র ছবির মডেল না চললে বিকল্প সার্ভিস
        fallbackImage(c, prompt)?.let { return it }
        return "ছবি বানানো যায়নি — $lastErr। বিকল্প ছবি-সার্ভিসও সাড়া দেয়নি, ইন্টারনেট দেখে একটু পরে আবার বলুন।"
    }

    // ---------------- নিজে পরীক্ষা ----------------
    /** সেটিংসের "চ্যাট পরীক্ষা": কোথায় আটকাচ্ছে তা সোজা ভাষায় দেখায় (ব্যাকগ্রাউন্ড থ্রেডে ডাকুন) */
    fun selfTest(c: Context): String {
        val key = Prefs.apiKey(c)
        if (key.isBlank()) return "API Key দেওয়া নেই।"
        val chk = GeminiApi.check(key)
        val sb = StringBuilder()
        when (chk.kind) {
            GeminiApi.Kind.OK -> {
                sb.append("Key: ঠিক ✓\n")
                if (chk.textModels.isNotEmpty()) Prefs.setTextModels(c, chk.textModels)
                if (chk.imageModels.isNotEmpty()) Prefs.setImageModels(c, chk.imageModels)
                if (chk.liveModels.isNotEmpty()) Prefs.setLiveModels(c, chk.liveModels)
            }
            GeminiApi.Kind.BAD_KEY -> return "Key: ✗ গ্রহণ হয়নি — ${chk.message}"
            GeminiApi.Kind.NET -> return "ইন্টারনেট/সংযোগ সমস্যা — ${chk.message}"
        }
        sb.append("চ্যাট-মডেল (Google-এর তালিকা): ").append(chk.textModels.take(3).joinToString(", ").ifEmpty { "কোনোটাই পাওয়া যায়নি" }).append('\n')
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user")
            .put("parts", JSONArray().put(JSONObject().put("text", "শুধু একটা শব্দ বলো: ঠিক")))))
        var chatOk = false
        for (m in (chk.textModels.take(3) + TEXT_MODELS).distinct().take(4)) {
            try {
                val r = post(key, m, body)
                val t = r.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text").orEmpty()
                sb.append("• $m → ✓ ${t.trim().take(20)}\n")
                chatOk = true
                break
            } catch (e: HttpErr) {
                sb.append("• $m → ✗ ${e.code} ${(e.message ?: "").take(80)}\n")
            } catch (e: Exception) {
                sb.append("• $m → ✗ ${(e.message ?: "").take(60)}\n")
            }
        }
        sb.append(if (chatOk) "চ্যাট: চলছে ✓\n" else "চ্যাট: ✗ কোনো মডেল সাড়া দেয়নি\n")
        sb.append("ছবির মডেল: ").append(chk.imageModels.take(2).joinToString(", ").ifEmpty { "নেই (বিকল্প সার্ভিস ব্যবহার হবে)" })
        return sb.toString()
    }

    private fun saveToGallery(c: Context, bytes: ByteArray, mime: String, name: String): String? {
        if (Build.VERSION.SDK_INT < 29) return null
        return try {
            val v = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Ratna")
            }
            val uri = c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return null
            c.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            uri.toString()
        } catch (_: Exception) { null }
    }
}
