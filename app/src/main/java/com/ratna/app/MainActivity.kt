package com.ratna.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** মূল স্ক্রিন: অর্ব + লাইভ ক্যাপশন + চ্যাট (ভয়েস ও লেখা এক জায়গায়, স্মৃতি সহ) + লেখার বক্স। */
class MainActivity : AppCompatActivity(), RatnaState.Listener {

    private lateinit var pal: RTheme.Palette
    private lateinit var orb: OrbView
    private lateinit var orbHolder: android.widget.FrameLayout
    private var avatar3d: Avatar3DView? = null
    private lateinit var titleTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var caption: TextView
    private lateinit var banner: TextView
    private lateinit var chat: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var mainBtn: TextView
    private lateinit var muteBtn: IconView
    private val cur = arrayOfNulls<TextView>(3)
    private lateinit var input: EditText
    private var thinking: TextView? = null

    private val storeListener = object : ChatStore.Listener {
        override fun onMessage(m: ChatStore.Msg) {
            removeThinking()
            addMessage(m)
            if (ChatEngine.busy) showThinking()
            scrollDown()
        }
    }

    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (pendingStart) { pendingStart = false; startLive(pendingText) }
        refreshBanner()
    }
    private var pendingStart = false
    private var pendingText: String? = null

    private fun allRuntimePerms(): Array<String> {
        val l = mutableListOf(
            Manifest.permission.RECORD_AUDIO, Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE, Manifest.permission.ANSWER_PHONE_CALLS
        )
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        return l.toTypedArray()
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        pal = RTheme.current(this)
        buildUi()
        try { ContextCompat.startForegroundService(this, Intent(this, RatnaWatchService::class.java)) } catch (_: Exception) { }
        if (!Prefs.onboarded(this)) {
            Prefs.setOnboarded(this)
            perms.launch(allRuntimePerms())
        }
    }

    private fun buildUi() {
        val root = FrameLayout(this)
        root.addView(HudBackgroundView(this), FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 18), 0, Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 10))
        }
        root.addView(content, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = ins.getInsets(WindowInsetsCompat.Type.ime())
            content.setPadding(Ui.dp(this, 18) + b.left, b.top + Ui.dp(this, 6), Ui.dp(this, 18) + b.right, maxOf(b.bottom, ime.bottom) + Ui.dp(this, 10))
            if (::orbHolder.isInitialized) orbHolder.visibility = if (ime.bottom > 0) View.GONE else View.VISIBLE
            ins
        }

        // উপরের সারি
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        // রত্নার মুখ — অ্যাপের মূল লোগো (গোল অবতার)
        val avatar = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ratna_face)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setStroke(Ui.dp(this@MainActivity, 2), pal.accent)
            }
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            contentDescription = "রত্না"
        }
        top.addView(avatar, Ui.lp(Ui.dp(this, 50), Ui.dp(this, 50)).apply { marginEnd = Ui.dp(this@MainActivity, 12) })
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleTv = Ui.text(this, "রত্না", 26f, Color.WHITE, true)
        titleTv.letterSpacing = 0.12f
        statusTv = Ui.text(this, "বন্ধ আছে", 12f, pal.accent2)
        tcol.addView(titleTv); tcol.addView(statusTv)
        top.addView(tcol, Ui.lp(0, Ui.WRAP, 1f))
        val gear = IconView(this).apply {
            kind = IconView.Kind.GEAR
            background = Ui.rounded(this@MainActivity, RTheme.alpha(Color.WHITE, 0.08f), 24, RTheme.alpha(pal.accent, 0.5f))
            setOnClickListener { Ui.bounce(it); startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }
        top.addView(gear, Ui.lp(Ui.dp(this, 46), Ui.dp(this, 46)))
        content.addView(top)

        banner = Ui.text(this, "", 13f, Color.WHITE, false, Gravity.CENTER).apply {
            background = Ui.rounded(this@MainActivity, RTheme.alpha(pal.gold, 0.14f), 16, RTheme.alpha(pal.gold, 0.7f))
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 9), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 9))
            visibility = View.GONE
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }
        content.addView(banner, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 8) })

        orb = OrbView(this)
        orb.setOnClickListener { onOrbTap() }
        orb.setOnLongClickListener { if (RatnaLiveService.instance != null) { RatnaLiveService.stop(this); true } else false }
        orbHolder = android.widget.FrameLayout(this)
        orbHolder.addView(orb, android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        // আসল 3D অ্যাভাটার: assets/models/ratna.glb থাকলে ও লোড হলে অর্বের উপরে আসে; না হলে আগের 2D অর্ব থাকে
        try {
            val a3 = Avatar3DView(this)
            a3.visibility = View.INVISIBLE
            a3.setOnClickListener { onOrbTap() }
            a3.setOnLongClickListener { if (RatnaLiveService.instance != null) { RatnaLiveService.stop(this); true } else false }
            a3.onReady = { a3.visibility = View.VISIBLE; orb.visibility = View.INVISIBLE }
            a3.onFail = { msg ->
                a3.visibility = View.GONE; orb.visibility = View.VISIBLE
                // ব্যবহারকারী যেন দেখতে পান কেন 3D আসেনি (Logcat ছাড়াই)
                android.widget.Toast.makeText(this, "3D অ্যাভাটার লোড হয়নি: $msg", android.widget.Toast.LENGTH_LONG).show()
            }
            orbHolder.addView(a3, android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            avatar3d = a3
        } catch (t: Throwable) {
            android.util.Log.e("Avatar3D", "init failed", t)
        }
        content.addView(orbHolder, Ui.lp(Ui.MATCH, 0, 1.3f).apply { topMargin = Ui.dp(this@MainActivity, 4) })

        // ক্যাপশন এখন অ্যাভাটারের নিচের অংশের উপরে (আলাদা জায়গা নেয় না) — তাই অ্যাভাটার চ্যাট-বক্স পর্যন্ত নামে
        caption = Ui.text(this, "", 17f, Color.WHITE, false, Gravity.CENTER)
        caption.minLines = 2; caption.maxLines = 3
        caption.setShadowLayer(12f, 0f, 2f, Color.BLACK)
        orbHolder.addView(caption, android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))

        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, Ui.dp(this@MainActivity, 4), 0, Ui.dp(this@MainActivity, 4)) }
        scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            background = Ui.rounded(this@MainActivity, RTheme.alpha(Color.BLACK, 0.28f), 20, RTheme.alpha(pal.accent2, 0.18f))
            setPadding(Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 10), 0)
            addView(chat)
        }
        content.addView(scroll, Ui.lp(Ui.MATCH, 0, 1.3f).apply { topMargin = Ui.dp(this@MainActivity, 6) })

        // দ্রুত কমান্ড
        val chips = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        listOf(
            "স্ক্রিনে কী আছে?" to "আমার স্ক্রিনে এখন কী আছে দেখে বলো",
            "ব্যাটারি কত?" to "ফোনের ব্যাটারি কত শতাংশ?",
            "নোটিফিকেশন" to "আমার সাম্প্রতিক নোটিফিকেশনগুলো পড়ে শোনাও",
            "নিচে স্ক্রল" to "স্ক্রিন নিচে স্ক্রল করো",
            "হোমে যাও" to "হোম স্ক্রিনে যাও",
            "টর্চ জ্বালো" to "টর্চ জ্বালাও"
        ).forEach { (label, cmd) ->
            val chip = Ui.text(this, label, 13f, Color.WHITE).apply {
                background = Ui.rounded(this@MainActivity, RTheme.alpha(pal.accent, 0.16f), 18, RTheme.alpha(pal.accent, 0.6f))
                setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8))
                setOnClickListener { Ui.bounce(it); sendCommand(cmd) }
            }
            chips.addView(chip, Ui.lp(Ui.WRAP, Ui.WRAP).apply { marginEnd = Ui.dp(this@MainActivity, 8) })
        }
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) }
        content.addView(hs, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 8) })

        // লেখার বক্স — রত্নাকে লিখে বলুন (প্রশ্ন, কোড, ছবি বানানো, ফোনের কাজ…)
        val inRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(this@MainActivity, RTheme.alpha(Color.WHITE, 0.08f), 26, RTheme.alpha(pal.accent2, 0.5f))
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 2), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 2))
        }
        input = EditText(this).apply {
            hint = "রত্নাকে লিখে বলুন…"
            setHintTextColor(RTheme.alpha(Color.WHITE, 0.4f))
            setTextColor(Color.WHITE)
            textSize = 15f
            background = null
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(0, Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 10))
            setOnFocusChangeListener { v, f ->
                RatnaAccess.userTyping = f          // লাইভ চললেও কীবোর্ড আসতে দাও
                RatnaAccess.instance?.applyKeyboardPolicy()
                if (f) v.postDelayed({
                    (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(v, 0)
                }, 180)
            }
        }
        inRow.addView(input, Ui.lp(0, Ui.WRAP, 1f))
        val sendBtn = IconView(this).apply {
            kind = IconView.Kind.SEND
            background = Ui.rounded(this@MainActivity, pal.accent, 22)
            setOnClickListener { Ui.bounce(it); sendTyped() }
        }
        inRow.addView(sendBtn, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)))
        content.addView(inRow, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 8) })

        // নিচের সারি
        val bottom = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        muteBtn = IconView(this).apply {
            kind = IconView.Kind.MIC
            background = Ui.rounded(this@MainActivity, RTheme.alpha(Color.WHITE, 0.08f), 30, RTheme.alpha(pal.accent2, 0.6f))
            setOnClickListener { Ui.bounce(it); RatnaLiveService.instance?.toggleMute() }
        }
        bottom.addView(muteBtn, Ui.lp(Ui.dp(this, 58), Ui.dp(this, 58)))
        mainBtn = Ui.text(this, "লাইভ শুরু করো", 17f, Color.WHITE, true, Gravity.CENTER).apply {
            setOnClickListener { Ui.bounce(it); toggleLive() }
        }
        bottom.addView(mainBtn, Ui.lp(0, Ui.dp(this, 58), 1f).apply { marginStart = Ui.dp(this@MainActivity, 12) })
        content.addView(bottom, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 10) })

        setContentView(root)
        styleMainBtn(false)
    }

    private fun styleMainBtn(live: Boolean) {
        val g = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            if (live) intArrayOf(Color.parseColor("#C62828"), Color.parseColor("#FF5252")) else intArrayOf(pal.accent, RTheme.mix(pal.accent, pal.accent2, 0.6f))
        ).apply { cornerRadius = Ui.dpf(this@MainActivity, 29f) }
        mainBtn.background = g
        mainBtn.text = if (live) "বন্ধ করো" else "লাইভ শুরু করো"
    }

    // ---------------- লাইভ নিয়ন্ত্রণ ----------------
    private fun toggleLive() {
        if (RatnaLiveService.instance != null) RatnaLiveService.stop(this) else startLive(null)
    }

    private fun onOrbTap() {
        val s = RatnaLiveService.instance
        if (s == null) startLive(null)
        else if (RatnaState.phase == RatnaState.Phase.SPEAKING) s.interrupt() else s.toggleMute()
    }

    private fun sendCommand(cmd: String) {
        addBubble(0, cmd)
        val s = RatnaLiveService.instance
        if (s != null) s.pushText(cmd) else startLive(cmd)
    }

    private fun startLive(text: String?) {
        if (Prefs.apiKey(this).isBlank()) {
            Toast.makeText(this, "আগে সেটিংসে Gemini API Key দিন", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, SettingsActivity::class.java))
            return
        }
        if (!granted(Manifest.permission.RECORD_AUDIO)) {
            pendingStart = true; pendingText = text
            perms.launch(allRuntimePerms())
            return
        }
        RatnaLiveService.start(this, text)
    }

    // ---------------- স্ট্যাটাস ----------------
    override fun onPhase(phase: RatnaState.Phase, text: String) {
        val live = phase != RatnaState.Phase.OFF && phase != RatnaState.Phase.ERROR
        styleMainBtn(live)
        muteBtn.kind = if (phase == RatnaState.Phase.MUTED) IconView.Kind.MIC_OFF else IconView.Kind.MIC
        muteBtn.tint = if (phase == RatnaState.Phase.MUTED) Color.parseColor("#FF6B6B") else Color.WHITE
        statusTv.text = when (phase) {
            RatnaState.Phase.OFF -> "বন্ধ আছে"
            RatnaState.Phase.CONNECTING -> "সংযোগ হচ্ছে..."
            RatnaState.Phase.LISTENING -> "শুনছি — বলুন"
            RatnaState.Phase.THINKING -> "ভাবছি..."
            RatnaState.Phase.SPEAKING -> "রত্না বলছে (ছুঁয়ে থামান)"
            RatnaState.Phase.MUTED -> "মাইক বন্ধ (ছুঁয়ে চালু করুন)"
            RatnaState.Phase.ERROR -> text.ifEmpty { "সমস্যা হয়েছে" }
        }
        if (phase == RatnaState.Phase.ERROR && text.isNotEmpty()) caption.text = text
        if (phase == RatnaState.Phase.OFF) caption.text = ""
    }

    override fun onStream(who: Int, text: String) {
        if (who != 2) caption.text = text
        var tv = cur[who]
        if (tv == null) { tv = addBubble(who, text); cur[who] = tv } else tv.text = text
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onCommit(who: Int) { cur[who] = null }

    private fun scrollDown() { scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }

    private fun sendTyped() {
        val t = input.text.toString().trim()
        if (t.isEmpty()) return
        if (Prefs.apiKey(this).isBlank()) {
            Toast.makeText(this, "আগে সেটিংসে Gemini API Key দিন", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, SettingsActivity::class.java))
            return
        }
        if (ChatEngine.busy) { Toast.makeText(this, "আগের উত্তর এখনো আসছে…", Toast.LENGTH_SHORT).show(); return }
        input.setText("")
        addBubble(0, t)
        ChatStore.add(this, "user", t, notify = false)
        showThinking()
        scrollDown()
        ChatEngine.runAsync(this) { err ->
            removeThinking()
            if (err != null) { addBubble(2, err); scrollDown() }
        }
    }

    private fun showThinking() { if (thinking == null) thinking = addBubble(1, "…") }
    private fun removeThinking() { thinking?.let { chat.removeView(it) }; thinking = null }

    /** সংরক্ষিত বার্তা (ভয়েস/টেক্সট/ছবি) বুদবুদে দেখানো */
    private fun addMessage(m: ChatStore.Msg) {
        val mine = m.role == "user"
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 8))
            background = Ui.rounded(this@MainActivity,
                if (mine) RTheme.alpha(pal.accent2, 0.20f) else RTheme.alpha(pal.accent, 0.22f), 16,
                RTheme.alpha(if (mine) pal.accent2 else pal.accent, 0.5f))
        }
        if (m.image != null) {
            val iv = ImageView(this).apply {
                adjustViewBounds = true
                maxHeight = Ui.dp(this@MainActivity, 320)
                scaleType = ImageView.ScaleType.FIT_CENTER
                try {
                    val o = BitmapFactory.Options().apply { inSampleSize = 2 }
                    setImageBitmap(BitmapFactory.decodeFile(m.image, o))
                } catch (_: Throwable) { }
                setOnClickListener {
                    val u = m.uri
                    if (u == null) Toast.makeText(this@MainActivity, "ছবিটি অ্যাপের ভেতরে সেভ আছে", Toast.LENGTH_SHORT).show()
                    else try {
                        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(u), "image/*")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    } catch (_: Exception) { Toast.makeText(this@MainActivity, "গ্যালারিতে Pictures/Ratna ফোল্ডারে আছে", Toast.LENGTH_SHORT).show() }
                }
            }
            box.addView(iv, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        if (m.text.isNotBlank()) {
            box.addView(if (mine) Ui.text(this, m.text, 15f, Color.WHITE) else Md.render(this, m.text, Color.WHITE),
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        box.setOnLongClickListener {
            if (m.text.isNotBlank()) { Md.copy(this, m.text); Toast.makeText(this, "কপি হয়েছে", Toast.LENGTH_SHORT).show() }
            true
        }
        val lp = Ui.lp(if (mine) Ui.WRAP else Ui.MATCH, Ui.WRAP).apply {
            topMargin = Ui.dp(this@MainActivity, 5)
            gravity = if (mine) Gravity.END else Gravity.START
        }
        chat.addView(box, lp)
        while (chat.childCount > 80) chat.removeViewAt(0)
    }

    private fun reloadHistory() {
        chat.removeAllViews()
        for (i in cur.indices) cur[i] = null
        thinking = null
        addBubble(2, "রত্না প্রস্তুত। নিচে লিখুন, অথবা বোতাম চেপে কথা বলুন। সব কথা মনে থাকবে।")
        ChatStore.all(this).takeLast(40).forEach { addMessage(it) }
        if (ChatEngine.busy) showThinking()
        scrollDown()
    }

    private fun addBubble(who: Int, text: String): TextView {
        val mine = who == 0
        val sys = who == 2
        val tv = Ui.text(this, text, if (sys) 12f else 15f,
            if (sys) RTheme.alpha(Color.WHITE, 0.55f) else Color.WHITE).apply {
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 8))
            if (!sys) background = Ui.rounded(this@MainActivity,
                if (mine) RTheme.alpha(pal.accent2, 0.20f) else RTheme.alpha(pal.accent, 0.22f), 16,
                RTheme.alpha(if (mine) pal.accent2 else pal.accent, 0.5f))
        }
        val lp = Ui.lp(Ui.WRAP, Ui.WRAP).apply {
            topMargin = Ui.dp(this@MainActivity, 5)
            gravity = if (mine) Gravity.END else Gravity.START
        }
        chat.addView(tv, lp)
        while (chat.childCount > 60) chat.removeViewAt(0)
        return tv
    }

    // ---------------- জীবনচক্র ----------------
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        RatnaState.add(this)
        if (Prefs.wakeWord(this) && !RatnaWakeService.isRunning() && granted(Manifest.permission.RECORD_AUDIO)) RatnaWakeService.start(this)
        if (intent?.getBooleanExtra("wake", false) == true) {
            intent.removeExtra("wake")
            if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
            RatnaLiveService.start(this, "ব্যবহারকারী তোমাকে 'হে রত্না' বলে ডেকেছে। এক-দুই শব্দে সাড়া দাও, যেমন 'জি, বলুন'।")
        }
        ChatStore.listener = storeListener
        ChatEngine.onPartial = { t ->
            thinking?.let { tv -> tv.text = if (t.isBlank()) "…" else t; scrollDown() }
        }
        reloadHistory()
        onPhase(RatnaState.phase, RatnaState.status)
    }
    override fun onStop() {
        RatnaState.remove(this)
        if (ChatStore.listener === storeListener) ChatStore.listener = null
        ChatEngine.onPartial = null
        RatnaAccess.userTyping = false
        RatnaAccess.instance?.applyKeyboardPolicy()
        super.onStop()
    }
    override fun onResume() { super.onResume(); refreshBanner(); avatar3d?.start() }
    override fun onPause() { avatar3d?.stop(); super.onPause() }
    override fun onDestroy() { avatar3d?.destroy(); super.onDestroy() }

    private fun refreshBanner() {
        val msg = when {
            Prefs.apiKey(this).isBlank() -> "সেটিংসে Gemini API Key দিন (ছুঁয়ে খুলুন)"
            RatnaAccess.instance == null -> "ফোন কন্ট্রোল চালু করুন — সেটিংস > ফোন কন্ট্রোল"
            !granted(Manifest.permission.RECORD_AUDIO) -> "মাইক্রোফোনের অনুমতি দিন"
            else -> ""
        }
        banner.text = msg
        banner.visibility = if (msg.isEmpty()) View.GONE else View.VISIBLE
    }
}
