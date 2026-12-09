package com.ratna.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * ছবি তৈরি।
 * ১) Gemini ইমেজ মডেল (আপনার API Key দিয়ে)
 * ২) না হলে বিনা-কী ব্যাকআপ (Pollinations)
 */
object ImageGen {
    // আগে চেষ্টা হবে বাঁদিক থেকে ডানে
    private val GEMINI_MODELS = listOf(
        "gemini-2.5-flash-image",
        "gemini-2.5-flash-image-preview",
        "gemini-2.0-flash-preview-image-generation"
    )

    @Volatile var lastBitmap: Bitmap? = null
    @Volatile var lastError: String = ""

    /** ব্যাকগ্রাউন্ড থ্রেড থেকে ডাকতে হবে। ব্যর্থ হলে null; কারণ lastError-এ থাকে। */
    fun generate(ctx: Context, userPrompt: String): Bitmap? {
        lastError = ""
        val prompt = AiClient.toEnglishPrompt(ctx, userPrompt)
        val errors = StringBuilder()

        if (Prefs.apiKey(ctx).isNotBlank()) {
            for (m in GEMINI_MODELS) {
                try {
                    val bmp = viaGemini(ctx, m, prompt)
                    if (bmp != null) { lastBitmap = bmp; return bmp }
                } catch (e: Exception) {
                    errors.append(m).append(": ").append(e.message?.take(120)).append('\n')
                }
            }
        } else {
            errors.append("Gemini Key নেই\n")
        }
        try {
            val bmp = viaPollinations(prompt)
            if (bmp != null) { lastBitmap = bmp; return bmp }
        } catch (e: Exception) {
            errors.append("backup: ").append(e.message?.take(120)).append('\n')
        }
        lastError = errors.toString().trim().ifBlank { "ছবি তৈরি করা যায়নি" }
        return null
    }

    private fun viaGemini(ctx: Context, model: String, prompt: String): Bitmap? {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", "Generate an image: $prompt")))))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("IMAGE").put("TEXT")))
            .toString().toByteArray(Charsets.UTF_8)
        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 90000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("x-goog-api-key", Prefs.apiKey(ctx))
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val d = try { conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } } catch (_: Exception) { null }
                throw RuntimeException("API $code ${d.orEmpty().take(100)}")
            }
            val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val cands = JSONObject(resp).optJSONArray("candidates") ?: return null
            if (cands.length() == 0) return null
            val parts = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: return null
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data") ?: continue
                val data = inline.optString("data")
                if (data.isNotBlank()) {
                    val bytes = Base64.decode(data, Base64.DEFAULT)
                    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }
            return null
        } finally { conn.disconnect() }
    }

    private fun viaPollinations(prompt: String): Bitmap? {
        val q = URLEncoder.encode(prompt.take(600), "UTF-8").replace("+", "%20")
        val seed = (System.currentTimeMillis() % 100000).toInt()
        val conn = URL("https://image.pollinations.ai/prompt/$q?width=768&height=768&nologo=true&seed=$seed")
            .openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 90000
            if (conn.responseCode !in 200..299) throw RuntimeException("backup API ${conn.responseCode}")
            return conn.inputStream.use { BitmapFactory.decodeStream(it) }
        } finally { conn.disconnect() }
    }

    /** গ্যালারিতে সেভ। সফল হলে true। */
    fun saveToGallery(ctx: Context, bmp: Bitmap): Boolean {
        val name = "Ratna_${System.currentTimeMillis()}.png"
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Ratna")
                }
                val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return false
                ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                true
            } else {
                val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Ratna").apply { mkdirs() }
                FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                true
            }
        } catch (e: Exception) { false }
    }
}
