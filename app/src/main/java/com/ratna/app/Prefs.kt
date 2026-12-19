package com.ratna.app

import android.content.Context
import org.json.JSONArray

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("ratna2", Context.MODE_PRIVATE)
    /** অন্য ফাইল থেকে একই SharedPreferences-এ ছোট ক্যাশ লেখার জন্য */
    fun sp2(c: Context) = sp(c)

    val FEMALE_VOICES = listOf("Sulafat", "Leda", "Kore", "Aoede", "Zephyr", "Callirrhoe", "Autonoe", "Despina", "Vindemiatrix", "Achernar")
    val MALE_VOICES = listOf("Puck", "Charon", "Fenrir", "Orus", "Algenib", "Gacrux")

    /** Gemini-র ৩০টি কণ্ঠ — নামের পাশে স্বভাব (Google-এর বর্ণনা অনুযায়ী) */
    val VOICE_STYLE: LinkedHashMap<String, String> = linkedMapOf(
        "Sulafat" to "উষ্ণ ও মধুর (সুপারিশ)", "Leda" to "তরুণ", "Aoede" to "হালকা-হাওয়ার মতো", "Vindemiatrix" to "কোমল",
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

    /** মধুর কণ্ঠের সুপারিশকৃত default (উষ্ণ)। শুধু কখনো কণ্ঠ না বাছলে প্রযোজ্য —
     *  ব্যবহারকারীর সংরক্ষিত পছন্দ কখনো বদলানো/মোছা হয় না। */
    const val DEFAULT_VOICE = "Sulafat"
    fun voice(c: Context) = sp(c).getString("voice", DEFAULT_VOICE) ?: DEFAULT_VOICE
    fun setVoice(c: Context, v: String) = sp(c).edit().putString("voice", v).apply()
    /** অফলাইন TTS-এর ছেলে/মেয়ে পছন্দ: আগের MALE_VOICES অক্ষত, সঙ্গে Voice Studio-র পুরুষ কণ্ঠগুলোও */
    fun isMaleVoice(v: String): Boolean = v in MALE_VOICES || VoiceCatalog.isMale(v)
    fun isMaleVoice(c: Context, v: String): Boolean = isMaleVoice(v) || ExtendedVoices.isMale(c, v)

    /** Extended Voice Library-র কণ্ঠ শুধু এই মডেলে চলে (Google ডকুমেন্টেশন) */
    const val EXT_MODEL = "gemini-4-live"
    /** মূল ৩০টির বাইরের কণ্ঠ বাছা থাকলে gemini-4-live সবার আগে; না হলে তালিকা অপরিবর্তিত */
    fun liveModelsFor(voice: String, base: List<String>): List<String> =
        if (voice in ALL_VOICES) base else (listOf(EXT_MODEL) + base).distinct()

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

    // বন্ধুত্বের মিষ্টি ভাষা (Best Friend Mode): আলাদা সুইচ, ডিফল্ট বন্ধ। ব্যক্তিত্ব-ইনডেক্স (persona) অক্ষত — বন্ধ করলে আগেরটাই ফেরে।
    fun friendMode(c: Context) = sp(c).getBoolean("friendMode", false)
    fun setFriendMode(c: Context, v: Boolean) = sp(c).edit().putBoolean("friendMode", v).apply()
    // Best Friend Mode-এর পৃথক নিয়ন্ত্রণ; প্রথমবার চালু হলে সব সহায়ক অপশন ON।
    private fun friendOpt(c: Context, key: String) = sp(c).getBoolean("bf_$key", true)
    private fun setFriendOpt(c: Context, key: String, v: Boolean) = sp(c).edit().putBoolean("bf_$key", v).apply()
    fun friendChat(c: Context) = friendOpt(c, "chat")
    fun setFriendChat(c: Context, v: Boolean) = setFriendOpt(c, "chat", v)
    fun friendLive(c: Context) = friendOpt(c, "live")
    fun setFriendLive(c: Context, v: Boolean) = setFriendOpt(c, "live", v)
    fun friendBanglish(c: Context) = friendOpt(c, "banglish")
    fun setFriendBanglish(c: Context, v: Boolean) = setFriendOpt(c, "banglish", v)
    fun friendRegional(c: Context) = friendOpt(c, "regional")
    fun setFriendRegional(c: Context, v: Boolean) = setFriendOpt(c, "regional", v)
    fun friendTeasing(c: Context) = friendOpt(c, "teasing")
    fun setFriendTeasing(c: Context, v: Boolean) = setFriendOpt(c, "teasing", v)
    fun friendSupport(c: Context) = friendOpt(c, "support")
    fun setFriendSupport(c: Context, v: Boolean) = setFriendOpt(c, "support", v)
    fun friendInitiative(c: Context) = friendOpt(c, "initiative")
    fun setFriendInitiative(c: Context, v: Boolean) = setFriendOpt(c, "initiative", v)
    fun friendIntensity(c: Context) = sp(c).getInt("bf_intensity", 2).coerceIn(1, 3)
    fun setFriendIntensity(c: Context, v: Int) = sp(c).edit().putInt("bf_intensity", v.coerceIn(1, 3)).apply()
    /** লাইভ সেশনের কণ্ঠ = ব্যবহারকারীর বাছাই করা কণ্ঠই, সবসময়।
     *  আগে Best Friend Mode-এ জোর করে ছেলের কণ্ঠ (Puck) বসত; মধুর কণ্ঠের
     *  অনুরোধের পর সেই জোর তুলে দেওয়া হয়েছে — Friend Mode এখন শুধু
     *  কথার ভঙ্গি বদলায়, কণ্ঠ বদলায় না। আগের কণ্ঠে ফিরতে Settings → কণ্ঠ। */
    fun liveVoice(c: Context): String = voice(c)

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
    /** আগের সংস্করণের সিঙ্গার-মোডের পড়ে থাকা সব তথ্য (এনক্রিপ্টেড Singing API Key সহ) ফোন থেকে মুছে দেয় */
    fun purgeRemovedFeatures(c: Context) {
        val ed = sp(c).edit()
        for (k in sp(c).all.keys.toList()) if (k.startsWith("singer")) ed.remove(k)
        ed.apply()
    }

    fun setFullDuplex(c: Context, v: Boolean) = setBool(c, "fullDuplex", v)
    fun webSearch(c: Context) = bool(c, "search", true)
    fun setWebSearch(c: Context, v: Boolean) = setBool(c, "search", v)
    fun onboarded(c: Context) = bool(c, "onboarded", false)
    fun setOnboarded(c: Context) = setBool(c, "onboarded", true)

    // স্মৃতি — এখন স্থায়ী ডাটাবেসে (MemoryStore)। পুরোনো কল-সাইট একই নামে কাজ করে।
    fun memory(c: Context): List<String> = try { MemoryStore.texts(c) } catch (_: Throwable) { emptyList() }
    fun addMemory(c: Context, fact: String) { MemoryStore.add(c, fact, source = "tool", actor = MemoryStore.Actor.AI) }
    /** index = MemoryStore.all() ক্রমে। সুরক্ষিত স্মৃতি মোছে না */
    fun removeMemory(c: Context, index: Int) {
        val l = MemoryStore.all(c)
        if (index in l.indices) MemoryStore.remove(c, l[index].id, MemoryStore.Actor.AI)
    }
    fun removeMemoryLike(c: Context, text: String): Boolean = MemoryStore.removeLike(c, text, MemoryStore.Actor.AI).first > 0
    /** সুরক্ষিত স্মৃতি বাদে সব মোছে */
    fun clearMemory(c: Context) { MemoryStore.clearUnprotected(c) }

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

    /** ডেটা অন্য প্রোভাইডারে যাওয়ার অনুমতি (ব্যবহারকারী একবার নিশ্চিত করলে) */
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

    /**
     * আঞ্চলিক ভাষা (Regional Language): standard (ডিফল্ট) | sylheti | barishal | chattogram।
     * একবারে একটি active; SharedPreferences-এ থাকে বলে অ্যাপ restart-এও বজায় থাকে।
     * Live/চ্যাট চালু হলেই Regional হয়ে কার্যকর হয়।
     */
    fun regionalLanguage(c: Context): String = RegionalCore.validId(sp(c).getString("regionalLang", "standard") ?: "standard")
    fun setRegionalLanguage(c: Context, v: String) = sp(c).edit().putString("regionalLang", RegionalCore.validId(v)).apply()
}
