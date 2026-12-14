package com.ratna.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * অফলাইন PIN যাচাইয়ের ধাপ:
 *  ১) "রত্না, আমার PIN Verify করো" — কমান্ড (এই কমান্ডে PIN নেই)।
 *  ২) রত্না বলে "Admin Mode চালু করার জন্য আপনার PIN বলুন।" (শুধু ফোনের নিজস্ব অফলাইন TTS; না থাকলে পর্দায় লেখা + বিপ)।
 *  ৩) লাইভ সেশনের মাইক-স্ট্রিম (Gemini-তে অডিও পাঠানো) থামিয়ে দেওয়া হয়; Android on-device SpeechRecognizer (ইংরেজি) PIN শোনে।
 *  ৪) শোনা লেখা শুধু AdminPin.matchesSpoken-এ যায় — কোথাও সংরক্ষণ/লগ/প্রোভাইডারে পাঠানো হয় না।
 *
 * অনলাইন recognizer কখনো ব্যবহার হয় না। অফলাইন ইংরেজি ভাষা-প্যাক না থাকলে স্পষ্ট বার্তা দেয় — PIN যাচাই হয় না।
 */
object PinVerifier {
    enum class State { IDLE, PROMPTING, LISTENING }

    @Volatile var state = State.IDLE
        private set

    /** সর্বশেষ কখন শুরু/শেষ হয়েছে — একই কমান্ড দুইবার ধরা আটকাতে */
    @Volatile var lastTouchAt = 0L
        private set

    /** ফল জানানোর জন্য (যেমন সেটিংস স্ক্রিন) — মূল থ্রেডে ডাকা হয় */
    @Volatile var onStatus: ((String) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var rec: SpeechRecognizer? = null
    private var app: Context? = null
    private var gen = 0
    private var timeoutRun: Runnable? = null

    private const val PROMPT = "Admin Mode চালু করার জন্য আপনার PIN বলুন।"
    private const val LISTEN_TIMEOUT_MS = 18000L

    fun isActive() = state != State.IDLE

    /**
     * যেকোনো থ্রেড থেকে ডাকা যায়। ফেরত: কলারের (টুল/চ্যাট) জন্য তাৎক্ষণিক অবস্থা-বার্তা; চূড়ান্ত ফল পরে RatnaState-এ আসে।
     */
    fun begin(ctx: Context): String {
        val c = ctx.applicationContext
        if (AdminSession.isAdminMode()) return "অ্যাডমিন মোড আগে থেকেই চালু আছে।"
        if (state != State.IDLE) return "PIN যাচাই ইতিমধ্যে চলছে। আপনার PIN বলুন।"
        val lock = AdminPin.lockedSeconds(c)
        if (lock > 0) return "ভুল PIN বারবার দেওয়ায় সাময়িক লক। ${AdminPin.lockText(lock)} পরে আবার চেষ্টা করুন।"
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            return "মাইক্রোফোনের অনুমতি নেই, তাই PIN শোনা যাচ্ছে না। সেটিংস থেকে মাইকের অনুমতি দিন।"
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(c))
            return "এই ফোনে অফলাইন (on-device) স্পিচ রিকগনিশন নেই (Unsupported)। অনলাইন রিকগনিশন দিয়ে PIN যাচাই করা হয় না, তাই Admin Mode চালু করা গেল না। " +
                "Google ভয়েস ইনপুটে অফলাইন ইংরেজি ভাষা-প্যাক ইনস্টল করে আবার চেষ্টা করুন।"
        state = State.PROMPTING
        lastTouchAt = System.currentTimeMillis()
        val my = ++gen
        app = c
        main.post { start(c, my) }
        return "PIN শোনা শুরু হচ্ছে। এখন কিছু বলবে না; ব্যবহারকারী নিজে PIN বলবেন — ফল আলাদা করে জানানো হবে।"
    }

    fun cancel() {
        main.post { if (state != State.IDLE) finish("PIN যাচাই বাতিল হয়েছে।", gen) }
    }

    // ---------------- ধাপ ----------------
    private fun start(c: Context, my: Int) {
        // লাইভ মাইক ও রত্নার নিজের কণ্ঠ থামাও; "হে রত্না" শোনাও বিরতিতে
        RatnaLiveService.instance?.setPinCapture(true)
        RatnaWakeService.pause()
        RatnaState.system("• Admin PIN: অফলাইনে শোনা হচ্ছে (লাইভ মাইক বন্ধ, কিছু পাঠানো হচ্ছে না)")
        speakPrompt(c, my)
    }

    private fun speakPrompt(c: Context, my: Int) {
        var moved = false
        fun next() { if (!moved && my == gen) { moved = true; main.post { listen(c, my) } } }
        // ৪ সেকেন্ডের মধ্যে TTS শেষ না হলেও এগোই
        main.postDelayed({ next() }, 4500)
        try {
            tts?.shutdown()
            var t: TextToSpeech? = null
            t = TextToSpeech(c) { st ->
                val engine = t
                if (st != TextToSpeech.SUCCESS || engine == null) { fallbackPrompt(); next(); return@TextToSpeech }
                // শুধু অফলাইন কণ্ঠ — নেটওয়ার্ক-নির্ভর কণ্ঠ ব্যবহার করব না
                val loc = Locale("bn", "BD")
                val offlineVoice = try {
                    engine.voices?.firstOrNull { it.locale.language == "bn" && !it.isNetworkConnectionRequired }
                } catch (_: Exception) { null }
                if (offlineVoice == null || engine.isLanguageAvailable(loc) < TextToSpeech.LANG_AVAILABLE) {
                    fallbackPrompt(); next(); return@TextToSpeech
                }
                try { engine.setVoice(offlineVoice) } catch (_: Exception) { engine.setLanguage(loc) }
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { next() }
                    override fun onError(id: String?) { next() }
                })
                val r = engine.speak(PROMPT, TextToSpeech.QUEUE_FLUSH, null, "ratna_pin_prompt")
                if (r != TextToSpeech.SUCCESS) { fallbackPrompt(); next() }
            }
            tts = t
        } catch (_: Exception) { fallbackPrompt(); next() }
    }

    private fun fallbackPrompt() {
        RatnaState.system(PROMPT)
        try { ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_ACK, 200) } catch (_: Exception) { }
        main.post { onStatus?.invoke(PROMPT) }
    }

    private fun listen(c: Context, my: Int) {
        if (my != gen || state == State.IDLE) return
        try { tts?.stop() } catch (_: Exception) { }
        try {
            if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) { finish("অফলাইন রিকগনিশন পাওয়া যায়নি (Unsupported)।", my); return }
            state = State.LISTENING
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
            rec = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { try { ToneGenerator(AudioManager.STREAM_MUSIC, 70).startTone(ToneGenerator.TONE_PROP_BEEP, 120) } catch (_: Exception) { } }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, b: Bundle?) {}
                override fun onPartialResults(b: Bundle?) {}
                override fun onResults(b: Bundle?) { onHeard(c, b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION), my) }
                override fun onError(e: Int) { onFail(c, e, my) }
            })
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            r.startListening(i)
            timeoutRun?.let { main.removeCallbacks(it) }
            timeoutRun = Runnable { if (my == gen && state != State.IDLE) finish("PIN শোনা যায়নি (সময় শেষ)। আবার \"PIN Verify করো\" বলুন।", my) }
            main.postDelayed(timeoutRun!!, LISTEN_TIMEOUT_MS)
        } catch (e: Exception) {
            finish("PIN শোনা শুরু করা যায়নি: ${(e.message ?: e.javaClass.simpleName).take(80)}", my)
        }
    }

    private fun onHeard(c: Context, alts: List<String>?, my: Int) {
        if (my != gen) return
        val list = alts ?: emptyList()
        if (list.isEmpty()) { finish("কিছু বুঝতে পারিনি। আবার \"PIN Verify করো\" বলুন।", my); return }
        val ok = AdminPin.matchesSpoken(list)   // শোনা লেখা এখানেই শেষ — কোথাও রাখা হয় না
        if (ok) {
            AdminPin.recordSuccess(c)
            finish(null, my, true)
            AdminSession.activate(c)
        } else {
            val lock = AdminPin.recordFailure(c)
            finish(
                if (lock > 0) "PIN ঠিক নয়। বারবার ভুল হওয়ায় ${AdminPin.lockText(lock)} লক। Admin Mode চালু হয়নি."
                else "PIN ঠিক নয়। Admin Mode চালু হয়নি। (আর ${AdminPin.triesLeft(c)} বার চেষ্টা করা যাবে)", my
            )
        }
    }

    private fun onFail(c: Context, e: Int, my: Int) {
        if (my != gen) return
        val msg = when (e) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "কিছু শুনতে পাইনি। আবার \"PIN Verify করো\" বলুন।"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "মাইক্রোফোনের অনুমতি নেই।"
            12, 13 -> "ফোনে অফলাইন ইংরেজি ভাষা-প্যাক নেই (Unsupported/Failed)। অনলাইন রিকগনিশন দিয়ে PIN যাচাই করা হয় না। Google ভয়েস ইনপুটে অফলাইন ইংরেজি প্যাক ইনস্টল করুন।"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "রিকগনাইজার ব্যস্ত। একটু পরে আবার বলুন।"
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                "অফলাইন রিকগনিশন চলেনি (নেটওয়ার্ক-ত্রুটি ফেরত এসেছে)। অনলাইনে fallback করা হয়নি; PIN যাচাই হয়নি।"
            else -> "PIN শোনা ব্যর্থ (ত্রুটি কোড $e)। আবার চেষ্টা করুন।"
        }
        finish(msg, my)
    }

    /** success == true হলে msg null থাকে (AdminSession নিজেই জানায়) */
    private fun finish(msg: String?, my: Int, success: Boolean = false) {
        if (my != gen && !success) return
        gen++
        timeoutRun?.let { main.removeCallbacks(it) }
        timeoutRun = null
        try { rec?.cancel() } catch (_: Exception) { }
        try { rec?.destroy() } catch (_: Exception) { }
        rec = null
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        tts = null
        state = State.IDLE
        lastTouchAt = System.currentTimeMillis()
        RatnaLiveService.instance?.setPinCapture(false)
        RatnaWakeService.resume()
        if (msg != null) {
            RatnaState.system("• Admin PIN: $msg")
            AdminSession.notifyLive("[গোপন সিস্টেম-নির্দেশ — ব্যবহারকারীকে এক বাক্যে জানাও] PIN যাচাই ফল: $msg")
            app?.let { ChatStore.add(it, "model", msg, notify = true) }
            main.post { onStatus?.invoke(msg) }
        } else if (success) {
            main.post { onStatus?.invoke("PIN সঠিক — Admin Mode চালু হয়েছে।") }
        }
    }
}
