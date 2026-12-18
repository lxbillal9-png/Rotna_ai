package com.ratna.app

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * রত্নার নিজের নির্বাচিত কণ্ঠে Islamic পাঠ (কুরআন আরবি/বাংলা অর্থ, হাদিস)।
 *
 * বিদ্যমান Voice pipeline-ই ব্যবহার হয়, নতুন Voice Engine নয়:
 *  - Live Voice চালু থাকলে: সেই সেশনের নির্বাচিত Gemini prebuilt voice-এ
 *    (Prefs.liveVoice) প্রতি আয়াত আলাদা segment হিসেবে হুবহু পড়ার নির্দেশ যায়।
 *  - Live না থাকলে/অফলাইনে: বিদ্যমান RegionalTts, নির্বাচিত ছেলে/মেয়ে পছন্দ
 *    অনুযায়ী বাংলা কণ্ঠে; আরবি পাঠ আরবি locale/কণ্ঠে (না থাকলে স্পষ্ট error,
 *    বাংলায় চুপচাপ চলে যাওয়া হয় না)।
 *
 * Library-র ক্বারি Audio Player (IslamicAudio) আলাদা কাজ: পাঠ শুরু হলে
 * তিলাওয়াত থামে, তিলাওয়াত শুরু হলে পাঠ থামে — দুটো একসঙ্গে বাজে না।
 * বড় সূরা আয়াত ধরে ধরে পড়া হয়; পুরো পাঠ একসঙ্গে পাঠানো হয় না।
 */
object IslamicVoiceReader {

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile private var queue: IslamicCore.VoiceQueue? = null
    @Volatile private var lastQueue: IslamicCore.VoiceQueue? = null
    @Volatile private var title: String = ""
    @Volatile private var appCtx: Context? = null
    /** প্রতিটি নতুন পাঠ/নিয়ন্ত্রণে বাড়ে; পুরোনো callback এই টোকেনে বাতিল হয় */
    @Volatile private var generation = 0
    /** এখন একটি segment সত্যিই বাজছে কিনা (mic echo gate-এর জন্য) */
    @Volatile private var speakingNow = false
    @Volatile private var usingLive = false

    fun isActive(): Boolean = queue?.isActive() == true
    fun isSpeakingNow(): Boolean = speakingNow && isActive()
    fun currentText(): String = queue?.current()?.text ?: ""
    fun currentRef(): String = queue?.current()?.ref ?: ""
    fun isPaused(): Boolean = queue?.state() == IslamicCore.VoiceQueue.State.PAUSED
    fun title(): String = title
    /** শেষ পাঠ (repeat-এর জন্য) আছে কিনা */
    fun hasLast(): Boolean = lastQueue != null && lastQueue!!.size() > 0

    /**
     * নতুন পাঠ শুরু। Live চালু থাকলে নির্বাচিত Live কণ্ঠ, নইলে ফোন-TTS।
     * ফেরত: কোন মাধ্যমে পড়া হচ্ছে তার বাংলা বিবরণ (সৎ বার্তার জন্য)।
     */
    fun start(c: Context, segments: List<IslamicCore.VoiceSegment>, readingTitle: String): String {
        val app = c.applicationContext
        stopInternal(notify = false)
        // ক্বারি তিলাওয়াত চললে থামাও — conversational পাঠের সঙ্গে সংঘর্ষ নয়
        try { IslamicAudio.stop(app) } catch (_: Throwable) { }
        val q = IslamicCore.VoiceQueue(segments)
        synchronized(lock) {
            queue = q
            lastQueue = q
            title = readingTitle
            appCtx = app
            generation++
        }
        q.start()
        val live = RatnaLiveService.isLiveReady()
        usingLive = live
        speakCurrent(generation)
        return if (live) "রত্নার নির্বাচিত Live কণ্ঠে (${Prefs.liveVoice(app)}) পড়ছি"
        else "Live Voice চালু নেই, তাই নির্বাচিত ছেলে/মেয়ে পছন্দ অনুযায়ী ফোনের কণ্ঠে পড়ছি " +
            "(Live চালু করলে রত্নার নিজের কণ্ঠে শুনবেন)"
    }

    private fun speakCurrent(gen: Int) {
        val q = queue ?: return
        val seg = q.current()
        if (seg == null) { finishAll(); return }
        if (q.state() != IslamicCore.VoiceQueue.State.PLAYING) return
        val app = appCtx ?: return
        speakingNow = true
        RatnaState.setPhase(RatnaState.Phase.SPEAKING, "রত্না পড়ছে: $title ${seg.ref}".trim())
        val live = RatnaLiveService.instance
        if (live != null && live.isReadyForReading()) {
            usingLive = true
            waitIdleThenSpeak(gen, seg, 0)
        } else {
            usingLive = false
            speakTts(gen, seg)
        }
    }

    /** Live মডেল অন্য কথা বললে শেষ হওয়া পর্যন্ত অপেক্ষা, তারপর segment পাঠানো */
    private fun waitIdleThenSpeak(gen: Int, seg: IslamicCore.VoiceSegment, waitedMs: Long) {
        if (gen != generation) return
        val live = RatnaLiveService.instance
        if (live == null || !live.isReadyForReading()) {
            // Live ছিঁড়ে গেছে — অফলাইন পথে একই segment ফোন-TTS-এ
            usingLive = false
            RatnaState.system("Live Voice নেই — ফোনের কণ্ঠে পাঠ চালিয়ে যাচ্ছি।")
            speakTts(gen, seg)
            return
        }
        if (!live.isIdleForReading()) {
            if (waitedMs > 30_000) {
                usingLive = false
                RatnaState.system("Live কণ্ঠ ব্যস্ত থাকায় ফোনের কণ্ঠে পাঠ চালিয়ে যাচ্ছি।")
                speakTts(gen, seg)
                return
            }
            main.postDelayed({ waitIdleThenSpeak(gen, seg, waitedMs + 400) }, 400)
            return
        }
        val sent = live.speakVerbatim(
            IslamicCore.liveReadPrompt(seg),
            onDone = { main.post { onSegmentDone(gen) } },
            onError = { msg -> main.post { onSegmentError(gen, seg, msg) } }
        )
        if (!sent) {
            usingLive = false
            speakTts(gen, seg)
        }
    }

    private fun speakTts(gen: Int, seg: IslamicCore.VoiceSegment) {
        val app = appCtx ?: return
        RegionalTts.speakLang(app, seg.text, seg.lang,
            onError = { msg ->
                main.post {
                    if (gen != generation) return@post
                    speakingNow = false
                    // মিথ্যা সফল বার্তা নয়: কেন পড়া গেল না স্পষ্ট জানিয়ে পাঠ থামে
                    RatnaState.system("পাঠ পড়া গেল না: $msg")
                    queue?.stop()
                    idlePhase()
                }
            },
            onDone = { main.post { onSegmentDone(gen) } })
    }

    private fun onSegmentDone(gen: Int) {
        if (gen != generation) return
        val q = queue ?: return
        if (q.state() != IslamicCore.VoiceQueue.State.PLAYING) { speakingNow = false; return }
        speakingNow = false
        if (!q.advance()) { finishAll(); return }
        // segment-এর ফাঁকে ছোট বিরতি: এই ফাঁকে mic gate খোলে, "থামো" বলা যায়
        val gap = if (usingLive) 700L else 250L
        main.postDelayed({ if (gen == generation) speakCurrent(gen) }, gap)
    }

    private fun onSegmentError(gen: Int, seg: IslamicCore.VoiceSegment, msg: String) {
        if (gen != generation) return
        speakingNow = false
        if (msg.contains("বাধা")) {
            // ব্যবহারকারী মাঝখানে কথা বলেছেন — পাঠ pause থাকে, TTS দিয়ে জোর করে চালানো নয়
            queue?.pause()
            RatnaState.system("পাঠ থামিয়ে রেখেছি। আবার শুনতে বলুন 'পড়া চালাও'।")
            idlePhase()
            return
        }
        // Live অডিও আসেনি/সংযোগ ছিঁড়েছে: একই segment অফলাইন TTS-এ চেষ্টা
        usingLive = false
        RatnaState.system("$msg — ফোনের কণ্ঠে পাঠ চালিয়ে যাচ্ছি।")
        if (queue?.state() == IslamicCore.VoiceQueue.State.PLAYING) speakTts(gen, seg)
    }

    private fun finishAll() {
        speakingNow = false
        RatnaState.system("পাঠ শেষ: $title")
        idlePhase()
    }

    private fun idlePhase() {
        if (RatnaLiveService.instance != null)
            RatnaState.setPhase(RatnaState.Phase.LISTENING, "শুনছি...")
        else
            RatnaState.setPhase(RatnaState.Phase.OFF, "রত্না বন্ধ")
    }

    // ---------------- নিয়ন্ত্রণ (কথা/টেক্সট দুই পথেই) ----------------

    /** পাঠ সম্পূর্ণ বন্ধ; সক্রিয় পাঠ ছিল কিনা ফেরত দেয় */
    fun stop(): Boolean {
        val was = isActive()
        stopInternal(notify = false)
        return was
    }

    private fun stopInternal(notify: Boolean) {
        synchronized(lock) { generation++ }
        speakingNow = false
        queue?.stop()
        try { RatnaLiveService.instance?.cancelVerbatim() } catch (_: Throwable) { }
        RegionalTts.stop()
        if (notify) idlePhase()
    }

    fun pause(): Boolean {
        val q = queue ?: return false
        if (q.state() != IslamicCore.VoiceQueue.State.PLAYING) return false
        synchronized(lock) { generation++ }
        speakingNow = false
        q.pause()
        try { RatnaLiveService.instance?.cancelVerbatim() } catch (_: Throwable) { }
        RegionalTts.stop()
        idlePhase()
        return true
    }

    /** pause থেকে আবার: বর্তমান আয়াতের segment শুরু থেকে পড়া হয় */
    fun resume(): Boolean {
        val q = queue ?: return false
        if (q.state() != IslamicCore.VoiceQueue.State.PAUSED) return false
        q.resume()
        synchronized(lock) { generation++ }
        speakCurrent(generation)
        return true
    }

    fun nextAyah(): Boolean {
        val q = queue ?: return false
        if (!q.isActive() && q.state() != IslamicCore.VoiceQueue.State.FINISHED) return false
        synchronized(lock) { generation++ }
        speakingNow = false
        try { RatnaLiveService.instance?.cancelVerbatim() } catch (_: Throwable) { }
        RegionalTts.stop()
        if (!q.nextAyah()) { finishAll(); return true }
        speakCurrent(generation)
        return true
    }

    fun prevAyah(): Boolean {
        val q = queue ?: return false
        if (!q.isActive()) return false
        synchronized(lock) { generation++ }
        speakingNow = false
        try { RatnaLiveService.instance?.cancelVerbatim() } catch (_: Throwable) { }
        RegionalTts.stop()
        if (!q.prevAyah()) {
            RatnaState.system("আগের আয়াত নেই, প্রথম আয়াতেই আছি।")
            q.repeatAyah()
        }
        speakCurrent(generation)
        return true
    }

    /**
     * "আবার পড়ো": পাঠ চললে বর্তমান আয়াত আবার; থামানো/শেষ হলে পুরো পাঠ শুরু থেকে।
     * ফেরত false = আগের কোনো পাঠই নেই।
     */
    fun repeat(c: Context): Boolean {
        val q = queue
        if (q != null && q.isActive()) {
            synchronized(lock) { generation++ }
            speakingNow = false
            try { RatnaLiveService.instance?.cancelVerbatim() } catch (_: Throwable) { }
            RegionalTts.stop()
            q.repeatAyah()
            speakCurrent(generation)
            return true
        }
        val last = lastQueue ?: return false
        if (last.size() == 0) return false
        appCtx = c.applicationContext
        synchronized(lock) { queue = last; generation++ }
        try { IslamicAudio.stop(c.applicationContext) } catch (_: Throwable) { }
        last.restart()
        speakCurrent(generation)
        return true
    }
}
