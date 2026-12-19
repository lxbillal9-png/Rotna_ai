package com.ratna.app

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** AI Agent Control Center — এজেন্টের সব সেটিং এক পাতায়, বিস্তারিত পাতাগুলো আলাদা। */
class AgentCenterActivity : AppCompatActivity() {

    private enum class Page { HOME, MEMORY, HISTORY, CONVO, REMINDERS, ACTIVITY }

    private lateinit var pal: RTheme.Palette
    private lateinit var body: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var subView: TextView
    private val ctx: Context get() = this

    private var page = Page.HOME
    private var convoId = 0L
    private var logFilter = 0   // 0 সব, 1 সম্পন্ন, 2 ব্যর্থ, 3 অপেক্ষমাণ, 4 অনুমতি-সমস্যা
    private var afterUnlock: (() -> Unit)? = null

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { render() }

    private val credLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) {
            MemoryStore.unlock()
            val f = afterUnlock; afterUnlock = null
            f?.invoke()
        } else {
            afterUnlock = null
            toast("মালিক যাচাই হয়নি — কিছু বদলানো হয়নি")
        }
        render()
    }

    private val createDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) writeBackup(uri) }
    private val openDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) readBackup(uri) }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun fmt(ts: Long) = SimpleDateFormat("d MMM, hh:mm a", Locale("bn", "BD")).format(Date(ts))
    private fun openIntent(i: Intent) { try { startActivity(i) } catch (_: Exception) { toast("এই পাতা খোলা গেল না") } }
    private fun appSettings() = openIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        pal = RTheme.current(this)
        val root = FrameLayout(this)
        root.addView(SettingsActivity.VaultBg(this), FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            col.setPadding(b.left, b.top, b.right, b.bottom)
            ins
        }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 10), Ui.dp(ctx, 18), Ui.dp(ctx, 8)) }
        head.addView(IconView(this).apply { kind = IconView.Kind.BACK; setOnClickListener { goBack() } }, Ui.lp(Ui.dp(ctx, 44), Ui.dp(ctx, 44)))
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleView = Ui.text(this, "AI Agent Control Center", 21f, pal.gold, true)
        subView = Ui.text(this, "রত্নার এজেন্ট, স্মৃতি, রিমাইন্ডার ও অনুমতি", 12f, RTheme.alpha(Color.WHITE, 0.6f))
        tcol.addView(titleView); tcol.addView(subView)
        head.addView(tcol)
        col.addView(head)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(ctx, 16), 0, Ui.dp(ctx, 16), Ui.dp(ctx, 30)) }
        col.addView(ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER; addView(body) }, Ui.lp(Ui.MATCH, 0, 1f))
        setContentView(root)
        // হোম স্ক্রিনের মেনু কার্ড থেকে সরাসরি নির্দিষ্ট পাতা খোলার জন্য
        when (intent?.getStringExtra("page")) {
            "memory" -> page = Page.MEMORY
            "reminders" -> page = Page.REMINDERS
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { goBack() }
        })
    }

    private fun goBack() {
        when (page) {
            Page.HOME -> finish()
            Page.CONVO -> { page = Page.HISTORY; render() }
            else -> { page = Page.HOME; render() }
        }
    }

    override fun onResume() { super.onResume(); render() }

    // ---------------- UI সাহায্যকারী ----------------
    private fun section(title: String, build: LinearLayout.() -> Unit) {
        body.addView(Ui.text(this, "◆  $title", 13f, pal.accent, true).apply {
            letterSpacing = 0.08f
            setPadding(Ui.dp(ctx, 6), Ui.dp(ctx, 20), 0, Ui.dp(ctx, 8))
        })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(ctx, RTheme.alpha(Color.WHITE, 0.055f), 24, RTheme.alpha(pal.accent, 0.28f))
            setPadding(Ui.dp(ctx, 6), Ui.dp(ctx, 4), Ui.dp(ctx, 6), Ui.dp(ctx, 4))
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

    private fun chip(ok: Boolean, yes: String = "চালু", no: String = "বন্ধ"): TextView {
        val col = if (ok) Color.parseColor("#69F0AE") else Color.parseColor("#FF8A80")
        return Ui.text(this, if (ok) "✓ $yes" else "✗ $no", 12f, col, true).apply {
            setPadding(Ui.dp(context, 10), Ui.dp(context, 4), Ui.dp(context, 10), Ui.dp(context, 4))
            background = Ui.rounded(context, RTheme.alpha(col, 0.12f), 12)
        }
    }

    private fun statusChip(st: String): TextView {
        val (txt, col) = when (st) {
            "OK" -> "✓ সম্পন্ন" to Color.parseColor("#69F0AE")
            "FAILED" -> "✗ ব্যর্থ" to Color.parseColor("#FF8A80")
            "PERMISSION" -> "! অনুমতি" to Color.parseColor("#FFD180")
            else -> "… অপেক্ষমাণ" to Color.parseColor("#80D8FF")
        }
        return Ui.text(this, txt, 12f, col, true).apply {
            setPadding(Ui.dp(context, 10), Ui.dp(context, 4), Ui.dp(context, 10), Ui.dp(context, 4))
            background = Ui.rounded(context, RTheme.alpha(col, 0.12f), 12)
        }
    }

    private fun LinearLayout.toggle(title: String, sub: String, value: Boolean, set: (Boolean) -> Unit) {
        val sw = GemSwitch(context).apply { checked = value; onChange = { set(it) } }
        row(title, sub, sw) { sw.performClick() }
    }

    private fun LinearLayout.value(text: String): TextView = Ui.text(context, "$text ›", 13f, pal.accent2, true)

    private fun LinearLayout.divider() {
        addView(View(context).apply { setBackgroundColor(RTheme.alpha(Color.WHITE, 0.06f)) },
            Ui.lp(Ui.MATCH, 1).apply { marginStart = Ui.dp(context, 12); marginEnd = Ui.dp(context, 12) })
    }

    private fun LinearLayout.note(text: String) {
        addView(Ui.text(context, text, 12f, RTheme.alpha(Color.WHITE, 0.55f)).apply { setPadding(Ui.dp(context, 12), Ui.dp(context, 8), Ui.dp(context, 12), Ui.dp(context, 10)) })
    }

    private fun typed(title: String, initial: String, go: String, help: String, hint: String, apply: (String) -> String?) {
        RatnaAccess.userTyping = true
        RatnaAccess.instance?.setKeyboardHidden(false)
        GemDialog.keyEntry(this, initial, onDismiss = { RatnaAccess.userTyping = false; RatnaAccess.instance?.applyKeyboardPolicy(); render() },
            title = title, goLabel = go, help = help, hint = hint) { raw, report ->
            val err = try { apply(raw.trim()) } catch (e: Exception) { e.message ?: "ব্যর্থ" }
            if (err == null) report("✓ সেভ হয়েছে।", true) else report("✗ $err", false)
        }
    }

    // ---------------- মালিক-যাচাই (সুরক্ষিত স্মৃতি বদলাতে) ----------------
    private fun ownerAuth(then: () -> Unit) {
        if (MemoryStore.isUnlocked()) { then(); return }
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (km.isDeviceSecure) {
            val i = km.createConfirmDeviceCredentialIntent("মালিক যাচাই", "সুরক্ষিত স্মৃতি বদলাতে ফোনের স্ক্রিন-লক (PIN/প্যাটার্ন/আঙুলের ছাপ) দিন")
            if (i != null) { afterUnlock = then; credLauncher.launch(i); return }
        }
        GemDialog.confirm(this, "মালিক নিশ্চিতকরণ",
            "এই ফোনে স্ক্রিন-লক নেই, তাই শুধু নিশ্চিতকরণ নেওয়া হচ্ছে (ফোনে PIN/প্যাটার্ন দিলে সুরক্ষা অনেক বাড়ে)। আপনিই কি এই ফোনের মালিক, আর সুরক্ষিত স্মৃতি বদলাতে চান?",
            "হ্যাঁ, আমি মালিক") { MemoryStore.unlock(); then(); render() }
    }

    private fun requestPerm(p: String) {
        val sp = Prefs.sp2(this)
        val asked = sp.getBoolean("ag_asked_$p", false)
        if (asked && !shouldShowRequestPermissionRationale(p)) { appSettings(); return }
        sp.edit().putBoolean("ag_asked_$p", true).apply()
        permLauncher.launch(arrayOf(p))
    }

    // ---------------- রেন্ডার ----------------
    private fun render() {
        body.removeAllViews()
        when (page) {
            Page.HOME -> { titleView.text = "AI Agent Control Center"; subView.text = "রত্নার এজেন্ট, স্মৃতি, রিমাইন্ডার ও অনুমতি"; renderHome() }
            Page.MEMORY -> { titleView.text = "স্মৃতির তালিকা"; subView.text = "স্থায়ী স্মৃতি — অ্যাপ বন্ধ বা রিস্টার্টেও থাকে"; renderMemory() }
            Page.HISTORY -> { titleView.text = "চ্যাট-ইতিহাস"; subView.text = "সংরক্ষিত কথোপকথন"; renderHistory() }
            Page.CONVO -> { titleView.text = "কথোপকথন"; subView.text = "পুরোনো চ্যাট দেখুন"; renderConvo() }
            Page.REMINDERS -> { titleView.text = "রিমাইন্ডার"; subView.text = "দেখুন ও পরিচালনা করুন"; renderReminders() }
            Page.ACTIVITY -> { titleView.text = "Agent Activity"; subView.text = "টাস্ক, ব্যর্থতা, অনুমতি-সমস্যা"; renderActivity() }
        }
    }

    private fun renderHome() {
        val c = ctx
        val key = Prefs.apiKey(c)
        val all = AgentLog.recent(c, 300)
        val tasks = AgentLog.tasks(c, 100)

        // 1. AI Agent
        section("1. AI Agent") {
            toggle("AI Agent চালু", "বন্ধ করলে নতুন স্বয়ংক্রিয় স্মৃতি, এজেন্ট-টাস্ক ও রিমাইন্ডার-তৈরি বন্ধ। চ্যাট, ভয়েস ও ফোন-কন্ট্রোল আগের মতোই চলে। আগে সেট করা রিমাইন্ডার বাজবে (বাতিল করতে রিমাইন্ডার পাতায় যান)।",
                AgentPrefs.enabled(c)) { AgentPrefs.setEnabled(c, it); AgentWorker.syncPeriodic(c); render() }
            divider()
            row("অবস্থা", if (key.isBlank()) "Gemini Key নেই — টুল-সহ এজেন্ট কাজ Gemini-তে চলে" else "Gemini Key আছে", chip(AgentPrefs.enabled(c) && key.isNotBlank(), "প্রস্তুত", "অসম্পূর্ণ"))
        }

        // 2. Advanced AI Agent
        section("2. Advanced AI Agent") {
            toggle("টাস্ক-পরিকল্পনা ও ধাপে কাজ", "জটিল কাজ ছোট ধাপে ভেঙে চালায়, প্রসঙ্গ মনে রাখে; ব্যাহত হলে পরে এগিয়ে নেওয়া যায়", AgentPrefs.taskPlanning(c)) { AgentPrefs.setTaskPlanning(c, it); render() }
            divider()
            val done = tasks.count { it.status == "DONE" }; val failed = tasks.count { it.status == "FAILED" }
            val pend = tasks.count { it.status == "RUNNING" || it.status == "INTERRUPTED" || it.status == "PENDING" }
            row("কাজের অবস্থা", "সম্পন্ন $done • ব্যর্থ $failed • অসমাপ্ত $pend", value("দেখুন")) { page = Page.ACTIVITY; render() }
            note("পরিকল্পনা ও ধাপ ঠিক করে Gemini মডেল; অ্যাপ সেটা সংরক্ষণ করে ও রিপোর্ট দেখায়। Gemini ছাড়া অন্য প্রোভাইডারে ফোন-টুল চলে না।")
        }

        // 3. Smart Memory
        section("3. Smart Memory") {
            val n = MemoryStore.count(c)
            row("সংরক্ষিত স্মৃতি", "স্থায়ী ডাটাবেসে — ডুপ্লিকেট আটকানো, পাসওয়ার্ড/OTP/লম্বা নম্বর সেভ হয় না", chip(n > 0, "$n টি", "খালি")) { page = Page.MEMORY; render() }
            divider()
            toggle("স্বয়ংক্রিয় স্মৃতি", "কথোপকথন থেকে নাম, পছন্দ, পরিবার, স্থায়ী নির্দেশ ধরে নেয় (ফোনেই, নিয়ম-ভিত্তিক)", AgentPrefs.autoMemory(c)) { AgentPrefs.setAutoMemory(c, it); render() }
            divider()
            toggle("AI দিয়ে স্মৃতি বাছাই", "লাইভ সেশন শেষে ও চ্যাটে মাঝেমধ্যে Gemini-কে বার্তাগুলো পাঠিয়ে দরকারি তথ্য বাছে (API-কোটা খরচ হয়; Key ও ইন্টারনেট লাগে)", AgentPrefs.aiExtract(c)) { AgentPrefs.setAiExtract(c, it); render() }
            divider()
            row("স্মৃতির তালিকা খুলুন", "দেখা, যোগ, সম্পাদনা, সুরক্ষা, মোছা", value("খুলুন")) { page = Page.MEMORY; render() }
        }

        // 4. Protected Memory Lock
        section("4. Protected Memory Lock") {
            val pc = MemoryStore.protectedCount(c)
            toggle("সুরক্ষা-লক চালু", "সুরক্ষিত স্মৃতি AI নিজে মুছতে/বদলাতে পারে না; মালিককে ফোনের স্ক্রিন-লক দিয়ে আনলক করতে হয়। বন্ধ করতেও মালিক-যাচাই লাগে।", AgentPrefs.lockEnabled(c)) { on ->
                if (on) { AgentPrefs.setLockEnabled(c, true); render() }
                else { render(); ownerAuth { AgentPrefs.setLockEnabled(c, false); render() } }
            }
            divider()
            toggle("নতুন স্মৃতি নিজে থেকে সুরক্ষিত", "চালু থাকলে এখন থেকে সেভ হওয়া প্রতিটি স্মৃতি সুরক্ষিত হবে", AgentPrefs.autoProtectNew(c)) { AgentPrefs.setAutoProtectNew(c, it); render() }
            divider()
            if (MemoryStore.isUnlocked()) {
                row("মালিক-আনলক চালু", "আর ${MemoryStore.unlockLeftSec()} সেকেন্ড; তারপর নিজে থেকে লক হবে", value("এখনই লক করো")) { MemoryStore.lock(); render() }
            } else {
                row("এখন লক আছে", "সুরক্ষিত স্মৃতি: $pc টি। বদলাতে স্মৃতির তালিকায় গিয়ে আনলক করুন", chip(true, "লক", "—")) { page = Page.MEMORY; render() }
            }
            divider()
            row("সব স্মৃতি সুরক্ষিত করো", "বর্তমান সব স্মৃতিতে সুরক্ষা বসায় (এটা নিরাপদ, মালিক-যাচাই লাগে না)", value("সুরক্ষিত করো")) {
                val k = MemoryStore.protectAll(c); toast("$k টি স্মৃতি সুরক্ষিত হলো"); render()
            }
            divider()
            row("ব্যাকআপ ফাইল সেভ করুন", "স্মৃতি + চ্যাট-ইতিহাস এক ফাইলে — আপনার বাছা জায়গায় (গুগল ড্রাইভ/ফোন-স্টোরেজ)", value("সেভ")) { createDoc.launch("ratna_backup_${System.currentTimeMillis() / 1000}.json") }
            divider()
            row("ব্যাকআপ ফাইল থেকে ফেরান", "মার্জ হয় — যা নেই শুধু তা যোগ হয়, কিছু মোছে না", value("ফেরান")) { openDoc.launch(arrayOf("application/json", "text/plain", "*/*")) }
            divider()
            val bf = MemoryStore.backupFiles(c)
            row("অ্যাপের ভেতরের স্বয়ংক্রিয় ব্যাকআপ", "প্রতিটি বদল/মোছার আগে ও দৈনিক; শেষ ১০টি। এখন আছে: ${bf.size} টি", value("সর্বশেষটি ফেরান")) {
                val n = MemoryStore.restoreLatest(c)
                toast(if (n < 0) "ফেরানোর মতো ব্যাকআপ নেই" else "$n টি স্মৃতি ফিরে এসেছে"); render()
            }
            note("সততার কথা: কোনো লোকাল স্টোরেজই ফোন হারানো, অ্যাপের ডেটা মুছে ফেলা বা ফ্যাক্টরি রিসেট থেকে স্মৃতি বাঁচাতে পারে না। অ্যাপের ভেতরের ব্যাকআপও অ্যাপ-ডেটার সঙ্গে মুছে যায়। তাই মাঝে মাঝে \"ব্যাকআপ ফাইল সেভ\" করে বাইরে রাখুন।")
        }

        // 5. Permanent Chat History
        section("5. Permanent Chat History") {
            val sc = ChatArchive.sessionCount(c)
            row("সংরক্ষিত কথোপকথন", "সাধারণ চ্যাট স্থায়ীভাবে জমা থাকে; নিজে থেকে কখনো মোছা হয় না", chip(sc > 0, "$sc টি", "খালি")) { page = Page.HISTORY; render() }
            divider()
            toggle("লাইভ ভয়েসের কথাও ইতিহাসে সেভ", "বন্ধ থাকলে লাইভ ভয়েসের কথা স্থায়ী ট্রান্সক্রিপ্টে যায় না (ডিফল্ট বন্ধ)", AgentPrefs.saveLive(c)) { AgentPrefs.setSaveLive(c, it); render() }
            divider()
            toggle("লাইভ শেষে লাইভ কথা স্ক্রিন থেকে মোছো", "লাইভ সেশন শেষ হলে বা অ্যাপ নতুন করে চালু হলে অস্থায়ী লাইভ কথা পরিষ্কার হয়। স্থায়ী স্মৃতি ও চ্যাট-ইতিহাস অক্ষত থাকে", AgentPrefs.clearLive(c)) { AgentPrefs.setClearLive(c, it); render() }
            divider()
            row("পুরোনো কথোপকথন দেখুন", "খুলুন, পড়ুন, সেখান থেকে চালিয়ে যান", value("খুলুন")) { page = Page.HISTORY; render() }
        }

        // 6. Smart Reminder
        section("এআই ভয়েস কল (শিডিউল্ড)") {
            val n = AiCalls.list(c).count { it.enabled }
            row("রত্না নিজে কল করবে", "\"রাত ১০টায় আমাকে কল করো\" বললেই হয়; অনলাইন/অফলাইন দুই মোডে। তালিকা, সময় বদল, অনুমতি ও টেস্ট এখানে", chip(n > 0, "$n টি সক্রিয়", "কোনোটি নেই")) {
                startActivity(Intent(this@AgentCenterActivity, AiCallsActivity::class.java))
            }
        }

        section("6. Smart Reminder") {
            val act = Reminders.active(c)
            toggle("রিমাইন্ডার চালু", "\"১০ মিনিট পর মনে করিয়ে দাও\" বা \"কাল সকাল ৮টায় ওষুধ\" — একবার বা পুনরাবৃত্তি; রিবুটের পর আবার বসে", AgentPrefs.reminders(c)) { on ->
                AgentPrefs.setReminders(c, on)
                if (on) Reminders.rescheduleAll(c) else Reminders.cancelAllAlarms(c)
                render()
            }
            divider()
            row("রিমাইন্ডার তালিকা", "সক্রিয়: ${act.size} টি", value("দেখুন / যোগ")) { page = Page.REMINDERS; render() }
            if (!Notifier.enabled(c)) { divider(); note("! নোটিফিকেশনের অনুমতি বন্ধ — রিমাইন্ডার বাজলেও দেখা যাবে না। নিচে Required Permissions থেকে চালু করুন।") }
        }

        // 7. Smart Automation
        section("7. Smart Automation") {
            toggle("স্ক্রিন-অটোমেশন", "অ্যাপ নেভিগেট, ট্যাপ, স্ক্রল, টাইপ, স্ক্রিন পড়া। বন্ধ করলে এই টুলগুলো চলবে না", AgentPrefs.automation(c)) { AgentPrefs.setAutomation(c, it); render() }
            divider()
            row("অ্যাক্সেসিবিলিটি সার্ভিস", "ফোন-নিয়ন্ত্রণের মূল চাবি", chip(RatnaAccess.instance != null, "সংযুক্ত", "বন্ধ")) { openIntent(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            divider()
            row("সংবেদনশীল কাজে নিশ্চিতকরণ", "এসএমএস, হোয়াটসঅ্যাপ ও কল — অ্যাপ কোডে আপনার সত্যিকারের \"হ্যাঁ\" যাচাই করে, না পেলে করে না (এটা সবসময় চালু, বন্ধ করা যায় না)", chip(true, "সবসময়", "—"))
        }

        // 8. Web Intelligence
        section("8. Web Intelligence") {
            toggle("ইন্টারনেট সার্চ", "খবর, আবহাওয়া, দাম, তাজা তথ্য — Google Search-ভিত্তিক সারাংশ, পাওয়া গেলে সূত্র-লিংক সহ", Prefs.webSearch(c)) { Prefs.setWebSearch(c, it); render() }
            divider()
            val ready = Prefs.webSearch(c) && key.isNotBlank() && !Prefs.offlineMode(c)
            row("অবস্থা", when {
                !Prefs.webSearch(c) -> "সার্চ বন্ধ"
                key.isBlank() -> "Gemini Key নেই — সার্চ চলবে না"
                Prefs.offlineMode(c) -> "অফলাইন মোড চালু — সার্চ চলবে না"
                else -> "প্রস্তুত (নেটওয়ার্ক না থাকলে ব্যর্থ বলবে, সার্চের ভান করবে না)"
            }, chip(ready, "প্রস্তুত", "প্রস্তুত নয়"))
        }

        // 9. Background Agent
        section("9. Background Agent") {
            toggle("ব্যাকগ্রাউন্ড এজেন্ট", "রিমাইন্ডারের সাথে জোড়া প্রশ্নের উত্তর (যেমন আজকের আবহাওয়া) নেট থাকলে খুঁজে নোটিফিকেশনে দেয়; দৈনিক ব্যাকআপ/পুনঃসূচি", AgentPrefs.background(c)) { AgentPrefs.setBackground(c, it); AgentWorker.syncPeriodic(c); render() }
            divider()
            val ign = (getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
            row("ব্যাটারি-সীমা", "ব্যাকগ্রাউন্ডে অ্যাপ যেন কম বন্ধ হয়", chip(ign, "ঠিক", "দিন")) { openIntent(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            note("Android ব্যাটারি ও ব্যাকগ্রাউন্ড-সীমা মানতে হয় — তাই নির্ভুল সময় বা অনন্ত চলার প্রতিশ্রুতি দেওয়া যায় না। Xiaomi/Redmi-তে অ্যাপের \"Autostart\" ও \"No restrictions\" চালু রাখলে ভালো চলে।")
        }

        // 10. Required Permissions
        section("10. Required Permissions") {
            permRow("মাইক্রোফোন", "লাইভ ভয়েস কথোপকথনের জন্য", granted(Manifest.permission.RECORD_AUDIO)) { requestPerm(Manifest.permission.RECORD_AUDIO) }
            divider()
            permRow("অ্যাক্সেসিবিলিটি সার্ভিস", "অনুমোদিত ফোন-নিয়ন্ত্রণ: ট্যাপ, স্ক্রল, টাইপ, স্ক্রিন পড়া", RatnaAccess.instance != null) { openIntent(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            divider()
            val nl = NotificationManagerCompat.getEnabledListenerPackages(c).contains(packageName)
            permRow("নোটিফিকেশন অ্যাক্সেস", "অন্য অ্যাপের নোটিফিকেশন পড়ার জন্য", nl) { openIntent(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
            divider()
            permRow("নোটিফিকেশন দেখানোর অনুমতি", "রিমাইন্ডার ও এজেন্টের ফল দেখাতে", Notifier.enabled(c)) {
                if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) requestPerm(Manifest.permission.POST_NOTIFICATIONS)
                else openIntent(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
            if (Build.VERSION.SDK_INT >= 31) {
                divider()
                permRow("নির্ভুল অ্যালার্ম", "রিমাইন্ডার ঠিক সময়ে বাজাতে (না দিলে কয়েক মিনিট দেরি হতে পারে)", Reminders.canExact(c)) {
                    openIntent(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                }
            }
            divider()
            permRow("কন্টাক্ট", "নাম ধরে কল/মেসেজের জন্য কন্টাক্ট খোঁজা", granted(Manifest.permission.READ_CONTACTS)) { requestPerm(Manifest.permission.READ_CONTACTS) }
            divider()
            permRow("ফোন (কল)", "কল করা ও ধরার জন্য", granted(Manifest.permission.CALL_PHONE)) { requestPerm(Manifest.permission.CALL_PHONE) }
            divider()
            permRow("এসএমএস পাঠানো", "আপনার \"হ্যাঁ\" পাওয়ার পরই এসএমএস পাঠাতে", granted(Manifest.permission.SEND_SMS)) { requestPerm(Manifest.permission.SEND_SMS) }
            divider()
            permRow("অন্য অ্যাপের উপরে দেখানো", "পেছন থেকে অ্যাপ খোলা ও ভাসমান অর্বের জন্য", Settings.canDrawOverlays(c)) {
                openIntent(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            note("স্ট্যাটাস আসল অবস্থা দেখে দেখানো হয়; সেটিংস থেকে ফিরলে নিজে থেকে হালনাগাদ হয়। রত্না Android-এর কোনো অনুমতি এড়িয়ে যায় না — অনুমতি আপনাকেই দিতে হয়।")
        }

        // 11. Agent Activity
        section("11. Agent Activity") {
            val ok = all.count { it.status == "OK" }; val fail = all.count { it.status == "FAILED" }
            val pend = all.count { it.status == "PENDING" }; val perm = all.count { it.status == "PERMISSION" }
            row("সাম্প্রতিক কাজ", "সম্পন্ন $ok • ব্যর্থ $fail • অপেক্ষমাণ $pend • অনুমতি-সমস্যা $perm", value("দেখুন")) { page = Page.ACTIVITY; render() }
            note("গোপনীয়তা: মেসেজের লেখা, ফোন নম্বর বা পাসওয়ার্ড লগে রাখা হয় না — শুধু কাজের ধরন ও ফল।")
        }
    }

    private fun LinearLayout.permRow(title: String, why: String, ok: Boolean, action: () -> Unit) {
        row(title, why, chip(ok, "চালু", "বন্ধ")) {
            if (ok) toast("$title আগেই চালু। বন্ধ করতে চাইলে ফোনের অ্যাপ-সেটিংসে যান।") else action()
        }
    }

    // ---------------- স্মৃতির পাতা ----------------
    private fun renderMemory() {
        val c = ctx
        val list = MemoryStore.all(c)
        section("কাজ") {
            if (MemoryStore.isUnlocked()) {
                row("মালিক-আনলক চালু", "আর ${MemoryStore.unlockLeftSec()} সেকেন্ড", value("লক করো")) { MemoryStore.lock(); render() }
            } else {
                row("সুরক্ষিত স্মৃতি লক আছে", "বদলাতে/মুছতে মালিক-যাচাই লাগবে", value("আনলক")) { ownerAuth { render() } }
            }
            divider()
            row("নতুন স্মৃতি যোগ করুন", "যেমন: আমার বাসা সিলেটে", value("যোগ")) {
                typed("নতুন স্মৃতি", "", "সেভ করো", "যা রত্না মনে রাখবে সেটা এক-দুই বাক্যে লিখুন (পাসওয়ার্ড/OTP/নম্বর লিখবেন না)।", "এখানে লিখুন") { v ->
                    when (MemoryStore.add(c, v, "fact", 2, "owner", "হাতে যোগ", MemoryStore.Actor.OWNER)) {
                        MemoryStore.R.ADDED, MemoryStore.R.UPDATED -> null
                        MemoryStore.R.DUPLICATE -> "এটা আগেই আছে"
                        MemoryStore.R.PROTECTED_SKIP -> "সম্পর্কিত সুরক্ষিত স্মৃতি আছে — আগে আনলক করুন"
                        MemoryStore.R.REJECTED -> "সেভ হয়নি: খুব ছোট, বা সংবেদনশীল তথ্য (পাসওয়ার্ড/OTP/লম্বা নম্বর) আছে"
                    }
                }
            }
            divider()
            row("সব অসুরক্ষিত স্মৃতি মুছো", "সুরক্ষিতগুলো থাকবে; আগে স্বয়ংক্রিয় ব্যাকআপ হয়", value("মুছো")) {
                GemDialog.confirm(this@AgentCenterActivity, "অসুরক্ষিত সব মুছবেন?", "সুরক্ষিত স্মৃতি থাকবে। মোছার আগে ব্যাকআপ রাখা হবে।", "মুছো") {
                    val n = MemoryStore.clearUnprotected(c); toast("$n টি মোছা হয়েছে"); render()
                }
            }
        }
        section("স্মৃতি (${list.size} টি)") {
            if (list.isEmpty()) row("এখনো কিছু নেই", "কথায় বলুন: \"মনে রাখো, আমার নাম …\" — বা উপরে যোগ করুন")
            list.take(200).forEachIndexed { i, m ->
                if (i > 0) divider()
                val tag = if (m.isProtected) Ui.text(c, "◆ সুরক্ষিত", 11.5f, pal.gold, true) else Ui.text(c, "›", 15f, RTheme.alpha(Color.WHITE, 0.5f))
                row(m.text, "${catName(m.category)} • ${m.context.ifBlank { fmt(m.created) }}", tag) { memoryActions(m) }
            }
            if (list.size > 200) note("প্রথম ২০০টি দেখানো হলো।")
        }
    }

    private fun catName(c: String) = when (c) { "personal" -> "ব্যক্তিগত"; "preference" -> "পছন্দ"; "instruction" -> "নির্দেশ"; else -> "তথ্য" }

    private fun memoryActions(m: MemoryStore.Mem) {
        val c = ctx
        val items = listOf("সম্পাদনা", if (m.isProtected) "সুরক্ষা তুলে নিন (মালিক-যাচাই)" else "সুরক্ষিত করুন", "মুছুন")
        GemDialog.choose(this, m.text.take(40), items, -1) { which ->
            val needsAuth = m.isProtected && AgentPrefs.lockEnabled(c)
            when (which) {
                0 -> {
                    val go = {
                        typed("স্মৃতি সম্পাদনা", m.text, "সেভ করো", "নতুন লেখা দিন।", "স্মৃতি") { v ->
                            if (MemoryStore.edit(c, m.id, v, MemoryStore.Actor.OWNER)) null else "সেভ হয়নি (খুব ছোট, সংবেদনশীল, বা সুরক্ষিত ও লক)"
                        }
                    }
                    if (needsAuth) ownerAuth { go() } else go()
                }
                1 -> {
                    if (!m.isProtected) { MemoryStore.setProtected(c, m.id, true, MemoryStore.Actor.OWNER); render() }
                    else ownerAuth { if (MemoryStore.setProtected(c, m.id, false, MemoryStore.Actor.OWNER)) toast("সুরক্ষা তোলা হলো"); render() }
                }
                2 -> {
                    val go = {
                        GemDialog.confirm(this, "মুছবেন?", m.text, "মুছো") {
                            if (MemoryStore.remove(c, m.id, MemoryStore.Actor.OWNER)) toast("মোছা হয়েছে (ব্যাকআপ রাখা আছে)") else toast("মোছা গেল না — লক আছে")
                            render()
                        }
                    }
                    if (needsAuth) ownerAuth { go() } else go()
                }
            }
        }
    }

    // ---------------- চ্যাট-ইতিহাসের পাতা ----------------
    private fun renderHistory() {
        val c = ctx
        val list = ChatArchive.sessions(c, 300)
        section("কাজ") {
            row("নতুন কথোপকথন শুরু", "স্ক্রিনের চ্যাট পরিষ্কার হবে; সংরক্ষিত ইতিহাস অক্ষত থাকবে", value("শুরু")) {
                ChatArchive.startNew(c); ChatStore.clearWorking(c); toast("নতুন কথোপকথন শুরু হয়েছে")
            }
            if (list.isNotEmpty()) {
                divider()
                row("সব ইতিহাস মুছো", "সব সংরক্ষিত কথোপকথন চিরতরে মুছবে (ফেরানো যাবে না, ব্যাকআপ-ফাইল থেকে ছাড়া)", value("মুছো")) {
                    GemDialog.confirm(this@AgentCenterActivity, "সব ইতিহাস মুছবেন?", "সব সংরক্ষিত কথোপকথন মুছে যাবে। স্মৃতি মুছবে না।", "মুছো") { ChatArchive.deleteAll(c); render() }
                }
            }
        }
        section("কথোপকথন (${list.size} টি)") {
            if (list.isEmpty()) row("এখনো কিছু নেই", "চ্যাট করলে এখানে জমা হবে")
            list.forEachIndexed { i, s ->
                if (i > 0) divider()
                row(s.title.ifBlank { "(শিরোনাম নেই)" }, "${fmt(s.updated)} • ${s.count} বার্তা" + (if (s.kind == "live") " • লাইভ ভয়েস" else ""), value("খুলুন")) {
                    convoId = s.id; page = Page.CONVO; render()
                }
            }
        }
    }

    private fun renderConvo() {
        val c = ctx
        val msgs = ChatArchive.messages(c, convoId, 400)
        section("কাজ") {
            row("এখান থেকে চালিয়ে যান", "এই কথোপকথন মূল চ্যাট-স্ক্রিনে লোড হবে; নতুন কথা এতেই জমবে", value("চালান")) {
                if (ChatArchive.continueSession(c, convoId)) { toast("মূল চ্যাটে লোড হয়েছে"); finish() } else toast("লোড করা গেল না")
            }
            divider()
            row("এই কথোপকথন মুছো", null, value("মুছো")) {
                GemDialog.confirm(this@AgentCenterActivity, "মুছবেন?", "এই কথোপকথন চিরতরে মুছবে।", "মুছো") { ChatArchive.delete(c, convoId); page = Page.HISTORY; render() }
            }
        }
        section("বার্তা (${msgs.size})") {
            if (msgs.isEmpty()) row("বার্তা নেই")
            msgs.forEachIndexed { i, m ->
                if (i > 0) divider()
                val who = if (m.role == "user") "আপনি" else "রত্না"
                val t = if (m.text.isBlank() && m.image != null) "[ছবি]" else m.text
                row(t.take(600), "$who • ${fmt(m.ts)}")
            }
        }
    }

    // ---------------- রিমাইন্ডারের পাতা ----------------
    private fun renderReminders() {
        val c = ctx
        val all = Reminders.list(c)
        val act = all.filter { it.status == "ACTIVE" }
        val done = all.filter { it.status != "ACTIVE" }.sortedByDescending { it.triggerAt }
        section("কাজ") {
            row("নতুন রিমাইন্ডার", "যেমন: কাল সকাল ৮টায় ওষুধ খেতে / ১০ মিনিট পর চা বসাতে / প্রতিদিন রাত ১০টায় পানি খেতে", value("যোগ")) {
                typed("নতুন রিমাইন্ডার", "", "সেট করো", "কী ও কখন লিখুন, যেমন: \"আধা ঘণ্টা পর ভাত খেতে\" বা \"কাল সকাল ৮টায় ওষুধ\"। চাইলে \"প্রতিদিন\" যোগ করুন।", "এখানে লিখুন") { v ->
                    val r = ReminderParser.parse("$v মনে করিয়ে দাও")
                    if (r == null) "সময় বুঝতে পারিনি। \"১০ মিনিট পর\" বা \"কাল সকাল ৮টায়\" ধরনের সময় লিখুন।"
                    else {
                        val id = Reminders.add(c, r.title, r.at, r.repeat)
                        if (id >= 0) null else if (id == -1L) "ওই সময় পার হয়ে গেছে" else "সেভ করা গেল না"
                    }
                }
            }
            if (!AgentPrefs.reminders(c)) { divider(); note("! রিমাইন্ডার ফিচার বন্ধ — চালু না করলে বাজবে না।") }
            if (!Notifier.enabled(c)) { divider(); note("! নোটিফিকেশনের অনুমতি বন্ধ — Required Permissions থেকে চালু করুন।") }
            if (!Reminders.canExact(c)) { divider(); note("i নির্ভুল-অ্যালার্মের অনুমতি নেই — কয়েক মিনিট দেরি হতে পারে।") }
        }
        section("সক্রিয় (${act.size})") {
            if (act.isEmpty()) row("কোনো সক্রিয় রিমাইন্ডার নেই")
            act.forEachIndexed { i, r ->
                if (i > 0) divider()
                row(r.title, "${fmt(r.triggerAt)} • ${Reminders.repeatText(r)}" + (if (r.actionPrompt.isNotBlank()) " • ব্যাকগ্রাউন্ড প্রশ্ন সহ" else ""), value("বাতিল")) {
                    GemDialog.confirm(this@AgentCenterActivity, "বাতিল করবেন?", r.title, "বাতিল করো") { Reminders.cancel(c, r.id); render() }
                }
            }
        }
        if (done.isNotEmpty()) {
            section("শেষ / বাতিল / মিস (${done.size})") {
                done.take(30).forEachIndexed { i, r ->
                    if (i > 0) divider()
                    val st = when (r.status) { "DONE" -> "সম্পন্ন"; "CANCELLED" -> "বাতিল"; else -> "মিস" }
                    row(r.title, "${fmt(r.triggerAt)} • $st")
                }
                divider()
                row("এগুলো মুছে ফেলো", null, value("মুছো")) { Reminders.clearFinished(c); render() }
            }
        }
    }

    // ---------------- অ্যাক্টিভিটির পাতা ----------------
    private fun renderActivity() {
        val c = ctx
        val tasks = AgentLog.tasks(c, 40)
        val open = tasks.filter { it.status == "RUNNING" || it.status == "INTERRUPTED" || it.status == "PENDING" }
        section("এজেন্ট-টাস্ক") {
            if (tasks.isEmpty()) row("কোনো টাস্ক নেই", "জটিল কাজ দিলে রত্না এখানে ধাপ-সহ রাখবে")
            tasks.forEachIndexed { i, t ->
                if (i > 0) divider()
                val st = when (t.status) { "DONE" -> "OK"; "FAILED" -> "FAILED"; "CANCELLED" -> "PENDING"; else -> "PENDING" }
                val stepTxt = if (t.steps.isNotEmpty()) " • ধাপ ${minOf(t.current + 1, t.steps.size)}/${t.steps.size}" else ""
                val label = when (t.status) { "INTERRUPTED" -> "ব্যাহত"; "RUNNING" -> "চলমান"; "DONE" -> "সম্পন্ন"; "FAILED" -> "ব্যর্থ"; "CANCELLED" -> "বাতিল"; else -> "অপেক্ষমাণ" }
                row(t.goal, "$label$stepTxt • ${fmt(t.updated)}" + (if (t.note.isNotBlank()) " • ${t.note}" else ""), statusChip(st)) {
                    if (t.status == "RUNNING" || t.status == "INTERRUPTED") {
                        GemDialog.confirm(this@AgentCenterActivity, "টাস্ক বাতিল?", "${t.goal}\n(এগিয়ে নিতে চাইলে রত্নাকে বলুন: \"অসমাপ্ত কাজ চালিয়ে যাও\")", "বাতিল করো") {
                            AgentLog.finishTask(c, t.id, "CANCELLED", "ব্যবহারকারী বাতিল করেছেন"); render()
                        }
                    }
                }
            }
            if (open.isNotEmpty()) note("অসমাপ্ত কাজ আছে: রত্নাকে \"অসমাপ্ত কাজ চালিয়ে যাও\" বললে সে জিজ্ঞেস করে এগোবে। অ্যাপ নিজে নিজে সংবেদনশীল কিছু চালায় না।")
        }
        section("কার্যকলাপের লগ") {
            val names = listOf("সব", "সম্পন্ন", "ব্যর্থ", "অপেক্ষমাণ", "অনুমতি-সমস্যা")
            row("ফিল্টার", names[logFilter], value("বদলাও")) {
                GemDialog.choose(this@AgentCenterActivity, "ফিল্টার", names, logFilter) { logFilter = it; render() }
            }
            divider()
            val st = when (logFilter) { 1 -> "OK"; 2 -> "FAILED"; 3 -> "PENDING"; 4 -> "PERMISSION"; else -> null }
            val l = AgentLog.recent(c, 80, null, st)
            if (l.isEmpty()) row("কিছু নেই")
            l.forEachIndexed { i, e ->
                if (i > 0) divider()
                row(e.title, fmt(e.ts) + (if (e.detail.isNotBlank()) " • ${e.detail}" else ""), statusChip(e.status))
            }
            if (l.isNotEmpty()) {
                divider()
                row("লগ ও শেষ-হওয়া টাস্ক মুছো", "স্মৃতি বা চ্যাট মুছবে না", value("মুছো")) { AgentLog.clear(c); AgentLog.clearTasks(c); render() }
            }
        }
    }

    // ---------------- ব্যাকআপ ফাইল ----------------
    private fun writeBackup(uri: Uri) {
        val app = applicationContext
        Thread {
            val ok = try {
                val o = JSONObject().put("v", 1).put("app", "ratna").put("exported", System.currentTimeMillis())
                    .put("memory", MemoryStore.exportJson(app)).put("chat", ChatArchive.exportJson(app))
                contentResolver.openOutputStream(uri)?.use { it.write(o.toString().toByteArray(Charsets.UTF_8)) } != null
            } catch (_: Throwable) { false }
            runOnUiThread { toast(if (ok) "ব্যাকআপ ফাইল সেভ হয়েছে" else "ব্যাকআপ সেভ হয়নি"); render() }
        }.apply { isDaemon = true; start() }
    }

    private fun readBackup(uri: Uri) {
        val app = applicationContext
        Thread {
            val msg: String = try {
                val txt = contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
                val o = JSONObject(txt)
                val m = o.optJSONObject("memory")?.let { MemoryStore.importJson(app, it) } ?: 0
                val ch = o.optJSONObject("chat")?.let { ChatArchive.importJson(app, it) } ?: 0
                "ফিরেছে: $m টি স্মৃতি, $ch টি কথোপকথন"
            } catch (_: Throwable) { "ফাইলটি পড়া গেল না — রত্নার ব্যাকআপ-ফাইল নয় বা নষ্ট" }
            runOnUiThread { toast(msg); render() }
        }.apply { isDaemon = true; start() }
    }
}
