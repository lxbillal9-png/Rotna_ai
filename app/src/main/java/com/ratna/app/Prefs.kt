package com.ratna.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("ratna", Context.MODE_PRIVATE)

    fun apiKey(c: Context): String = sp(c).getString("key", "") ?: ""
    fun setApiKey(c: Context, v: String) = sp(c).edit().putString("key", v.trim()).apply()

    fun info(c: Context): String = sp(c).getString("info", "") ?: ""
    fun setInfo(c: Context, v: String) = sp(c).edit().putString("info", v).apply()
    fun addInfo(c: Context, line: String) {
        val clean = line.trim().take(300)
        if (clean.isBlank()) return
        val current = info(c).lines().filter { it.isNotBlank() }
        if (current.any { it.equals("- $clean", ignoreCase = true) || it.equals(clean, ignoreCase = true) }) return
        setInfo(c, (current + "- $clean").takeLast(80).joinToString("\n"))
    }

    /** Locally persisted short conversation context; kept on-device only. */
    fun chatHistory(c: Context): List<Pair<String, String>> {
        val raw = sp(c).getString("chat_history", "[]") ?: "[]"
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val role = o.optString("role")
                val text = o.optString("text")
                if ((role == "user" || role == "assistant") && text.isNotBlank()) role to text else null
            }
        } catch (_: Exception) { emptyList() }
    }

    fun saveChatHistory(c: Context, items: List<Pair<String, String>>) {
        val a = JSONArray()
        items.takeLast(24).forEach { (role, text) ->
            a.put(JSONObject().put("role", role).put("text", text.take(1800)))
        }
        sp(c).edit().putString("chat_history", a.toString()).apply()
    }

    fun clearChatHistory(c: Context) = sp(c).edit().remove("chat_history").apply()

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
