package com.ratna.app

enum class Emotion { NEUTRAL, HAPPY, LAUGH, SAD, CRY, SURPRISED, ANGRY, LOVE, WORRY, THINK, SCOLD }

/** কথার লেখা থেকে আবেগ ধরে — মুখের ভাব ও অফলাইন TTS-এর সুরে (SweetVoice.prosody) ব্যবহার হয়। */
object EmotionDetector {

    private val lex: List<Pair<Emotion, List<String>>> = listOf(
        Emotion.LAUGH to listOf("হা হা", "হাহা", "হি হি", "হিহি", "হাসি", "হাসছি", "মজার", "মজা", "😂", "🤣", "😆"),
        Emotion.HAPPY to listOf("খুশি", "আনন্দ", "দারুণ", "চমৎকার", "অসাধারণ", "অভিনন্দন", "শুভেচ্ছা", "ধন্যবাদ", "সুন্দর",
            "ভালো লাগ", "বাহ", "দুর্দান্ত", "সাফল্য", "জিতে", "😊", "😄", "🙂", "👍"),
        Emotion.SAD to listOf("দুঃখ", "দুঃখিত", "কষ্ট", "মন খারাপ", "খারাপ লাগ", "হারিয়ে", "মারা", "মৃত্যু", "বিষণ্ণ", "শোক",
            "আহা", "একা", "ব্যথা", "😢", "😞", "😔"),
        Emotion.CRY to listOf("কাঁদ", "কান্না", "কেঁদ", "চোখের জল", "😭"),
        Emotion.SURPRISED to listOf("ওমা", "আরে", "অবাক", "বলো কী", "বলেন কী", "সত্যি?", "সত্যিই?", "ওয়াও", "চমকে", "😮", "😲", "?!"),
        Emotion.ANGRY to listOf("রাগ", "বিরক্ত", "অসহ্য", "ঘৃণা", "😡", "😠"),
        Emotion.SCOLD to listOf("এটা কেন করলে", "ওটা কেন করলে", "কতবার বলেছি", "কথা শুনবে না", "অবহেলা", "লক্ষ্মীর মতো", "ধমক", "বকা দিলাম"),
        Emotion.LOVE to listOf("ভালোবাসি", "ভালবাসি", "ভালোবাসা", "প্রিয়", "জানু", "সোনা", "যত্ন", "পাশে আছি", "কোথাও যাচ্ছি না", "❤", "😍", "🥰", "💕"),
        Emotion.WORRY to listOf("চিন্তা", "ভয়", "সাবধান", "দুশ্চিন্তা", "বিপদ", "উদ্বিগ্ন", "সতর্ক", "😟", "😰"),
        Emotion.THINK to listOf("ভাবছি", "দেখি তো", "দাঁড়ান", "হুম…", "হুম...")
    )

    /** who: 0 = ব্যবহারকারী (তখন রত্না সহানুভূতির মুখ করে), 1 = রত্না নিজে */
    fun detect(text: String, who: Int): Emotion? {
        if (text.isBlank()) return null
        val t = text.lowercase()
        var best: Emotion? = null
        var bestScore = 0
        for ((e, words) in lex) {
            var sc = 0
            for (w in words) if (t.contains(w)) sc++
            if (sc > bestScore) { bestScore = sc; best = e }
        }
        val e = best ?: return null
        if (who == 0) {
            return when (e) {
                Emotion.ANGRY, Emotion.WORRY, Emotion.SCOLD -> Emotion.WORRY
                Emotion.CRY, Emotion.SAD -> Emotion.SAD
                Emotion.LAUGH, Emotion.HAPPY, Emotion.LOVE -> Emotion.HAPPY
                Emotion.SURPRISED -> Emotion.SURPRISED
                else -> null
            }
        }
        return e
    }
}
