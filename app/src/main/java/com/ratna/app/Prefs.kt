package com.ratna.app

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("ratna", Context.MODE_PRIVATE)

    fun apiKey(c: Context): String = sp(c).getString("key", "") ?: ""
    fun setApiKey(c: Context, v: String) = sp(c).edit().putString("key", v.trim()).apply()

    fun info(c: Context): String = sp(c).getString("info", "") ?: ""
    fun setInfo(c: Context, v: String) = sp(c).edit().putString("info", v).apply()
    fun addInfo(c: Context, line: String) = setInfo(c, (info(c) + "\n- " + line.trim()).trim())

    fun readNotif(c: Context): Boolean = sp(c).getBoolean("notif", true)
    fun setReadNotif(c: Context, v: Boolean) = sp(c).edit().putBoolean("notif", v).apply()

    // ফোনের নিজস্ব কণ্ঠ
    fun voice(c: Context): String = sp(c).getString("voice", "") ?: ""
    fun setVoice(c: Context, v: String) = sp(c).edit().putString("voice", v).apply()

    // মধুর কণ্ঠ (Gemini)
    fun sweet(c: Context): Boolean = sp(c).getBoolean("sweet", true)
    fun setSweet(c: Context, v: Boolean) = sp(c).edit().putBoolean("sweet", v).apply()
    fun gVoice(c: Context): String = sp(c).getString("gvoice", "Leda") ?: "Leda"
    fun setGVoice(c: Context, v: String) = sp(c).edit().putString("gvoice", v).apply()

    // চার্জ দিলে/খুললে বলা
    fun chargeTalk(c: Context): Boolean = sp(c).getBoolean("chargeTalk", true)
    fun setChargeTalk(c: Context, v: Boolean) = sp(c).edit().putBoolean("chargeTalk", v).apply()
}
