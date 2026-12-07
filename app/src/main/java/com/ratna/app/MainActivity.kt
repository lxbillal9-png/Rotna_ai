package com.ratna.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.inputmethod.InputMethodManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var avatar: AvatarView
    private lateinit var chat: LinearLayout
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var scroll: ScrollView
    private lateinit var btnMic: TextView
    private val ui = Handler(Looper.getMainLooper())
    private var micAnim: ObjectAnimator? = null

    private val actionRegex = Regex("""\[\[ACTION:([A-Z_]+)(?::(.*?))?\]\]""")
    private val rememberRegex = Regex("""\[\[REMEMBER:(.*?)\]\]""")

    private lateinit var btnLive: TextView
    private var recognizer: SpeechRecognizer? = null
    private var liveMode = false
    private var listening = false
    private var thinking = false
    private var errorStreak = 0
    private var afterPerm: (() -> Unit)? = null
    private val listenRunnable = Runnable { if (liveMode) startListening() }

    private val micPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val next = afterPerm
        afterPerm = null
        if (ok) next?.invoke() else setState(AvatarView.State.IDLE, "মাইকের অনুমতি দাও, তাহলে কথা শুনতে পারব")
    }

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startWatch() }

    private fun startWatch() {
        try {
            ContextCompat.startForegroundService(this, Intent(this, RatnaWatchService::class.java))
        } catch (e: Exception) { }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        avatar = findViewById(R.id.avatar)
        chat = findViewById(R.id.chat)
        status = findViewById(R.id.status)
        input = findViewById(R.id.input)
        scroll = findViewById(R.id.scroll)
        btnMic = findViewById(R.id.btnMic)
        val btnSend = findViewById<TextView>(R.id.btnSend)
        val btnSettings = findViewById<TextView>(R.id.btnSettings)
        btnLive = findViewById(R.id.btnLive)
        updateLiveButton()
        btnLive.setOnClickListener { it.bounce(); if (liveMode) stopLive() else startLive() }

        circle(btnMic, "#FF80AB", "#B388FF")
        circle(btnSend, "#8E54E9", "#4776E6")

        Speaker.init(this)
        Speaker.onSpeaking = { sp ->
            if (sp) {
                setState(AvatarView.State.SPEAKING, "রত্না বলছে...")
            } else if (!listening && !thinking) {
                setState(AvatarView.State.IDLE, if (liveMode) "লাইভ চালু" else "প্রস্তুত")
            }
        }
        // কথা শেষ হলে লাইভ মোডে নিজে থেকে আবার শুনবে
        Speaker.onIdle = { if (liveMode) scheduleListen(600L) }
        Speaker.onLevel = { l -> avatar.level = l }
        Speaker.onError = { message ->
            setState(AvatarView.State.IDLE, "কণ্ঠে সমস্যা")
            status.text = message
        }

        avatar.setOnClickListener { Speaker.stop(); if (liveMode) scheduleListen(300L) }
        btnSend.setOnClickListener {
            it.bounce()
            val t = input.text.toString().trim()
            input.setText("")
            send(t)
        }
        btnMic.setOnClickListener { it.bounce(); listen() }
        btnSettings.setOnClickListener { it.bounce(); RatnaScreens.show(this, { showSettings() }, { startLive() }) }

        addBubble("হ্যালো সোনা! আমি তোমার রত্না। বলো, কী করতে পারি?", mine = false)
        if (Prefs.apiKey(this).isBlank()) {
            addBubble("এখন আমি সাধারণ মোডে আছি: অ্যাপ খোলা, সময়, ব্যাটারি আর মিষ্টি কথা পারি। আরও স্মার্ট ও মধুর কণ্ঠে কথা বলতে ⚙ সেটিংয়ে Gemini Key দাও।", mine = false)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else startWatch()

        ui.postDelayed({ RatnaScreens.show(this, { showSettings() }, { startLive() }) }, 650L)
    }

    override fun onStop() {
        // অ্যাপ ব্যাকগ্রাউন্ডে গেলে মাইক চলে না, তাই লাইভ বন্ধ
        if (liveMode) stopLive("লাইভ বন্ধ হয়েছে")
        else { destroyRecognizer(); listening = false }
        super.onStop()
    }

    override fun onDestroy() {
        ui.removeCallbacks(listenRunnable)
        destroyRecognizer()
        Speaker.onIdle = null
        Speaker.onSpeaking = null
        Speaker.onLevel = null
        Speaker.onError = null
        super.onDestroy()
    }

    // ---------- UI সাহায্যকারী ----------
    private fun View.bounce() {
        animate().scaleX(0.88f).scaleY(0.88f).setDuration(80).withEndAction {
            animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }.start()
    }

    private fun circle(v: TextView, c1: String, c2: String) {
        v.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
        ).apply { shape = GradientDrawable.OVAL }
    }

    private fun setState(s: AvatarView.State, label: String) {
        avatar.state = s
        status.text = label
        if (s == AvatarView.State.LISTENING) {
            if (micAnim == null) {
                micAnim = ObjectAnimator.ofPropertyValuesHolder(
                    btnMic,
                    PropertyValuesHolder.ofFloat("scaleX", 1f, 1.2f),
                    PropertyValuesHolder.ofFloat("scaleY", 1f, 1.2f)
                ).apply {
                    duration = 500
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    start()
                }
            }
        } else {
            micAnim?.cancel()
            micAnim = null
            btnMic.scaleX = 1f
            btnMic.scaleY = 1f
        }
    }

    private fun addBubble(text: String, mine: Boolean, error: Boolean = false) {
        val r = dp(20).toFloat()
        val small = dp(4).toFloat()
        val bg = if (mine) {
            GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#8E54E9"), Color.parseColor("#4776E6"))
            ).apply { cornerRadii = floatArrayOf(r, r, r, r, small, small, r, r) }
        } else {
            GradientDrawable().apply {
                setColor(Color.parseColor(if (error) "#55FF5252" else "#33FFFFFF"))
                cornerRadii = floatArrayOf(r, r, r, r, r, r, small, small)
            }
        }
        val tv = TextView(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
            background = bg
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
            bottomMargin = dp(2)
            gravity = if (mine) Gravity.END else Gravity.START
        }
        chat.addView(tv, lp)
        tv.alpha = 0f
        tv.translationY = dp(18).toFloat()
        tv.animate().alpha(1f).translationY(0f).setDuration(280).start()
        scroll.post { scroll.smoothScrollTo(0, chat.bottom) }
    }

    // ---------- AI ----------
    private fun send(text: String, hidden: Boolean = false) {
        if (text.isBlank()) return
        if (!hidden) addBubble(text, mine = true)
        if (Prefs.apiKey(this).isBlank()) {
            handleReply(OfflineBrain.reply(this, text))
            return
        }
        thinking = true
        setState(AvatarView.State.THINKING, "রত্না ভাবছে...")
        Thread {
            val reply = try { AiClient.ask(this, text) } catch (e: Exception) { "ERR:" + (e.message ?: "unknown") }
            runOnUiThread { handleReply(reply) }
        }.start()
    }

    private fun handleReply(reply: String) {
        thinking = false
        if (reply.startsWith("ERR:")) {
            val err = reply.removePrefix("ERR:")
            val hint = when {
                err.contains("API 400") || err.contains("API 403") -> "API Key ঠিক নেই। সেটিং থেকে সঠিক Gemini Key বসান।\n"
                err.contains("API 429") -> "ফ্রি লিমিট শেষ। কিছুক্ষণ পর আবার বলুন।\n"
                err.contains("API 503") || err.contains("API 500") || err.contains("API 504") -> "গুগলের সার্ভারে এখন চাপ বেশি। একটু পরে আবার বলো সোনা।\n"
                err.contains("Unable to resolve") || err.contains("timeout", true) -> "ইন্টারনেট সংযোগ দেখুন।\n"
                else -> ""
            }
            addBubble(hint + err.take(300), mine = false, error = true)
            if (liveMode) stopLive("সমস্যা হয়েছে, লাইভ বন্ধ") else setState(AvatarView.State.IDLE, "সমস্যা হয়েছে")
            return
        }
        rememberRegex.findAll(reply).forEach { Prefs.addInfo(this, it.groupValues[1]) }
        val actions = actionRegex.findAll(reply).map { it.groupValues[1] to it.groupValues[2] }.toList()
        val clean = reply.replace(actionRegex, "").replace(rememberRegex, "").trim()
        if (clean.isNotBlank()) {
            addBubble(clean, mine = false)
            Speaker.speak(this, clean) // কথা শুরু হলে চরিত্র নিজে SPEAKING হবে
        } else {
            setState(AvatarView.State.IDLE, "প্রস্তুত")
            if (liveMode) scheduleListen(800L)
        }
        actions.forEachIndexed { i, a -> ui.postDelayed({ runAction(a.first, a.second) }, 1800L * (i + 1)) }
    }

    // ---------- ফোন কন্ট্রোল ----------
    private fun runAction(name: String, arg: String) {
        val s = RatnaService.instance
        fun needService(block: (RatnaService) -> Unit) {
            if (s == null) status.text = "সেটিং থেকে রত্নার অ্যাক্সেসিবিলিটি চালু করুন"
            else block(s)
        }
        when (name) {
            "OPEN_APP" -> openApp(arg)
            "OPEN_URL" -> try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(arg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { status.text = "লিংক খোলা যায়নি" }
            "BACK" -> needService { it.back() }
            "HOME" -> needService { it.home() }
            "RECENTS" -> needService { it.recents() }
            "CLICK" -> needService { if (!it.clickText(arg)) status.text = "'$arg' খুঁজে পাইনি" }
            "TYPE" -> needService { if (!it.typeText(arg)) status.text = "টাইপ করার জায়গা পাইনি" }
            "SCROLL_DOWN" -> needService { it.scroll(true) }
            "SCROLL_UP" -> needService { it.scroll(false) }
            "READ_SCREEN" -> needService {
                send("[স্ক্রিনে যা দেখা যাচ্ছে]: " + it.readScreen(), hidden = true)
            }
        }
    }

    private fun openApp(name: String) {
        val pm = packageManager
        val q = name.lowercase().trim()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) }
        val intent = match?.let { pm.getLaunchIntentForPackage(it.activityInfo.packageName) }
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } else {
            status.text = "'$name' অ্যাপ পাইনি"
        }
    }

    // ---------- কণ্ঠ ইনপুট (অ্যাপের ভেতরেই, গুগল কিবোর্ডের ভয়েস পপআপ ছাড়া) ----------
    private fun hideKeyboard() {
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(input.windowToken, 0)
            input.clearFocus()
        } catch (_: Exception) { }
    }

    private fun withMic(then: () -> Unit) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            then()
        } else {
            afterPerm = then
            micPerm.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun destroyRecognizer() {
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) { }
        recognizer = null
    }

    private fun scheduleListen(ms: Long) {
        ui.removeCallbacks(listenRunnable)
        ui.postDelayed(listenRunnable, ms)
    }

    /** একবার বলার জন্য মাইক বোতাম */
    private fun listen() {
        withMic {
            Speaker.stop()
            startListening()
        }
    }

    private fun startLive() {
        withMic {
            liveMode = true
            errorStreak = 0
            updateLiveButton()
            Speaker.stop()
            addBubble("লাইভ চালু। এখন সরাসরি কথা বলো, আমি শুনছি।", mine = false)
            startListening()
        }
    }

    private fun stopLive(note: String? = null) {
        liveMode = false
        listening = false
        ui.removeCallbacks(listenRunnable)
        destroyRecognizer()
        Speaker.stop()
        updateLiveButton()
        setState(AvatarView.State.IDLE, note ?: "লাইভ বন্ধ")
    }

    private fun updateLiveButton() {
        val on = liveMode
        btnLive.text = if (on) "■ বন্ধ" else "🎧 লাইভ"
        btnLive.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            if (on) intArrayOf(Color.parseColor("#FF5252"), Color.parseColor("#FF8A65"))
            else intArrayOf(Color.parseColor("#00C9A7"), Color.parseColor("#4776E6"))
        ).apply { cornerRadius = dp(18).toFloat() }
    }

    private fun startListening() {
        ui.removeCallbacks(listenRunnable)
        if (isFinishing || isDestroyed) return
        if (thinking || Speaker.isBusy()) {
            if (liveMode) scheduleListen(700L)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            liveMode = false
            updateLiveButton()
            setState(AvatarView.State.IDLE, "এই ফোনে ভয়েস শোনার সেবা নেই। Google অ্যাপ আপডেট করো")
            return
        }
        hideKeyboard()
        destroyRecognizer()
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) status.text = "শুনছি: " + t.takeLast(40)
            }

            override fun onResults(results: Bundle?) {
                listening = false
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (text.isNullOrBlank()) {
                    if (liveMode) scheduleListen(400L)
                    else setState(AvatarView.State.IDLE, "শুনতে পারিনি, আবার বলো")
                } else {
                    errorStreak = 0
                    send(text)
                }
            }

            override fun onError(error: Int) {
                listening = false
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        if (liveMode) scheduleListen(300L)
                        else setState(AvatarView.State.IDLE, "কিছু শুনতে পাইনি, আবার চেষ্টা করো")
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        stopLive("মাইকের অনুমতি দাও")
                    }
                    else -> {
                        errorStreak++
                        destroyRecognizer()
                        if (liveMode && errorStreak < 4) {
                            scheduleListen(1000L)
                        } else {
                            val msg = when (error) {
                                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ইন্টারনেট সংযোগ দেখো"
                                else -> "শুনতে সমস্যা হচ্ছে (কোড $error)"
                            }
                            if (liveMode) stopLive("$msg। লাইভ বন্ধ") else setState(AvatarView.State.IDLE, msg)
                        }
                    }
                }
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        listening = true
        setState(AvatarView.State.LISTENING, if (liveMode) "লাইভ • শুনছি..." else "শুনছি...")
        try {
            r.startListening(i)
        } catch (e: Exception) {
            listening = false
            if (liveMode) stopLive("ভয়েস চালু করা যায়নি") else setState(AvatarView.State.IDLE, "ভয়েস চালু করা যায়নি")
        }
    }

    // ---------- সেটিং ----------
    private fun showSettings() {
        SettingsScreen.show(this) { AiClient.clear(); chat.removeAllViews() }
    }
}
