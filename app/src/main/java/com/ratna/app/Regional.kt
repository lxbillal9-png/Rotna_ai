package com.ratna.app

import android.content.Context
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * আঞ্চলিক ভাষা সিস্টেমের Android স্তর।
 * - নির্বাচিত ভাষা Prefs-এ থাকে (standard | sylheti | barishal | chattogram), restart-এও বজায়।
 * - Dialect Profile + Dictionary আসে assets/regional/<id>.json থেকে, প্রথমবার লোড হয়ে ক্যাশে থাকে।
 * - Live (Gemini native audio) ও চ্যাট (সব provider) প্রম্পটে Persona হয়ে এই ব্লক যায়।
 * - ফোনের নিজস্ব TTS (bn-BD) fallback/নমুনা: Gemini কণ্ঠ না চললে বা পরীক্ষা করতে।
 * মূল ভাষা-যুক্তি RegionalCore.java-তে (বিশুদ্ধ Java, পরীক্ষিত)।
 */
object Regional {

    private val cache = ConcurrentHashMap<String, RegionalCore.Profile>()

    /** সেটিংসে বাছাই করা ভাষার আইডি (অবৈধ হলে standard) */
    fun selectedId(c: Context): String = RegionalCore.validId(Prefs.regionalLanguage(c))
    fun isActive(c: Context): Boolean = RegionalCore.isDialect(selectedId(c))
    fun label(c: Context): String = RegionalCore.LABELS[RegionalCore.indexOf(selectedId(c))]

    /** নির্বাচিত dialect-এর Profile; প্রমিত বাংলা বা লোড ব্যর্থ হলে null */
    fun profile(c: Context): RegionalCore.Profile? {
        val id = selectedId(c)
        if (!RegionalCore.isDialect(id)) return null
        return load(c, id)
    }

    fun load(c: Context, id: String): RegionalCore.Profile? {
        if (!RegionalCore.isDialect(id)) return null
        cache[id]?.let { return it }
        val p = try {
            val json = c.applicationContext.assets.open("regional/$id.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            RegionalCore.parse(json)
        } catch (_: Throwable) { null }
        if (p != null) cache[id] = p
        return p
    }

    /** কেন্দ্রীয় আঞ্চলিক ভাষা নীতি (একমাত্র উৎস RegionalCore.languagePolicy) */
    fun policyBlock(c: Context, live: Boolean): String {
        val p = profile(c) ?: return ""
        return try { RegionalCore.languagePolicy(p, live) } catch (_: Throwable) { "" }
    }

    /** AI প্রম্পটের আঞ্চলিক ব্লক (Live ও চ্যাট দুটোতেই); প্রমিত বাংলায় খালি */
    fun promptBlock(c: Context, userText: String, live: Boolean): String {
        val p = profile(c) ?: return ""
        val base = try { RegionalCore.promptBlock(p, userText, live) } catch (_: Throwable) { "" }
        if (base.isEmpty()) return base
        // নমুনা-ডেটাবেস (assets/regional/samples_<id>.json): বানান-ভেদ + কাছাকাছি অযাচাইকৃত নমুনা; ব্যর্থ হলে বাদ
        val id = selectedId(c)
        val extra = listOf(RegionalSamples.sttBlock(c, id), RegionalSamples.relatedBlock(c, id, userText))
            .filter { it.isNotBlank() }.joinToString("\n")
        return if (extra.isEmpty()) base else base + "\n" + extra
    }

    /** লাইভ চলাকালীন ভাষা বদলের নির্দেশ (সেশনে পাঠানোর জন্য) */
    fun switchNote(c: Context): String = RegionalCore.switchNote(profile(c))

    /** আঞ্চলিক লেখার প্রমিত রূপ; বদল না হলে মূল লেখাই */
    fun normalize(c: Context, text: String): String {
        val p = profile(c) ?: return text
        return try { RegionalCore.normalize(p, text) } catch (_: Throwable) { text }
    }

    /**
     * AI-কে পাঠানোর সময় ব্যবহারকারীর আঞ্চলিক বার্তার সঙ্গে প্রমিত অর্থ জুড়ে দেয়,
     * যাতে সব provider (Gemini/অন্য/লোকাল) অর্থ ঠিক ধরে। মূল লেখা অক্ষত থাকে।
     */
    fun annotateInput(c: Context, text: String): String {
        val p = profile(c) ?: return text
        return try {
            val n = RegionalCore.normalize(p, text)
            if (n == text) text else "$text\n[আঞ্চলিক ভাষার প্রমিত অর্থ: $n]"
        } catch (_: Throwable) { text }
    }

    /** আঞ্চলিক ফোন-নির্দেশ → প্রমিত কমান্ড বাক্য (PhoneCmd-এর জন্য) */
    fun commandRewrite(c: Context, text: String): String {
        val p = profile(c) ?: return text
        return try { RegionalCore.commandRewrite(p, text) } catch (_: Throwable) { text }
    }

    /** তৈরি বাক্যাংশ (done/opening/noNet/sample ইত্যাদি); dialect না থাকলে fallback */
    fun phrase(c: Context, key: String, fallback: String): String =
        profile(c)?.phrase(key, fallback) ?: fallback

    fun noNet(c: Context): String = phrase(c, "noNet", OfflineBrain.NO_NET)

    /** Wake-word STT biasing শব্দ (API 33+ EXTRA_BIASING_STRINGS); না থাকলে খালি */
    fun sttBiasWords(c: Context): ArrayList<String> {
        val p = profile(c) ?: return arrayListOf()
        return ArrayList(RegionalCore.sttBiasWords(p, 40))
    }

    /** ফোনের TTS-এর জন্য উচ্চারণ-বান্ধব রূপ */
    fun ttsText(c: Context, text: String): String {
        val p = profile(c) ?: return text
        return try { RegionalCore.ttsText(p, text) } catch (_: Throwable) { text }
    }
}

/**
 * ফোনের নিজস্ব TTS (Android TextToSpeech, bn-BD) — Live অডিও ব্যর্থ হলে fallback ও নমুনা শোনার জন্য।
 * সীমাবদ্ধতা (সৎভাবে): Android TTS-এ সিলেটি/বরিশালি/চাটগাঁইয়া আলাদা কণ্ঠ বা accent নেই; bn-BD কণ্ঠে
 * অভিধানের উচ্চারণ-বান্ধব রূপ (Regional.ttsText) পড়া হয় — এটিকে আসল আঞ্চলিক কণ্ঠ বলা যাবে না।
 * ছেলে/মেয়ে পছন্দ: ফোনের bn কণ্ঠগুলোর মধ্যে নামে লিঙ্গ-ইঙ্গিত থাকলে সেটি বাছা হয়, নইলে pitch দিয়ে
 * কাছাকাছি রাখা হয়। মূল Live কণ্ঠ Gemini-রই থাকে; এটি শুধু ব্যর্থতায়/নমুনায় বাজে।
 * একবারে একটি utterance; stop() pending ও চলমান দুটোই পরিষ্কার করে; শেষ/ব্যর্থ callback-এ জানা যায়।
 */
object RegionalTts {
    private class Pending(
        val app: Context, val text: String,
        val onError: (String) -> Unit, val onDone: () -> Unit,
        /** "bn" = বাংলা (নির্বাচিত ছেলে/মেয়ে পছন্দ), "ar" = আরবি মূল পাঠ */
        val lang: String = "bn"
    )

    private val lock = Any()
    private val counter = AtomicInteger(0)
    private val callbacks = ConcurrentHashMap<String, Pending>()
    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    @Volatile private var pending: Pending? = null
    @Volatile private var speakingId: String? = null

    fun isSpeaking(): Boolean = speakingId != null || pending != null

    /** V43: এআই ভয়েস-কলের সময় true — TTS "ভয়েস কমিউনিকেশন" অডিওতে বাজে (স্পিকার/ইয়ারপিস বাটন কাজ করে) */
    @Volatile var callUsage = false
    private var appliedCallAttrs = false

    fun speak(c: Context, text: String, onError: (String) -> Unit) =
        speak(c, text, onError) {}

    fun speak(c: Context, text: String, onError: (String) -> Unit, onDone: () -> Unit) =
        speakLang(c, text, "bn", onError, onDone)

    /**
     * ভাষা অনুযায়ী পড়া: "bn" হলে নির্বাচিত dialect-এর উচ্চারণ-রূপ ও ছেলে/মেয়ে পছন্দের
     * বাংলা কণ্ঠ; "ar" হলে আরবি locale/কণ্ঠ (পাঠ অপরিবর্তিত — dialect রূপ বসানো হয় না)।
     * আরবি কণ্ঠ ফোনে না থাকলে onError-এ স্পষ্ট জানানো হয়, বাংলায় চুপচাপ চলে যাওয়া হয় না।
     */
    fun speakLang(c: Context, text: String, lang: String,
                  onError: (String) -> Unit, onDone: () -> Unit) {
        val app = c.applicationContext
        if (text.isBlank()) { onDone(); return }
        val spoken = if (lang == "ar") text else Regional.ttsText(app, text)
        val req = Pending(app, spoken, onError, onDone, lang)
        var toUtter: Pending? = null
        var engine: TextToSpeech? = null
        synchronized(lock) {
            val t = tts
            if (t != null && ready) { toUtter = req; engine = t }
            else {
                pending = req // init চলাকালীন সর্বশেষ অনুরোধটাই থাকবে
                if (t == null) {
                    try {
                        tts = TextToSpeech(app) { status -> onInit(status) }
                    } catch (_: Throwable) {
                        pending = null
                        req.onError("ফোনের TTS চালু করা গেল না")
                    }
                }
            }
        }
        if (toUtter != null && engine != null) utter(engine!!, toUtter!!)
    }

    private fun onInit(status: Int) {
        var toUtter: Pending? = null
        var engine: TextToSpeech? = null
        var failed: Pending? = null
        synchronized(lock) {
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                toUtter = pending; pending = null; engine = tts
            } else {
                ready = false
                failed = pending; pending = null
                try { tts?.shutdown() } catch (_: Throwable) { }
                tts = null
            }
        }
        if (toUtter != null && engine != null) utter(engine!!, toUtter!!)
        failed?.let { it.onError("ফোনের TTS চালু করা গেল না") }
    }

    private fun utter(t: TextToSpeech, req: Pending) {
        val id = "ratna-regional-" + counter.incrementAndGet()
        try {
            val arabic = req.lang == "ar"
            val primary = if (arabic) Locale("ar", "SA") else Locale("bn", "BD")
            val r = t.setLanguage(primary)
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                val r2 = t.setLanguage(Locale(req.lang))
                if (r2 == TextToSpeech.LANG_MISSING_DATA || r2 == TextToSpeech.LANG_NOT_SUPPORTED) {
                    req.onError(if (arabic)
                        "ফোনে আরবি TTS কণ্ঠ নেই (সেটিংসে আরবি ভাষার প্যাক নামান, অথবা Live Voice চালু করে শুনুন)"
                    else "ফোনে বাংলা TTS কণ্ঠ নেই (সেটিংসে বাংলা ভাষার প্যাক নামান)")
                    return
                }
            }
            pickVoice(t, req.app, req.lang)
            if (callUsage) {
                t.setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                appliedCallAttrs = true
            } else if (appliedCallAttrs) {
                t.setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                appliedCallAttrs = false
            }
            // আবেগ অনুযায়ী সামান্য সুর-বদল (SweetVoice): দুঃখে ধীর-নিচু, খুশিতে হালকা
            // দ্রুত, যত্নের ধমকে দৃঢ়। ছেলে/মেয়ে পছন্দের মূল pitch অক্ষত; আরবি পাঠে
            // আবেগের সুর বসে না, শুধু ধীর গতি যাতে উচ্চারণ স্পষ্ট থাকে।
            val male = Prefs.isMaleVoice(req.app, Prefs.voice(req.app))
            val prosody = SweetVoice.prosody(EmotionDetector.detect(req.text, 1), male, arabic)
            t.setPitch(prosody.pitch)
            t.setSpeechRate(prosody.rate)
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(uid: String?) { speakingId = uid }
                override fun onDone(uid: String?) { finish(uid, null) }
                @Deprecated("deprecated") override fun onError(uid: String?) { finish(uid, "ফোনের TTS পড়তে ব্যর্থ হয়েছে") }
                override fun onError(uid: String?, errorCode: Int) { finish(uid, "ফোনের TTS পড়তে ব্যর্থ হয়েছে ($errorCode)") }
                override fun onStop(uid: String?, interrupted: Boolean) { finish(uid, null) }
            })
            callbacks[id] = req
            speakingId = id
            val rc = if (Build.VERSION.SDK_INT >= 21) {
                t.speak(req.text, TextToSpeech.QUEUE_FLUSH, null, id)
            } else {
                @Suppress("DEPRECATION") t.speak(req.text, TextToSpeech.QUEUE_FLUSH, null)
            }
            if (rc == TextToSpeech.ERROR) finish(id, "ফোনের TTS পড়তে ব্যর্থ হয়েছে")
        } catch (_: Throwable) {
            finish(id, "ফোনের TTS পড়তে ব্যর্থ হয়েছে")
        }
    }

    private fun finish(id: String?, error: String?) {
        if (id == null) return
        if (speakingId == id) speakingId = null
        val req = callbacks.remove(id) ?: return
        if (error == null) req.onDone() else req.onError(error)
    }

    /** ওই ভাষার কণ্ঠগুলোর নামে ছেলে/মেয়ে ইঙ্গিত থাকলে নির্বাচিত পছন্দ অনুযায়ী বাছে;
     *  না থাকলে ইঞ্জিনের ওই ভাষার ডিফল্টই থাকে (অন্য ভাষায় চলে যাওয়া হয় না) */
    private fun pickVoice(t: TextToSpeech, c: Context, lang: String = "bn") {
        try {
            val male = Prefs.isMaleVoice(c, Prefs.voice(c))
            val bnVoices = t.voices?.filter { it.locale?.language == lang }.orEmpty()
            if (bnVoices.size < 2) return
            val hints = if (male) listOf("male", "man", "পুরুষ") else listOf("female", "woman", "নারী", "মহিলা")
            val other = if (male) listOf("female", "woman") else listOf("male", "man")
            val chosen = bnVoices.firstOrNull { v ->
                val n = v.name.lowercase()
                hints.any { n.contains(it) } && other.none { n.contains(it) }
            }
            if (chosen != null) t.voice = chosen
        } catch (_: Throwable) { }
    }

    /** চলমান ও pending TTS থামিয়ে পরিষ্কার করে (callback ডাকা হয় না — ডাকার জায়গা নিজের অবস্থা সামলায়) */
    fun stop() {
        synchronized(lock) {
            pending = null
            callbacks.clear()
            speakingId = null
            try { tts?.stop() } catch (_: Throwable) { }
        }
    }
}
