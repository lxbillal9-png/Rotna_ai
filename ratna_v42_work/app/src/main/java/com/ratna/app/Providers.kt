package com.ratna.app

import android.content.Context

/**
 * চ্যাট-প্রোভাইডারের তালিকা ও অবস্থা। লাইভ ভয়েস (Gemini Live) ও ফোন-টুল সবসময় Gemini-তে চলে;
 * বাকি প্রোভাইডারগুলো টেক্সট-চ্যাটের জন্য (ফোন-টুল ছাড়া)।
 */
object Providers {
    enum class Id(val key: String, val label: String, val defaultModel: String, val needsKey: Boolean, val costNote: String) {
        GEMINI("gemini", "Google Gemini", "", true,
            "ফ্রি-টিয়ার থাকতে পারে (সীমাসহ), পেইড টিয়ারও আছে — শর্ত ও সীমা Google ঠিক করে ও বদলায়."),
        GROQ("groq", "Groq", "openai/gpt-oss-120b", true,
            "ফ্রি API সীমা থাকতে পারে; মডেল ও রেট-লিমিট Groq পরিবর্তন করতে পারে."),
        OPENAI("openai", "OpenAI", "gpt-4o-mini", true,
            "সাধারণত পেইড/ব্যবহার-ভিত্তিক API — বিল আপনার OpenAI অ্যাকাউন্টে। ফ্রি নয় ধরে নিন; দাম ও কোটা প্রোভাইডার ঠিক করে।"),
        ANTHROPIC("anthropic", "Anthropic Claude", "claude-3-5-haiku-latest", true,
            "সাধারণত পেইড/ব্যবহার-ভিত্তিক API — বিল আপনার Anthropic অ্যাকাউন্টে। ফ্রি নয় ধরে নিন।"),
        OPENROUTER("openrouter", "OpenRouter", "openrouter/auto", true,
            "এক Key-তে অনেক মডেল; কিছু মডেল \":free\" চিহ্নিত (সীমাসহ), বাকিগুলো পেইড — মডেলের নাম ও দাম OpenRouter-এ দেখুন।"),
        LOCAL("local", "লোকাল এআই (নিজের সার্ভার)", "llama3.2", false,
            "আপনার নিজের কম্পিউটার/সার্ভারে চলা OpenAI-সামঞ্জস্যপূর্ণ সার্ভার (Ollama, LM Studio, llama.cpp ইত্যাদি)। API-খরচ নেই, কিন্তু আপনার হার্ডওয়্যার ও বিদ্যুৎ লাগে। Redmi 12C-তে বড় মডেল চলবে না।");
    }

    // ব্যবহারকারীর জন্য রাখা তিনটি Provider; পুরোনো adapter/key-গুলো compatibility-র জন্য রেখে দেওয়া হয়েছে।
    val visible: List<Id> = listOf(Id.GEMINI, Id.GROQ, Id.OPENROUTER)

    fun byKey(k: String): Id = Id.values().firstOrNull { it.key == k } ?: Id.GEMINI

    fun current(c: Context): Id = byKey(Prefs.provider(c)).takeIf { visible.contains(it) } ?: Id.GEMINI

    fun model(c: Context, id: Id): String = Prefs.providerModel(c, id.key).ifBlank { id.defaultModel }

    /** Key/ঠিকানা দেওয়া আছে? */
    fun configured(c: Context, id: Id): Boolean = when (id) {
        Id.GEMINI -> Prefs.apiKey(c).isNotBlank()
        Id.LOCAL -> Prefs.localUrl(c).isNotBlank()
        else -> Prefs.providerKey(c, id.key).isNotBlank()
    }

    /** ব্যবহারযোগ্য = কনফিগার্ড + (বাইরের প্রোভাইডারে ডেটা যাওয়ার) অনুমতি আছে */
    fun usable(c: Context, id: Id): Boolean = configured(c, id) && Prefs.providerConsent(c, id.key)

    fun anyUsable(c: Context): Boolean = visible.any { usable(c, it) }

    fun statusLine(c: Context, id: Id): String {
        val cfg = configured(c, id)
        val consent = Prefs.providerConsent(c, id.key)
        return when {
            !cfg -> if (id == Id.LOCAL) "ঠিকানা দেওয়া নেই" else "Key দেওয়া নেই"
            !consent -> "Key আছে, কিন্তু ডেটা পাঠানোর অনুমতি দেওয়া হয়নি"
            else -> "প্রস্তুত (মডেল: ${model(c, id).ifBlank { "অটো" }})"
        }
    }
}
