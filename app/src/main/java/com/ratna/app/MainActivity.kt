package com.ratna.app

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var hudView: JarvisHudView
    private lateinit var statusText: TextView
    private lateinit var chatBox: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var inputBox: EditText
    private lateinit var btnLiveToggle: TextView

    private var speechRecognizer: SpeechRecognizer? = null
    private var fastTts: TextToSpeech? = null
    private var liveLoopActive = false
    private val ui = Handler(Looper.getMainLooper())

    private val actionRegex = Regex("""\[\[ACTION:([A-Z_]+)(?::(.*?))?\]\]""")

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { startBackgroundWatch() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun cardBg(fill: String, stroke: String, radius: Int = 16) = GradientDrawable().apply {
        setColor(Color.parseColor(fill))
        setStroke(dp(1), Color.parseColor(stroke))
        cornerRadius = dp(radius).toFloat()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#040914"), Color.parseColor("#09162B"), Color.parseColor("#030710"))
            )
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleCol.addView(TextView(this).apply {
            text = "RATNA // J.A.R.V.I.S CORE"
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#00E5FF"))
        })
        statusText = TextView(this).apply {
            text = "● SYSTEM ONLINE • FAST MODE READY"
            textSize = 11f
            setTextColor(Color.parseColor("#00FFA3"))
        }
        titleCol.addView(statusText)
        topBar.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))

        btnLiveToggle = TextView(this).apply {
            text = "LIVE: OFF"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = cardBg("#0D213A", "#00E5FF", 20)
            setOnClickListener { toggleLiveMode() }
        }
        topBar.addView(btnLiveToggle)

        val btnSettings = TextView(this).apply {
            text = "⚙"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#00E5FF"))
            background = cardBg("#0D213A", "#00E5FF", 20)
            setOnClickListener { openJarvisSettings() }
        }
        topBar.addView(btnSettings, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            marginStart = dp(8)
        })
        root.addView(topBar)

        hudView = JarvisHudView(this).apply {
            setOnClickListener {
                Speaker.stop()
                fastTts?.stop()
                startListeningOnce()
            }
        }
        root.addView(hudView, LinearLayout.LayoutParams(-1, dp(165)).apply {
            topMargin = dp(6)
            bottomMargin = dp(6)
        })

        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("নিচে স্ক্রল করো", "ইউটিউব ওপেন করো", "সময় কত", "ব্যাটারি কত").forEach { cmd ->
            val chip = TextView(this).apply {
                text = cmd
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#B8F2FF"))
                setPadding(dp(6), dp(7), dp(6), dp(7))
                background = cardBg("#0B1C33", "#1E4B7A", 14)
                setOnClickListener { handleUserInput(cmd) }
            }
            chipRow.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            })
        }
        root.addView(chipRow)

        chatScroll = ScrollView(this).apply { isFillViewport = true }
        chatBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(10), dp(4), dp(10))
        }
        chatScroll.addView(chatBox)
        root.addView(chatScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg("#0A172B", "#00E5FF", 24)
            setPadding(dp(10), dp(4), dp(6), dp(4))
        }
        inputBox = EditText(this).apply {
            hint = "কমান্ড বলুন বা লিখুন..."
            setHintTextColor(Color.parseColor("#6E8FB5"))
            setTextColor(Color.WHITE)
            textSize = 14f
            background = null
            isSingleLine = true
        }
        inputRow.addView(inputBox, LinearLayout.LayoutParams(0, -2, 1f))

        val btnMic = TextView(this).apply {
            text = "🎙"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = cardBg("#0F2D4A", "#00FFA3", 20)
            setOnClickListener { startListeningOnce() }
        }
        inputRow.addView(btnMic, LinearLayout.LayoutParams(dp(40), dp(40)))

        val btnSend = TextView(this).apply {
            text = "➤"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00E5FF"))
                cornerRadius = dp(20).toFloat()
            }
            setOnClickListener {
                val txt = inputBox.text.toString().trim()
                inputBox.setText("")
                if (txt.isNotEmpty()) handleUserInput(txt)
            }
        }
        inputRow.addView(btnSend, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            marginStart = dp(6)
        })
        root.addView(inputRow)

        setContentView(root)

        initFastSpeech()
        requestNeededPermissions()
        addChatBubble("সিস্টেম সক্রিয় বস। আমি রত্না জার্ভিস। স্ক্রল, অ্যাপ ওপেন, মেসেজ বা লাইভ কথা বলার জন্য নির্দেশ দিন।", false)
    }

    private fun initFastSpeech() {
        fastTts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                fastTts?.language = Locale("bn", "BD")
                fastTts?.setPitch(1.22f)
                fastTts?.setSpeechRate(1.06f)
                selectFemaleVoice(fastTts)
            }
        }

        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        setHudState(JarvisHudView.Mode.LISTENING, "● LISTENING...")
                    }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {
                        hudView.audioLevel = ((rmsdB + 2f) / 12f).coerceIn(0.1f, 1f)
                    }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        setHudState(JarvisHudView.Mode.PROCESSING, "● PROCESSING...")
                    }
                    override fun onError(error: Int) {
                        setHudState(JarvisHudView.Mode.STANDBY, "● STANDBY")
                        if (liveLoopActive) ui.postDelayed({ startListeningOnce() }, 700)
                    }
                    override fun onResults(results: Bundle?) {
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!text.isNullOrBlank()) {
                            handleUserInput(text)
                        } else {
                            setHudState(JarvisHudView.Mode.STANDBY, "● STANDBY")
                            if (liveLoopActive) ui.postDelayed({ startListeningOnce() }, 500)
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }
    }

    private fun toggleLiveMode() {
        liveLoopActive = !liveLoopActive
        if (liveLoopActive) {
            btnLiveToggle.text = "LIVE: ON"
            btnLiveToggle.background = cardBg("#063B2C", "#00FFA3", 20)
            startListeningOnce()
        } else {
            btnLiveToggle.text = "LIVE: OFF"
            btnLiveToggle.background = cardBg("#0D213A", "#00E5FF", 20)
            speechRecognizer?.stopListening()
            setHudState(JarvisHudView.Mode.STANDBY, "● STANDBY")
        }
    }

    private fun startListeningOnce() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestNeededPermissions()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        try {
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            setHudState(JarvisHudView.Mode.STANDBY, "● MIC BUSY")
        }
    }

    private fun handleUserInput(userText: String) {
        addChatBubble(userText, true)

        val instantReply = JarvisCore.tryInstantCommand(this, userText)
        if (instantReply != null) {
            addChatBubble(instantReply, false)
            speakWithRatnaVoice(instantReply)
            return
        }

        setHudState(JarvisHudView.Mode.PROCESSING, "● AI THINKING...")
        Thread {
            val rawReply = try {
                if (Prefs.apiKey(this).trim().isNotBlank()) AiClient.ask(this, userText)
                else OfflineBrain.reply(this, userText)
            } catch (e: Exception) {
                val reason = e.message?.take(120) ?: "কানেকশন ব্যর্থ"
                "Gemini কানেক্ট হয়নি বস ($reason)। অফলাইন উত্তর: " + OfflineBrain.reply(this, userText)
            }

            val cleanReply = executeAiActions(rawReply)
            ui.post {
                addChatBubble(cleanReply, false)
                speakWithRatnaVoice(cleanReply)
            }
        }.start()
    }

    private fun executeAiActions(reply: String): String {
        val svc = RatnaService.instance
        for (m in actionRegex.findAll(reply)) {
            val cmd = m.groupValues[1]
            val arg = m.groupValues[2].trim()
            ui.post {
                when (cmd) {
                    "OPEN_APP" -> JarvisCore.openApp(this, arg)
                    "CLICK" -> svc?.clickText(arg)
                    "TYPE" -> svc?.typeText(arg, autoSend = false)
                    "SCROLL_DOWN" -> svc?.swipeScroll(true)
                    "SCROLL_UP" -> svc?.swipeScroll(false)
                    "BACK" -> svc?.back()
                    "HOME" -> svc?.home()
                    "RECENTS" -> svc?.recents()
                }
            }
        }
        return reply.replace(actionRegex, "").trim()
    }

    private fun selectFemaleVoice(tts: TextToSpeech?) {
        val engine = tts ?: return
        val voices = engine.voices ?: return
        val femaleHints = listOf("female", "woman", "girl", "f0", "f1", "f2", "bn-bd-x-bn", "hi-in-x-hia", "en-us-x-sfg")
        val picked = voices.firstOrNull { v ->
            val name = v.name.lowercase()
            (v.locale.language == "bn" || v.locale.language == "hi" || v.locale.language == "en") &&
                femaleHints.any { hint -> name.contains(hint) }
        } ?: voices.firstOrNull { v ->
            val name = v.name.lowercase()
            !name.contains("male") && !name.contains("man") && !name.contains("m0") && !name.contains("m1")
        }
        if (picked != null) {
            engine.voice = picked
        }
    }

    private fun speakWithRatnaVoice(text: String) {
        if (Prefs.apiKey(this).isNotBlank() && Prefs.sweet(this)) {
            setHudState(JarvisHudView.Mode.SPEAKING, "● RATNA VOICE...")
            Speaker.onSpeaking = { sp ->
                if (sp) setHudState(JarvisHudView.Mode.SPEAKING, "● RATNA VOICE...")
                else {
                    setHudState(JarvisHudView.Mode.STANDBY, "● READY")
                    if (liveLoopActive) startListeningOnce()
                }
            }
            Speaker.onLevel = { lvl -> hudView.audioLevel = lvl }
            Speaker.onError = { speakFast(text) }
            Speaker.speak(this, text)
        } else {
            speakFast(text)
        }
    }

    private fun speakFast(text: String) {
        selectFemaleVoice(fastTts)
        fastTts?.setPitch(1.22f)
        fastTts?.setSpeechRate(1.06f)
        setHudState(JarvisHudView.Mode.SPEAKING, "● SPEAKING...")
        hudView.audioLevel = 0.65f
        fastTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utt")
        ui.postDelayed({
            hudView.audioLevel = 0f
            setHudState(JarvisHudView.Mode.STANDBY, "● READY")
            if (liveLoopActive) startListeningOnce()
        }, (text.length * 65L).coerceIn(1100L, 4500L))
    }

    private fun setHudState(m: JarvisHudView.Mode, label: String) {
        ui.post {
            hudView.mode = m
            statusText.text = label
        }
    }

    private fun addChatBubble(text: String, isUser: Boolean) {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(if (isUser) Color.parseColor("#04101E") else Color.WHITE)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = if (isUser) {
                GradientDrawable().apply {
                    setColor(Color.parseColor("#00E5FF"))
                    cornerRadius = dp(18).toFloat()
                }
            } else {
                cardBg("#0D1F38", "#1E5288", 18)
            }
        }
        val lp = LinearLayout.LayoutParams(-2, -2).apply {
            gravity = if (isUser) Gravity.END else Gravity.START
            bottomMargin = dp(8)
        }
        chatBox.addView(tv, lp)
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun openJarvisSettings() {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0A08"))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(24))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "⚙ TACTICAL SYSTEM CONFIG"
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFB300"))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply {
            text = "✕ CLOSE"
            textSize = 13f
            setTextColor(Color.parseColor("#FF5252"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = cardBg("#1F1610", "#FF5252", 12)
            setOnClickListener { dialog.dismiss() }
        })
        box.addView(header)

        val permCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = cardBg("#16130E", "#FFB300", 16)
        }
        val isAccessOn = RatnaService.instance != null
        permCard.addView(TextView(this).apply {
            text = if (isAccessOn) "● ফোন কন্ট্রোল (Accessibility): সক্রিয় আছে" else "● ফোন কন্ট্রোল (Accessibility): বন্ধ আছে (চালু করুন)"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (isAccessOn) Color.parseColor("#00FFA3") else Color.parseColor("#FF6E40"))
        })
        permCard.addView(TextView(this).apply {
            text = "Accessibility Settings খুলুন"
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFB300"))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        box.addView(permCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        val mp3Card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = cardBg("#16130E", "#8D6E63", 16)
        }
        val swCharge = Switch(this).apply {
            text = "চার্জ ও ব্যাটারি ভয়েস অ্যালার্ট (৯টি MP3)"
            setTextColor(Color.WHITE)
            isChecked = Prefs.chargeTalk(this@MainActivity)
            setOnCheckedChangeListener { _, checked -> Prefs.setChargeTalk(this@MainActivity, checked) }
        }
        mp3Card.addView(swCharge)

        val grid = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 1..9) {
            val b = TextView(this).apply {
                text = "V$i"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#FFD54F"))
                setPadding(0, dp(9), 0, dp(9))
                background = cardBg("#241E15", "#FFB300", 10)
                setOnClickListener { RatnaAudio.play(this@MainActivity, i) }
            }
            grid.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(2), dp(10), dp(2), 0)
            })
        }
        mp3Card.addView(grid)

        val swFemaleVoice = Switch(this).apply {
            text = "রত্নার মেয়ের মধুর কণ্ঠ (Gemini Voice)"
            setTextColor(Color.parseColor("#FFD54F"))
            isChecked = Prefs.sweet(this@MainActivity)
            setOnCheckedChangeListener { _, checked -> Prefs.setSweet(this@MainActivity, checked) }
        }
        mp3Card.addView(swFemaleVoice, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        box.addView(mp3Card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        val apiCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = cardBg("#16130E", "#8D6E63", 16)
        }
        apiCard.addView(TextView(this).apply {
            text = "GEMINI AI BRAIN KEY (অ্যাডভান্সড কথোপকথনের জন্য)"
            textSize = 13f
            setTextColor(Color.parseColor("#FFD54F"))
        })
        val keyInput = EditText(this).apply {
            setText(Prefs.apiKey(this@MainActivity))
            hint = "AIzaSy..."
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
        }
        apiCard.addView(keyInput)
        val keyStatus = TextView(this).apply {
            text = if (Prefs.apiKey(this@MainActivity).isNotBlank()) "Key সেভ করা আছে" else "Key এখনো দেওয়া হয়নি"
            textSize = 12f
            setTextColor(Color.parseColor("#B0BEC5"))
        }
        apiCard.addView(keyStatus, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(TextView(this).apply {
            text = "TEST KEY"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = cardBg("#262016", "#FFB300", 12)
            setOnClickListener {
                val candidate = keyInput.text.toString().trim()
                if (candidate.isBlank()) {
                    keyStatus.text = "আগে API Key লিখুন বা পেস্ট করুন"
                    keyStatus.setTextColor(Color.parseColor("#FF6E40"))
                    return@setOnClickListener
                }
                Prefs.setApiKey(this@MainActivity, candidate)
                keyStatus.text = "টেস্ট করা হচ্ছে..."
                keyStatus.setTextColor(Color.parseColor("#FFD54F"))
                Thread {
                    val resultMsg = try {
                        val r = AiClient.ask(this@MainActivity, "হ্যালো")
                        "কানেক্ট সফল! উত্তর: " + r.take(50)
                    } catch (ex: Exception) {
                        "ব্যর্থ: " + (ex.message?.take(110) ?: "নেটওয়ার্ক সমস্যা")
                    }
                    ui.post {
                        keyStatus.text = resultMsg
                        keyStatus.setTextColor(
                            if (resultMsg.startsWith("কানেক্ট সফল")) Color.parseColor("#00FFA3")
                            else Color.parseColor("#FF6E40")
                        )
                    }
                }.start()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })

        btnRow.addView(TextView(this).apply {
            text = "SAVE CONFIG"
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00FFA3"))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener {
                Prefs.setApiKey(this@MainActivity, keyInput.text.toString().trim())
                dialog.dismiss()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        apiCard.addView(btnRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        box.addView(apiCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        scroll.addView(box)
        dialog.setContentView(scroll)
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        dialog.show()
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permLauncher.launch(perms.toTypedArray())
    }

    private fun startBackgroundWatch() {
        try {
            ContextCompat.startForegroundService(this, Intent(this, RatnaWatchService::class.java))
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        fastTts?.shutdown()
        super.onDestroy()
    }
}
