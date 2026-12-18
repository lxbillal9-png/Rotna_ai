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
        /** লাইভ কথা মোছা/নতুন কথোপকথন — স্ক্রিন নতুন করে আঁকা */
        override fun onReset() { reloadHistory() }
    }

    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (pendingStart) { pendingStart = false; startLive(pendingText) }
        refreshBanner()
    }
    private var pendingStart = false
    private var pendingText: String? = null

    // ছবি বুঝে বলা: gallery থেকে ছবি বেছে দিলে Gemini vision-এ পাঠানো হয় (একই API key)
    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) describeImage(uri)
    }

    private fun describeImage(uri: Uri) {
        Thread {
            val path = try {
                val dir = java.io.File(filesDir, "images").apply { mkdirs() }
                val f = java.io.File(dir, "user_" + System.currentTimeMillis() + ".jpg")
                val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                if (bmp == null) null else {
                    val scale = minOf(1f, 1024f / maxOf(bmp.width, bmp.height))
                    val out = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(
                        bmp, (bmp.width * scale).toInt().coerceAtLeast(1),
                        (bmp.height * scale).toInt().coerceAtLeast(1), true) else bmp
                    f.outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
                    f.absolutePath
                }
            } catch (_: Throwable) { null }
            runOnUiThread {
                if (path == null) {
                    Toast.makeText(this, "ছবিটা পড়া গেল না, আরেকটা ছবি দাও", Toast.LENGTH_LONG).show()
                } else {
                    val q = input.text.toString().trim()
                        .ifEmpty { "এই ছবিতে কী আছে? বাংলায় বুঝিয়ে বলো, লেখা থাকলে পড়ে শোনাও।" }
                    input.setText("")
                    ChatStore.add(this, "user", q, image = path, notify = true)
                    showThinking()
                    ChatEngine.runAsync(this) { err ->
                        removeThinking()
                        if (err != null) { addBubble(2, err); scrollDown() }
                    }
                }
            }
        }.apply { name = "Ratna-Image"; isDaemon = true; start() }
    }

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
        root.addView(HudBackgroundView(this).also { it.usePalette(Neon.palette) }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false; clipToPadding = false      // ঢেউ কিনারার বাইরেও আঁকা যাবে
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
        val avatarBox = FrameLayout(this)
        avatarBox.addView(View(this).apply { background = NeonRing(this@MainActivity, oval = true, strokeDp = 2.2f, glowDp = 3f) },
            FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        val avatar = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ratna_face)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) { outline.setOval(0, 0, view.width, view.height) }
            }
            contentDescription = "রত্না"
        }
        avatarBox.addView(avatar, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH).apply {
            val m = Ui.dp(this@MainActivity, 6); setMargins(m, m, m, m)
        })
        top.addView(avatarBox, Ui.lp(Ui.dp(this, 54), Ui.dp(this, 54)).apply { marginEnd = Ui.dp(this@MainActivity, 10) })
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleTv = Ui.text(this, "রত্না", 26f, Color.WHITE, true)
        titleTv.letterSpacing = 0.12f
        statusTv = Ui.text(this, "বন্ধ আছে", 12f, Neon.cyan)
        val statusRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        statusRow.addView(statusTv)
        statusRow.addView(MiniBarsView(this), Ui.lp(Ui.dp(this, 22), Ui.dp(this, 14)).apply { marginStart = Ui.dp(this@MainActivity, 6) })
        tcol.addView(titleTv); tcol.addView(statusRow)
        top.addView(tcol, Ui.lp(0, Ui.WRAP, 1f))
        content.addView(top)

        banner = Ui.text(this, "", 13f, Color.WHITE, false, Gravity.CENTER).apply {
            background = Ui.rounded(this@MainActivity, RTheme.alpha(pal.gold, 0.14f), 16, RTheme.alpha(pal.gold, 0.7f))
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 9), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 9))
            visibility = View.GONE
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }
        content.addView(banner, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 8) })

        // ---- হিরো সারি: বামে চারটি মেনু কার্ড, ডানে বড় গোল রত্না অবতার (নিয়ন ফ্রেমে) ----
        orb = OrbView(this)
        orb.palette = Neon.palette
        orb.setOnClickListener { onOrbTap() }
        orb.setOnLongClickListener { if (RatnaLiveService.instance != null) { RatnaLiveService.stop(this); true } else false }

        fun menuCard(icon: IconView.Kind, en: String, bn: String, accent: Int, go: () -> Unit): LinearLayout {
            val card = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = NeonRing(this@MainActivity, oval = false, radiusDp = 14f, strokeDp = 1.4f, glowDp = 3f,
                    fill = RTheme.alpha(accent, 0.10f), colors = intArrayOf(accent, RTheme.alpha(accent, 0.55f)))
                setPadding(Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 6), 0)
                isClickable = true
                contentDescription = "$en $bn"
                setOnClickListener { Ui.bounce(it); go() }
            }
            card.addView(IconView(this).apply { kind = icon; tint = accent }, Ui.lp(Ui.dp(this, 30), Ui.dp(this, 30)))
            val tc = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@MainActivity, 4), 0, 0, 0)
            }
            tc.addView(Ui.text(this, en, 12.5f, Color.WHITE, true).apply {
                letterSpacing = 0.04f; maxLines = 1
                // ছোট স্ক্রিনে লেখা কেটে না গিয়ে ছোট হয়ে বসবে
                setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            })
            tc.addView(Ui.text(this, bn, 11f, RTheme.alpha(Color.WHITE, 0.65f)).apply { maxLines = 1 })
            card.addView(tc, Ui.lp(0, Ui.WRAP, 1f))
            return card
        }
        val cMemory = menuCard(IconView.Kind.MEMORY, "MEMORY", "মেমোরি", Neon.cyan) {
            startActivity(Intent(this, AgentCenterActivity::class.java).putExtra("page", "memory"))
        }
        val cSkills = menuCard(IconView.Kind.SKILLS, "SKILLS", "স্কিলস", Color.parseColor("#3DFF7A")) {
            startActivity(Intent(this, SkillsActivity::class.java))
        }
        val cChar = menuCard(IconView.Kind.CHARACTER, "CHARACTER", "চরিত্র", Color.parseColor("#FF4D5E")) {
            startActivity(Intent(this, SettingsActivity::class.java).putExtra("goto", "character"))
        }
        val cSet = menuCard(IconView.Kind.GEAR, "SETTINGS", "সেটিংস", Neon.purple) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        val cardList = listOf(cMemory, cSkills, cChar, cSet)
        val menuCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        cardList.forEachIndexed { i, c ->
            menuCol.addView(c, Ui.lp(Ui.MATCH, 0, 1f).apply { if (i > 0) topMargin = Ui.dp(this@MainActivity, 8) })
        }

        // অবতার ফ্রেম: গোল অবতার + দুই পাশে অডিও ঢেউ + নিচে "রত্না কথা বলছে…" পিল
        val panel = FrameLayout(this).apply {
            clipChildren = false; clipToPadding = false
            background = NeonRing(this@MainActivity, oval = false, radiusDp = 20f, strokeDp = 1.6f, glowDp = 4f,
                fill = RTheme.alpha(Color.parseColor("#05030F"), 0.55f))
        }
        val wave = WaveRadiationView(this)
        panel.addView(wave, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        panel.addView(orb, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        caption = Ui.text(this, "", 11.5f, Color.WHITE, false, Gravity.CENTER).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            background = NeonRing(this@MainActivity, oval = false, radiusDp = 16f, strokeDp = 1.1f, glow = false,
                fill = RTheme.alpha(Color.BLACK, 0.55f),
                colors = intArrayOf(RTheme.alpha(Neon.cyan, 0.7f), RTheme.alpha(Neon.purple, 0.7f)))
            setPadding(Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 5))
            visibility = View.GONE
        }
        panel.addView(caption, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            val m = Ui.dp(this@MainActivity, 10); setMargins(m, 0, m, m)
        })
        // অবতারকে ফ্রেমের মাপ অনুযায়ী বর্গাকার রাখা (ছোট/বড় স্ক্রিনে একই অনুপাত); ঢেউ একই উচ্চতায়
        panel.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val pw = r - l; val ph = b - t
            if (pw <= 0 || ph <= 0) return@addOnLayoutChangeListener
            val m = Ui.dp(this, 14)
            val pill = Ui.dp(this, 34)
            val sz = minOf(pw - 2 * m, ph - 2 * m - pill).coerceAtLeast(Ui.dp(this, 48))
            val tm = (m + (ph - 2 * m - pill - sz) / 2).coerceAtLeast(0)
            val olp = orb.layoutParams as FrameLayout.LayoutParams
            val wlp = wave.layoutParams as FrameLayout.LayoutParams
            if (olp.width != sz || olp.height != sz || olp.topMargin != tm || wlp.height != sz || wlp.topMargin != tm) {
                olp.width = sz; olp.height = sz; olp.topMargin = tm; olp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                wlp.width = Ui.MATCH; wlp.height = sz; wlp.topMargin = tm; wlp.gravity = Gravity.TOP
                panel.post { orb.layoutParams = olp; wave.layoutParams = wlp }
            }
        }

        val heroRow = LinearLayout(this).apply { clipChildren = false; clipToPadding = false }
        heroRow.addView(menuCol, Ui.lp(0, Ui.MATCH, 0.86f))
        heroRow.addView(panel, Ui.lp(0, Ui.MATCH, 1f).apply { marginStart = Ui.dp(this@MainActivity, 18) })
        orbHolder = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        orbHolder.addView(heroRow, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        val links = MenuLinksView(this, menuCol, cardList,
            listOf(Neon.cyan, Color.parseColor("#3DFF7A"), Color.parseColor("#FF4D5E"), Neon.purple), panel)
        orbHolder.addView(links, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        heroRow.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> links.invalidate() }
        content.addView(orbHolder, Ui.lp(Ui.MATCH, 0, 1.0f).apply { topMargin = Ui.dp(this@MainActivity, 10) })

        // ---- চ্যাট উইন্ডো (নিয়ন বর্ডার) ----
        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, Ui.dp(this@MainActivity, 4), 0, Ui.dp(this@MainActivity, 4)) }
        scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(Ui.dp(this@MainActivity, 6), 0, Ui.dp(this@MainActivity, 6), 0)
            addView(chat)
        }
        val chatBox = FrameLayout(this).apply {
            background = NeonRing(this@MainActivity, oval = false, radiusDp = 20f, strokeDp = 1.4f, glowDp = 3f,
                fill = RTheme.alpha(Color.parseColor("#06030F"), 0.62f))
            setPadding(Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 12))
        }
        chatBox.addView(scroll, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        content.addView(chatBox, Ui.lp(Ui.MATCH, 0, 1.3f).apply { topMargin = Ui.dp(this@MainActivity, 10) })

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
                background = NeonRing(this@MainActivity, oval = false, radiusDp = 18f, strokeDp = 1.2f, fill = RTheme.alpha(Color.WHITE, 0.05f), glow = false,
                    colors = intArrayOf(RTheme.alpha(Neon.cyan, 0.75f), RTheme.alpha(Neon.purple, 0.75f)))
                setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8))
                setOnClickListener { Ui.bounce(it); sendCommand(cmd) }
            }
            chips.addView(chip, Ui.lp(Ui.WRAP, Ui.WRAP).apply { marginEnd = Ui.dp(this@MainActivity, 8) })
        }
        // ইসলামিক লাইব্রেরি (V40) — বিদ্যমান চিপ-সারিতেই একটি চিপ, ডিজাইন অপরিবর্তিত
        val islamicChip = Ui.text(this, "ইসলামিক লাইব্রেরি", 13f, Color.WHITE).apply {
            background = NeonRing(this@MainActivity, oval = false, radiusDp = 18f, strokeDp = 1.2f, fill = RTheme.alpha(Color.WHITE, 0.05f), glow = false,
                colors = intArrayOf(RTheme.alpha(Neon.cyan, 0.75f), RTheme.alpha(Neon.purple, 0.75f)))
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8))
            setOnClickListener { Ui.bounce(it); startActivity(Intent(this@MainActivity, IslamicLibraryActivity::class.java)) }
        }
        chips.addView(islamicChip, Ui.lp(Ui.WRAP, Ui.WRAP).apply { marginEnd = Ui.dp(this@MainActivity, 8) })
        // ছবি বুঝে বলা — একই চিপ-সারিতে
        val imageChip = Ui.text(this, "ছবি দেখাও", 13f, Color.WHITE).apply {
            background = NeonRing(this@MainActivity, oval = false, radiusDp = 18f, strokeDp = 1.2f, fill = RTheme.alpha(Color.WHITE, 0.05f), glow = false,
                colors = intArrayOf(RTheme.alpha(Neon.cyan, 0.75f), RTheme.alpha(Neon.purple, 0.75f)))
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8))
            setOnClickListener { Ui.bounce(it); pickImage.launch("image/*") }
        }
        chips.addView(imageChip, Ui.lp(Ui.WRAP, Ui.WRAP).apply { marginEnd = Ui.dp(this@MainActivity, 8) })
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) }
        content.addView(hs, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 8) })

        // লেখার বক্স — রত্নাকে লিখে বলুন (প্রশ্ন, কোড, ছবি বানানো, ফোনের কাজ…)
        val inRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = NeonRing(this@MainActivity, oval = false, radiusDp = 26f, strokeDp = 1.6f, glowDp = 3f, fill = RTheme.alpha(Color.parseColor("#0A0614"), 0.85f))
            setPadding(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 4))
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
            tint = Neon.pink
            setOnClickListener { Ui.bounce(it); sendTyped() }
        }
        inRow.addView(sendBtn, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)))
        content.addView(inRow, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 8) })

        // নিচের সারি
        val bottom = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        muteBtn = IconView(this).apply {
            kind = IconView.Kind.MIC
            tint = Neon.cyan
            background = NeonRing(this@MainActivity, oval = true, strokeDp = 2.2f, glowDp = 5f, fill = RTheme.alpha(Color.BLACK, 0.4f),
                colors = intArrayOf(Neon.cyan, Color.parseColor("#4D7CFF")))
            setOnClickListener { Ui.bounce(it); RatnaLiveService.instance?.toggleMute() }
        }
        bottom.addView(muteBtn, Ui.lp(Ui.dp(this, 64), Ui.dp(this, 64)))
        mainBtn = NeonLiveButton(this).apply {
            text = "লাইভ শুরু করো"
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setOnClickListener { Ui.bounce(it); toggleLive() }
        }
        bottom.addView(mainBtn, Ui.lp(0, Ui.dp(this, 66), 1f).apply { marginStart = Ui.dp(this@MainActivity, 6) })
        content.addView(bottom, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(this@MainActivity, 10) })

        setContentView(root)
        styleMainBtn(false)
    }

    private fun styleMainBtn(live: Boolean) {
        (mainBtn as? NeonLiveButton)?.live = live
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
        muteBtn.tint = if (phase == RatnaState.Phase.MUTED) Color.parseColor("#FF6B6B") else Neon.cyan
        val online = Net.online(this)
        statusTv.text = when (phase) {
            RatnaState.Phase.OFF -> if (online) "অনলাইন (Online) • লাইভ বন্ধ" else "অফলাইন (Offline)"
            RatnaState.Phase.CONNECTING -> "সংযোগ হচ্ছে..."
            RatnaState.Phase.LISTENING -> "সংযুক্ত • অনলাইন (Online)"
            RatnaState.Phase.THINKING -> "ভাবছি..."
            RatnaState.Phase.SPEAKING -> "রত্না বলছে (ছুঁয়ে থামান)"
            RatnaState.Phase.MUTED -> "মাইক বন্ধ (ছুঁয়ে চালু করুন)"
            RatnaState.Phase.ERROR -> text.ifEmpty { "সমস্যা হয়েছে" }
        }
        statusTv.setTextColor(when {
            phase == RatnaState.Phase.ERROR -> Color.parseColor("#FF8A80")
            phase == RatnaState.Phase.CONNECTING || phase == RatnaState.Phase.MUTED -> Neon.cyan
            online -> Color.parseColor("#69F0AE")
            else -> Neon.cyan
        })
        // অবতারের নিচের পিল: কথোপকথনের লেখা না থাকলে অবস্থার সংক্ষিপ্ত বার্তা
        setCaption(when (phase) {
            RatnaState.Phase.SPEAKING -> "রত্না কথা বলছে…"
            RatnaState.Phase.LISTENING -> "শুনছি…"
            RatnaState.Phase.THINKING -> "ভাবছি…"
            RatnaState.Phase.ERROR -> text
            else -> ""
        })
    }

    private fun setCaption(t: String) {
        caption.text = t
        caption.visibility = if (t.isBlank()) View.GONE else View.VISIBLE
    }

    override fun onStream(who: Int, text: String) {
        if (who != 2) setCaption(text)
        var tv = cur[who]
        if (tv == null) { tv = addBubble(who, text); cur[who] = tv } else tv.text = text
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onCommit(who: Int) { cur[who] = null }

    private fun scrollDown() { scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }

    private fun sendTyped() {
        val t = input.text.toString().trim()
        if (t.isEmpty()) return
        // রিমাইন্ডার ("১০ মিনিট পর মনে করিয়ে দাও") — স্থানীয়ভাবে, ইন্টারনেট ছাড়াই
        val remReply = AgentLocal.handle(this, t)
        if (remReply != null) {
            input.setText("")
            addBubble(0, t)
            ChatStore.add(this, "user", t, notify = false)
            ChatStore.add(this, "model", remReply, notify = true)
            scrollDown()
            return
        }
        // দৈনন্দিন যত্ন/নামাজ/হিসাব/briefing — লোকাল, AI লাগে না
        val dailyReply = DailyFeatures.handle(this, t)
        if (dailyReply != null) {
            input.setText("")
            addBubble(0, t)
            ChatStore.add(this, "user", t, notify = false)
            ChatStore.add(this, "model", dailyReply, notify = true)
            scrollDown()
            return
        }
        // ইসলামিক কমান্ড (সূরা পড়ো/হাদিস শোনাও/পড়া বন্ধ) — লোকাল, AI লাগে না
        val islamicReply = IslamicCommands.handle(this, t)
        if (islamicReply != null) {
            input.setText("")
            addBubble(0, t)
            ChatStore.add(this, "user", t, notify = false)
            ChatStore.add(this, "model", islamicReply, notify = true)
            scrollDown()
            return
        }
        if (ChatEngine.busy || BanglishEngine.busy) { Toast.makeText(this, "আগের উত্তর এখনো আসছে…", Toast.LENGTH_SHORT).show(); return }
        input.setText("")
        addBubble(0, t)
        ChatStore.add(this, "user", t, notify = false)
        showThinking()
        scrollDown()
        // Banglish/মিশ্র ভাষা: আগে স্থানীয় ইঞ্জিন (অফলাইনেও চলে); নিশ্চিত না হলে null → আগের মতো AI পথে
        val offline = Prefs.offlineMode(this) || !Net.online(this)
        BanglishEngine.process(this, t, offline) { reply ->
            if (reply != null) {
                removeThinking()
                ChatStore.add(this, "model", reply, notify = true)
                scrollDown()
            } else {
                ChatEngine.runAsync(this) { err ->
                    removeThinking()
                    if (err != null) { addBubble(2, err); scrollDown() }
                }
            }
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
                if (mine) RTheme.alpha(Neon.cyan, 0.16f) else RTheme.alpha(Neon.purple, 0.20f), 16,
                RTheme.alpha(if (mine) Neon.cyan else Neon.purple, 0.5f))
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
                if (mine) RTheme.alpha(Neon.cyan, 0.16f) else RTheme.alpha(Neon.purple, 0.20f), 16,
                RTheme.alpha(if (mine) Neon.cyan else Neon.purple, 0.5f))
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
        // স্কিলস পাতা থেকে আসা কাজ (কমান্ড পাঠানো / ছবি বাছা)
        intent?.getStringExtra("run_cmd")?.let { cmd ->
            intent.removeExtra("run_cmd")
            if (cmd.isNotBlank()) window.decorView.post { sendCommand(cmd) }
        }
        if (intent?.getStringExtra("pick_image") != null) {
            intent.removeExtra("pick_image")
            window.decorView.post { pickImage.launch("image/*") }
        }
    }
    override fun onStop() {
        RatnaState.remove(this)
        if (ChatStore.listener === storeListener) ChatStore.listener = null
        ChatEngine.onPartial = null
        RatnaAccess.userTyping = false
        RatnaAccess.instance?.applyKeyboardPolicy()
        super.onStop()
    }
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
