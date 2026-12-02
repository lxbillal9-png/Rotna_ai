package com.ratna.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Gemini TTS: মেয়েলি, মিষ্টি কণ্ঠ। ব্যর্থ হলে ফোনের কণ্ঠে ফিরে যায়। */
object GeminiVoice {
    private val MODELS = listOf("gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts")
    val VOICES = listOf("Leda", "Aoede", "Sulafat", "Zephyr", "Kore", "Callirrhoe")

    @Volatile private var track: AudioTrack? = null
    @Volatile private var stopFlag = false

    fun fetch(ctx: Context, text: String): ByteArray? {
        val prompt = "Say in a sweet, soft, loving and gentle young woman's voice, warm and affectionate: " +
            text.take(700)
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                    .put("prebuiltVoiceConfig", JSONObject().put("voiceName", Prefs.gVoice(ctx))))))
            .toString().toByteArray(Charsets.UTF_8)

        for (model in MODELS) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 15000
                conn.readTimeout = 40000
                conn.doOutput = true
                conn.setRequestProperty("content-type", "application/json")
                conn.setRequestProperty("x-goog-api-key", Prefs.apiKey(ctx))
                conn.outputStream.use { it.write(body) }
                if (conn.responseCode !in 200..299) continue
                val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val parts = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                for (i in 0 until parts.length()) {
                    val part = parts.getJSONObject(i)
                    val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                    val data = inline?.optString("data")
                    if (!data.isNullOrBlank()) return Base64.decode(data, Base64.DEFAULT)
                }
            } catch (e: Exception) {
                // পরের মডেল বা ফোনের কণ্ঠ
            }
        }
        return null
    }

    /** 24kHz, 16-bit, mono PCM চালায় এবং ঠোঁট নড়ানোর জন্য আওয়াজের মাত্রা পাঠায়। */
    fun play(pcm: ByteArray, onLevel: (Float) -> Unit) {
        stopFlag = false
        val rate = 24000
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(max(minBuf, 4800))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        t.play()
        val chunk = 2400 // ~50ms
        var off = 0
        while (off < pcm.size && !stopFlag) {
            val n = min(chunk, pcm.size - off)
            t.write(pcm, off, n)
            var sum = 0.0
            var cnt = 0
            var i = 0
            while (i + 1 < n) {
                val s = ((pcm[off + i + 1].toInt() shl 8) or (pcm[off + i].toInt() and 0xff)).toShort().toInt()
                sum += s.toDouble() * s
                cnt++
                i += 2
            }
            val rms = if (cnt > 0) sqrt(sum / cnt) else 0.0
            onLevel((rms / 7000.0).toFloat().coerceIn(0f, 1f))
            off += n
        }
        try { t.stop() } catch (e: Exception) { }
        t.release()
        track = null
    }

    fun stop() {
        stopFlag = true
        try { track?.pause(); track?.flush() } catch (e: Exception) { }
    }
}
