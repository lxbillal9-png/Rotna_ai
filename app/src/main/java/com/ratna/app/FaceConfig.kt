package com.ratna.app

import android.content.Context

/** ফেস-ব্যাকএন্ডের সংযোগ-তথ্য। ডিভাইস-সিক্রেট Keystore দিয়ে এনক্রিপ্ট করা; APK/ZIP-এ কোনো গোপন তথ্য নেই। */
object FaceConfig {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("ratna_face", Context.MODE_PRIVATE)

    fun baseUrl(c: Context): String = sp(c).getString("url", "") ?: ""
    fun deviceId(c: Context): String = sp(c).getString("did", "") ?: ""

    fun secret(c: Context): ByteArray? {
        val enc = sp(c).getString("sec", "") ?: ""
        if (enc.isEmpty()) return null
        val b64 = KeyVault.decrypt(enc) ?: return null
        return try { android.util.Base64.decode(b64, android.util.Base64.NO_WRAP) } catch (_: Exception) { null }
    }

    /** ডিভাইস-সিক্রেট এনক্রিপ্ট করা না গেলে সংরক্ষণ করা হয় না (সাধারণ লেখায় রাখা হবে না) */
    fun saveRegistration(c: Context, url: String, deviceId: String, secretB64: String): Boolean {
        val enc = KeyVault.encrypt(secretB64) ?: return false
        sp(c).edit().putString("url", url.trim().trimEnd('/')).putString("did", deviceId).putString("sec", enc).apply()
        return true
    }

    fun isRegistered(c: Context) = baseUrl(c).isNotEmpty() && deviceId(c).isNotEmpty() && secret(c) != null

    /** একবার সফল নিবন্ধনের পর true; তখন থেকে অ্যাডমিন হতে ফেস যাচাই বাধ্যতামূলক */
    fun isEnrolled(c: Context) = sp(c).getBoolean("enrolled", false)
    fun setEnrolled(c: Context, v: Boolean) = sp(c).edit().putBoolean("enrolled", v).apply()

    fun clear(c: Context) = sp(c).edit().clear().apply()
}
