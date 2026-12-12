package com.ratna.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * রত্নার নিজস্ব সেটিংসের (SharedPreferences "ratna2") ব্যাকআপ ও রোলব্যাক।
 * অ্যাডমিন-টুল দিয়ে প্রতিটি সেটিংস-বদলের আগে স্বয়ংক্রিয় স্ন্যাপশট নেওয়া হয়; শেষ ১০টি রাখা হয়।
 * API Key / গোপন তথ্য স্ন্যাপশটে ঢোকে না (বাদ)। চ্যাট-ইতিহাস ফাইল স্ন্যাপশটে নেই।
 * (অ্যাপের সোর্স কোড রত্না নিজে বদলাতে পারে না — তাই সোর্স-ব্যাকআপ নেই; ZIP/GitHub-ই সোর্সের ব্যাকআপ।)
 */
object SettingsBackup {
    private const val KEEP = 10

    private fun skip(k: String) = k == "key" || k == "key_enc" || k.startsWith("singerKey") || k.startsWith("pkey_")

    private fun dir(c: Context) = File(c.filesDir, "settings_backups").apply { mkdirs() }

    private fun files(c: Context): List<File> = (dir(c).listFiles() ?: emptyArray()).filter { it.name.endsWith(".json") }.sortedBy { it.name }

    fun count(c: Context): Int = files(c).size

    fun snapshot(c: Context, label: String): Boolean = try {
        val sp = c.applicationContext.getSharedPreferences("ratna2", Context.MODE_PRIVATE)
        val o = JSONObject()
        for ((k, v) in sp.all) {
            if (skip(k)) continue
            val e = JSONObject()
            when (v) {
                is Boolean -> e.put("t", "b").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                is String -> e.put("t", "s").put("v", v)
                is Set<*> -> e.put("t", "ss").put("v", JSONArray(v.map { it.toString() }))
                else -> continue
            }
            o.put(k, e)
        }
        val ts = System.currentTimeMillis()
        val root = JSONObject().put("label", label).put("ts", ts).put("prefs", o)
        File(dir(c), "snap_${ts}.json").writeText(root.toString())
        files(c).dropLast(KEEP).forEach { it.delete() }
        true
    } catch (_: Exception) { false }

    /** সর্বশেষ স্ন্যাপশটে ফেরা (সেটি তালিকা থেকে সরে যায়)। ফেরত: ব্যবহারকারীকে জানানোর বার্তা */
    fun rollback(c: Context): String {
        val f = files(c).lastOrNull() ?: return "ফিরে যাওয়ার মতো কোনো ব্যাকআপ নেই।"
        return try {
            val root = JSONObject(f.readText())
            val o = root.getJSONObject("prefs")
            val sp = c.applicationContext.getSharedPreferences("ratna2", Context.MODE_PRIVATE)
            val ed = sp.edit()
            for (k in sp.all.keys.toList()) if (!skip(k)) ed.remove(k)
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                val e = o.getJSONObject(k)
                when (e.getString("t")) {
                    "b" -> ed.putBoolean(k, e.getBoolean("v"))
                    "i" -> ed.putInt(k, e.getInt("v"))
                    "l" -> ed.putLong(k, e.getLong("v"))
                    "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                    "s" -> ed.putString(k, e.getString("v"))
                    "ss" -> {
                        val a = e.getJSONArray("v")
                        ed.putStringSet(k, (0 until a.length()).map { i -> a.getString(i) }.toSet())
                    }
                }
            }
            ed.apply()
            val label = root.optString("label")
            f.delete()
            "সেটিংস আগের অবস্থায় ফেরানো হয়েছে (ব্যাকআপ: $label)। API Key ও চ্যাট-ইতিহাস অপরিবর্তিত।"
        } catch (e: Exception) { "রোলব্যাক ব্যর্থ: ${(e.message ?: e.javaClass.simpleName).take(80)}" }
    }
}
