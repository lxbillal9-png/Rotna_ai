package com.ratna.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * হোম স্ক্রিনের SKILLS কার্ড। রত্নার বিদ্যমান ক্ষমতাগুলো এক জায়গায় — প্রতিটি সারি
 * সত্যিকারের কাজ চালু করে (বিদ্যমান স্ক্রিন খোলে, অথবা হোম স্ক্রিনের মাধ্যমে কমান্ড পাঠায়)।
 * কোনো নতুন ক্ষমতা বানানো হয়নি; শুধু বিদ্যমানগুলোর প্রবেশপথ।
 */
class SkillsActivity : AppCompatActivity() {

    private lateinit var pal: RTheme.Palette
    private lateinit var body: LinearLayout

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
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SkillsActivity, 14), Ui.dp(this@SkillsActivity, 10), Ui.dp(this@SkillsActivity, 18), Ui.dp(this@SkillsActivity, 8))
        }
        head.addView(IconView(this).apply { kind = IconView.Kind.BACK; setOnClickListener { finish() } },
            Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)))
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(Ui.text(this, "◆ স্কিলস", 22f, pal.gold, true))
        tcol.addView(Ui.text(this, "রত্না যা যা করতে পারে — ছুঁয়ে চালু করুন", 12f, RTheme.alpha(Color.WHITE, 0.6f)))
        head.addView(tcol)
        col.addView(head)

        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@SkillsActivity, 16), 0, Ui.dp(this@SkillsActivity, 16), Ui.dp(this@SkillsActivity, 30))
        }
        col.addView(ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER; addView(body) }, Ui.lp(Ui.MATCH, 0, 1f))
        setContentView(root)
        render()
    }

    override fun onResume() { super.onResume(); render() }

    // ---- হোম স্ক্রিনে ফিরে কাজ চালানো (MainActivity singleTask → onNewIntent/onStart) ----
    private fun toHome(extra: String, value: String) {
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(extra, value))
        finish()
    }

    private fun command(cmd: String) = toHome("run_cmd", cmd)

    private fun render() {
        body.removeAllViews()
        val phoneOn = RatnaAccess.instance != null

        section("ফোন কন্ট্রোল", if (phoneOn) "চালু আছে" else "বন্ধ — সেটিংস > ফোন কন্ট্রোল থেকে চালু করুন", phoneOn) {
            row("স্ক্রিনে কী আছে?", "স্ক্রিন দেখে পড়ে শোনায়") { command("আমার স্ক্রিনে এখন কী আছে দেখে বলো") }
            row("ব্যাটারি কত?", "ফোনের ব্যাটারি শতাংশ") { command("ফোনের ব্যাটারি কত শতাংশ?") }
            row("নোটিফিকেশন পড়ো", "সাম্প্রতিক নোটিফিকেশন পড়ে শোনায়") { command("আমার সাম্প্রতিক নোটিফিকেশনগুলো পড়ে শোনাও") }
            row("নিচে স্ক্রল", "স্ক্রিন নিচে স্ক্রল করে") { command("স্ক্রিন নিচে স্ক্রল করো") }
            row("হোমে যাও", "হোম স্ক্রিনে যায়") { command("হোম স্ক্রিনে যাও") }
            row("টর্চ জ্বালো", "টর্চ চালু করে") { command("টর্চ জ্বালাও") }
        }

        section("জ্ঞান ও সহায়ক") {
            row("ছবি দেখে বোঝানো", "গ্যালারি থেকে ছবি বেছে দিন — রত্না বাংলায় বুঝিয়ে বলবে") { toHome("pick_image", "1") }
            row("ইসলামিক লাইব্রেরি", "কুরআন, হাদিস ও তিলাওয়াত পড়া/শোনা") {
                startActivity(Intent(this@SkillsActivity, IslamicLibraryActivity::class.java))
            }
            row("রিমাইন্ডার", "দেখুন, যোগ করুন ও পরিচালনা করুন") {
                startActivity(Intent(this@SkillsActivity, AgentCenterActivity::class.java).putExtra("page", "reminders"))
            }
            row("AI Agent কন্ট্রোল সেন্টার", "স্মৃতি, চ্যাট-ইতিহাস, অটোমেশন, অনুমতি ও অ্যাক্টিভিটি") {
                startActivity(Intent(this@SkillsActivity, AgentCenterActivity::class.java))
            }
        }

        section("ভাষা ও কথনভঙ্গি") {
            row("আঞ্চলিক ভাষা ও ব্যক্তিত্ব", "Regional Language, কণ্ঠ, Best Friend Mode, Banglish") {
                startActivity(Intent(this@SkillsActivity, SettingsActivity::class.java).putExtra("goto", "character"))
            }
        }
    }

    // ---------------- ছোট UI সাহায্যকারী ----------------
    private fun section(title: String, status: String? = null, ok: Boolean = true, build: LinearLayout.() -> Unit) {
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SkillsActivity, 6), Ui.dp(this@SkillsActivity, 20), 0, Ui.dp(this@SkillsActivity, 8))
        }
        head.addView(Ui.text(this, "◆  $title", 13f, pal.accent, true).apply { letterSpacing = 0.08f })
        if (status != null) {
            head.addView(Ui.text(this, "  ·  $status", 11.5f,
                if (ok) Color.parseColor("#69F0AE") else Color.parseColor("#FFC857")))
        }
        body.addView(head)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@SkillsActivity, RTheme.alpha(Color.WHITE, 0.055f), 24, RTheme.alpha(pal.accent, 0.28f))
            setPadding(Ui.dp(this@SkillsActivity, 6), Ui.dp(this@SkillsActivity, 4), Ui.dp(this@SkillsActivity, 6), Ui.dp(this@SkillsActivity, 4))
        }
        card.build()
        body.addView(card)
    }

    private fun LinearLayout.row(title: String, sub: String, onClick: () -> Unit) {
        if (childCount > 0) {
            addView(View(context).apply { setBackgroundColor(RTheme.alpha(Color.WHITE, 0.06f)) },
                Ui.lp(Ui.MATCH, 1).apply { marginStart = Ui.dp(context, 12); marginEnd = Ui.dp(context, 12) })
        }
        val r = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 12), Ui.dp(context, 12), Ui.dp(context, 12), Ui.dp(context, 12))
            setOnClickListener { onClick() }
        }
        val t = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        t.addView(Ui.text(context, title, 15.5f, Color.WHITE))
        t.addView(Ui.text(context, sub, 12f, RTheme.alpha(Color.WHITE, 0.55f)))
        r.addView(t, Ui.lp(0, Ui.WRAP, 1f))
        r.addView(Ui.text(context, "›", 18f, pal.accent2, true))
        addView(r)
    }
}
