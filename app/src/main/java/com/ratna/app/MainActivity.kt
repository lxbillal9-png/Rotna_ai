package com.ratna.app

import android.Manifest
import android.app.Dialog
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
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.RecognitionListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.Switch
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
    private var wakeRecognizer: SpeechRecognizer? = null
    private var inputRecognizer: SpeechRecognizer? = null
    private var wakeActive = false
    private val wakePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { if (wakeEnabled()) startWakeListening() else listen() }
        else status.text = "Hi Ratna চালাতে মাইক্রোফোন অনুমতি দরকার"
    }

    private val actionRegex = Regex("""\[\[ACTION:([A-Z_]+)(?::(.*?))?\]\]""")
    private val rememberRegex = Regex("""\[\[REMEMBER:(.*?)\]\]""")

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

        circle(btnMic, "#FF80AB", "#B388FF")
        circle(btnSend, "#8E54E9", "#4776E6")

        Speaker.init(this)
        Speaker.onSpeaking = { sp ->
            if (sp) setState(AvatarView.State.SPEAKING, "রত্না বলছে...")
            else setState(AvatarView.State.IDLE, "প্রস্তুত")
        }
        Speaker.onLevel = { l -> avatar.level = l }
        Speaker.onError = { message ->
            setState(AvatarView.State.IDLE, "কণ্ঠে সমস্যা")
            status.text = message
        }

        avatar.setOnClickListener { Speaker.stop() }
        btnSend.setOnClickListener {
            it.bounce()
            val t = input.text.toString().trim()
            input.setText("")
            send(t)
        }
        btnMic.setOnClickListener { it.bounce(); listen() }
        btnSettings.setOnClickListener { it.bounce(); RatnaScreens.show(this, { showSettings() }, { listen() }) }

        addBubble("হ্যালো সোনা! আমি তোমার রত্না। বলো, কী করতে পারি?", mine = false)
        if (Prefs.apiKey(this).isBlank()) {
            addBubble("এখন আমি সাধারণ মোডে আছি: অ্যাপ খোলা, সময়, ব্যাটারি আর মিষ্টি কথা পারি। আরও স্মার্ট ও মধুর কণ্ঠে কথা বলতে ⚙ সেটিংয়ে Gemini Key দাও।", mine = false)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else startWatch()

        ui.postDelayed({ RatnaScreens.show(this, { showSettings() }, { listen() }) }, 650L)
    }

    override fun onResume() {
        super.onResume()
        if (wakeEnabled()) startWakeListening()
    }

    override fun onPause() {
        stopWakeListening()
        stopInputListening()
        super.onPause()
    }

    override fun onDestroy() {
        stopWakeListening()
        stopInputListening()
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
        setState(AvatarView.State.THINKING, "রত্না ভাবছে...")
        Thread {
            val reply = try { AiClient.ask(this, text) } catch (e: Exception) { "ERR:" + (e.message ?: "unknown") }
            runOnUiThread { handleReply(reply) }
        }.start()
    }

    private fun handleReply(reply: String) {
        if (reply.startsWith("ERR:")) {
            val err = reply.removePrefix("ERR:")
            val hint = when {
                err.contains("API 400") || err.contains("API 403") -> "API Key ঠিক নেই। সেটিং থেকে সঠিক Gemini Key বসান।\n"
                err.contains("API 429") -> "ফ্রি লিমিট শেষ। কিছুক্ষণ পর আবার বলুন।\n"
                err.contains("Unable to resolve") || err.contains("timeout", true) -> "ইন্টারনেট সংযোগ দেখুন।\n"
                else -> ""
            }
            addBubble(hint + err.take(300), mine = false, error = true)
            setState(AvatarView.State.IDLE, "সমস্যা হয়েছে")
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

    // ---------- Hi Ratna voice activation ----------
    private fun wakeEnabled(): Boolean =
        getSharedPreferences("ratna_wake", MODE_PRIVATE).getBoolean("enabled", false)

    private fun setWakeEnabled(enabled: Boolean) {
        getSharedPreferences("ratna_wake", MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled).apply()
        if (enabled) startWakeListening() else stopWakeListening()
    }

    private fun stopWakeListening() {
        wakeActive = false
        try { wakeRecognizer?.cancel() } catch (_: Exception) { }
        try { wakeRecognizer?.destroy() } catch (_: Exception) { }
        wakeRecognizer = null
    }

    private fun stopInputListening() {
        try { inputRecognizer?.cancel() } catch (_: Exception) { }
        try { inputRecognizer?.destroy() } catch (_: Exception) { }
        inputRecognizer = null
    }

    private fun startWakeListening() {
        if (!wakeEnabled() || isFinishing || isDestroyed || wakeActive) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            wakePermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            status.text = "এই ফোনে On-device Voice Recognition নেই"
            return
        }

        try {
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            wakeRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    status.text = "বলুন, Hi Ratna"
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    stopWakeListening()
                    if (wakeEnabled()) ui.postDelayed({ startWakeListening() }, 1200L)
                }

                override fun onResults(results: Bundle?) {
                    val heard = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.joinToString(" ")?.lowercase().orEmpty()

                    val words = listOf(
                        "hi ratna", "hey ratna",
                        "হাই রত্না", "হাই রতনা", "হে রত্না"
                    )

                    if (words.any { heard.contains(it) }) {
                        stopWakeListening()
                        status.text = "জি, বলুন..."
                        listen()
                    } else {
                        stopWakeListening()
                        if (wakeEnabled()) ui.postDelayed({ startWakeListening() }, 500L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            wakeActive = true
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)

            recognizer.startListening(intent)
        } catch (_: Exception) {
            stopWakeListening()
            status.text = "Voice Activation চালু করা যায়নি"
        }
    }

    // ---------- কণ্ঠ ইনপুট ----------
    private fun listen() {
        Speaker.stop()
        stopWakeListening()
        stopInputListening()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            wakePermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            setState(AvatarView.State.IDLE, "এই ফোনে On-device Voice Recognition নেই")
            return
        }

        try {
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            inputRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    setState(AvatarView.State.LISTENING, "শুনছি...")
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    stopInputListening()
                    setState(AvatarView.State.IDLE, "কথা বুঝতে পারিনি, আবার বলো")
                }

                override fun onResults(results: Bundle?) {
                    val heard = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()

                    stopInputListening()

                    if (heard.isNullOrBlank()) {
                        setState(AvatarView.State.IDLE, "শুনতে পারিনি, আবার বলো")
                    } else {
                        send(heard)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

            recognizer.startListening(intent)

        } catch (_: Exception) {
            stopInputListening()
            setState(AvatarView.State.IDLE, "On-device মাইক্রোফোন চালু করা যায়নি")
        }
    }

    // ---------- কণ্ঠ নির্বাচন ----------
    private fun chooseVoice() {
        val dev = Speaker.voices()
        val labels = ArrayList<String>()
        GeminiVoice.VOICES.forEach { labels.add("✨ মধুর কণ্ঠ: $it") }
        dev.forEachIndexed { i, v -> labels.add("📱 ফোনের কণ্ঠ ${i + 1} (${v.name})") }
        AlertDialog.Builder(this)
            .setTitle("কণ্ঠ বেছে নাও (চাপলে শোনাবে)")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which < GeminiVoice.VOICES.size) {
                    Prefs.setSweet(this, true)
                    Prefs.setGVoice(this, GeminiVoice.VOICES[which])
                } else {
                    Prefs.setSweet(this, false)
                    Speaker.setVoice(this, dev[which - GeminiVoice.VOICES.size].name)
                }
                Speaker.stop()
                Speaker.speak(this, "হ্যালো, আমি রত্না। তোমার সাথে কথা বলতে আমার খুব ভালো লাগে।")
            }
            .setNeutralButton("ফোনের TTS সেটিং") { _, _ ->
                try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch (e: Exception) { }
            }
            .setNegativeButton("বন্ধ", null)
            .show()
    }

    // ---------- Purple Neon Settings ----------
    private fun showSettings() {
        val purple = Color.parseColor("#A84DFF")
        val dark = Color.parseColor("#120820")
        val cardColor = Color.parseColor("#241238")
        val white = Color.WHITE
        val muted = Color.parseColor("#C8B5D8")

        val dialog = Dialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(dark)
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun heading(title: String) {
            content.addView(TextView(this).apply {
                text = title
                textSize = 14f
                setTextColor(purple)
                setPadding(dp(4), dp(18), 0, dp(8))
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
        }

        fun row(title: String, subtitle: String, icon: String, action: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(13), dp(16), dp(13))
                background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#663399"))
                }
                isClickable = true
                isFocusable = true
                setOnClickListener { action() }
            }

            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            top.addView(TextView(this).apply {
                text = icon
                textSize = 23f
                setTextColor(white)
            })

            val labels = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, dp(8), 0)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }

            labels.addView(TextView(this).apply {
                text = title
                textSize = 15f
                setTextColor(white)
                setTypeface(null, android.graphics.Typeface.BOLD)
            })

            labels.addView(TextView(this).apply {
                text = subtitle
                textSize = 12f
                setTextColor(muted)
                setPadding(0, dp(3), 0, 0)
            })

            top.addView(labels)
            top.addView(TextView(this).apply {
                text = "›"
                textSize = 28f
                setTextColor(purple)
            })

            item.addView(top)
            content.addView(item, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(9)
            })
        }

        fun switchRow(title: String, subtitle: String, initial: Boolean, save: (Boolean) -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(12), dp(12), dp(12))
                background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#663399"))
                }
            }

            val labels = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }

            labels.addView(TextView(this).apply {
                text = title
                textSize = 14f
                setTextColor(white)
            })

            labels.addView(TextView(this).apply {
                text = subtitle
                textSize = 11f
                setTextColor(muted)
            })

            item.addView(labels)

            item.addView(Switch(this).apply {
                isChecked = initial
                setOnCheckedChangeListener { _, checked -> save(checked) }
            })

            content.addView(item, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(9)
            })
        }

        content.addView(TextView(this).apply {
            text = "রত্না সেটিংস"
            textSize = 27f
            setTextColor(white)
            setTypeface(null, android.graphics.Typeface.BOLD)
        })

        content.addView(TextView(this).apply {
            text = "তোমার Ratna AI নিজের মতো সাজিয়ে নাও"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(5), 0, dp(12))
        })

        heading("AI PERSONALIZATION")

        row("Gemini API Key", "API Key যোগ বা পরিবর্তন করো", "🔑") {
            val input = EditText(this).apply {
                hint = "Gemini API Key"
                setSingleLine()
                setText(Prefs.apiKey(this@MainActivity))
            }
            AlertDialog.Builder(this)
                .setTitle("Gemini API Key")
                .setView(input)
                .setPositiveButton("সেভ") { _, _ ->
                    Prefs.setApiKey(this, input.text.toString())
                }
                .setNegativeButton("বন্ধ", null)
                .show()
        }

        row("ব্যক্তিগত তথ্য", "রত্নাকে তোমার সম্পর্কে জানাও", "👤") {
            val input = EditText(this).apply {
                hint = "নাম, পছন্দ, অপছন্দ..."
                minLines = 4
                setText(Prefs.info(this@MainActivity))
            }
            AlertDialog.Builder(this)
                .setTitle("ব্যক্তিগত তথ্য")
                .setView(input)
                .setPositiveButton("সেভ") { _, _ ->
                    Prefs.setInfo(this, input.text.toString())
                }
                .setNegativeButton("বন্ধ", null)
                .show()
        }

        heading("VOICE & NOTIFICATIONS")

        row("Voice Settings", "রত্নার কণ্ঠ বেছে নাও", "🎙️") {
            chooseVoice()
        }

        row("Notification Access", "নোটিফিকেশন পড়ার অনুমতি", "🔔") {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

        row("Phone Control", "Accessibility চালু করো", "📱") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        heading("VOICE ACTIVATION")

        switchRow(
            "Hi Ratna Voice Activation",
            "অ্যাপ খোলা থাকলে Hi Ratna বললে রত্না জেগে উঠবে",
            wakeEnabled()
        ) { setWakeEnabled(it) }

        heading("SMART ALERTS")

        switchRow(
            "নোটিফিকেশন কণ্ঠে পড়ে শোনাও",
            "নতুন নোটিফিকেশন এলে রত্না পড়ে শোনাবে",
            Prefs.readNotif(this)
        ) { Prefs.setReadNotif(this, it) }

        switchRow(
            "Charging Alert",
            "চার্জ দিলে ও খুললে রত্না জানাবে",
            Prefs.chargeTalk(this)
        ) { Prefs.setChargeTalk(this, it) }

        heading("APP")

        row("কথোপকথন মুছুন", "চ্যাটের পুরোনো কথোপকথন পরিষ্কার করো", "🗑️") {
            AlertDialog.Builder(this)
                .setTitle("কথোপকথন মুছবে?")
                .setMessage("পুরোনো কথোপকথন পরিষ্কার করা হবে।")
                .setPositiveButton("মুছুন") { _, _ ->
                    AiClient.clear()
                    chat.removeAllViews()
                }
                .setNegativeButton("বাতিল", null)
                .show()
        }

        row("App Information", "Created by Billal", "💜") {
            AlertDialog.Builder(this)
                .setTitle("Ratna AI")
                .setMessage("অ্যাপটি তৈরি করেছেন বিলাল")
                .setPositiveButton("ঠিক আছে", null)
                .show()
        }

        val close = Button(this).apply {
            text = "বন্ধ করুন"
            setTextColor(white)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#7027B8"))
                cornerRadius = dp(18).toFloat()
            }
            setOnClickListener { dialog.dismiss() }
        }

        content.addView(close, LinearLayout.LayoutParams(-1, dp(50)).apply {
            topMargin = dp(14)
        })

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }
}
