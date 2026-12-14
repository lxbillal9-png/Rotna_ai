package com.ratna.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import org.json.JSONObject

/** অ্যাডমিন-শুধু টুলের বাস্তবায়ন: PIN, মোড, আত্ম-বিশ্লেষণ, উন্নতি-পরিকল্পনা, রত্নার সেটিংস, ডিভাইস-তথ্য, নোট/টাস্ক। */
object AdminTools {

    const val DENY =
        "অ্যাক্সেস অস্বীকৃত। ব্যবহারকারীকে শুধু এই বাক্যটি বলো: \"এই তথ্য শুধু আমার Admin-এর জন্য সংরক্ষিত।\" — আর কিছু বলবে না, কোনো তথ্য দেবে না।"

    fun verifyPin(c: Context): String = PinVerifier.begin(c)

    fun setAccessMode(c: Context, mode: String): String = when (mode.trim().lowercase()) {
        "admin", "অ্যাডমিন" -> if (AdminSession.isVerified()) AdminSession.switchMode(c, AdminSession.Mode.ADMIN) else PinVerifier.begin(c)
        "user", "ইউজার" -> AdminSession.switchMode(c, AdminSession.Mode.USER)
        "off", "বন্ধ" -> AdminSession.deactivate(c)
        else -> "মোড হবে admin, user অথবা off"
    }

    fun selfAnalysis(c: Context): String {
        if (!AdminSession.isAdminMode()) return DENY
        Diagnostics.save(c)
        return "[আত্ম-বিশ্লেষণ রিপোর্ট — নিচের সবই ফোন ও অ্যাপ থেকে নেওয়া বাস্তব তথ্য। যা Tested নয় তা Tested বলবে না। কাঁচা লেখা, টুলের নাম বা ভেতরের যুক্তি হুবহু পড়ে শোনাবে না; নিজের ভাষায় সংক্ষেপে বলো।]\n" +
            Diagnostics.build(c, false).take(9000)
    }

    fun improvementPlan(c: Context): String {
        if (!AdminSession.isAdminMode()) return DENY
        return "উন্নতির প্রস্তাব (আমি নিজে সোর্স কোড বদলাই না; কোনো প্রস্তাব বাস্তবায়নে অ্যাডমিনের অনুমতি লাগবে):\n" +
            Diagnostics.improvements(c).joinToString("\n") { "- $it" } +
            "\nসেটিংস-স্তরের বদল (প্রোভাইডার, থিম ইত্যাদি) ratna_settings দিয়ে — অনুমতি ও স্বয়ংক্রিয় ব্যাকআপসহ, রোলব্যাক করা যায়।"
    }

    fun deviceInfo(c: Context, what: String, query: String): String {
        if (!AdminSession.isAdminMode()) return DENY
        return when (what.lowercase().trim()) {
            "ram" -> DeviceInfo.ram(c)
            "storage" -> DeviceInfo.storage(c)
            "battery" -> DeviceInfo.battery(c)
            "permissions" -> DeviceInfo.permissions(c)
            "apps" -> DeviceInfo.apps(c, query.ifBlank { null })
            else -> DeviceInfo.all(c)
        }
    }

    fun bluetooth(c: Context, action: String): String {
        if (!AdminSession.isAdminMode()) return DENY
        return DeviceInfo.bluetooth(c, action)
    }

    fun note(c: Context, a: JSONObject): String = when (a.optString("action", "list")) {
        "add" -> LocalStore.add(c, "notes", a.optString("text"))
        "delete" -> LocalStore.remove(c, "notes", a.optString("text"))
        else -> LocalStore.list(c, "notes")
    }

    fun task(c: Context, a: JSONObject): String = when (a.optString("action", "list")) {
        "add" -> LocalStore.add(c, "tasks", a.optString("text"))
        "done" -> LocalStore.done(c, a.optString("text"))
        "delete" -> LocalStore.remove(c, "tasks", a.optString("text"))
        else -> LocalStore.list(c, "tasks", a.optBoolean("open_only", false))
    }

    // ---------------- রত্নার সেটিংস ----------------
    private val BOOL_KEYS = setOf("search", "charge_alert", "hide_keyboard", "confirm_send", "full_duplex", "floating_orb", "notifications", "offline_mode", "auto_route")

    private fun parseBool(v: String): Boolean? = when (v.trim().lowercase()) {
        "true", "on", "yes", "চালু", "হ্যাঁ", "1" -> true
        "false", "off", "no", "বন্ধ", "না", "0" -> false
        else -> null
    }

    private fun current(c: Context): String {
        val p = Providers.current(c)
        return buildString {
            append("প্রোভাইডার: ${p.label} (মডেল: ${Providers.model(c, p).ifBlank { "অটো" }}); অটো-রাউটিং: ${Prefs.autoRoute(c)}; অফলাইন মোড: ${Prefs.offlineMode(c)}; টাইমআউট: ${Prefs.providerTimeout(c)}s\n")
            append("কণ্ঠ: ${Prefs.voice(c)}; ভাষা: ${Prefs.language(c)}; ব্যক্তিত্ব: ${Prefs.PERSONAS[Prefs.persona(c)]}; থিম: ${RTheme.all.getOrNull(Prefs.theme(c))?.name}\n")
            append("চার্জ-ঘোষণা: ${Prefs.chargeTalk(c)}; ওয়েব-সার্চ: ${Prefs.webSearch(c)}; কীবোর্ড-লুকানো: ${Prefs.hideKeyboard(c)}; পাঠানোর-আগে-নিশ্চিত: ${Prefs.confirmSend(c)}; ফুল-ডুপ্লেক্স: ${Prefs.fullDuplex(c)}; ভাসমান-অর্ব: ${Prefs.overlay(c)}; নোটিফিকেশন-জানানো: ${Prefs.readNotif(c)}\n")
            append("স্মৃতি: ${Prefs.memory(c).size}টি; চ্যাট-ইতিহাস: ${ChatStore.count(c)}টি; সেটিংস-ব্যাকআপ: ${SettingsBackup.count(c)}টি\n")
            append("API Key: Gemini ${if (Prefs.apiKey(c).isNotBlank()) "আছে" else "নেই"}; " + Providers.Id.values().filter { it != Providers.Id.GEMINI }.joinToString("; ") { "${it.label} ${if (Providers.configured(c, it)) "আছে" else "নেই"}" })
        }
    }

    fun settings(c: Context, a: JSONObject): String {
        if (!AdminSession.isAdminMode()) return DENY
        val action = a.optString("action", "get").lowercase().trim()
        val key = a.optString("key").lowercase().trim()
        val value = a.optString("value").trim()
        return when (action) {
            "get", "list" -> current(c)
            "backup" -> if (SettingsBackup.snapshot(c, "manual")) "সেটিংসের ব্যাকআপ নেওয়া হয়েছে।" else "ব্যাকআপ ব্যর্থ।"
            "rollback" -> {
                AdminConfirm.gate(c, "rollback", "সেটিংস সর্বশেষ ব্যাকআপে ফিরিয়ে নেব?")?.let { return it }
                SettingsBackup.rollback(c)
            }
            "clear_chat" -> {
                AdminConfirm.gate(c, "clear_chat", "বর্তমান চ্যাট-স্ক্রিন পরিষ্কার করব? (সংরক্ষিত স্থায়ী ইতিহাস মুছবে না)")?.let { return it }
                ChatStore.clearWorking(c); "বর্তমান চ্যাট-স্ক্রিন পরিষ্কার হয়েছে। স্থায়ী চ্যাট-ইতিহাস মুছিনি — সেটা মুছতে হলে মালিককে AI Agent Settings > Permanent Chat History থেকে নিজে মুছতে হবে।"
            }
            "clear_memory" -> {
                AdminConfirm.gate(c, "clear_memory", "সুরক্ষিত বাদে রত্নার বাকি সব স্মৃতি মুছে ফেলব?")?.let { return it }
                SettingsBackup.snapshot(c, "before-clear-memory"); val n = MemoryStore.clearUnprotected(c)
                "$n টি স্মৃতি মুছেছি (সুরক্ষিতগুলো থেকে গেছে; মোছার আগে ব্যাকআপ রাখা হয়েছে)।"
            }
            "open_permissions" -> {
                if (Tools.launchIntent(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))) "রত্নার অনুমতির পাতা খোলা হয়েছে — অনুমতি ব্যবহারকারীকে নিজে দিতে হবে।" else "পাতা খোলা যায়নি"
            }
            "test_provider" -> {
                val id = Providers.byKey(value.ifBlank { Prefs.provider(c) })
                ProviderChat.testAndRecord(c, id)
            }
            "set" -> set(c, key, value, a.optString("provider"))
            else -> "action হবে: get, set, backup, rollback, clear_chat, clear_memory, open_permissions, test_provider"
        }
    }

    private fun set(c: Context, key: String, value: String, providerArg: String): String {
        if (key == "api_key" || key.endsWith("_key")) return "API Key কথায় বা চ্যাটে বসানো যায় না (তাহলে Key এআই-প্রোভাইডারের কাছে চলে যাবে)। সেটিংস > AI Providers-এ গিয়ে নিজে পেস্ট করুন।"
        if (key == "avatar" || key.startsWith("avatar")) return "Unsupported: এই বিল্ডে অ্যাডজাস্টেবল অবতার-সেটিংস নেই।"
        if (value.isEmpty()) return "value দাওনি"
        val desc: String
        val apply: () -> String
        when {
            key == "provider" -> {
                val id = Providers.Id.values().firstOrNull { it.key == value.lowercase() } ?: return "প্রোভাইডার হবে: " + Providers.Id.values().joinToString(", ") { it.key }
                if (!Providers.configured(c, id)) return "${id.label}-এর ${if (id == Providers.Id.LOCAL) "ঠিকানা" else "Key"} আগে সেটিংস > AI Providers-এ দিতে হবে।"
                desc = "এখন থেকে চ্যাটের কথা (স্মৃতিসহ) ${id.label}-এ পাঠানো হবে — এটা বহিঃসেবায় ডেটা যাওয়া। মেনে নেবে?"
                apply = { Prefs.setProvider(c, id.key); Prefs.setProviderConsent(c, id.key, true); "চ্যাট-প্রোভাইডার এখন ${id.label}। (লাইভ ভয়েস ও ফোন-টুল Gemini-তেই থাকে)" }
            }
            key == "model" -> {
                val id = Providers.byKey(providerArg.ifBlank { Prefs.provider(c) })
                desc = "${id.label}-এর মডেল বদলে '$value' করব?"
                apply = { Prefs.setProviderModel(c, id.key, value); "${id.label}-এর মডেল এখন $value (সংযোগ-পরীক্ষা চালিয়ে দেখো)" }
            }
            key == "voice" -> {
                val v = Prefs.ALL_VOICES.firstOrNull { it.equals(value, true) } ?: return "কণ্ঠ হবে: " + Prefs.ALL_VOICES.joinToString(", ")
                desc = "কণ্ঠ বদলে $v করব?"
                apply = { Prefs.setVoice(c, v); "কণ্ঠ এখন $v (পরের লাইভ সেশন থেকে)" }
            }
            key == "language" -> {
                val v = when (value.lowercase()) { "bn", "bangla", "বাংলা" -> "bn"; "en", "english", "ইংরেজি" -> "en"; "hi", "hindi", "হিন্দি" -> "hi"; "auto", "অটো" -> "auto"; else -> return "ভাষা হবে: bn, en, hi, auto" }
                desc = "উত্তরের ভাষা বদলে '$v' করব?"
                apply = { Prefs.setLanguage(c, v); "ভাষা-পছন্দ এখন $v" }
            }
            key == "persona" -> {
                val i = value.toIntOrNull()?.minus(1) ?: Prefs.PERSONA_KEYS.indexOf(value.lowercase())
                if (i == null || i !in Prefs.PERSONAS.indices) return "ধরন হবে: " + Prefs.PERSONA_KEYS.joinToString(", ")
                desc = "কথার ধরন বদলে '${Prefs.PERSONAS[i]}' করব?"
                apply = { Prefs.setPersona(c, i); "ধরন এখন ${Prefs.PERSONAS[i]}" }
            }
            key == "theme" -> {
                val i = value.toIntOrNull()?.minus(1) ?: RTheme.all.indexOfFirst { it.name.equals(value, true) }
                if (i == null || i !in RTheme.all.indices) return "থিম হবে: " + RTheme.all.joinToString(", ") { it.name }
                desc = "থিম বদলে '${RTheme.all[i].name}' করব?"
                apply = { Prefs.setTheme(c, i); "থিম এখন ${RTheme.all[i].name} (অ্যাপ নতুন করে খুললে পুরো বদলাবে)" }
            }
            key == "provider_timeout" -> {
                val n = value.toIntOrNull() ?: return "সংখ্যা (সেকেন্ড, ১০–১৮০) দাও"
                desc = "প্রোভাইডার টাইমআউট ${n.coerceIn(10, 180)} সেকেন্ড করব?"
                apply = { Prefs.setProviderTimeout(c, n); "টাইমআউট এখন ${Prefs.providerTimeout(c)} সেকেন্ড" }
            }
            key in BOOL_KEYS -> {
                val b = parseBool(value) ?: return "মান হবে চালু/বন্ধ (on/off)"
                desc = "'$key' ${if (b) "চালু" else "বন্ধ"} করব?"
                apply = {
                    when (key) {
                        "search" -> Prefs.setWebSearch(c, b)
                        "charge_alert" -> Prefs.setChargeTalk(c, b)
                        "hide_keyboard" -> Prefs.setHideKeyboard(c, b)
                        "confirm_send" -> Prefs.setConfirmSend(c, b)
                        "full_duplex" -> Prefs.setFullDuplex(c, b)
                        "floating_orb" -> Prefs.setOverlay(c, b)
                        "notifications" -> Prefs.setReadNotif(c, b)
                        "offline_mode" -> Prefs.setOfflineMode(c, b)
                        "auto_route" -> Prefs.setAutoRoute(c, b)
                    }
                    "'$key' এখন ${if (b) "চালু" else "বন্ধ"}"
                }
            }
            else -> return "অজানা সেটিংস '$key'। আছে: provider, model, voice, language, persona, theme, provider_timeout, " + BOOL_KEYS.joinToString(", ")
        }
        AdminConfirm.gate(c, "set:$key=$value:$providerArg", desc)?.let { return it }
        SettingsBackup.snapshot(c, "before set $key")
        return apply()
    }
}
