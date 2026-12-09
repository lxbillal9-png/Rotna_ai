package com.ratna.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var avatar: AvatarView
    private lateinit var chat: LinearLayout
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var scroll: ScrollView
    private lateinit var btnMic: TextView
    private lateinit var btnLive: TextView
    private val ui = Handler(Looper.getMainLooper())
    private var micAnim: ObjectAnimator? = null

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var liveMisses = 0
    @Volatile private var agentRunning = false

    private val MAX_STEPS = 8

    private val actionRegex = Regex("""\[\[ACTION:([A-Z0-9_]+)(?::(.*?))?\]\]""")
    private val rememberRegex = Regex("""\[\[REMEMBER:(.*?)\]\]""")

    // পুরোনো ফোনের জন্য: গুগলের ভয়েস ডায়ালগ
    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val list = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            handleVoiceResults(list)
        } else {
            setState(AvatarView.State.IDLE, "শুনতে পারিনি, আবার চেষ্টা করো")
        }
    }

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startWatch() }
    private val micPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listen() else setState(AvatarView.State.IDLE, "মাইক্রোফোনের অনুমতি দিন, তাহলে কথা শুনতে পারব")
    }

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
        btnLive = findViewById(R.id.btnLive)
        val btnSend = findViewById<TextView>(R.id.btnSend)
        val btnSettings = findViewById<TextView>(R.id.btnSettings)
        val btnAvatar = findViewById<TextView>(R.id.btnAvatarToggle)

        circle(btnMic, "#FF80AB", "#B388FF")
        circle(btnSend, "#8E54E9", "#4776E6")
        refreshLiveButton()

        Speaker.init(this)
        Speaker.onSpeaking = { sp ->
            if (sp) setState(AvatarView.State.SPEAKING, "রত্না বলছে...")
            else if (avatar.state == AvatarView.State.SPEAKING) setState(AvatarView.State.IDLE, "প্রস্তুত")
        }
        Speaker.onLevel = { l -> avatar.level = l }
        Speaker.onEmotion = { e -> avatar.emotion = e }
        Speaker.onError = { message ->
            setState(AvatarView.State.IDLE, "কণ্ঠে সমস্যা")
            status.text = message
        }
        Speaker.onDone = { onSpeechFinished() }

        avatar.setOnClickListener {
            Speaker.stop()
            stopListening()
            if (avatar.state != AvatarView.State.THINKING) setState(AvatarView.State.IDLE, "প্রস্তুত")
        }
        btnAvatar.setOnClickListener {
            it.bounce()
            val show = avatar.visibility != View.VISIBLE
            avatar.visibility = if (show) View.VISIBLE else View.GONE
            btnAvatar.text = if (show) "⌃" else "⌄"
        }
        btnSend.setOnClickListener {
            it.bounce()
            val t = input.text.toString().trim()
            input.setText("")
            send(t)
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                val t = input.text.toString().trim()
                input.setText("")
                send(t)
                true
            } else false
        }
        btnMic.setOnClickListener { it.bounce(); listen() }
        btnLive.setOnClickListener {
            it.bounce()
            val on = !Prefs.live(this)
            Prefs.setLive(this, on)
            liveMisses = 0
            refreshLiveButton()
            if (on) listen() else { stopListening(); setState(AvatarView.State.IDLE, "লাইভ বন্ধ") }
        }
        btnSettings.setOnClickListener { it.bounce(); RatnaScreens.show(this, { showSettings() }, { listen() }) }

        addBubble("হ্যালো সোনা! আমি তোমার রত্না। বলো, কী করতে পারি?", mine = false)
        avatar.emotion = Emotion.HAPPY
        if (Prefs.apiKey(this).isBlank()) {
            addBubble("এখন আমি সাধারণ মোডে আছি: অ্যাপ খোলা, সময়, ব্যাটারি আর মিষ্টি কথা পারি। আরও স্মার্ট হতে, আবেগ নিয়ে কথা বলতে ও ছবি আঁকতে ⚙ সেটিংয়ে Gemini Key দাও।", mine = false)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else startWatch()

        ui.postDelayed({ RatnaScreens.show(this, { showSettings() }, { listen() }) }, 650L)
    }

    override fun onDestroy() {
        Speaker.onSpeaking = null
        Speaker.onLevel = null
        Speaker.onError = null
        Speaker.onEmotion = null
        Speaker.onDone = null
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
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

    private fun refreshLiveButton() {
        val on = Prefs.live(this)
        btnLive.text = if (on) "● লাইভ" else "○ লাইভ"
        btnLive.setTextColor(Color.WHITE)
        btnLive.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor(if (on) "#E0245E" else "#33FFFFFF"))
        }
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

    private fun addImageBubble(bmp: Bitmap) {
        val side = (resources.displayMetrics.widthPixels * 0.72f).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#33FFFFFF")); cornerRadius = dp(18).toFloat()
            }
        }
        val iv = ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            maxWidth = side
        }
        box.addView(iv, LinearLayout.LayoutParams(side, ViewGroup.LayoutParams.WRAP_CONTENT))
        val cap = TextView(this).apply {
            text = "ট্যাপ করলে গ্যালারিতে সেভ হবে"
            textSize = 12f
            setTextColor(Color.parseColor("#C6CDEE"))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(2))
        }
        box.addView(cap)
        box.setOnClickListener {
            val ok = ImageGen.saveToGallery(this, bmp)
            Toast.makeText(this, if (ok) "ছবি সেভ হয়েছে (Pictures/Ratna)" else "সেভ করা যায়নি", Toast.LENGTH_SHORT).show()
        }
        chat.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6); bottomMargin = dp(2); gravity = Gravity.START
        })
        scroll.post { scroll.smoothScrollTo(0, chat.bottom) }
    }

    // ---------- AI ----------
    private fun send(text: String, hidden: Boolean = false, step: Int = 0, hint: String = "") {
        if (text.isBlank()) return
        if (!hidden) addBubble(text, mine = true)
        if (!hidden) { agentRunning = false; liveMisses = 0 }
        if (Prefs.apiKey(this).isBlank()) {
            handleReply(OfflineBrain.reply(this, text), step)
            return
        }
        setState(AvatarView.State.THINKING, if (step > 0) "কাজ করছি ($step)..." else "রত্না ভাবছে...")
        val toAi = if (hint.isBlank()) text else "$text\n$hint"
        Thread {
            val reply = try { AiClient.ask(this, toAi) } catch (e: Exception) { "ERR:" + (e.message ?: "unknown") }
            runOnUiThread { handleReply(reply, step) }
        }.start()
    }

    private fun handleReply(reply: String, step: Int = 0) {
        if (reply.startsWith("ERR:")) {
            agentRunning = false
            val err = reply.removePrefix("ERR:")
            val hint = when {
                err.contains("API 400") || err.contains("API 403") -> "API Key ঠিক নেই। সেটিং থেকে সঠিক Gemini Key বসান।\n"
                err.contains("API 429") -> "ফ্রি লিমিট শেষ। কিছুক্ষণ পর আবার বলুন।\n"
                err.contains("Unable to resolve") || err.contains("timeout", true) -> "ইন্টারনেট সংযোগ দেখুন।\n"
                else -> ""
            }
            addBubble(hint + err.take(300), mine = false, error = true)
            avatar.emotion = Emotion.SAD
            setState(AvatarView.State.IDLE, "সমস্যা হয়েছে")
            return
        }
        rememberRegex.findAll(reply).forEach { Prefs.addInfo(this, it.groupValues[1]) }
        val actions = actionRegex.findAll(reply).map { it.groupValues[1] to it.groupValues[2] }.toList()
        val noAct = reply.replace(actionRegex, "").replace(rememberRegex, "").trim()
        val segs = EmotionParser.parse(noAct)
        val clean = EmotionParser.strip(noAct)
        val phoneActions = actions.filter { it.first != "GEN_IMAGE" }
        val intermediate = step > 0 && phoneActions.isNotEmpty()

        if (clean.isNotBlank()) {
            avatar.emotion = segs.firstOrNull()?.emotion ?: Emotion.NEUTRAL
            if (intermediate) {
                status.text = clean.take(70)
            } else {
                addBubble(clean, mine = false)
                Speaker.speak(this, segs)
            }
        } else if (!intermediate) {
            setState(AvatarView.State.IDLE, "প্রস্তুত")
        }
        if (actions.isNotEmpty()) runActions(actions, step)
        else if (step > 0) agentRunning = false
    }

    // ---------- ফোন কন্ট্রোল (ধাপে ধাপে দেখে দেখে) ----------
    private fun runActions(actions: List<Pair<String, String>>, step: Int) {
        agentRunning = true
        Thread {
            Thread.sleep(500)
            var observe = false
            var lastErr: String? = null
            for ((name, arg) in actions) {
                if (!agentRunning) return@Thread
                if (name == "GEN_IMAGE") { runOnUiThread { generateImage(arg) }; continue }
                if (name == "READ_SCREEN") {
                    if (Prefs.apiKey(this).isBlank()) {
                        val txt = RatnaService.instance?.readScreen() ?: "ফোন কন্ট্রোল চালু নেই, সেটিং থেকে চালু করো সোনা।"
                        runOnUiThread { addBubble(txt.take(400), mine = false); Speaker.speak(this, txt.take(200)) }
                    } else observe = true
                    continue
                }
                observe = true
                val err = try { executeAction(name, arg) } catch (e: Exception) { "কাজটি করা গেল না: ${e.message}" }
                if (err != null) { lastErr = err; break }
            }
            if (!observe) { agentRunning = false; return@Thread }

            val svc = RatnaService.instance
            if (lastErr != null && svc == null) {
                agentRunning = false
                runOnUiThread {
                    addBubble("$lastErr\n⚙ সেটিং থেকে 'ফোন কন্ট্রোল চালু করুন' চেপে রত্নার অ্যাক্সেসিবিলিটি চালু করো।", mine = false, error = true)
                    avatar.emotion = Emotion.WORRIED
                    setState(AvatarView.State.IDLE, "ফোন কন্ট্রোল চালু নেই")
                }
                return@Thread
            }
            if (Prefs.apiKey(this).isBlank() || svc == null) {
                agentRunning = false
                if (lastErr != null) runOnUiThread { status.text = lastErr }
                return@Thread
            }
            if (step + 1 >= MAX_STEPS) {
                agentRunning = false
                runOnUiThread { addBubble("অনেক ধাপ হয়ে গেছে, এখানেই থামলাম সোনা।", mine = false); setState(AvatarView.State.IDLE, "প্রস্তুত") }
                return@Thread
            }
            svc.waitSettled(3500, 600)
            val snap = svc.snapshot()
            val msg = "[স্ক্রিন] ধাপ ${step + 1}/$MAX_STEPS\n" +
                (if (lastErr != null) "আগের কমান্ডে সমস্যা: $lastErr\n" else "") + snap +
                "\nব্যবহারকারীর মূল অনুরোধ বাকি থাকলে পরের কমান্ড দাও। গান/ভিডিও চালাতে বিজ্ঞাপন ও Shorts বাদ দিয়ে প্রথম আসল ভিডিওর নম্বর ট্যাপ করো। শেষ হলে কোনো কমান্ড ছাড়া এক বাক্যে জানাও।"
            if (!agentRunning) return@Thread
            runOnUiThread { send(msg, hidden = true, step = step + 1) }
        }.start()
    }

    /** একটি কমান্ড চালায়। সমস্যা হলে বাংলা বার্তা, ঠিক হলে null। */
    private fun executeAction(name: String, arg: String): String? {
        val s = RatnaService.instance
        val noSvc = "ফোন কন্ট্রোল (Accessibility) চালু নেই"
        fun settle(max: Long = 3000) { s?.waitSettled(max, 500) }
        return when (name) {
            "OPEN_APP" -> {
                if (!openApp(arg)) "'$arg' অ্যাপ পাইনি" else { afterLaunch(s); null }
            }
            "OPEN_URL" -> {
                if (!openUrl(arg, null)) "লিংক খোলা যায়নি" else { afterLaunch(s); null }
            }
            "YOUTUBE_SEARCH" -> {
                val url = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(arg, "UTF-8")
                if (!openUrl(url, "com.google.android.youtube") && !openUrl(url, null)) "ইউটিউব খোলা যায়নি"
                else { afterLaunch(s); s?.waitSettled(6000, 900); null }
            }
            "BACK" -> if (s == null) noSvc else { s.back(); Thread.sleep(700); null }
            "HOME" -> if (s == null) noSvc else { s.home(); Thread.sleep(700); null }
            "RECENTS" -> if (s == null) noSvc else { s.recents(); Thread.sleep(700); null }
            "TAP" -> if (s == null) noSvc else {
                val id = arg.trim().toIntOrNull()
                if (id == null || !s.tapIndex(id)) "নম্বর $arg ট্যাপ করা গেল না" else { settle(); null }
            }
            "CLICK" -> if (s == null) noSvc else if (!s.clickText(arg)) "'$arg' খুঁজে পাইনি" else { settle(); null }
            "TYPE" -> if (s == null) noSvc else if (!s.typeText(arg)) "টাইপ করার জায়গা পাইনি" else { Thread.sleep(400); null }
            "SUBMIT" -> if (s == null) noSvc else if (!s.submit()) "সার্চ/এন্টার চাপা গেল না" else { settle(5000); null }
            "SCROLL_DOWN" -> if (s == null) noSvc else { s.scroll(true); Thread.sleep(600); null }
            "SCROLL_UP" -> if (s == null) noSvc else { s.scroll(false); Thread.sleep(600); null }
            "PLAY_FIRST_VIDEO" -> if (s == null) noSvc else if (!s.playFirstVideo()) "প্রথম ভিডিও খুঁজে পাইনি" else { settle(5000); null }
            else -> "অজানা কমান্ড: $name"
        }
    }

    private fun afterLaunch(s: RatnaService?) {
        if (s != null) {
            s.waitForPackageNot(packageName, 7000)
            s.waitSettled(5000, 800)
        } else Thread.sleep(2500)
    }

    private fun starter(): Context = RatnaService.instance ?: this

    private fun openUrl(url: String, pkg: String?): Boolean = try {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pkg != null) i.setPackage(pkg)
        starter().startActivity(i)
        true
    } catch (e: Exception) { false }

    private val knownPackages = mapOf(
        "YouTube" to listOf("com.google.android.youtube"),
        "WhatsApp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "Facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "Messenger" to listOf("com.facebook.orca", "com.facebook.mlite"),
        "Instagram" to listOf("com.instagram.android"),
        "TikTok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "Telegram" to listOf("org.telegram.messenger"),
        "Chrome" to listOf("com.android.chrome")
    )

    private fun openApp(rawName: String): Boolean {
        val pm = packageManager
        val key = OfflineBrain.appKey(rawName) ?: rawName.trim()
        fun launch(i: Intent?): Boolean {
            if (i == null) return false
            return try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); starter().startActivity(i); true } catch (e: Exception) { false }
        }
        if (key.equals("Camera", true)) {
            if (launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))) return true
        }
        if (key.equals("Settings", true)) {
            if (launch(Intent(Settings.ACTION_SETTINGS))) return true
        }
        knownPackages[key]?.forEach { pkg ->
            if (launch(pm.getLaunchIntentForPackage(pkg))) return true
        }
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
        val names = listOf(key.lowercase(), rawName.lowercase().trim()).distinct()
        for (q in names) {
            val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q }
                ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) }
            if (match != null && launch(pm.getLaunchIntentForPackage(match.activityInfo.packageName))) return true
        }
        if (key.equals("Gallery", true)) {
            for (label in listOf("photos", "gallery", "গ্যালারি", "ছবি")) {
                val m = apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(label) }
                if (m != null && launch(pm.getLaunchIntentForPackage(m.activityInfo.packageName))) return true
            }
        }
        return false
    }

    // ---------- ছবি তৈরি ----------
    private fun generateImage(prompt: String) {
        setState(AvatarView.State.THINKING, "ছবি আঁকছি...")
        Thread {
            val bmp = ImageGen.generate(this, prompt)
            runOnUiThread {
                if (bmp != null) {
                    addImageBubble(bmp)
                    avatar.emotion = Emotion.HAPPY
                    setState(AvatarView.State.IDLE, "ছবি তৈরি হয়েছে")
                } else {
                    addBubble(
                        "ছবিটা বানাতে পারলাম না সোনা।\n" + ImageGen.lastError.take(260) +
                            "\n\nপরীক্ষা করো: ১) ইন্টারনেট চালু কিনা, ২) সেটিংয়ে সঠিক Gemini Key আছে কিনা। কিছু Key-তে ছবির মডেল চালাতে বিলিং চালু লাগে।",
                        mine = false, error = true
                    )
                    avatar.emotion = Emotion.SAD
                    setState(AvatarView.State.IDLE, "ছবি তৈরি হয়নি")
                }
            }
        }.start()
    }

    // ---------- কণ্ঠ ইনপুট ----------
    private fun stopListening() {
        listening = false
        try { recognizer?.cancel() } catch (_: Exception) {}
    }

    private fun onSpeechFinished() {
        if (!Prefs.live(this) || listening || agentRunning) return
        ui.postDelayed({
            if (Prefs.live(this) && !listening && !agentRunning &&
                avatar.state != AvatarView.State.SPEAKING && avatar.state != AvatarView.State.THINKING) listen()
        }, 450L)
    }

    private fun handleVoiceResults(list: List<String>?) {
        val best = list?.firstOrNull { it.isNotBlank() }
        if (best == null) {
            setState(AvatarView.State.IDLE, "শুনতে পারিনি, আবার বলো")
            return
        }
        liveMisses = 0
        val alts = list.orEmpty().filter { it != best && it.isNotBlank() }.take(3)
        val hint = if (alts.isEmpty()) "" else "(কণ্ঠ থেকে অন্য সম্ভাব্য লেখা: " + alts.joinToString(" | ") + ")"
        send(best, hint = hint)
    }

    private fun listen() {
        Speaker.stop()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPerm.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { listenViaDialog(); return }
        startRecognizer()
    }

    private fun speechIntent(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)

    private fun startRecognizer() {
        try { recognizer?.destroy() } catch (_: Exception) {}
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true; setState(AvatarView.State.LISTENING, "শুনছি...") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { status.text = "বুঝছি..." }
            override fun onError(error: Int) {
                listening = false
                val quiet = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                if (error == SpeechRecognizer.ERROR_CLIENT) { setState(AvatarView.State.IDLE, "প্রস্তুত"); return }
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    setState(AvatarView.State.IDLE, "মাইক্রোফোনের অনুমতি দিন"); return
                }
                setState(AvatarView.State.IDLE, if (quiet) "শুনতে পারিনি, আবার বলো" else "ভয়েস ইনপুটে সমস্যা ($error)")
                if (Prefs.live(this@MainActivity) && quiet) {
                    liveMisses++
                    if (liveMisses >= 3) {
                        Prefs.setLive(this@MainActivity, false); refreshLiveButton()
                        status.text = "কেউ কথা বলেনি, তাই লাইভ বন্ধ করলাম"
                    } else ui.postDelayed({ if (Prefs.live(this@MainActivity) && !listening) listen() }, 500L)
                }
            }
            override fun onResults(results: Bundle?) {
                listening = false
                handleVoiceResults(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) status.text = t
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        setState(AvatarView.State.LISTENING, "শুনছি...")
        try { sr.startListening(speechIntent()) }
        catch (e: Exception) { listening = false; listenViaDialog() }
    }

    private fun listenViaDialog() {
        val i = speechIntent().putExtra(RecognizerIntent.EXTRA_PROMPT, "বলো...")
        try {
            setState(AvatarView.State.LISTENING, "শুনছি...")
            speechLauncher.launch(i)
        } catch (e: Exception) {
            setState(AvatarView.State.IDLE, "ভয়েস ইনপুট নেই। Google অ্যাপ আপডেট করো, অথবা কীবোর্ডের মাইক ব্যবহার করো")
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
                Speaker.speak(this, listOf(
                    Segment(Emotion.HAPPY, "হ্যালো, আমি রত্না।"),
                    Segment(Emotion.LOVE, "তোমার সাথে কথা বলতে আমার খুব ভালো লাগে।")
                ))
            }
            .setNeutralButton("ফোনের TTS সেটিং") { _, _ ->
                try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch (e: Exception) { }
            }
            .setNegativeButton("বন্ধ", null)
            .show()
    }

    // ---------- ব্যক্তিত্ব ও গোপনীয়তা (RatnaScreens থেকে ডাকা হয়) ----------
    fun showPersona() {
        val options = arrayOf("প্রেমিকা", "বন্ধু", "বোন", "সহকারী")
        val cur = options.indexOf(Prefs.persona(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("রত্না কেমন হবে?")
            .setSingleChoiceItems(options, cur) { d, which ->
                Prefs.setPersona(this, options[which])
                AiClient.clear()
                Toast.makeText(this, "এখন রত্না: ${options[which]}", Toast.LENGTH_SHORT).show()
                d.dismiss()
            }
            .setNegativeButton("বন্ধ", null)
            .show()
    }

    fun showPrivacy() {
        AlertDialog.Builder(this)
            .setTitle("গোপনীয়তা")
            .setMessage("• তোমার API Key ও ব্যক্তিগত তথ্য শুধু এই ফোনেই থাকে।\n" +
                "• কথা বললে লেখাটি উত্তরের জন্য Google Gemini-তে যায়।\n" +
                "• ছবি তৈরির সময় বর্ণনাটি ছবি-সার্ভিসে যায়।\n" +
                "• ফোন কন্ট্রোল চালু থাকলে রত্না স্ক্রিনের লেখা পড়তে পারে, শুধু তোমার কথামতো কাজের জন্য।")
            .setPositiveButton("রত্নার জানা তথ্য মুছুন") { _, _ ->
                Prefs.setInfo(this, ""); AiClient.clear()
                Toast.makeText(this, "মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("বন্ধ", null)
            .show()
    }

    // ---------- সেটিং ----------
    private fun showSettings() {
        val pad = dp(16)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, 0) }

        val key = EditText(this).apply {
            hint = "Gemini API Key (AIza...)"
            setText(Prefs.apiKey(this@MainActivity))
            setSingleLine()
        }
        val info = EditText(this).apply {
            hint = "আমার ব্যক্তিগত তথ্য (নাম, পছন্দ, অপছন্দ, যা রত্নার জানা দরকার)"
            setText(Prefs.info(this@MainActivity))
            minLines = 4
        }
        val dialect = EditText(this).apply {
            hint = "আমার এলাকার ভাষা (যেমন: সিলেটি, নোয়াখালী, চাটগাঁইয়া)"
            setText(Prefs.dialect(this@MainActivity))
            setSingleLine()
        }
        val dialectReply = CheckBox(this).apply {
            text = "রত্নাও মাঝে মাঝে আমার এলাকার টানে কথা বলুক"
            isChecked = Prefs.dialectReply(this@MainActivity)
        }
        val notif = CheckBox(this).apply {
            text = "নোটিফিকেশন কণ্ঠে পড়ে শোনাও"
            isChecked = Prefs.readNotif(this@MainActivity)
        }
        val charge = CheckBox(this).apply {
            text = "চার্জ দিলে ও খুললে কণ্ঠে বলো"
            isChecked = Prefs.chargeTalk(this@MainActivity)
        }
        val btnVoice = Button(this).apply {
            text = "কণ্ঠ বেছে নিন (মেয়ের মধুর কণ্ঠ)"
            setOnClickListener { chooseVoice() }
        }
        val btnPersona = Button(this).apply {
            text = "রত্নার ব্যক্তিত্ব (প্রেমিকা/বন্ধু/বোন/সহকারী)"
            setOnClickListener { showPersona() }
        }
        val btnAcc = Button(this).apply {
            text = "ফোন কন্ট্রোল চালু করুন (Accessibility)"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val btnNot = Button(this).apply {
            text = "নোটিফিকেশন অ্যাক্সেস চালু করুন"
            setOnClickListener { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
        }
        val btnClear = Button(this).apply {
            text = "কথোপকথন মুছুন"
            setOnClickListener { AiClient.clear(); chat.removeAllViews() }
        }
        listOf(key, info, dialect, dialectReply, notif, charge, btnVoice, btnPersona, btnAcc, btnNot, btnClear)
            .forEach { box.addView(it) }

        AlertDialog.Builder(this)
            .setTitle("রত্না সেটিং")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("সেভ") { _, _ ->
                Prefs.setApiKey(this, key.text.toString())
                Prefs.setInfo(this, info.text.toString())
                Prefs.setDialect(this, dialect.text.toString())
                Prefs.setDialectReply(this, dialectReply.isChecked)
                Prefs.setReadNotif(this, notif.isChecked)
                Prefs.setChargeTalk(this, charge.isChecked)
                AiClient.clear()
            }
            .setNegativeButton("বন্ধ", null)
            .show()
    }
}
