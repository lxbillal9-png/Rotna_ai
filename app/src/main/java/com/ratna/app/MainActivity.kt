package com.ratna.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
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

/** মূল স্ক্রিন: অর্ব + লাইভ ক্যাপশন + ট্রান্সক্রিপ্ট। কোনো টেক্সট-বক্স নেই, তাই কীবোর্ড আসে না। */
class MainActivity : AppCompatActivity(), RatnaState.Listener {

    private lateinit var pal: RTheme.Palette
    private lateinit var orb: OrbView
    private lateinit var titleTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var caption: TextView
    private lateinit var banner: TextView
    private lateinit var chat: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var mainBtn: TextView
    private lateinit var muteBtn: IconView
    private val cur = arrayOfNulls<TextView>(3)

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
        addBubble(2, "রত্না প্রস্তুত। নিচের বোতাম চাপলেই কথা বলা যাবে।")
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
            content.setPadding(Ui.dp(this, 18) + b.left, b.top + Ui.dp(this, 6), Ui.dp(this, 18) + b.right, b.bottom + Ui.dp(this, 10))
            ins
        }

        // উপরের সারি
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        // রত্নার মুখ — অ্যাপের মূল লোগো (গোল অবতার)
        val avatar = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ratna_avatar)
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
        content.addView(orb, Ui.lp(Ui.MATCH, 0, 1.25f).apply { topMargin = Ui.dp(this@MainActivity, 4) })

        caption = Ui.text(this, "", 17f, Color.WHITE, false, Gravity.CENTER)
        caption.minLines = 2; caption.maxLines = 3
        content.addView(caption, Ui.lp(Ui.MATCH, Ui.WRAP))

        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, Ui.dp(this@MainActivity, 4), 0, Ui.dp(this@MainActivity, 4)) }
        scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            background = Ui.rounded(this@MainActivity, RTheme.alpha(Color.BLACK, 0.28f), 20, RTheme.alpha(pal.accent2, 0.18f))
            setPadding(Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 10), 0)
            addView(chat)
        }
        content.addView(scroll, Ui.lp(Ui.MATCH, 0, 0.8f).apply { topMargin = Ui.dp(this@MainActivity, 6) })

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
    override fun onStart() { super.onStart(); RatnaState.add(this); onPhase(RatnaState.phase, RatnaState.status) }
    override fun onStop() { RatnaState.remove(this); super.onStop() }
    override fun onResume() { super.onResume(); refreshBanner() }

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
