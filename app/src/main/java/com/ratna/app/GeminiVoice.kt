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

/** Gemini TTS. ছোট ছোট বাক্যে অডিও তৈরি করে দ্রুত প্রথম অংশ শোনায়। */
object GeminiVoice {
    // আগে 3.1 preview চেষ্টা করে দীর্ঘ fallback delay হতো। স্থিতিশীল TTS মডেলটি আগে/একমাত্র ব্যবহার।
    private const val MODEL = "gemini-2.5-flash-preview-tts"
    val VOICES = listOf("Leda", "Aoede", "Sulafat", "Zephyr", "Kore", "Callirrhoe")

    @Volatile private var track: AudioTrack? = null
    @Volatile private var stopFlag = false

    fun fetch(ctx: Context, text: String): ByteArray? {
        val cleanText = text.trim().take(220)
        if (cleanText.isBlank()) return null

        val prompt = "Speak naturally in Bengali with a sweet, soft, warm and gentle young woman's voice: $cleanText"
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                    .put("prebuiltVoiceConfig", JSONObject().put("voiceName", Prefs.gVoice(ctx))))))
            .toString().toByteArray(Charsets.UTF_8)

        var conn: HttpURLConnection? = null
        return try {
            val cleanKey = Prefs.apiKey(ctx).trim()
            val encKey = java.net.URLEncoder.encode(cleanKey, "UTF-8")
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=$encKey"
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 25000
                doOutput = true
                setRequestProperty("content-type", "application/json")
                setRequestProperty("x-goog-api-key", cleanKey)
            }
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val detail = try {
                    conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                } catch (_: Exception) { "" }
                throw IllegalStateException("Gemini TTS API $code ${detail.take(180)}")
            }
            val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parts = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                val data = inline?.optString("data")
                if (!data.isNullOrBlank()) return Base64.decode(data, Base64.DEFAULT)
            }
            throw IllegalStateException("Gemini TTS থেকে অডিও আসেনি")
        } finally {
            conn?.disconnect()
        }
    }

    /** 24kHz, 16-bit, mono PCM চালায়। */
    fun play(pcm: ByteArray, onLevel: (Float) -> Unit) {
        stopFlag = false
        val rate = 24000
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(minBuf, 4800))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        try {
            t.play()
            val chunk = 2400
            var off = 0
            while (off < pcm.size && !stopFlag) {
                val n = min(chunk, pcm.size - off)
                t.write(pcm, off, n)
                var sum = 0.0
                var cnt = 0
                var i = 0
                while (i + 1 < n) {
                    val sample = ((pcm[off + i + 1].toInt() shl 8) or
                        (pcm[off + i].toInt() and 0xff)).toShort().toInt()
                    sum += sample.toDouble() * sample
                    cnt++
                    i += 2
                }
                val rms = if (cnt > 0) sqrt(sum / cnt) else 0.0
                onLevel((rms / 7000.0).toFloat().coerceIn(0f, 1f))
                off += n
            }
        } finally {
            try { if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop() } catch (_: Exception) {}
            t.release()
            track = null
        }
    }

    fun stop() {
        stopFlag = true
        try { track?.pause(); track?.flush() } catch (_: Exception) {}
    }
}
