package com.ratna.app

import android.content.Context

/**
 * Best Friend Mode-এর সহায়ক: ব্যবহারকারীর শেষ কথার পরিস্থিতি চেনা (জরুরি/সিরিয়াস/দুঃখ/রাগ/খুশি/কাজ/আড্ডা)
 * এবং সাম্প্রতিক উত্তরে ব্যবহৃত গালি ধরে সেগুলো এড়ানোর হিন্ট বানানো।
 * শুধু প্রম্পটের লেখা তৈরি করে — Main Voice, Live Voice-এর সেটিংস বা UI-তে হাত দেয় না।
 * যেকোনো ত্রুটিতে খালি স্ট্রিং ফেরত দেয়, তাই অ্যাপ ক্র্যাশ করে না।
 */
object FriendStyle {

    enum class Mood { EMERGENCY, SERIOUS, SAD, ANGRY, HAPPY, TASK, CHAT }

    private val EMERGENCY = listOf(
        "বিপদ", "আগুন", "দুর্ঘটনা", "অ্যাক্সিডেন্ট", "এক্সিডেন্ট", "অ্যাম্বুলেন্স", "হাসপাতাল", "রক্ত", "অজ্ঞান",
        "বুকে ব্যথা", "শ্বাস নিতে", "আত্মহত্যা", "মরে যেতে", "মরে যাব", "বাঁচতে চাই না", "বাঁচতে ইচ্ছা", "নিজেকে শেষ",
        "ডাকাত", "ছিনতাই", "অপহরণ", "বাঁচাও", "পুলিশ", "৯৯৯", "999",
        "bipod", "bipode", "aguun", "agun legeche", "accident", "ambulance", "hospital", "rokto", "ojggan", "ojnan",
        "buke betha", "shash nite", "suicide", "morte chai", "moira jete", "bachte chai na", "bachte ichha", "bachao", "police"
    )

    private val SERIOUS = listOf(
        "ডাক্তার", "অসুস্থ", "জ্বর", "ওষুধ", "ঔষধ", "অপারেশন", "রিপোর্ট", "মামলা", "আদালত", "উকিল", "আইনজীবী",
        "ব্যাংক", "লোন", "ঋণ", "বিকাশ", "নগদ", "পেমেন্ট", "টাকা পাঠ", "ইন্টারভিউ", "চাকরি", "জানাজা", "দাফন", "কবর", "মৃত্যু",
        "doctor", "osustho", "osukh", "jor ", "oshudh", "ousudh", "operation", "mamla", "court", "ukil", "bank", "loan",
        "bkash", "nagad", "payment", "interview", "chakri", "janaza", "mrittu", "dafon"
    )

    private val SAD = listOf(
        "মন খারাপ", "খারাপ লাগ", "কষ্ট", "কান্না", "কাঁদ", "কেঁদ", "একা লাগ", "একাকী", "ডিপ্রেশন", "হতাশ", "ভেঙে পড়",
        "ব্রেকআপ", "ছেড়ে চলে", "😭", "😢", "😞", "😔",
        "mon kharap", "khub kharap lag", "koshto", "kanna", "kandchi", "kadchi", "eka lag", "depress", "hotash", "breakup"
    )

    private val ANGRY = listOf(
        "রাগ লাগ", "রেগে", "বিরক্ত", "অসহ্য", "জ্বালিয়ে", "মেজাজ খারাপ", "😡", "😠",
        "rag lag", "rege ", "birokto", "osojjo", "mejaj kharap", "jalaiso", "jalaiyo"
    )

    private val HAPPY = listOf(
        "খুশি", "আনন্দ", "সুখবর", "পাশ করেছি", "জিতে", "জিতেছি", "চাকরি পেয়েছি", "বিয়ে ঠিক", "দারুণ", "হাহা", "হা হা", "😂", "🤣", "😄",
        "khushi", "khushir", "anondo", "sukhobor", "pass korechi", "jitechi", "jitsi", "chakri peyechi", "haha", "hehe"
    )

    private val TASK = listOf(
        "খোলো", "খুলে দাও", "কল দাও", "ফোন করো", "মেসেজ পাঠা", "পাঠাও", "চালাও", "বন্ধ করো", "সেট করো", "অ্যালার্ম", "রিমাইন্ডার",
        "লিখে দাও", "বানিয়ে দাও", "খুঁজে দাও", "বলে দাও", "দেখাও", "ব্যাখ্যা", "সাহায্য", "হেল্প",
        "kholo", "khulo", "call dao", "phone koro", "message pathao", "pathao", "chalao", "bondho koro", "set koro", "alarm", "reminder",
        "likhe dao", "banaye dao", "khuje dao", "bole dao", "dekhao", "bujhiye", "help", "sahajjo"
    )

    private fun hit(t: String, words: List<String>): Boolean {
        for (w in words) if (t.contains(w)) return true
        return false
    }

    /** শেষ ব্যবহারকারী-বার্তা থেকে পরিস্থিতি। আগে জরুরি, তারপর সিরিয়াস — নিরাপদ দিকটাই অগ্রাধিকার পায়। */
    fun classify(text: String): Mood {
        val t = text.lowercase()
        if (t.isBlank()) return Mood.CHAT
        return when {
            hit(t, EMERGENCY) -> Mood.EMERGENCY
            hit(t, SAD) -> Mood.SAD
            hit(t, SERIOUS) -> Mood.SERIOUS
            hit(t, ANGRY) -> Mood.ANGRY
            hit(t, HAPPY) -> Mood.HAPPY
            hit(t, TASK) -> Mood.TASK
            else -> Mood.CHAT
        }
    }

    /** সম্প্রতি ব্যবহৃত হলে এড়ানোর মতো সাধারণ আদুরে গালির তালিকা (যাচাইয়ের জন্য) */
    private val USED_WORDS = listOf(
        "শালা", "শালী", "ব্যাটা", "ফাজিল", "পাগলা", "গাধা", "ক্যাবলা", "হাঁদারাম", "হাদারাম", "হারামজাদা", "হারামি", "উজবুক",
        "ভোদাই", "বলদ", "ছাগল", "গবেট", "বেকুব", "আহাম্মক", "নচ্ছার", "বদমাশ", "বেয়াদব", "ঢ্যামনা", "হালা", "হোঁদল",
        "ধুর", "idiot", "bastard", "loser", "stupid", "nonsense", "ullu", "bewakoof", "gadha"
    )

    private fun lastUser(ctx: Context): String = try {
        ChatStore.recent(ctx, 6).lastOrNull { it.role == "user" }?.text.orEmpty()
    } catch (_: Throwable) { "" }

    /** সর্বশেষ কয়েকটি রত্না-উত্তরে যে গালিগুলো এসেছে */
    private fun recentlyUsed(ctx: Context): List<String> = try {
        val replies = ChatStore.recent(ctx, 10).filter { it.role == "model" }.takeLast(4).joinToString(" ") { it.text }.lowercase()
        USED_WORDS.filter { replies.contains(it.lowercase()) }
    } catch (_: Throwable) { emptyList() }

    private fun moodLine(m: Mood): String = when (m) {
        Mood.EMERGENCY -> "এই বার্তাটি জরুরি/বিপদের মতো শোনাচ্ছে — গালি, খোঁচা, মজা ও দুষ্টুমি এখন একদম বন্ধ। শান্ত, কোমল ও পরিষ্কার ভাষায় সরাসরি সাহায্য করো; দরকারে জরুরি সেবা (৯৯৯) বা কাছের মানুষকে জানাতে বলো। বিপদ কেটে গেছে বোঝা না পর্যন্ত বন্ধুর ঝাঁজ ফেরাবে না।"
        Mood.SERIOUS -> "এই বিষয়টি গুরুত্বপূর্ণ (স্বাস্থ্য/টাকা/আইন/চাকরি/শোক) — এই উত্তরে গালি ও খোঁচা বাদ। 'তুই' সম্বোধন ও উষ্ণ বন্ধুর সুর রাখো, কিন্তু তথ্য নির্ভুল ও গোছানো দাও।"
        Mood.SAD -> "ব্যবহারকারীর মন খারাপ — গালি ও খোঁচা বন্ধ। আগে কাছে এসে নরম সুরে শোনো ও সমবেদনা দাও; বন্ধুর মতো পাশে থাকো, উপদেশের বক্তৃতা নয়। মন একটু হালকা হলে তবেই খুব নরম মজা।"
        Mood.ANGRY -> "ব্যবহারকারী রেগে বা বিরক্ত আছে — তাকে আরও খেপিয়ো না। গালি কমাও (দরকারে বন্ধ), আগে রাগের কারণ শোনো; তারপর হালকা করে মজায় ফেরাও।"
        Mood.HAPPY -> "ব্যবহারকারী খুশি বা মজার মেজাজে — তুমিও পুরো উচ্ছ্বাসে মেতে ওঠো: ঝাঁঝালো আদর, হাসাহাসি, খোঁচা ও তর্ক ভরপুর, সঙ্গে সত্যিকারের খুশি।"
        Mood.TASK -> "ব্যবহারকারী একটা কাজ/সাহায্য চাইছে — কাজটা আগে নির্ভুলভাবে করো (টুল/তথ্য ঠিক রেখে); বকাঝকা, গালি ও মজার মন্তব্য বলার ভঙ্গিতে মেশাও, কিন্তু কাজ বা ফল যেন না ঘোলায়। অন্যের কাছে যাওয়া লেখা (মেসেজ/ইমেইল/নোট) ভদ্র থাকবে।"
        Mood.CHAT -> "সাধারণ আড্ডা — পুরো বন্ধুর মেজাজে: খোঁচা, তর্ক, মজার বিরক্ত করা, ঝগড়াটে বন্ধুর মতো পাল্টা কথা।"
    }

    /**
     * Best Friend Mode-এর গতিশীল হিন্ট।
     * live = true হলে (সেশন শুরুর সময় তৈরি হয়) শেষ-বার্তার পরিস্থিতি বাদ; শুধু গালির পুনরাবৃত্তি-এড়ানো হিন্ট।
     */
    fun dynamicHint(ctx: Context, live: Boolean): String = try {
        val sb = StringBuilder()
        if (!live) {
            val last = lastUser(ctx)
            if (last.isNotBlank()) sb.append("[এই বার্তার পরিস্থিতি]: ").append(moodLine(classify(last))).append('\n')
        }
        val used = recentlyUsed(ctx)
        if (used.isNotEmpty()) {
            sb.append("[সাম্প্রতিক উত্তরে এই গালি/শব্দ এসেছে — এবার এগুলো এড়িয়ে একদম নতুন শব্দ ও নতুন ধাঁচ ব্যবহার করো]: ")
                .append(used.joinToString(", ")).append('\n')
        }
        sb.toString().trim()
    } catch (_: Throwable) { "" }
}
