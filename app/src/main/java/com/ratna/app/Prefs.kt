package com.ratna.app

import android.content.Context
import org.json.JSONArray

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("ratna2", Context.MODE_PRIVATE)
    /** অন্য ফাইল থেকে একই SharedPreferences-এ ছোট ক্যাশ লেখার জন্য */
    fun sp2(c: Context) = sp(c)

    val FEMALE_VOICES = listOf("Leda", "Kore", "Aoede", "Zephyr", "Callirrhoe", "Autonoe", "Despina", "Sulafat", "Vindemiatrix", "Achernar")
    val MALE_VOICES = listOf("Puck", "Charon", "Fenrir", "Orus", "Algenib", "Gacrux")

    /** Gemini-র ৩০টি কণ্ঠ — নামের পাশে স্বভাব (Google-এর বর্ণনা অনুযায়ী) */
    val VOICE_STYLE: LinkedHashMap<String, String> = linkedMapOf(
        "Leda" to "তরুণ", "Aoede" to "হালকা-হাওয়ার মতো", "Sulafat" to "উষ্ণ", "Vindemiatrix" to "কোমল",
        "Achernar" to "নরম", "Callirrhoe" to "সহজ-সরল", "Zephyr" to "উজ্জ্বল", "Autonoe" to "উজ্জ্বল",
        "Despina" to "মসৃণ", "Kore" to "দৃঢ়", "Erinome" to "পরিষ্কার", "Laomedeia" to "চনমনে",
        "Pulcherrima" to "সামনে-এগোনো", "Achird" to "বন্ধুত্বপূর্ণ", "Sadachbia" to "প্রাণবন্ত", "Zubenelgenubi" to "ক্যাজুয়াল",
        "Puck" to "চঞ্চল", "Charon" to "তথ্যবহুল", "Fenrir" to "উৎসাহী", "Orus" to "দৃঢ়",
        "Algenib" to "গম্ভীর", "Gacrux" to "পরিণত", "Enceladus" to "শ্বাসমিশ্রিত", "Iapetus" to "স্পষ্ট",
        "Umbriel" to "সহজ", "Algieba" to "মসৃণ", "Rasalgethi" to "তথ্যবহুল", "Alnilam" to "দৃঢ়",
        "Schedar" to "সমতাল", "Sadaltager" to "জ্ঞানী"
    )
    val ALL_VOICES: List<String> get() = VOICE_STYLE.keys.toList()

    fun textModels(c: Context): List<String> =
        (sp(c).getString("textModels", "") ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }
    fun setTextModels(c: Context, l: List<String>) = sp(c).edit().putString("textModels", l.take(8).joinToString(",")).apply()
    fun imageModels(c: Context): List<String> =
        (sp(c).getString("imageModels", "") ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }
    fun setImageModels(c: Context, l: List<String>) = sp(c).edit().putString("imageModels", l.take(5).joinToString(",")).apply()

    fun wakeWord(c: Context) = sp(c).getBoolean("wakeWord", false)
    fun setWakeWord(c: Context, v: Boolean) = sp(c).edit().putBoolean("wakeWord", v).apply()

    fun textModel(c: Context) = sp(c).getString("textModel", "") ?: ""
    fun setTextModel(c: Context, v: String) = sp(c).edit().putString("textModel", v).apply()
    // নিরাপদ, অ-রোমান্টিক কথার ধরন। পুরোনো সেভ করা index স্বাভাবিক আলাপে সীমাবদ্ধ করা হয়।
    val PERSONAS = listOf(
        "জার্ভিস (পেশাদার, দ্রুত)", "উষ্ণ ও আন্তরিক", "বন্ধুসুলভ",
        "সাধারণ মানুষ (স্বাভাবিক আলাপ)", "রোবট (যান্ত্রিক সুর)"
    )
    /** ভয়েস কমান্ডে ধরন বদলানোর কী-নাম → PERSONAS-এর ক্রম */
    val PERSONA_KEYS = listOf("jarvis", "warm", "friend", "normal", "robot")
    val CALL_NAMES = listOf("স্যার", "ম্যাডাম", "বস", "বন্ধু", "নাম ধরে ডাকো")
    // জানা লাইভ মডেল (Gemini API)। আসল তালিকা Key দিয়ে অ্যাপ নিজেই Google থেকে খুঁজে নেয় (GeminiApi.check)।
    val MODELS = listOf(
        "gemini-3.1-flash-live-preview",
        "gemini-2.5-flash-native-audio-preview-12-2025",
        "gemini-2.5-flash-native-audio-latest"
    )

    /** Key দিয়ে Google থেকে পাওয়া, সত্যিই লাইভ-সমর্থিত মডেলের ক্যাশ */
    fun liveModels(c: Context): List<String> =
        (sp(c).getString("liveModels", "") ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }
    /** শেষবার যে (মডেল|সার্চ) দিয়ে লাইভ সফল হয়েছিল — পরেরবার সবার আগে সেটাই চেষ্টা হয় (দ্রুত সংযোগ) */
    fun lastGood(c: Context): String = sp(c).getString("lastGood", "") ?: ""
    fun setLastGood(c: Context, v: String) = sp(c).edit().putString("lastGood", v).apply()
    fun setLiveModels(c: Context, l: List<String>) = sp(c).edit().putString("liveModels", l.joinToString(",")).apply()

    /** API Key: Keystore দিয়ে এনক্রিপ্ট করা অবস্থায় রাখা হয়; আগের সাধারণ লেখা Key পেলে একবার এনক্রিপ্ট করে সরিয়ে দেয়। */
    fun apiKey(c: Context): String {
        val s = sp(c)
        val enc = s.getString("key_enc", "") ?: ""
        if (enc.isNotEmpty()) {
            val d = KeyVault.decrypt(enc)
            if (d != null) return d
        }
        val plain = s.getString("key", "") ?: ""
        if (plain.isNotEmpty()) {
            val e2 = KeyVault.encrypt(plain)
            if (e2 != null) s.edit().putString("key_enc", e2).remove("key").apply()
        }
        return plain
    }
    fun setApiKey(c: Context, v: String) {
        val nv = v.trim()
        if (nv != apiKey(c)) sp(c).edit().remove("lastGood").remove("liveModels").remove("textModels").remove("imageModels").remove("textModel").apply()
        val e = if (nv.isEmpty()) null else KeyVault.encrypt(nv)
        if (e != null) sp(c).edit().putString("key_enc", e).remove("key").apply()
        else sp(c).edit().putString("key", nv).remove("key_enc").apply()
    }

    fun model(c: Context) = sp(c).getString("model", "") ?: ""
    fun setModel(c: Context, v: String) = sp(c).edit().putString("model", v.trim()).apply()

    fun voice(c: Context) = sp(c).getString("voice", "Leda") ?: "Leda"
    fun setVoice(c: Context, v: String) = sp(c).edit().putString("voice", v).apply()

    fun persona(c: Context): Int {
        val p = sp(c)
        if (p.getInt("personaSchema", 0) < 2) {
            val old = p.getInt("persona", 0)
            val migrated = when (old) {
                0 -> 0; 1 -> 1; 2 -> 2
                in 3..6 -> 1 // পুরোনো সম্পর্কভিত্তিক ধরন → উষ্ণ ও আন্তরিক
                7 -> 3; 8 -> 4
                else -> 0
            }
            p.edit().putInt("persona", migrated).putInt("personaSchema", 2).apply()
            return migrated
        }
        return p.getInt("persona", 0).coerceIn(0, 4)
    }
    fun setPersona(c: Context, v: Int) = sp(c).edit().putInt("persona", v.coerceIn(0, 4)).putInt("personaSchema", 2).apply()

    fun callName(c: Context): Int {
        val p = sp(c)
        if (p.getInt("callNameSchema", 0) < 2) {
            val old = p.getInt("callName", 0)
            val migrated = when (old) { 4 -> 3; 5 -> 4; else -> old.coerceIn(0, 3) }
            p.edit().putInt("callName", migrated).putInt("callNameSchema", 2).apply()
            return migrated
        }
        return p.getInt("callName", 0).coerceIn(0, CALL_NAMES.lastIndex)
    }
    fun setCallName(c: Context, v: Int) = sp(c).edit().putInt("callName", v.coerceIn(0, CALL_NAMES.lastIndex)).putInt("callNameSchema", 2).apply()

    fun theme(c: Context) = sp(c).getInt("theme", 0)
    fun setTheme(c: Context, v: Int) = sp(c).edit().putInt("theme", v).apply()

    fun countryCode(c: Context) = sp(c).getString("cc", "880") ?: "880"

    private fun bool(c: Context, k: String, d: Boolean) = sp(c).getBoolean(k, d)
    private fun setBool(c: Context, k: String, v: Boolean) = sp(c).edit().putBoolean(k, v).apply()

    fun confirmSend(c: Context) = bool(c, "confirmSend", true)
    fun setConfirmSend(c: Context, v: Boolean) = setBool(c, "confirmSend", v)
    fun hideKeyboard(c: Context) = bool(c, "hideKb", true)
    fun setHideKeyboard(c: Context, v: Boolean) = setBool(c, "hideKb", v)
    fun overlay(c: Context) = bool(c, "overlay", true)
    fun setOverlay(c: Context, v: Boolean) = setBool(c, "overlay", v)
    fun readNotif(c: Context) = bool(c, "notif", false)
    fun setReadNotif(c: Context, v: Boolean) = setBool(c, "notif", v)
    fun chargeTalk(c: Context) = bool(c, "chargeTalk", true)
    fun setChargeTalk(c: Context, v: Boolean) = setBool(c, "chargeTalk", v)
    fun fullDuplex(c: Context) = bool(c, "fullDuplex", false)
    // ---------------- গান (Singer) ----------------
    /** Singer Mode — ডিফল্ট বন্ধ; বন্ধ থাকলে রত্না কখনো গান গাইবে না */
    fun singerEnabled(c: Context) = bool(c, "singerOn", false)
    fun setSingerEnabled(c: Context, v: Boolean) = setBool(c, "singerOn", v)

    /** Singing Engine-এর আলাদা API Key (Gemini Key থেকে সম্পূর্ণ আলাদা); Keystore দিয়ে এনক্রিপ্ট করা */
    fun singerKey(c: Context): String {
        val enc = sp(c).getString("singerKeyEnc", "") ?: ""
        if (enc.isNotEmpty()) KeyVault.decrypt(enc)?.let { return it }
        return sp(c).getString("singerKeyPlain", "") ?: ""   // Keystore না চললে শেষ ভরসা (অন্য অ্যাপ পড়তে পারে না)
    }
    fun setSingerKey(c: Context, v: String) {
        val nv = v.trim()
        val e = if (nv.isEmpty()) null else KeyVault.encrypt(nv)
        val ed = sp(c).edit()
        if (nv.isEmpty()) ed.remove("singerKeyEnc").remove("singerKeyPlain")
        else if (e != null) ed.putString("singerKeyEnc", e).remove("singerKeyPlain")
        else ed.putString("singerKeyPlain", nv).remove("singerKeyEnc")
        ed.apply()
    }

    val SINGER_REGIONS = listOf(
        "গ্লোবাল (api.elevenlabs.io)" to "https://api.elevenlabs.io",
        "যুক্তরাষ্ট্র (api.us.elevenlabs.io)" to "https://api.us.elevenlabs.io",
        "ইউরোপ (residency)" to "https://api.eu.residency.elevenlabs.io",
        "ভারত (residency)" to "https://api.in.residency.elevenlabs.io",
        "সিঙ্গাপুর (residency)" to "https://api.sg.residency.elevenlabs.io"
    )
    fun singerRegion(c: Context): Int = sp(c).getInt("singerRegion", 0).coerceIn(0, SINGER_REGIONS.lastIndex)
    fun setSingerRegion(c: Context, v: Int) = sp(c).edit().putInt("singerRegion", v.coerceIn(0, SINGER_REGIONS.lastIndex)).apply()
    fun singerBase(c: Context): String = SINGER_REGIONS[singerRegion(c)].second

    /** স্ট্রিম এন্ডপয়েন্ট (/v1/music/stream) ব্যবহার — ডিফল্ট চালু */
    fun singerStream(c: Context) = bool(c, "singerStream", true)
    fun setSingerStream(c: Context, v: Boolean) = setBool(c, "singerStream", v)

    val SINGER_LENGTHS = listOf("ছোট (প্রায় ৩০ সেকেন্ড)", "মাঝারি (প্রায় ১ মিনিট)", "লম্বা (প্রায় দেড় মিনিট)")
    fun singerLength(c: Context): Int = sp(c).getInt("singerLen", 0).coerceIn(0, 2)
    fun setSingerLength(c: Context, v: Int) = sp(c).edit().putInt("singerLen", v.coerceIn(0, 2)).apply()

    val SINGER_STYLES = listOf("মিষ্টি ও কোমল", "উজ্জ্বল ও প্রাণবন্ত", "গভীর ও আবেগপূর্ণ")
    fun singerStyle(c: Context): Int = sp(c).getInt("singerStyle", 0).coerceIn(0, 2)
    fun setSingerStyle(c: Context, v: Int) = sp(c).edit().putInt("singerStyle", v.coerceIn(0, 2)).apply()

    /** গানের ডিফল্ট ভাষা (index 0 = অনুরোধ অনুযায়ী অটো) */
    val SINGER_LANGS = listOf("অটো (অনুরোধ অনুযায়ী)", "বাংলা", "হিন্দি", "ইংরেজি", "উর্দু", "তামিল", "আরবি", "স্প্যানিশ", "জাপানি", "কোরিয়ান")
    val SINGER_LANG_EN = listOf("", "Bengali", "Hindi", "English", "Urdu", "Tamil", "Arabic", "Spanish", "Japanese", "Korean")
    fun singerLang(c: Context): Int = sp(c).getInt("singerLang", 0).coerceIn(0, SINGER_LANGS.lastIndex)
    fun setSingerLang(c: Context, v: Int) = sp(c).edit().putInt("singerLang", v.coerceIn(0, SINGER_LANGS.lastIndex)).apply()

    fun setFullDuplex(c: Context, v: Boolean) = setBool(c, "fullDuplex", v)
    fun webSearch(c: Context) = bool(c, "search", true)
    fun setWebSearch(c: Context, v: Boolean) = setBool(c, "search", v)
    fun onboarded(c: Context) = bool(c, "onboarded", false)
    fun setOnboarded(c: Context) = setBool(c, "onboarded", true)

    // স্মৃতি
    fun memory(c: Context): List<String> {
        val s = sp(c).getString("memory", "[]") ?: "[]"
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { a.getString(it) }
        } catch (_: Exception) { emptyList() }
    }
    private fun saveMemory(c: Context, l: List<String>) {
        val a = JSONArray(); l.forEach { a.put(it) }
        sp(c).edit().putString("memory", a.toString()).apply()
    }
    fun addMemory(c: Context, fact: String) {
        val f = fact.trim(); if (f.isEmpty()) return
        val l = memory(c).toMutableList()
        if (!l.contains(f)) l.add(f)
        saveMemory(c, l.takeLast(60))
    }
    fun removeMemory(c: Context, index: Int) {
        val l = memory(c).toMutableList()
        if (index in l.indices) { l.removeAt(index); saveMemory(c, l) }
    }
    fun removeMemoryLike(c: Context, text: String): Boolean {
        val l = memory(c).toMutableList()
        val before = l.size
        l.removeAll { it.contains(text, ignoreCase = true) }
        saveMemory(c, l)
        return l.size < before
    }
    fun clearMemory(c: Context) = saveMemory(c, emptyList())

    // ---------------- মাল্টি-প্রোভাইডার (চ্যাট) ----------------
    /** নির্বাচিত চ্যাট-প্রোভাইডারের কী-নাম (Providers.Id.key); ডিফল্ট gemini */
    fun provider(c: Context): String = sp(c).getString("provider", "gemini") ?: "gemini"
    fun setProvider(c: Context, v: String) = sp(c).edit().putString("provider", v).apply()

    fun providerModel(c: Context, id: String): String = sp(c).getString("pmodel_$id", "") ?: ""
    fun setProviderModel(c: Context, id: String, v: String) = sp(c).edit().putString("pmodel_$id", v.trim()).apply()

    /** প্রোভাইডার-Key: Keystore-এ এনক্রিপ্ট করা। Keystore না চললে সংরক্ষণ করা হয় না (সাধারণ লেখায় রাখা হবে না)। */
    fun providerKey(c: Context, id: String): String {
        val enc = sp(c).getString("pkey_$id", "") ?: ""
        if (enc.isEmpty()) return ""
        return KeyVault.decrypt(enc) ?: ""
    }
    fun setProviderKey(c: Context, id: String, v: String): Boolean {
        val nv = v.trim()
        if (nv.isEmpty()) { sp(c).edit().remove("pkey_$id").apply(); return true }
        val e = KeyVault.encrypt(nv) ?: return false
        sp(c).edit().putString("pkey_$id", e).apply()
        return true
    }

    /** OpenAI-সামঞ্জস্যপূর্ণ লোকাল সার্ভারের ঠিকানা (যেমন http://192.168.0.10:11434/v1) */
    fun localUrl(c: Context): String = sp(c).getString("localUrl", "") ?: ""
    fun setLocalUrl(c: Context, v: String) = sp(c).edit().putString("localUrl", v.trim().trimEnd('/')).apply()

    /** ডেটা অন্য প্রোভাইডারে যাওয়ার অনুমতি (অ্যাডমিন একবার নিশ্চিত করলে) */
    fun providerConsent(c: Context, id: String): Boolean = id == "gemini" || id == "local" || bool(c, "pconsent_$id", false)
    fun setProviderConsent(c: Context, id: String, v: Boolean) = setBool(c, "pconsent_$id", v)

    /** অটো-রাউটিং — ডিফল্ট বন্ধ; বন্ধ থাকলে সবসময় নিজের বাছা প্রোভাইডার */
    fun autoRoute(c: Context) = bool(c, "autoRoute", false)
    fun setAutoRoute(c: Context, v: Boolean) = setBool(c, "autoRoute", v)

    /** অফলাইন মোড — চালু থাকলে ইন্টারনেট থাকলেও কোনো অনলাইন চ্যাট-প্রোভাইডারে যায় না (শুধু লোকাল/অফলাইন ব্রেন) */
    fun offlineMode(c: Context) = bool(c, "offlineMode", false)
    fun setOfflineMode(c: Context, v: Boolean) = setBool(c, "offlineMode", v)

    fun providerTimeout(c: Context): Int = sp(c).getInt("pTimeout", 60).coerceIn(10, 180)
    fun setProviderTimeout(c: Context, v: Int) = sp(c).edit().putInt("pTimeout", v.coerceIn(10, 180)).apply()

    /** উত্তরের ভাষা-পছন্দ: auto | bn | en | hi */
    fun language(c: Context): String = sp(c).getString("lang", "auto") ?: "auto"
    fun setLanguage(c: Context, v: String) = sp(c).edit().putString("lang", v).apply()
}
