package com.ratna.app

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Calendar

/** কলের উত্তর তৈরি: অনলাইনে ক্লাউড প্রোভাইডার; না পারলে/অফলাইনে লোকাল সার্ভার; তাও না থাকলে সীমিত স্থানীয় উত্তর */
object AiCallBrain {
    class Reply(val text: String, val online: Boolean)

    const val NO_MODEL = "এখন ইন্টারনেট নেই, আর ফোনে অফলাইন এআই মডেলও চালু করা নেই। তাই শুধু সময়, তারিখ, ব্যাটারির মতো ছোট কথা বলতে পারছি।"
    private const val RULES = "\n\nএটা লাইভ ভয়েস ফোনকল। ১-২টি ছোট স্বাভাবিক বাক্যে উত্তর দাও। মার্কডাউন, তালিকা, ইমোজি নয়। একবারে একটাই প্রশ্ন করো। ব্যবহারকারী Banglish লিখলেও/বললেও সহজ বাংলায় উত্তর দাও। ফোন-কন্ট্রোল বা টুল চালানোর দাবি করবে না।"

    private fun clean(t: String): String = t
        .replace(Regex("[*_`#>~]+"), "")
        .replace(Regex("[\\u2600-\\u27BF\\uD83C-\\uDBFF\\uDC00-\\uDFFF]"), "")
        .replace(Regex("\\s+"), " ").trim()

    private fun msgs(history: List<Pair<String, String>>, user: String): List<ProviderChat.Msg> {
        val l = ArrayList<ProviderChat.Msg>()
        for ((r, t) in history.takeLast(12)) l.add(ProviderChat.Msg(if (r == "user") "user" else "assistant", t))
        l.add(ProviderChat.Msg("user", user))
        return l
    }

    private fun geminiPrompt(c: Context, history: List<Pair<String, String>>, user: String): String {
        val sb = StringBuilder(Persona.chatPrompt(c)).append(RULES).append("\n\nকলের এ পর্যন্ত কথা:\n")
        for ((r, t) in history.takeLast(12)) sb.append(if (r == "user") "ব্যবহারকারী: " else "রত্না: ").append(t).append('\n')
        sb.append("ব্যবহারকারী: ").append(user).append("\nরত্না:")
        return sb.toString()
    }

    private fun localPrompt(c: Context, user: String): String =
        "তুমি রত্না — ব্যবহারকারীর বন্ধুসুলভ বাংলা ভয়েস সহকারী, এখন ফোনকলে কথা বলছ। ১-২টি ছোট বাক্যে সহজ বাংলায় উত্তর দাও। ইমোজি/তালিকা নয়।\n" +
            "ব্যবহারকারী সম্পর্কে যা জানো:\n" + MemoryStore.promptText(c, user, 6)

    /** history = (role, text); role = "user"/"model". ব্লকিং — ব্যাকগ্রাউন্ড থ্রেডে ডাকুন */
    fun reply(c: Context, history: List<Pair<String, String>>, user: String): Reply {
        val online = Net.online(c) && !Prefs.offlineMode(c)
        if (online) {
            val id = Providers.current(c)
            if (Providers.usable(c, id)) {
                try {
                    val text: String? = if (id == Providers.Id.GEMINI) ChatEngine.generate(c, geminiPrompt(c, history, user))
                    else ProviderChat.chat(c, id, Persona.chatPrompt(c) + RULES, msgs(history, user)).let { if (it.ok) it.text else null }
                    if (!text.isNullOrBlank()) return Reply(clean(text), true)
                } catch (_: Throwable) { /* নেটওয়ার্ক/API ত্রুটি — নিচে স্বয়ংক্রিয়ভাবে অফলাইন পথে */ }
            }
        }
        if (Providers.usable(c, Providers.Id.LOCAL)) {
            try {
                val r = ProviderChat.chat(c, Providers.Id.LOCAL, localPrompt(c, user), msgs(history, user))
                if (r.ok && r.text.isNotBlank()) return Reply(clean(r.text), false)
            } catch (_: Throwable) { }
        }
        OfflineBrain.answer(c, user)?.let { return Reply(clean(it), false) }
        return Reply(NO_MODEL, false)
    }
}

/**
 * কলের কথোপকথন-চক্র: বলো → শোনো → ভাবো → বলো। (হাফ-ডুপ্লেক্স: রত্না যখন বলে তখন মাইক বন্ধ,
 * তাই নিজের কণ্ঠ নিজে শোনার ঝামেলা নেই; থামাতে ছবিতে ট্যাপ করতে হয়।)
 */
class AiCallEngine(
    private val c: Context,
    private val callId: Long,
    private val reason: String,
    private val ui: Listener
) {
    companion object { private const val LIVE_SILENCE_MS = 9000L }

    enum class State { STARTING, SPEAKING, LISTENING, THINKING, MUTED, TYPED_ONLY, ENDED }

    interface Listener {
        fun onState(s: State)
        fun onLevel(v: Float)
        fun onMode(online: Boolean)
        /** who: 0 = ব্যবহারকারী, 1 = রত্না, 2 = সিস্টেম বার্তা */
        fun onCaption(who: Int, text: String)
        fun onEnded(why: String)
    }

    private val main = Handler(Looper.getMainLooper())
    private val audio = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focus: AudioFocusRequest? = null
    private var oldMode = AudioManager.MODE_NORMAL
    private var oldSpeaker = false
    private var rec: SpeechRecognizer? = null
    private var recActive = false
    private var recOfflineMode: Boolean? = null
    // একটানা মাইক (AudioRecord → Gemini Live): চালু থাকলে SpeechRecognizer একেবারেই ব্যবহার হয় না,
    // ফলে তার start/stop system chime-ও আর বাজে না। বন্ধ/ব্যর্থ হলে পুরোনো SpeechRecognizer fallback।
    @Volatile private var liveMic = false
    private var ttsBusy = false
    private var endAfterTurn = false
    private var listenStartedAt = 0L
    private val listenTimeout = object : Runnable {
        override fun run() {
            if (ended || state != State.LISTENING || !liveMic) return
            val lv = liveVoice ?: return
            val now = android.os.SystemClock.elapsedRealtime()
            val idleSince = maxOf(listenStartedAt, lv.lastVoiceAt)
            if (now - idleSince >= LIVE_SILENCE_MS) onSilence()
            else main.postDelayed(this, 1000)
        }
    }
    private val history = ArrayList<Pair<String, String>>()
    @Volatile private var liveVoice: AiCallLiveVoice? = null
    @Volatile private var liveReadyOnce = false
    @Volatile private var liveGreetingCompleted = false
    @Volatile private var lastPendingUser: String? = null

    @Volatile private var ended = false
    private var muted = false
    private var typedOnly = false
    private var sttBlockedOffline = false
    private var forceOfflineStt = false
    private var langWarned = false
    private var ttsWarned = false
    private var silence = 0
    private var errors = 0
    private var speakGen = 0
    private var state = State.STARTING
    private var lastOnline: Boolean? = null
    private var micGranted = true

    private fun setState(s: State) { state = s; ui.onState(s) }
    private fun isOnline() = Net.online(c) && !Prefs.offlineMode(c)

    fun start(micGranted: Boolean) {
        this.micGranted = micGranted
        setupAudio()
        RegionalTts.callUsage = true
        history.addAll(AiCalls.recentTurns(c, 6)) // আগের কলের শেষ কথা (প্রসঙ্গ)
        lastOnline = isOnline(); ui.onMode(lastOnline == true)
        main.postDelayed(modePoll, 3000)
        if (!micGranted) {
            typedOnly = true
            ui.onCaption(2, "মাইক্রোফোনের অনুমতি নেই — নিচে টাইপ করে কথা বলতে পারো।")
        }
        val greet = if (reason.isBlank()) "হ্যালো! আমি রত্না। কেমন আছো? কী করছিলে এখন?"
        else "হ্যালো! আমি রত্না। তুমি বলেছিলে এই সময়ে কল করতে — $reason। বলো, কেমন আছো?"
        if (isOnline() && Prefs.apiKey(c).isNotBlank()) {
            setState(State.THINKING)
            ui.onCaption(2, "Gemini Live কণ্ঠে সংযোগ হচ্ছে...")
            val live = AiCallLiveVoice(c, object : AiCallLiveVoice.Listener {
                override fun onReady() {
                    if (ended) return
                    liveReadyOnce = true
                    lastOnline = true; ui.onMode(true)
                    setState(State.THINKING)
                    val opening = if (reason.isBlank()) "কল শুরু হয়েছে। ব্যবহারকারীকে স্বাভাবিকভাবে সালাম/শুভেচ্ছা জানিয়ে কেমন আছে জিজ্ঞেস করো।" else
                        "কল শুরু হয়েছে। ব্যবহারকারীকে স্বাভাবিকভাবে শুভেচ্ছা জানিয়ে বলো, সে যে সময়ে কল করতে বলেছিল সেই সময়ে কল করেছ। তারপর কেমন আছে জিজ্ঞেস করো। কারণ: $reason"
                    // মাইক একবারই চালু; গেট বন্ধ থাকে যতক্ষণ না রত্নার প্রথম কথা শেষ হয়
                    if (micGranted) liveMic = liveVoice?.startMic() == true
                    if (micGranted && !liveMic) ui.onCaption(2, "সরাসরি মাইক স্ট্রিম চালু হয়নি — ফোনের স্পিচ রিকগনিশন ব্যবহার হবে।")
                    liveVoice?.sendText(opening)
                }
                override fun onText(text: String) {
                    if (!ended && text.isNotBlank()) ui.onCaption(1, text)
                }
                override fun onSpeaking() { if (!ended) { main.removeCallbacks(listenTimeout); setState(State.SPEAKING) } }
                override fun onLevel(v: Float) { if (!ended && state == State.LISTENING) ui.onLevel(v) }
                override fun onMicLost() {
                    if (ended || !liveMic) return
                    liveMic = false
                    ui.onCaption(2, "মাইক স্ট্রিম বন্ধ হয়ে গেছে — ফোনের স্পিচ রিকগনিশনে যাচ্ছি।")
                    if (state == State.LISTENING) listen()
                }
                override fun onUserTranscript(text: String) { if (!ended) handleLiveUser(text) }
                override fun onTurnDone(text: String, audioPlayed: Boolean) {
                    if (ended) return
                    if (ttsBusy) return // স্থানীয় TTS বলছে (parser/ফলব্যাক) — তার শেষে নিজেই listen() হবে
                    if (endAfterTurn) { main.postDelayed({ end("user") }, 400); return }
                    val answer = text.ifBlank { if (audioPlayed) "রত্না কথা বলেছে" else "" }
                    if (lastPendingUser == null) liveGreetingCompleted = true
                    lastPendingUser = null
                    if (answer.isNotBlank()) ui.onCaption(1, answer)
                    if (!audioPlayed && text.isNotBlank()) {
                        ui.onCaption(2, "Live অডিও আসেনি — সাময়িকভাবে ফোনের বাংলা TTS ব্যবহার হচ্ছে।")
                        say(text) { listen() }
                    } else {
                        if (answer.isNotBlank()) {
                            AiCalls.addTurn(c, callId, "model", answer)
                            history.add("model" to answer)
                        }
                        listen()
                    }
                }
                override fun onError(message: String) {
                    if (ended) return
                    ui.onCaption(2, message + " — বিকল্প কথোপকথন চালু হচ্ছে।")
                    liveVoice?.close(); liveVoice = null
                    if (!liveReadyOnce) {
                        say(greet) { listen() }
                    } else {
                        val pending = lastPendingUser
                        if (!pending.isNullOrBlank()) {
                            val snapshot = ArrayList(history.dropLast(1))
                            Thread {
                                val reply = try { AiCallBrain.reply(c, snapshot, pending) }
                                    catch (_: Throwable) { AiCallBrain.Reply("দুঃখিত, এই মুহূর্তে উত্তর দিতে পারলাম না।", false) }
                                main.post {
                                    if (!ended) {
                                        lastPendingUser = null
                                        lastOnline = reply.online; ui.onMode(reply.online)
                                        say(reply.text) { listen() }
                                    }
                                }
                            }.apply { name = "Ratna-Call-LiveFallback"; isDaemon = true; start() }
                        } else if (!liveGreetingCompleted) say(greet) { listen() }
                        else listen()
                    }
                }
            })
            liveVoice = live
            live.connect()
        } else {
            say(greet) { listen() }
        }
    }

    // ---------------- অডিও ----------------
    @Suppress("DEPRECATION")
    private fun setupAudio() {
        try {
            oldMode = audio.mode; oldSpeaker = audio.isSpeakerphoneOn
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            audio.isSpeakerphoneOn = true
            if (Build.VERSION.SDK_INT >= 26) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build()
                focus = req
                audio.requestAudioFocus(req)
            }
        } catch (_: Throwable) { }
    }

    @Suppress("DEPRECATION")
    fun setSpeaker(on: Boolean) { try { audio.isSpeakerphoneOn = on } catch (_: Throwable) { } }

    // ---------------- বলা ----------------
    private fun say(text: String, then: () -> Unit) {
        if (ended) return
        stopRecognizer()
        liveVoice?.setListening(false)
        main.removeCallbacks(listenTimeout)
        ttsBusy = true
        setState(State.SPEAKING)
        ui.onCaption(1, text)
        AiCalls.addTurn(c, callId, "model", text)
        history.add("model" to text)
        val gen = ++speakGen
        var fired = false
        fun next() {
            main.post {
                if (!fired && gen == speakGen && !ended) { fired = true; ttsBusy = false; then() }
            }
        }
        // TTS callback হারালে কল যেন আটকে না যায়
        main.postDelayed({ next() }, 8000L + text.length * 200L)
        try {
            RegionalTts.speak(c, text, { err ->
                main.post { if (!ttsWarned) { ttsWarned = true; ui.onCaption(2, err) } }
                next()
            }, { next() })
        } catch (_: Throwable) { next() }
    }

    /** ছবিতে ট্যাপ: রত্নার কথা থামিয়ে সঙ্গে সঙ্গে শোনা শুরু */
    fun interrupt() {
        if (ended || state != State.SPEAKING) return
        speakGen++
        ttsBusy = false
        RegionalTts.stop()
        liveVoice?.stopPlayback()
        listen()
    }

    // ---------------- শোনা ----------------
    private fun listen() {
        if (ended) return
        if (muted) { liveVoice?.setListening(false); setState(State.MUTED); main.postDelayed({ listen() }, 600); return }
        if (typedOnly || sttBlockedOffline) { setState(State.TYPED_ONLY); return }
        // প্রধান পথ: চলমান AudioRecord → Gemini Live (কোনো recognizer start/stop নেই, তাই কোনো chime নেই)
        val lv = liveVoice
        if (liveMic && lv != null && lv.ready && lv.micActive) {
            stopRecognizer()
            lv.setListening(true)
            listenStartedAt = android.os.SystemClock.elapsedRealtime()
            main.removeCallbacks(listenTimeout)
            main.postDelayed(listenTimeout, 1000)
            setState(State.LISTENING)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(c)) {
            typedOnly = true
            ui.onCaption(2, "ফোনে স্পিচ রিকগনিশন সার্ভিস নেই — টাইপ করে কথা বলো।")
            setState(State.TYPED_ONLY); return
        }
        val online = isOnline()
        val offlineStt = !online || forceOfflineStt
        val useOnDevice = offlineStt && Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(c)
        // প্রতি পালায় recognizer destroy/recreate না করে একই instance পুনর্ব্যবহার করি;
        // এতে অপ্রয়োজনীয় mic session teardown/setup এবং তার সঙ্গে হওয়া system beep কমে।
        if (rec != null && recOfflineMode != useOnDevice) stopRecognizer(release = true)
        try {
            val r = rec ?: (if (useOnDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
                else SpeechRecognizer.createSpeechRecognizer(c)).also {
                    rec = it
                    recOfflineMode = useOnDevice
                }
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { setState(State.LISTENING) }
                override fun onBeginningOfSpeech() { }
                override fun onRmsChanged(rms: Float) { ui.onLevel(((rms + 2f) / 12f).coerceIn(0f, 1f)) }
                override fun onBufferReceived(b: ByteArray?) { }
                override fun onEndOfSpeech() { }
                override fun onEvent(t: Int, p: Bundle?) { }
                override fun onPartialResults(b: Bundle?) { }
                override fun onError(code: Int) {
                    if (!ended && rec === r) {
                        recActive = false
                        handleError(code)
                    }
                }
                override fun onResults(b: Bundle?) {
                    if (ended || rec !== r) return
                    recActive = false // recognizer নিজেই এই turn শেষ করেছে; instance রেখে দিই
                    val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                    if (t.isEmpty()) onSilence() else handleUser(t)
                }
            })
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offlineStt)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
            r.startListening(i)
            recActive = true
            setState(State.LISTENING)
        } catch (_: Throwable) {
            recActive = false
            errors++
            if (errors >= 4) { typedOnly = true; ui.onCaption(2, "মাইক চালু করা যাচ্ছে না — টাইপ করে কথা বলো।"); setState(State.TYPED_ONLY) }
            else main.postDelayed({ listen() }, 1200)
        }
    }

    private fun handleError(code: Int) {
        when (code) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> onSilence()
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> main.postDelayed({ listen() }, 1200)
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                typedOnly = true
                ui.onCaption(2, "মাইক্রোফোনের অনুমতি নেই — টাইপ করে কথা বলো।"); setState(State.TYPED_ONLY)
            }
            12, 13 -> { // ERROR_LANGUAGE_NOT_SUPPORTED / ERROR_LANGUAGE_UNAVAILABLE
                if (!isOnline() || forceOfflineStt) {
                    sttBlockedOffline = true
                    if (!langWarned) {
                        langWarned = true
                        ui.onCaption(2, "অফলাইন বাংলা ভয়েস প্যাক ফোনে নেই। টাইপ করে কথা বলো; ইন্টারনেট এলে আবার মাইকে শুনব।")
                    }
                    setState(State.TYPED_ONLY)
                } else { forceOfflineStt = false; errors++; main.postDelayed({ listen() }, 1500) }
            }
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> {
                if (!forceOfflineStt) { forceOfflineStt = true; main.postDelayed({ listen() }, 300) }
                else main.postDelayed({ listen() }, 2000)
            }
            else -> {
                errors++
                if (errors >= 5) { typedOnly = true; ui.onCaption(2, "মাইক কাজ করছে না — টাইপ করে কথা বলো।"); setState(State.TYPED_ONLY) }
                else main.postDelayed({ listen() }, 1000)
            }
        }
    }

    private fun onSilence() {
        silence++
        when {
            silence == 4 -> say("আছো? শুনতে পাচ্ছো তো?") { listen() }
            silence >= 8 -> say("মনে হচ্ছে এখন ব্যস্ত আছো। পরে কথা বলব। আল্লাহ হাফেজ।") { end("silence") }
            else -> main.postDelayed({ listen() }, 200)
        }
    }

    private fun stopRecognizer(release: Boolean = false) {
        val r = rec
        if (r != null && recActive) {
            try { r.cancel() } catch (_: Throwable) { }
            recActive = false
        }
        if (release) {
            rec = null
            recOfflineMode = null
            try { r?.destroy() } catch (_: Throwable) { }
        }
    }

    // ---------------- বোঝা ও উত্তর ----------------
    private val endPhrases = listOf("কল কেটে দাও", "কল কাটো", "কল শেষ", "ফোন রাখো", "ফোন রাখি", "রাখছি", "আল্লাহ হাফেজ", "আল্লাহ হাফিজ", "বাই", "bye", "goodbye", "end call", "রাখি")
    private val rememberRe = Regex("^(?:মনে রাখো|মনে রেখো|remember)\\s*[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE)

    /** টাইপ করা বার্তা (অফলাইন STT না থাকলে ভরসা) */
    fun submitText(text: String) {
        val t = text.trim()
        if (ended || t.isEmpty()) return
        speakGen++
        ttsBusy = false
        RegionalTts.stop()
        stopRecognizer()
        handleUser(t)
    }

    /** Gemini Live-এর inputTranscription থেকে আসা ব্যবহারকারীর কথা (রত্না ইতোমধ্যে উত্তর শুরু করেছে) */
    private fun handleLiveUser(text: String) {
        val t = text.trim()
        if (ended || t.isEmpty()) return
        silence = 0; errors = 0
        main.removeCallbacks(listenTimeout)
        ui.onCaption(0, t)
        AiCalls.addTurn(c, callId, "user", t)
        history.add("user" to t)
        if (t.length <= 30 && endPhrases.any { t.lowercase().contains(it) }) {
            endAfterTurn = true // রত্না নিজেই বিদায় জানাবে; তার শেষে কল কাটব (নিরাপত্তা-টাইমার সহ)
            main.postDelayed({ if (!ended) end("user") }, 15000)
            return
        }
        rememberRe.find(t)?.let { Prefs.addMemory(c, it.groupValues[1]) }
        AiCallParser.handle(c, t)?.let { r ->
            // কল-শিডিউলের মতো আসল কাজ: Live-এর অনুমান-করা উত্তর থামিয়ে সঠিক ফলাফল বলি
            liveVoice?.stopPlayback()
            say(r.lines().first()) { listen() }
        }
    }

    private fun handleUser(text: String) {
        if (ended) return
        silence = 0; errors = 0
        stopRecognizer()
        liveVoice?.setListening(false)
        ui.onCaption(0, text)
        AiCalls.addTurn(c, callId, "user", text)
        val t = text.trim()
        if (t.length <= 30 && endPhrases.any { t.lowercase().contains(it) }) {
            history.add("user" to t)
            say("ঠিক আছে, ভালো থেকো। আল্লাহ হাফেজ।") { end("user") }
            return
        }
        rememberRe.find(t)?.let {
            Prefs.addMemory(c, it.groupValues[1])
            history.add("user" to t)
            say("ঠিক আছে, মনে রাখলাম।") { listen() }
            return
        }
        AiCallParser.handle(c, t)?.let { r ->
            history.add("user" to t)
            say(r.lines().first()) { listen() }
            return
        }
        history.add("user" to t)
        val live = liveVoice
        if (live?.ready == true) {
            lastPendingUser = t
            setState(State.THINKING)
            live.sendText(t)
            return
        }
        setState(State.THINKING)
        val snapshot = ArrayList(history.dropLast(1))
        Thread {
            val r = try { AiCallBrain.reply(c, snapshot, t) } catch (_: Throwable) { AiCallBrain.Reply("দুঃখিত, এই মুহূর্তে উত্তর দিতে পারলাম না।", false) }
            main.post {
                if (!ended) { lastOnline = r.online; ui.onMode(r.online); say(r.text) { listen() } }
            }
        }.apply { name = "Ratna-CallBrain"; isDaemon = true; start() }
    }

    // ---------------- নিয়ন্ত্রণ ----------------
    fun setMuted(on: Boolean) {
        muted = on
        if (on) { stopRecognizer(); liveVoice?.setListening(false); main.removeCallbacks(listenTimeout); if (state == State.LISTENING) setState(State.MUTED) }
        else if (state == State.MUTED) listen()
    }

    private val modePoll = object : Runnable {
        override fun run() {
            if (ended) return
            val on = isOnline()
            if (lastOnline != on) {
                lastOnline = on
                ui.onMode(on)
                forceOfflineStt = false
                if (on && sttBlockedOffline) { sttBlockedOffline = false; if (!typedOnly && state == State.TYPED_ONLY) listen() }
                else if (state == State.LISTENING && !liveMic) { stopRecognizer(release = true); listen() } // সঠিক ধরনের রিকগনাইজারে বদলাও
            }
            main.postDelayed(this, 3000)
        }
    }

    @Suppress("DEPRECATION")
    fun end(why: String) {
        if (ended) return
        ended = true
        speakGen++
        main.removeCallbacksAndMessages(null)
        stopRecognizer(release = true)
        try { liveVoice?.close() } catch (_: Throwable) { }
        liveVoice = null
        RegionalTts.stop()
        RegionalTts.callUsage = false
        try { audio.isSpeakerphoneOn = oldSpeaker; audio.mode = oldMode } catch (_: Throwable) { }
        try { if (Build.VERSION.SDK_INT >= 26) focus?.let { audio.abandonAudioFocusRequest(it) } } catch (_: Throwable) { }
        AiCalls.markResult(c, callId, "completed:$why")
        AgentLog.add(c, "aicall", "এআই কল শেষ", why, "OK")
        setState(State.ENDED)
        ui.onEnded(why)
    }
}
