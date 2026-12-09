package com.ratna.app

/** রত্নার আবেগ। AI উত্তরের ভেতরে [[E:happy]] ট্যাগ দেয়; কণ্ঠ ও অ্যাভাটার দুটোই এটা অনুসরণ করে। */
enum class Emotion(
    val tag: String,
    val ttsStyle: String,   // Gemini TTS-কে দেওয়া স্টাইল নির্দেশ
    val pitch: Float,       // ফোনের TTS (ব্যাকআপ)
    val rate: Float
) {
    NEUTRAL("neutral", "in a sweet, soft, warm and gentle voice", 1.15f, 1.0f),
    HAPPY("happy", "in a cheerful, bright, smiling and joyful voice, with a lively tone", 1.3f, 1.08f),
    LAUGH("laugh", "while giggling and laughing happily, with a playful sparkling voice", 1.35f, 1.1f),
    SAD("sad", "in a sad, heavy, low and slightly trembling voice, slowly, as if about to cry", 0.95f, 0.82f),
    CRY("cry", "in a crying, choked and tearful voice, with sobs, very slowly", 0.9f, 0.78f),
    ANGRY("angry", "in an annoyed, angry, firm and sharp voice, but still like a girl", 1.05f, 1.12f),
    SHY("shy", "in a shy, soft and whispery voice, hesitating a little, and blushing", 1.2f, 0.9f),
    LOVE("love", "in a very loving, romantic, tender and breathy voice, close and intimate", 1.15f, 0.9f),
    SURPRISED("surprised", "in a surprised, excited, wide-eyed voice with rising intonation", 1.3f, 1.1f),
    WORRIED("worried", "in a worried, anxious, caring and gentle voice", 1.05f, 0.95f),
    SLEEPY("sleepy", "in a sleepy, yawning, slow and lazy soft voice", 0.95f, 0.8f);

    companion object {
        fun from(tag: String?): Emotion {
            val t = tag?.trim()?.lowercase() ?: return NEUTRAL
            return values().firstOrNull { it.tag == t } ?: when (t) {
                "joy", "smile", "excited" -> HAPPY
                "giggle", "funny" -> LAUGH
                "sorrow", "upset", "hurt" -> SAD
                "tears", "weep" -> CRY
                "mad", "annoyed" -> ANGRY
                "blush", "embarrassed" -> SHY
                "romantic", "affection" -> LOVE
                "shock", "wow" -> SURPRISED
                "anxious", "concerned" -> WORRIED
                "tired", "sleep" -> SLEEPY
                else -> NEUTRAL
            }
        }
    }
}

/** একটি বাক্য/অংশ ও তার আবেগ। */
data class Segment(val emotion: Emotion, val text: String)

object EmotionParser {
    private val tagRegex = Regex("""\[\[E:([a-zA-Z_]+)\]\]""")

    /** "[[E:sad]] কথা। [[E:happy]] আরেক কথা।" → [(SAD,"কথা।"), (HAPPY,"আরেক কথা।")] */
    fun parse(raw: String, fallback: Emotion = Emotion.NEUTRAL): List<Segment> {
        val out = mutableListOf<Segment>()
        var cur = fallback
        var last = 0
        for (m in tagRegex.findAll(raw)) {
            val before = raw.substring(last, m.range.first).trim()
            if (before.isNotEmpty()) out.add(Segment(cur, before))
            cur = Emotion.from(m.groupValues[1])
            last = m.range.last + 1
        }
        val tail = raw.substring(last).trim()
        if (tail.isNotEmpty()) out.add(Segment(cur, tail))
        return out
    }

    fun strip(raw: String): String = raw.replace(tagRegex, "").replace(Regex("[ \\t]{2,}"), " ").trim()

    /** পুরো উত্তরের প্রধান আবেগ (প্রথম ট্যাগ) */
    fun first(raw: String): Emotion =
        tagRegex.find(raw)?.let { Emotion.from(it.groupValues[1]) } ?: Emotion.NEUTRAL
}
