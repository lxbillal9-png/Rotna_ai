package com.ratna.app

import android.content.Context

/**
 * বুদ্ধিমান টাস্ক-রাউটার: অনুরোধের ধরন দেখে কোন প্রোভাইডারে যাবে ঠিক করে।
 *
 * - অটো-রাউটিং ডিফল্ট বন্ধ। বন্ধ থাকলে সবসময় ব্যবহারকারীর নিজের বাছা প্রোভাইডার (Manual Selection সবসময় প্রাধান্য পায়)।
 * - নিচের পছন্দের ক্রম আমার (ডেভেলপারের) অনুমান-ভিত্তিক ডিফল্ট — কোনো বেঞ্চমার্ক-দাবি নয়। শুধু Key-দেওয়া ও অনুমতি-দেওয়া প্রোভাইডারই বিবেচিত হয়।
 * - ফোন-টুল/লাইভ ভয়েস শুধু Gemini-তে চলে, তাই ফোনের কাজ হলে Gemini (থাকলে)।
 * - ইন্টারনেট না থাকলে/অফলাইন মোডে: লোকাল সার্ভার (সেট থাকলে), নইলে অফলাইন ব্রেন।
 */
object TaskRouter {
    enum class Task(val label: String) { PHONE("ফোনের কাজ"), CODING("কোডিং"), REASONING("যুক্তি/গণিত"), VISION("স্ক্রিন/ছবি"), GENERAL("সাধারণ") }

    /** provider == null মানে অফলাইন ব্রেন */
    class Route(val provider: Providers.Id?, val task: Task, val why: String)

    private val PHONE_W = listOf("খোলো", "খুলে দাও", "open ", "কল করো", "ফোন করো", "মেসেজ পাঠাও", "এসএমএস", "টর্চ", "ফ্ল্যাশ", "ভলিউম", "ব্রাইটনেস", "উজ্জ্বলতা",
        "অ্যালার্ম", "alarm", "ইউটিউব", "youtube", "গান চালাও", "স্ক্রল", "ট্যাপ", "whatsapp", "হোয়াটসঅ্যাপ", "ফেসবুক", "সেটিংস", "ওয়াইফাই", "ব্লুটুথ", "টাইমার", "ইনস্টল", "আনইনস্টল")
    private val CODE_W = listOf("কোড", "code", "bug", "error", "function", "kotlin", "python", "java", "javascript", "debug", "compile", "gradle", "script", "```", "সিনট্যাক্স", "এপিআই", "api ", "sql")
    private val REASON_W = listOf("হিসাব", "গণিত", "math", "prove", "প্রমাণ", "ধাপে ধাপে", "step by step", "যুক্তি", "বিশ্লেষণ", "analy", "reason", "পরিকল্পনা", "plan ", "সমীকরণ", "equation")
    private val VISION_W = listOf("স্ক্রিনে কী", "স্ক্রিন দেখ", "ছবি দেখে", "ছবিটা দেখ", "look at", "image", "ছবিতে কী")

    fun classify(text: String): Task {
        val t = text.lowercase() + " " + BanglishEngine.bengaliOf(text).lowercase()
        return when {
            VISION_W.any { t.contains(it) } -> Task.VISION
            PHONE_W.any { t.contains(it) } -> Task.PHONE
            CODE_W.any { t.contains(it) } -> Task.CODING
            REASON_W.any { t.contains(it) } -> Task.REASONING
            else -> Task.GENERAL
        }
    }

    private fun prefOrder(t: Task): List<Providers.Id> = when (t) {
        Task.PHONE, Task.VISION -> listOf(Providers.Id.GEMINI)
        Task.CODING -> listOf(Providers.Id.ANTHROPIC, Providers.Id.OPENAI, Providers.Id.OPENROUTER, Providers.Id.GEMINI)
        Task.REASONING -> listOf(Providers.Id.OPENAI, Providers.Id.ANTHROPIC, Providers.Id.OPENROUTER, Providers.Id.GEMINI)
        Task.GENERAL -> emptyList()
    }

    fun choose(c: Context, text: String): Route {
        val task = classify(text)
        val manual = Providers.current(c)
        val onlineOk = AdminSession.online(c) && !Prefs.offlineMode(c)

        if (!onlineOk) {
            return if (Providers.usable(c, Providers.Id.LOCAL))
                Route(Providers.Id.LOCAL, task, if (Prefs.offlineMode(c)) "অফলাইন মোড চালু → লোকাল সার্ভার" else "ইন্টারনেট নেই → লোকাল সার্ভার")
            else Route(null, task, if (Prefs.offlineMode(c)) "অফলাইন মোড চালু → অফলাইন ব্রেন" else "ইন্টারনেট নেই → অফলাইন ব্রেন")
        }
        if (Prefs.autoRoute(c)) {
            val pick = prefOrder(task).firstOrNull { Providers.usable(c, it) }
            if (pick != null) return Route(pick, task, "অটো-রাউটিং: ${task.label} → ${pick.label}")
        }
        if (Providers.usable(c, manual)) return Route(manual, task, "আপনার বাছা প্রোভাইডার: ${manual.label}")
        // বাছা প্রোভাইডার প্রস্তুত নয় — Gemini (আগের মতো) বা অন্য কোনো প্রস্তুত প্রোভাইডার
        val any = (listOf(Providers.Id.GEMINI) + Providers.Id.values().toList()).firstOrNull { Providers.usable(c, it) }
        return if (any != null) Route(any, task, "${manual.label} প্রস্তুত নয় → ${any.label}")
        else Route(manual, task, "কোনো প্রোভাইডারই প্রস্তুত নয়")
    }
}
