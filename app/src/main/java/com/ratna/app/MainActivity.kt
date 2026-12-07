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
import android.speech.RecognizerIntent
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

    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (text.isNullOrBlank()) setState(AvatarView.State.IDLE, "শুনতে পারিনি, আবার বলো") else send(text)
        } else {
            setState(AvatarView.State.IDLE, "শুনতে পারিনি, আবার চেষ্টা করো")
        }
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

    override fun onDestroy() {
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
                err.contains("API 503") || err.contains("API 500") || err.contains("API 504") -> "গুগলের সার্ভারে এখন চাপ বেশি। একটু পরে আবার বলো সোনা।\n"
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

    // ---------- কণ্ঠ ইনপুট ----------
    private fun listen() {
        Speaker.stop()
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "বলো...")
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
                Speaker.speak(this, "হ্যালো, আমি রত্না। তোমার সাথে কথা বলতে আমার খুব ভালো লাগে।")
            }
            .setNeutralButton("ফোনের TTS সেটিং") { _, _ ->
                try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch (e: Exception) { }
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
        listOf(key, info, notif, charge, btnVoice, btnAcc, btnNot, btnClear).forEach { box.addView(it) }

        AlertDialog.Builder(this)
            .setTitle("রত্না সেটিং")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("সেভ") { _, _ ->
                Prefs.setApiKey(this, key.text.toString())
                Prefs.setInfo(this, info.text.toString())
                Prefs.setReadNotif(this, notif.isChecked)
                Prefs.setChargeTalk(this, charge.isChecked)
            }
            .setNegativeButton("বন্ধ", null)
            .show()
    }
}
