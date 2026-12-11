package com.ratna.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** "রত্ন-ভল্ট" সেটিংস — মূল স্ক্রিন থেকে আলাদা নিজস্ব থিম। এখানেও কোনো টেক্সট-বক্স নেই। */
class SettingsActivity : AppCompatActivity() {

    /** কাটা-রত্নের ফ্যাসেট-প্যাটার্নের পটভূমি */
    class VaultBg @JvmOverloads constructor(ctx: Context, a: AttributeSet? = null) : View(ctx, a) {
        private val pal = RTheme.current(ctx)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            p.style = Paint.Style.FILL
            p.shader = android.graphics.LinearGradient(0f, 0f, w, h, pal.bg2, pal.bg1, android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p); p.shader = null
            val rnd = java.util.Random(7)
            for (i in 0 until 14) {
                path.reset()
                val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h; val s = w * (0.25f + rnd.nextFloat() * 0.4f)
                path.moveTo(x, y); path.lineTo(x + s, y + s * 0.3f); path.lineTo(x + s * 0.4f, y + s); path.close()
                p.color = RTheme.alpha(if (i % 2 == 0) pal.accent else pal.accent2, 0.035f)
                c.drawPath(path, p)
            }
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f
            for (i in 0 until 6) {
                p.color = RTheme.alpha(pal.gold, 0.05f)
                c.drawLine(0f, h * i / 6f, w, h * (i + 1) / 6f - h * 0.1f, p)
            }
        }
    }

    private lateinit var pal: RTheme.Palette
    private lateinit var body: LinearLayout
    private var keyStatus: String? = null

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { render() }
    private val pickVoice = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            Toast.makeText(this, "কণ্ঠ-নমুনা বিশ্লেষণ চলছে… একটু অপেক্ষা করুন", Toast.LENGTH_SHORT).show()
            VoiceEnroll.fromFile(this, uri) { ok, msg -> Toast.makeText(this, (if (ok) "✓ " else "✗ ") + msg, Toast.LENGTH_LONG).show(); render() }
        }
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        pal = RTheme.current(this)
        val root = FrameLayout(this)
        root.addView(VaultBg(this), FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            col.setPadding(b.left, b.top, b.right, b.bottom)
            ins
        }

        // হেডার
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(this@SettingsActivity, 14), Ui.dp(this@SettingsActivity, 10), Ui.dp(this@SettingsActivity, 18), Ui.dp(this@SettingsActivity, 8)) }
        val back = IconView(this).apply {
            kind = IconView.Kind.BACK
            setOnClickListener { finish() }
        }
        head.addView(back, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)))
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(Ui.text(this, "◆ রত্ন-ভল্ট", 22f, pal.gold, true))
        tcol.addView(Ui.text(this, "সেটিংস ও ক্ষমতা", 12f, RTheme.alpha(Color.WHITE, 0.6f)))
        head.addView(tcol)
        col.addView(head)

        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(this@SettingsActivity, 16), 0, Ui.dp(this@SettingsActivity, 16), Ui.dp(this@SettingsActivity, 30)) }
        col.addView(ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER; addView(body) }, Ui.lp(Ui.MATCH, 0, 1f))
        setContentView(root)
    }

    override fun onResume() { super.onResume(); render() }

    // ---------------- UI সাহায্যকারী ----------------
    private fun section(title: String, build: LinearLayout.() -> Unit) {
        body.addView(Ui.text(this, "◆  $title", 13f, pal.accent, true).apply {
            letterSpacing = 0.08f
            setPadding(Ui.dp(this@SettingsActivity, 6), Ui.dp(this@SettingsActivity, 20), 0, Ui.dp(this@SettingsActivity, 8))
        })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@SettingsActivity, RTheme.alpha(Color.WHITE, 0.055f), 24, RTheme.alpha(pal.accent, 0.28f))
            setPadding(Ui.dp(this@SettingsActivity, 6), Ui.dp(this@SettingsActivity, 4), Ui.dp(this@SettingsActivity, 6), Ui.dp(this@SettingsActivity, 4))
        }
        card.build()
        body.addView(card)
    }

    private fun LinearLayout.row(title: String, sub: String? = null, right: View? = null, onClick: (() -> Unit)? = null) {
        val r = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 12), Ui.dp(context, 12), Ui.dp(context, 12), Ui.dp(context, 12))
            if (onClick != null) setOnClickListener { onClick() }
        }
        val t = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        t.addView(Ui.text(context, title, 15.5f, Color.WHITE))
        if (sub != null) t.addView(Ui.text(context, sub, 12f, RTheme.alpha(Color.WHITE, 0.55f)))
        r.addView(t, Ui.lp(0, Ui.WRAP, 1f))
        if (right != null) r.addView(right)
        addView(r)
    }

    private fun chip(ok: Boolean, yes: String = "চালু", no: String = "বন্ধ"): TextView =
        Ui.text(this, if (ok) "✓ $yes" else "✗ $no", 12f, if (ok) Color.parseColor("#69F0AE") else Color.parseColor("#FF8A80"), true).apply {
            setPadding(Ui.dp(context, 10), Ui.dp(context, 4), Ui.dp(context, 10), Ui.dp(context, 4))
            background = Ui.rounded(context, RTheme.alpha(if (ok) Color.parseColor("#69F0AE") else Color.parseColor("#FF8A80"), 0.12f), 12)
        }

    private fun LinearLayout.toggle(title: String, sub: String, value: Boolean, set: (Boolean) -> Unit) {
        val sw = GemSwitch(context).apply { checked = value; onChange = { set(it) } }
        row(title, sub, sw) { sw.performClick() }
    }

    private fun LinearLayout.value(text: String): TextView =
        Ui.text(context, "$text ›", 13f, pal.accent2, true)

    private fun LinearLayout.divider() {
        addView(View(context).apply { setBackgroundColor(RTheme.alpha(Color.WHITE, 0.06f)) },
            Ui.lp(Ui.MATCH, 1).apply { marginStart = Ui.dp(context, 12); marginEnd = Ui.dp(context, 12) })
    }

    // ---------------- পাতা ----------------
    private fun render() {
        body.removeAllViews()
        val key = Prefs.apiKey(this)

        section("AI API Settings") {
            row("API Key", keyStatus ?: if (key.isBlank()) "এখনো দেওয়া হয়নি" else "সেট আছে: ${key.take(6)}…${key.takeLast(4)}", chip(key.isNotBlank(), "আছে", "নেই")) { enterKey() }
            divider()
            row("Key লিখুন / পেস্ট করুন", "কীবোর্ড থেকে পেস্ট বা টাইপ করে, তারপর যাচাই করুন", value("বসাও")) { enterKey() }
            if (key.isNotBlank()) { divider(); row("চ্যাট ও ছবি পরীক্ষা করো", "কোথায় আটকাচ্ছে তা সোজা ভাষায় দেখায়", value("পরীক্ষা")) { runSelfTest() } }
            if (key.isNotBlank()) { divider(); row("Key ঠিক আছে কিনা দেখো", "Google-কে জিজ্ঞেস করে + চলার মতো মডেল খুঁজে নেয়", value("যাচাই")) { verifyKey(key) } }
            divider()
            row("Key কোথায় পাব?", "Google AI Studio (বিনামূল্যে শুরু করা যায়)", value("খোলো")) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
            }
            if (key.isNotBlank()) { divider(); row("Key মুছে ফেলো", null, value("মুছো")) { Prefs.setApiKey(this@SettingsActivity, ""); keyStatus = null; render() } }
            divider()
            val m = Prefs.model(this@SettingsActivity)
            row("লাইভ মডেল", if (m.isBlank()) "অটো (একটা না চললে পরেরটা চেষ্টা করে)" else m, value(if (m.isBlank()) "অটো" else "কাস্টম")) { chooseModel() }
            divider()
            val ork = Prefs.openRouterApiKey(this@SettingsActivity)
            row("OpenRouter Backup API", if (ork.isBlank()) "এখনো দেওয়া হয়নি" else "সেট আছে: ${ork.take(5)}…${ork.takeLast(4)}", chip(ork.isNotBlank(), "আছে", "নেই")) { enterOpenRouterKey() }
            divider()
            row("OpenRouter Model", Prefs.openRouterModel(this@SettingsActivity), value("বাছাই")) { chooseOpenRouterModel() }
            if (ork.isNotBlank()) {
                divider()
                row("OpenRouter Key মুছে ফেলো", null, value("মুছো")) {
                    Prefs.setOpenRouterApiKey(this@SettingsActivity, "")
                    render()
                }
            }
            divider()
            row("Auto fallback", "Gemini ব্যর্থ হলে OpenRouter চেষ্টা করবে", chip(true, "চালু", "বন্ধ")) { }
        }

        section("কণ্ঠ ও ব্যক্তিত্ব") {
            val v = Prefs.voice(this@SettingsActivity)
            row("কণ্ঠ", "৩০টি কণ্ঠ — বাছলেই নমুনা শোনাবে", value(v)) {
                val names = Prefs.ALL_VOICES
                GemDialog.choose(this@SettingsActivity, "কণ্ঠ বাছুন", names.map { it + "  —  " + (Prefs.VOICE_STYLE[it] ?: "") }, names.indexOf(v)) {
                    Prefs.setVoice(this@SettingsActivity, names[it]); render()
                    playDemo(names[it])
                }
            }
            divider()
            row("কণ্ঠের নমুনা শোনো", "বর্তমান কণ্ঠে একটা ছোট বার্তা", value("শোনো")) { playDemo(Prefs.voice(this@SettingsActivity)) }
            divider()
            row("ব্যক্তিত্ব", "কথার ধরন", value(Prefs.PERSONAS[Prefs.persona(this@SettingsActivity)].substringBefore(" ("))) {
                GemDialog.choose(this@SettingsActivity, "ব্যক্তিত্ব", Prefs.PERSONAS, Prefs.persona(this@SettingsActivity)) { Prefs.setPersona(this@SettingsActivity, it); render() }
            }
            divider()
            row("আমাকে ডাকবে", "রত্না আপনাকে যে নামে ডাকবে", value(Prefs.CALL_NAMES[Prefs.callName(this@SettingsActivity)])) {
                GemDialog.choose(this@SettingsActivity, "ডাকনাম", Prefs.CALL_NAMES, Prefs.callName(this@SettingsActivity)) { Prefs.setCallName(this@SettingsActivity, it); render() }
            }
            divider()
            toggle("ইন্টারনেট সার্চ", "খবর, আবহাওয়া, তাজা তথ্যের জন্য", Prefs.webSearch(this@SettingsActivity)) { Prefs.setWebSearch(this@SettingsActivity, it) }
        }

        section("অ্যাডমিন কণ্ঠ (বস বিলাল)") {
            val custom = VoiceProfileStore.isCustom(this@SettingsActivity)
            row("কণ্ঠ দিয়ে অ্যাডমিন চেনা", if (custom) "নিজের তৈরি নমুনা ব্যবহার হচ্ছে • সব ফোনের ভেতরে, অফলাইনে" else "অ্যাপের মূল অ্যাডমিন-নমুনা ব্যবহার হচ্ছে • সব ফোনের ভেতরে, অফলাইনে",
                chip(Prefs.voiceGate(this@SettingsActivity), "চালু", "বন্ধ"))
            divider()
            toggle("কণ্ঠ শনাক্তকরণ চালু", "বন্ধ করলে রত্না সবাইকে আগের মতোই একইভাবে গ্রহণ করবে", Prefs.voiceGate(this@SettingsActivity)) { Prefs.setVoiceGate(this@SettingsActivity, it) }
            divider()
            toggle("অচেনা কণ্ঠে সংবেদনশীল কাজ নয়", "অচেনা কেউ হলে ব্যক্তিগত তথ্য ও কল/এসএমএস/আনইনস্টলের মতো কাজ রত্না করবে না", Prefs.voiceRestrict(this@SettingsActivity)) { Prefs.setVoiceRestrict(this@SettingsActivity, it) }
            divider()
            row("নতুন কণ্ঠ-নমুনা (অডিও ফাইল)", "৩০–৬০ সেকেন্ডের পরিষ্কার রেকর্ডিং বাছুন (m4a, mp3, wav…)", value("বাছুন")) {
                GemDialog.confirm(this@SettingsActivity, "কণ্ঠ-নমুনা বদলাবেন?", "আগের অ্যাডমিন-প্রোফাইল বদলে যাবে। শুধু নিজের কণ্ঠের ফাইল দিন।", "ফাইল বাছো") { pickVoice.launch("audio/*") }
            }
            divider()
            row("মাইকে ৩০ সেকেন্ড রেকর্ড করো", "শান্ত জায়গায় স্বাভাবিকভাবে কথা বলুন (রত্না বন্ধ থাকতে হবে)", value("শুরু")) {
                GemDialog.confirm(this@SettingsActivity, "রেকর্ড শুরু?", "এখন থেকে ৩০ সেকেন্ড স্বাভাবিকভাবে কথা বলুন। আগের প্রোফাইল বদলে যাবে।", "শুরু করো") {
                    Toast.makeText(this@SettingsActivity, "রেকর্ড চলছে… ৩০ সেকেন্ড কথা বলুন", Toast.LENGTH_LONG).show()
                    VoiceEnroll.fromMic(this@SettingsActivity, 30) { ok, msg -> Toast.makeText(this@SettingsActivity, (if (ok) "✓ " else "✗ ") + msg, Toast.LENGTH_LONG).show(); render() }
                }
            }
            if (custom) {
                divider()
                row("মূল নমুনায় ফিরে যাও", "নিজের তৈরি প্রোফাইল বাদ দিয়ে অ্যাপের সঙ্গে আসা অ্যাডমিন-নমুনা", value("ফেরো")) {
                    val ok = VoiceProfileStore.resetToBundled(this@SettingsActivity)
                    Toast.makeText(this@SettingsActivity, if (ok) "মূল অ্যাডমিন-নমুনায় ফেরা হয়েছে" else "মূল নমুনা পাওয়া যায়নি", Toast.LENGTH_LONG).show()
                    render()
                }
            }
        }

        section("ফোন কন্ট্রোল ও অনুমতি") {
            row("ফোন কন্ট্রোল (Accessibility)", "ট্যাপ, স্ক্রল, টাইপ, স্ক্রিন পড়া — এটাই মূল চাবি", chip(RatnaAccess.instance != null)) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            divider()
            row("অন্য অ্যাপের উপরে দেখানো", "রত্না যেন পেছন থেকে অ্যাপ খুলতে পারে + ভাসমান অর্ব", chip(Settings.canDrawOverlays(this@SettingsActivity))) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            divider()
            val nl = NotificationManagerCompat.getEnabledListenerPackages(this@SettingsActivity).contains(packageName)
            row("নোটিফিকেশন অ্যাক্সেস", "নোটিফিকেশন পড়ার জন্য", chip(nl)) { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
            divider()
            val mic = granted(Manifest.permission.RECORD_AUDIO)
            val sms = granted(Manifest.permission.SEND_SMS)
            val con = granted(Manifest.permission.READ_CONTACTS)
            val cal = granted(Manifest.permission.CALL_PHONE)
            row("মাইক, এসএমএস, কন্টাক্ট, কল", "মাইক ${if (mic) "✓" else "✗"}  এসএমএস ${if (sms) "✓" else "✗"}  কন্টাক্ট ${if (con) "✓" else "✗"}  কল ${if (cal) "✓" else "✗"}",
                chip(mic && sms && con && cal, "সব ঠিক", "দিন")) {
                val l = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS,
                    Manifest.permission.CALL_PHONE, Manifest.permission.ANSWER_PHONE_CALLS)
                if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
                permLauncher.launch(l.toTypedArray())
            }
            divider()
            val ign = (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
            row("ব্যাটারি সীমা তুলে দাও", "ব্যাকগ্রাউন্ডে রত্না যেন বন্ধ না হয়", chip(ign, "ঠিক", "দিন")) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        section("আচরণ") {
            toggle("\"হে রত্না\" বলে জাগানো", "ফোন লক থাকলেও \"হে রত্না\" বললে শুনতে শুরু করবে। ব্যাটারি কিছুটা বেশি লাগে; Google ভয়েস সার্ভিস ও ইন্টারনেট লাগে", Prefs.wakeWord(this@SettingsActivity)) { on ->
                if (on && !granted(Manifest.permission.RECORD_AUDIO)) {
                    Toast.makeText(this@SettingsActivity, "আগে মাইক্রোফোনের অনুমতি দিন (নিচে ফোন কন্ট্রোল ও অনুমতি)", Toast.LENGTH_LONG).show()
                    render()
                    return@toggle
                }
                Prefs.setWakeWord(this@SettingsActivity, on)
                if (on) RatnaWakeService.start(this@SettingsActivity) else RatnaWakeService.stop(this@SettingsActivity)
            }
            divider()
            toggle("কীবোর্ড পপআপ বন্ধ", "রত্না চলার সময় Gboard/কীবোর্ড কোথাও আসবে না", Prefs.hideKeyboard(this@SettingsActivity)) { Prefs.setHideKeyboard(this@SettingsActivity, it) }
            divider()
            toggle("পাঠানোর আগে নিশ্চিত করো", "মেসেজ/কলের আগে একবার জিজ্ঞেস করবে", Prefs.confirmSend(this@SettingsActivity)) { Prefs.setConfirmSend(this@SettingsActivity, it) }
            divider()
            toggle("ফুল-ডুপ্লেক্স (হেডফোনে ভালো)", "রত্না বলার মাঝেও আপনি থামাতে পারবেন। স্পিকারে ইকো হলে বন্ধ রাখুন", Prefs.fullDuplex(this@SettingsActivity)) { Prefs.setFullDuplex(this@SettingsActivity, it) }
            divider()
            toggle("ভাসমান অর্ব", "অন্য অ্যাপের উপরে ছোট রত্ন-বোতাম", Prefs.overlay(this@SettingsActivity)) { Prefs.setOverlay(this@SettingsActivity, it) }
            divider()
            toggle("নোটিফিকেশন জানাও", "লাইভ চলার সময় নতুন নোটিফিকেশন বলবে", Prefs.readNotif(this@SettingsActivity)) { Prefs.setReadNotif(this@SettingsActivity, it) }
            divider()
            toggle("চার্জ/ব্যাটারি MP3 ঘোষণা", "আপনার ৯টি রেকর্ড করা কণ্ঠ", Prefs.chargeTalk(this@SettingsActivity)) { Prefs.setChargeTalk(this@SettingsActivity, it) }
        }

        section("স্মৃতি — রত্না যা জানে") {
            val mem = Prefs.memory(this@SettingsActivity)
            if (mem.isEmpty()) row("এখনো কিছু নেই", "কথায় বলুন: \"মনে রাখো, আমার নাম …\"")
            mem.forEachIndexed { i, f ->
                if (i > 0) divider()
                row(f, null, Ui.text(this@SettingsActivity, "✕", 15f, RTheme.alpha(Color.WHITE, 0.5f))) {
                    GemDialog.confirm(this@SettingsActivity, "ভুলে যাব?", f, "ভুলে যাও") { Prefs.removeMemory(this@SettingsActivity, i); render() }
                }
            }
            if (mem.isNotEmpty()) { divider(); row("সব স্মৃতি মুছো", null, value("মুছো")) {
                GemDialog.confirm(this@SettingsActivity, "সব মুছবেন?", "রত্না আপনার সব তথ্য ভুলে যাবে।", "মুছো") { Prefs.clearMemory(this@SettingsActivity); render() }
            } }
        }

        section("কথোপকথনের ইতিহাস") {
            val n = ChatStore.count(this@SettingsActivity)
            row("সংরক্ষিত কথা: $n টি", "ভয়েস ও চ্যাট — সব এক জায়গায় জমা থাকে, রত্না আগের কথা মনে রাখে", chip(n > 0, "আছে", "খালি"))
            if (n > 0) { divider(); row("চ্যাট ইতিহাস মুছো", "ছবিসহ সব কথোপকথন মুছে যাবে (গ্যালারির ছবি থাকবে)", value("মুছো")) {
                GemDialog.confirm(this@SettingsActivity, "ইতিহাস মুছবেন?", "সব চ্যাট ও ভয়েসের কথা মুছে যাবে।", "মুছো") { ChatStore.clear(this@SettingsActivity); render() }
            } }
        }

        section("থিম") {
            val hs = android.widget.HorizontalScrollView(this@SettingsActivity).apply { isHorizontalScrollBarEnabled = false }
            val rowL = LinearLayout(this@SettingsActivity).apply { setPadding(Ui.dp(context, 8), Ui.dp(context, 12), Ui.dp(context, 8), Ui.dp(context, 12)) }
            RTheme.all.forEachIndexed { i, p ->
                val sel = i == Prefs.theme(this@SettingsActivity)
                val cell = LinearLayout(this@SettingsActivity).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(Ui.dp(context, 8), 0, Ui.dp(context, 8), 0) }
                val dot = View(this@SettingsActivity).apply {
                    background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(p.accent, p.accent2)).apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setStroke(Ui.dp(context, if (sel) 3 else 1), if (sel) Color.WHITE else RTheme.alpha(Color.WHITE, 0.3f))
                    }
                }
                cell.addView(dot, Ui.lp(Ui.dp(this@SettingsActivity, 50), Ui.dp(this@SettingsActivity, 50)))
                cell.addView(Ui.text(this@SettingsActivity, p.name, 11f, if (sel) Color.WHITE else RTheme.alpha(Color.WHITE, 0.6f), sel, Gravity.CENTER).apply { setPadding(0, Ui.dp(context, 6), 0, 0) })
                cell.setOnClickListener { Prefs.setTheme(this@SettingsActivity, i); recreate() }
                rowL.addView(cell)
            }
            hs.addView(rowL)
            addView(hs)
        }

        section("সম্পর্কে") {
            row("রত্না ২.০", "Gemini Live দিয়ে চলে • লাইভ কথোপকথন • ফোন কন্ট্রোল")
        }
    }

    private fun runSelfTest() {
        Toast.makeText(this, "পরীক্ষা চলছে… একটু অপেক্ষা করুন", Toast.LENGTH_SHORT).show()
        val app = applicationContext
        Thread {
            val msg = try { ChatEngine.selfTest(app) } catch (e: Throwable) { "পরীক্ষায় সমস্যা: ${e.message}" }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                GemDialog.confirm(this, "চ্যাট পরীক্ষার ফল", msg, "ঠিক আছে") { }
                render()
            }
        }.start()
    }

    private fun playDemo(voice: String) {
        Toast.makeText(this, "$voice কণ্ঠের নমুনা আসছে…", Toast.LENGTH_SHORT).show()
        VoiceDemo.play(this, voice) { msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
    }

    override fun onStop() {
        super.onStop()
        VoiceDemo.stop()
    }

    /** Key লেখার বক্স: পেস্ট/টাইপ → "যাচাই করো" → সফল হলে সেভ, না হলে কারণসহ ব্যর্থ। */
    private fun enterKey() {
        RatnaAccess.userTyping = true                    // লাইভ চললেও এখন কীবোর্ড আসতে দাও
        RatnaAccess.instance?.setKeyboardHidden(false)
        GemDialog.keyEntry(this, Prefs.apiKey(this),
            onDismiss = { RatnaAccess.userTyping = false; RatnaAccess.instance?.applyKeyboardPolicy(); keyStatus = null; render() },
            verify = { raw, report ->
            val k = GeminiApi.extractKey(raw)
            if (k == null) { report("✗ বক্সে Key পাইনি। Key কপি করে এখানে বসান।", false); return@keyEntry }
            val app = applicationContext
            Thread {
                val r = GeminiApi.check(k)
                if (r.kind == GeminiApi.Kind.OK) {
                    Prefs.setApiKey(app, k)
                    if (r.liveModels.isNotEmpty()) Prefs.setLiveModels(app, r.liveModels)
                    if (r.textModels.isNotEmpty()) Prefs.setTextModels(app, r.textModels)
                    if (r.imageModels.isNotEmpty()) Prefs.setImageModels(app, r.imageModels)
                }
                runOnUiThread {
                    when (r.kind) {
                        GeminiApi.Kind.OK -> report("✓ ভেরিফাই সফল — Key কাজ করছে, সেভ হয়েছে।", true)
                        GeminiApi.Kind.BAD_KEY -> report("✗ ভেরিফাই হয়নি — এই Key কাজ করেনি।\n${r.message}", false)
                        GeminiApi.Kind.NET -> report("✗ যাচাই করা গেল না — ইন্টারনেট দেখে আবার চাপুন।\n${r.message}", false)
                    }
                }
            }.start()
        })
    }

    /** Key সেভ আছে; এখন Google-এ যাচাই করে, চলার মতো লাইভ-মডেলের তালিকা ক্যাশ করে। */

    private fun enterOpenRouterKey() {
        RatnaAccess.userTyping = true
        RatnaAccess.instance?.setKeyboardHidden(false)
        GemDialog.keyEntry(this, Prefs.openRouterApiKey(this),
            onDismiss = { RatnaAccess.userTyping = false; RatnaAccess.instance?.applyKeyboardPolicy(); render() },
            verify = { raw, report ->
                val k = raw.trim()
                if (!k.startsWith("sk-or-") || k.length < 20) {
                    report("✗ OpenRouter Key সঠিক ফরম্যাটের মনে হচ্ছে না।", false)
                } else Thread {
                    val r = GeminiApi.checkOpenRouter(k)
                    if (r.kind == GeminiApi.Kind.OK) Prefs.setOpenRouterApiKey(applicationContext, k)
                    runOnUiThread {
                        report(if (r.kind == GeminiApi.Kind.OK) "✓ OpenRouter Key যাচাই ও সেভ হয়েছে।" else "✗ ${r.message}", r.kind == GeminiApi.Kind.OK)
                    }
                }.start()
            },
            title = "OpenRouter API Key"
        )
    }

    private fun chooseOpenRouterModel() {
        val models = listOf(
            "openai/gpt-oss-20b:free",
            "deepseek/deepseek-r1-0528:free",
            "qwen/qwen3-4b:free",
            "meta-llama/llama-3.3-70b-instruct:free"
        )
        val cur = Prefs.openRouterModel(this)
        GemDialog.choose(this, "OpenRouter Model", models, models.indexOf(cur).coerceAtLeast(0)) { i ->
            Prefs.setOpenRouterModel(this, models[i])
            render()
        }
    }

    private fun verifyKey(k: String) {
        keyStatus = "যাচাই হচ্ছে…"
        render()
        val app = applicationContext
        Thread {
            val r = GeminiApi.check(k)
            if (r.kind == GeminiApi.Kind.OK) {
                if (r.liveModels.isNotEmpty()) Prefs.setLiveModels(app, r.liveModels)
                if (r.textModels.isNotEmpty()) Prefs.setTextModels(app, r.textModels)
                if (r.imageModels.isNotEmpty()) Prefs.setImageModels(app, r.imageModels)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                keyStatus = when (r.kind) {
                    GeminiApi.Kind.OK ->
                        if (r.liveModels.isEmpty()) "Key ঠিক আছে, কিন্তু লাইভ-মডেল পাওয়া যায়নি (Google-এ এই Key-র জন্য লাইভ বন্ধ?)"
                        else "Key ঠিক আছে ✓  লাইভ মডেল: ${r.liveModels.first()}"
                    GeminiApi.Kind.BAD_KEY -> "Key গ্রহণ হয়নি — ${r.message}"
                    GeminiApi.Kind.NET -> "Key সেভ হয়েছে, তবে যাচাই করা গেল না — ${r.message}"
                }
                Toast.makeText(this, keyStatus, Toast.LENGTH_LONG).show()
                render()
            }
        }.start()
    }

    private fun chooseModel() {
        val items = mutableListOf("অটো (প্রস্তাবিত)")
        items.addAll(Prefs.MODELS)
        items.add("ক্লিপবোর্ড থেকে মডেলের নাম বসাও")
        val cur = Prefs.model(this)
        val sel = if (cur.isBlank()) 0 else Prefs.MODELS.indexOf(cur).let { if (it >= 0) it + 1 else -1 }
        GemDialog.choose(this, "লাইভ মডেল", items, sel) { i ->
            when {
                i == 0 -> Prefs.setModel(this, "")
                i <= Prefs.MODELS.size -> Prefs.setModel(this, Prefs.MODELS[i - 1])
                else -> {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    val t = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
                    if (t.startsWith("gemini") && !t.contains(' ')) Prefs.setModel(this, t.removePrefix("models/"))
                    else Toast.makeText(this, "ক্লিপবোর্ডে মডেলের নাম (gemini-…) নেই", Toast.LENGTH_LONG).show()
                }
            }
            render()
        }
    }
}
