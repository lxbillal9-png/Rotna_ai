package com.ratna.app

import android.content.Context

/**
 * গুরুত্বপূর্ণ কাজের আগে ব্যবহারকারীর স্পষ্ট অনুমতি। মডেল নিজে "হ্যাঁ" বানিয়ে নিতে পারে না:
 * কোড নিজে দেখে নেয় — অনুরোধের পরে ব্যবহারকারী (লাইভ ট্রান্সক্রিপ্টে বা চ্যাটে) সত্যিই "হ্যাঁ/yes/confirm" বলেছেন কিনা।
 *
 * ব্যবহার: val msg = ActionConfirm.gate(c, "কী", "ব্যবহারকারীকে যা বলে জিজ্ঞেস করবে"); if (msg != null) return msg  // নইলে এগোও
 */
object ActionConfirm {
    private class Pending(val key: String, val desc: String, val at: Long)

    @Volatile private var pending: Pending? = null
    private const val TTL_MS = 90_000L

    private val YES_TOKENS = setOf("হ্যাঁ", "হ্যা", "হাঁ", "হা", "জি", "yes", "yeah", "yep", "ok", "okay", "confirm", "confirmed", "নিশ্চিত", "করুন", "করো", "proceed",
        "ha", "haa", "hya", "hyan", "han", "ji", "jii", "thik", "theek", "korun", "koro")
    private val YES_PHRASES = listOf("ঠিক আছে", "অনুমতি দিলাম", "go ahead", "do it", "thik ache", "thik ase", "theek ache")
    private val NO_TOKENS = setOf("না", "নাহ", "no", "nope", "cancel", "বাতিল", "থামো", "stop", "don't", "dont", "নয়",
        "na", "naa", "nah", "nai", "noy", "batil", "thamo", "thamun")

    fun clear() { pending = null }

    /** null = অনুমতি পাওয়া গেছে, কাজ করো। নইলে মডেলকে ফেরত দেওয়ার বার্তা। */
    fun gate(c: Context, key: String, desc: String): String? {
        val now = System.currentTimeMillis()
        val p = pending
        if (p != null && p.key == key && now - p.at <= TTL_MS) {
            return when (latestAnswer(c, p.at)) {
                true -> { pending = null; null }
                false -> { pending = null; "ব্যবহারকারী না বলেছেন — কাজটি করা হয়নি।" }
                null -> "ব্যবহারকারীর স্পষ্ট \"হ্যাঁ\" এখনো পাইনি। কাজটি করা হয়নি। তাঁকে জিজ্ঞেস করো: ${p.desc} — তিনি \"হ্যাঁ\" বললে তবেই একই টুল আবার চালাও।"
            }
        }
        pending = Pending(key, desc, now)
        return "[অনুমতি দরকার — কাজটি এখনো করা হয়নি] ব্যবহারকারীকে স্পষ্ট করে জিজ্ঞেস করো: ${desc}। তিনি নিজে \"হ্যাঁ\" বললে তবেই একই টুল একই আর্গুমেন্টে আবার চালাও। নিজে থেকে \"হ্যাঁ\" ধরে নেবে না।"
    }

    /** true = হ্যাঁ, false = না, null = অনুরোধের পর নতুন কিছু বলেননি/বোঝা যায়নি */
    private fun latestAnswer(c: Context, since: Long): Boolean? {
        var text = ""
        var ts = 0L
        if (RatnaLiveService.lastUserUtteranceAt > since) { text = RatnaLiveService.lastUserUtterance; ts = RatnaLiveService.lastUserUtteranceAt }
        val chat = ChatStore.recent(c, 3).lastOrNull { it.role == "user" }
        if (chat != null && chat.ts > since && chat.ts > ts) { text = chat.text; ts = chat.ts }
        if (ts == 0L || text.isBlank()) return null
        val t = text.lowercase()
        val toks = t.split(Regex("[^\\p{L}\\p{M}']+")).filter { it.isNotEmpty() }
        if (toks.any { it in NO_TOKENS }) return false
        if (toks.any { it in YES_TOKENS } || YES_PHRASES.any { t.contains(it) }) return true
        return null
    }
}
