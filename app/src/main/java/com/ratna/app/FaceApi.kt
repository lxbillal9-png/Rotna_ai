package com.ratna.app

import android.content.Context
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** ব্যাকএন্ড-ক্লায়েন্ট। প্রতিটি অনুরোধ ডিভাইস-সিক্রেট দিয়ে HMAC-SHA256 স্বাক্ষরিত (সময় + এককালীন nonce সহ)। */
object FaceApi {
    class Result(val ok: Boolean, val code: Int, val json: JSONObject?, val error: String)

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
    }
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val rnd = SecureRandom()

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun sha256Hex(b: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(b))

    fun validUrl(u: String) = u.trim().lowercase().startsWith("https://") && u.trim().length > 12

    private fun call(c: Context, method: String, path: String, body: JSONObject?, bearer: String? = null, signed: Boolean = true): Result {
        val base = FaceConfig.baseUrl(c)
        if (base.isEmpty()) return Result(false, 0, null, "ব্যাকএন্ডের ঠিকানা সেট করা নেই")
        return exec(c, base, method, path, body, bearer, signed)
    }

    private fun exec(c: Context, base: String, method: String, path: String, body: JSONObject?, bearer: String?, signed: Boolean): Result {
        if (!validUrl(base)) return Result(false, 0, null, "শুধু https ঠিকানা গ্রহণযোগ্য")
        val bytes = (body?.toString() ?: "").toByteArray(Charsets.UTF_8)
        val rb = Request.Builder().url(base + path)
        if (signed) {
            val secret = FaceConfig.secret(c) ?: return Result(false, 0, null, "ডিভাইস নিবন্ধিত নয়")
            val ts = (System.currentTimeMillis() / 1000).toString()
            val nb = ByteArray(16); rnd.nextBytes(nb); val nonce = hex(nb)
            val msg = "$ts\n$nonce\n${method.uppercase()}\n$path\n${sha256Hex(bytes)}"
            val mac = Mac.getInstance("HmacSHA256"); mac.init(SecretKeySpec(secret, "HmacSHA256"))
            rb.header("X-Device-Id", FaceConfig.deviceId(c)).header("X-Timestamp", ts).header("X-Nonce", nonce)
                .header("X-Signature", hex(mac.doFinal(msg.toByteArray(Charsets.UTF_8))))
        }
        if (bearer != null) rb.header("Authorization", "Bearer $bearer")
        if (method.uppercase() == "GET") rb.get() else rb.method(method.uppercase(), bytes.toRequestBody(JSON))
        return try {
            http.newCall(rb.build()).execute().use { r ->
                val txt = r.body?.string().orEmpty()
                val j = try { JSONObject(txt) } catch (_: Exception) { null }
                if (r.isSuccessful) Result(true, r.code, j, "")
                else Result(false, r.code, j, errorText(r.code, j))
            }
        } catch (e: Exception) {
            Result(false, 0, null, "ইন্টারনেট/সার্ভারে সংযোগ হয়নি")
        }
    }

    private fun errorText(code: Int, j: JSONObject?): String {
        val d = j?.optString("detail").orEmpty()
        return when {
            d.isNotEmpty() -> d
            code == 401 -> "অনুমোদন ব্যর্থ"
            code == 429 -> "অনেকবার চেষ্টা হয়েছে, একটু পরে আবার চেষ্টা করুন"
            else -> "সার্ভার ত্রুটি ($code)"
        }
    }

    /** প্রথমবার ডিভাইস নিবন্ধন — সেটআপ কোড মালিকের গোপন কোড; সার্ভারে কোডটি মিললেই ডিভাইস-সিক্রেট ফেরত আসে */
    fun register(c: Context, url: String, setupCode: String): Result {
        val u = url.trim().trimEnd('/')
        if (!validUrl(u)) return Result(false, 0, null, "ঠিকানা https:// দিয়ে শুরু হতে হবে")
        val r = exec(c, u, "POST", "/v1/device/register", JSONObject().put("setup_code", setupCode).put("device_name", android.os.Build.MODEL ?: "android"), null, false)
        if (!r.ok) return r
        val did = r.json?.optString("device_id").orEmpty()
        val sec = r.json?.optString("device_secret").orEmpty()
        if (did.isEmpty() || sec.isEmpty()) return Result(false, 0, null, "সার্ভারের উত্তর ভুল")
        if (!FaceConfig.saveRegistration(c, u, did, sec)) return Result(false, 0, null, "ফোনে নিরাপদে সংরক্ষণ করা যায়নি")
        return r
    }

    fun status(c: Context) = call(c, "GET", "/v1/status", null)

    fun challenge(c: Context, purpose: String) = call(c, "POST", "/v1/face/challenge", JSONObject().put("purpose", purpose))

    fun submit(c: Context, enroll: Boolean, challengeId: String, frames: JSONArray, replace: Boolean = false, setupCode: String? = null): Result {
        val b = JSONObject().put("challenge_id", challengeId).put("frames", frames).put("replace", replace)
        if (setupCode != null) b.put("setup_code", setupCode)
        return call(c, "POST", if (enroll) "/v1/face/enroll" else "/v1/face/verify", b)
    }

    fun sessionCheck(c: Context, token: String): Boolean {
        val r = call(c, "POST", "/v1/session/check", JSONObject(), token)
        return r.ok && r.json?.optBoolean("ok", false) == true
    }

    fun sessionEnd(c: Context, token: String) { call(c, "POST", "/v1/session/end", JSONObject(), token) }

    fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
