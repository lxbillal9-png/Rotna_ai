package com.ratna.app

import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Gemini Live API (WebSocket) — রিয়েল-টাইম কণ্ঠ, টুল-কল সহ। */
class LiveClient(private val cb: Callback) {

    interface Callback {
        fun onReady()
        fun onAudio(pcm: ByteArray)
        fun onInputText(t: String)
        fun onOutputText(t: String)
        fun onTurnComplete()
        fun onInterrupted()
        fun onToolCall(id: String, name: String, args: JSONObject)
        fun onToolCancel(ids: List<String>)
        fun onResumeHandle(handle: String)
        fun onGoAway()
        fun onClosed(reason: String, wasReady: Boolean)
        /** সার্ভার error বার্তা (অডিও জেনারেশন ব্যর্থতাসহ) — ডিফল্টে উপেক্ষা, Live সার্ভিস fallback চালায় */
        fun onError(message: String) {}
        /** generation শেষ (turnComplete-এর আগে আসতে পারে) */
        fun onGenerationComplete() {}
    }

    companion object {
        private const val URL =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        private val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)   // মৃত চেষ্টায় আটকে না থেকে দ্রুত পরেরটায় যাওয়া
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .build()
        }
    }

    @Volatile var ready = false
        private set
    @Volatile private var ws: WebSocket? = null
    @Volatile private var closedNotified = false

    fun connect(apiKey: String, setup: JSONObject) {
        val req = Request.Builder().url(URL).header("x-goog-api-key", apiKey.trim()).build()
        ws = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("setup", setup).toString())
            }
            override fun onMessage(webSocket: WebSocket, text: String) = handle(text)
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = handle(bytes.utf8())
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                notifyClosed("বন্ধ ($code) $reason")
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                notifyClosed("বন্ধ ($code) $reason")
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                var extra = ""
                try {
                    if (response != null) {
                        val b = response.body?.string().orEmpty()
                        val m = try { JSONObject(b).getJSONObject("error").optString("message") } catch (_: Exception) { b }
                        extra = "HTTP ${response.code} ${m.take(140)} "
                    }
                } catch (_: Exception) { }
                notifyClosed((extra + (t.message ?: "সংযোগ ব্যর্থ")).trim())
            }
        })
    }

    private fun notifyClosed(reason: String) {
        if (closedNotified) return
        closedNotified = true
        val was = ready
        ready = false
        cb.onClosed(reason, was)
    }

    private fun handle(text: String) {
        try {
            val o = JSONObject(text)
            if (o.has("setupComplete")) { ready = true; cb.onReady(); return }

            o.optJSONObject("serverContent")?.let { sc ->
                sc.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                    for (i in 0 until parts.length()) {
                        val p = parts.getJSONObject(i)
                        val inl = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data")
                        val d = inl?.optString("data").orEmpty()
                        if (d.isNotEmpty()) cb.onAudio(Base64.decode(d, Base64.DEFAULT))
                        // অডিও না এসে লেখা উত্তর এলে সেটাও ধরো (TTS fallback-এর জন্য)
                        val txt = p.optString("text")
                        if (txt.isNotEmpty()) cb.onOutputText(txt)
                    }
                }
                sc.optJSONObject("inputTranscription")?.optString("text")?.let { if (it.isNotEmpty()) cb.onInputText(it) }
                sc.optJSONObject("outputTranscription")?.optString("text")?.let { if (it.isNotEmpty()) cb.onOutputText(it) }
                if (sc.optBoolean("interrupted")) cb.onInterrupted()
                if (sc.optBoolean("generationComplete")) cb.onGenerationComplete()
                if (sc.optBoolean("turnComplete")) cb.onTurnComplete()
            }

            o.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { calls ->
                for (i in 0 until calls.length()) {
                    val c = calls.getJSONObject(i)
                    cb.onToolCall(c.optString("id"), c.optString("name"), c.optJSONObject("args") ?: JSONObject())
                }
            }
            o.optJSONObject("toolCallCancellation")?.optJSONArray("ids")?.let { a ->
                cb.onToolCancel((0 until a.length()).map { a.getString(it) })
            }
            o.optJSONObject("sessionResumptionUpdate")?.let { u ->
                val h = u.optString("newHandle")
                if (u.optBoolean("resumable", true) && h.isNotEmpty()) cb.onResumeHandle(h)
            }
            if (o.has("goAway")) cb.onGoAway()
            o.optJSONObject("error")?.let { e ->
                val m = e.optString("message").ifEmpty { e.toString() }
                cb.onError(m.take(200))
            }
        } catch (_: Exception) { }
    }

    fun sendAudio(buf: ByteArray, len: Int) {
        if (!ready) return
        val b64 = Base64.encodeToString(buf, 0, len, Base64.NO_WRAP)
        ws?.send("{\"realtimeInput\":{\"audio\":{\"mimeType\":\"audio/pcm;rate=16000\",\"data\":\"$b64\"}}}")
    }

    fun sendAudioEnd() {
        if (ready) ws?.send("{\"realtimeInput\":{\"audioStreamEnd\":true}}")
    }

    fun sendText(text: String) {
        if (!ready) return
        ws?.send(JSONObject().put("realtimeInput", JSONObject().put("text", text)).toString())
    }

    fun sendJpeg(jpeg: ByteArray) {
        if (!ready) return
        val b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        ws?.send("{\"realtimeInput\":{\"video\":{\"mimeType\":\"image/jpeg\",\"data\":\"$b64\"}}}")
    }

    fun sendToolResponse(id: String, name: String, result: String) {
        val fr = JSONObject().put("id", id).put("name", name)
            .put("response", JSONObject().put("result", result))
        val msg = JSONObject().put(
            "toolResponse",
            JSONObject().put("functionResponses", org.json.JSONArray().put(fr))
        )
        ws?.send(msg.toString())
    }

    fun close() {
        closedNotified = true
        ready = false
        try { ws?.close(1000, "bye") } catch (_: Exception) { }
        ws = null
    }
}
