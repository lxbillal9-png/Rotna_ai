package com.ratna.app

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Voice Studio — ৩০টি আসল Gemini Live কণ্ঠ ক্যাটাগরি ধরে সাজানো।
 * নতুন কোনো ইঞ্জিন/সার্ভিস নেই: নমুনা = বিদ্যমান VoiceDemo, সংরক্ষণ = বিদ্যমান Prefs.setVoice।
 */
class VoiceStudioActivity : AppCompatActivity() {

    private lateinit var pal: RTheme.Palette
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private val tabs = ArrayList<TextView>()
    private var tab = 0

    private val tabNames = listOf("সব", "Female", "Male", "Friendly", "Professional", "Bengali", "English", "Regional")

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
            setPadding(Ui.dp(this@VoiceStudioActivity, 14), Ui.dp(this@VoiceStudioActivity, 10),
                Ui.dp(this@VoiceStudioActivity, 18), Ui.dp(this@VoiceStudioActivity, 6))
        }
        head.addView(IconView(this).apply { kind = IconView.Kind.BACK; setOnClickListener { finish() } },
            Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)))
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(Ui.text(this, "◆ Voice Studio", 22f, pal.gold, true))
        tcol.addView(Ui.text(this, "আসল Gemini Live কণ্ঠ — বাছাই ও নমুনার একমাত্র জায়গা", 12f, RTheme.alpha(Color.WHITE, 0.6f)))
        head.addView(tcol, Ui.lp(0, Ui.WRAP, 1f))
        head.addView(Ui.text(this, "⏹ থামান", 13f, pal.accent2, true).apply {
            setPadding(Ui.dp(this@VoiceStudioActivity, 10), Ui.dp(this@VoiceStudioActivity, 8),
                Ui.dp(this@VoiceStudioActivity, 4), Ui.dp(this@VoiceStudioActivity, 8))
            setOnClickListener { VoiceDemo.stop() }
        })
        col.addView(head)

        status = Ui.text(this, "", 12.5f, RTheme.alpha(Color.WHITE, 0.75f)).apply {
            setPadding(Ui.dp(this@VoiceStudioActivity, 20), 0, Ui.dp(this@VoiceStudioActivity, 20), Ui.dp(this@VoiceStudioActivity, 8))
        }
        col.addView(status)
        col.addView(Ui.text(this, "↻ আরও কণ্ঠ আনুন (Gemini 4 Live)", 13.5f, pal.accent2, true).apply {
            setPadding(Ui.dp(this@VoiceStudioActivity, 20), 0, Ui.dp(this@VoiceStudioActivity, 20), Ui.dp(this@VoiceStudioActivity, 10))
            setOnClickListener { loadMore(this) }
        })

        val tabRow = LinearLayout(this).apply {
            setPadding(Ui.dp(this@VoiceStudioActivity, 14), 0, Ui.dp(this@VoiceStudioActivity, 14), Ui.dp(this@VoiceStudioActivity, 8))
        }
        tabNames.forEachIndexed { i, n ->
            val t = Ui.text(this, n, 13.5f, Color.WHITE, true, Gravity.CENTER).apply {
                setPadding(Ui.dp(this@VoiceStudioActivity, 14), Ui.dp(this@VoiceStudioActivity, 8),
                    Ui.dp(this@VoiceStudioActivity, 14), Ui.dp(this@VoiceStudioActivity, 8))
                setOnClickListener { tab = i; render() }
            }
            tabs.add(t)
            tabRow.addView(t, Ui.lp(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.dp(this@VoiceStudioActivity, 6) })
        }
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow)
        })

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@VoiceStudioActivity, 16), Ui.dp(this@VoiceStudioActivity, 4),
                Ui.dp(this@VoiceStudioActivity, 16), Ui.dp(this@VoiceStudioActivity, 30))
        }
        col.addView(ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER; addView(list) }, Ui.lp(Ui.MATCH, 0, 1f))
        setContentView(root)
        render()
    }

    override fun onStop() {
        super.onStop()
        VoiceDemo.stop()   // অডিও রিসোর্স ছেড়ে দেওয়া; একসঙ্গে একটার বেশি নমুনা চলে না (VoiceDemo.stop আগেরটা বন্ধ করে)
    }

    private fun loadMore(btn: TextView) {
        btn.isEnabled = false; btn.alpha = 0.5f
        Toast.makeText(this, "Google থেকে কণ্ঠের তালিকা আনা হচ্ছে…", Toast.LENGTH_SHORT).show()
        ExtendedVoices.refresh(this) { _, msg ->
            if (isFinishing || isDestroyed) return@refresh
            btn.isEnabled = true; btn.alpha = 1f
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            render()
        }
    }

    /** কার্ডে দেখানোর একক: মূল ৩০টি অথবা API থেকে আনা Extended কণ্ঠ */
    private class Item(val name: String, val gender: VoiceCatalog.Gender, val detail: String,
                       val friendly: Boolean, val pro: Boolean, val ext: Boolean, val lang: String)

    private fun allItems(): List<Item> {
        val core = VoiceCatalog.entries.map {
            Item(it.name, it.gender, Prefs.VOICE_STYLE[it.name] ?: "", it.friendly, it.professional, false, "")
        }
        val ext = ExtendedVoices.cached(this).map {
            Item(it.id, it.gender, listOf(it.lang, it.accent, it.persona).filter { x -> x.isNotBlank() }.joinToString(" · "), false, false, true, it.lang)
        }
        return core + ext
    }

    // ---- বাংলা উচ্চারণ ভালো — ব্যবহারকারী শুনে নিজে চিহ্নিত করেন ----
    private fun bnGood(): Set<String> =
        (Prefs.sp2(this).getString("studioBnGood", "") ?: "").split(",").filter { it.isNotBlank() }.toSet()

    private fun toggleBn(name: String) {
        val s = bnGood().toMutableSet()
        if (!s.add(name)) s.remove(name)
        Prefs.sp2(this).edit().putString("studioBnGood", s.joinToString(",")).apply()
        render()
    }

    private fun render() {
        val cur = Prefs.voice(this)
        status.text = "বর্তমান কণ্ঠ: $cur\n" +
            "সব কণ্ঠ Online (Gemini Live)। Extended কণ্ঠ gemini-4-live মডেলে চলে — আপনার Key-তে সেটা চালু না থাকলে নমুনা বাজবে না। ইন্টারনেট না থাকলে ফোনের নিজস্ব অফলাইন TTS চলে — এই স্টুডিও সেটা বদলায় না। " +
            "নতুন কণ্ঠ পরের লাইভ সেশন থেকে প্রযোজ্য।"
        tabs.forEachIndexed { i, t ->
            val on = i == tab
            t.setTextColor(if (on) Color.WHITE else RTheme.alpha(Color.WHITE, 0.7f))
            t.background = Ui.rounded(this, if (on) RTheme.alpha(pal.accent, 0.75f) else RTheme.alpha(Color.WHITE, 0.07f), 20,
                if (on) pal.accent else RTheme.alpha(Color.WHITE, 0.15f))
        }
        list.removeAllViews()

        if (tab == 7) { renderRegional(); return }

        val good = bnGood()
        val every = allItems()
        val items = when (tab) {
            1 -> every.filter { it.gender == VoiceCatalog.Gender.FEMALE }
            2 -> every.filter { it.gender == VoiceCatalog.Gender.MALE }
            3 -> every.filter { it.friendly }
            4 -> every.filter { it.pro }
            5 -> every.filter { it.name in good }
            6 -> every.filter { !it.ext || it.lang.startsWith("en", true) }
            else -> every
        }
        if (tab == 1 || tab == 2) {
            list.addView(note("ছেলে/মেয়ে চিহ্ন Google-এর প্রকাশিত তালিকা অনুযায়ী, অনানুষ্ঠানিক। শুনে মিলিয়ে নিন।"))
        }
        if (tab == 5) {
            list.addView(note(if (items.isEmpty())
                "এখনো কোনো কণ্ঠ বাংলায় ভালো হিসেবে চিহ্নিত নেই। নমুনা শুনে যে কণ্ঠের বাংলা উচ্চারণ ভালো লাগে, তার কার্ডে \"বাংলা ✓\" চাপুন — অ্যাপ নিজে কোনো কণ্ঠকে সেরা বলে দাবি করে না।"
                else "আপনার চিহ্নিত কণ্ঠ।"))
        }
        if (tab == 6) {
            list.addView(note("মূল ৩০টি কণ্ঠ বহুভাষিক; ইংরেজিতেও একই কণ্ঠ কাজ করে।"))
        }
        items.forEach { list.addView(card(it, cur, good)) }
    }

    private fun note(s: String) = Ui.text(this, s, 12.5f, RTheme.alpha(Color.WHITE, 0.6f)).apply {
        setPadding(Ui.dp(this@VoiceStudioActivity, 4), Ui.dp(this@VoiceStudioActivity, 4), Ui.dp(this@VoiceStudioActivity, 4), Ui.dp(this@VoiceStudioActivity, 8))
    }

    private fun renderRegional() {
        list.addView(note("আঞ্চলিক ভাষা এখন একই ৩০টি কণ্ঠ দিয়ে চলে (বর্তমান আঞ্চলিক ভাষা: ${Regional.label(this)}; বদলাতে Settings → আঞ্চলিক ভাষা)। " +
            "নিচের জায়গাগুলো ভবিষ্যতের আলাদা আঞ্চলিক কণ্ঠের জন্য রাখা; যতক্ষণ আসল কণ্ঠ নেই, কোনো ভুয়া কণ্ঠ দেখানো হয় না।"))
        VoiceCatalog.REGIONAL_SLOTS.forEach { (_, label) ->
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.rounded(this@VoiceStudioActivity, RTheme.alpha(Color.WHITE, 0.04f), 20, RTheme.alpha(Color.WHITE, 0.12f))
                setPadding(Ui.dp(this@VoiceStudioActivity, 16), Ui.dp(this@VoiceStudioActivity, 14), Ui.dp(this@VoiceStudioActivity, 16), Ui.dp(this@VoiceStudioActivity, 14))
            }
            c.addView(Ui.text(this, label, 16f, Color.WHITE, true))
            c.addView(Ui.text(this, "শীঘ্রই — আলাদা আঞ্চলিক কণ্ঠ এখনো নেই", 12.5f, RTheme.alpha(Color.WHITE, 0.55f)))
            list.addView(c, Ui.lp(Ui.MATCH, Ui.WRAP).apply { bottomMargin = Ui.dp(this@VoiceStudioActivity, 10) })
        }
    }

    private fun pill(label: String, fill: Int, onClick: () -> Unit) =
        Ui.text(this, label, 13.5f, Color.WHITE, true, Gravity.CENTER).apply {
            setPadding(Ui.dp(this@VoiceStudioActivity, 16), Ui.dp(this@VoiceStudioActivity, 9),
                Ui.dp(this@VoiceStudioActivity, 16), Ui.dp(this@VoiceStudioActivity, 9))
            background = Ui.rounded(this@VoiceStudioActivity, fill, 18)
            setOnClickListener { Ui.bounce(this); onClick() }
        }

    private fun card(e: Item, cur: String, good: Set<String>): View {
        val sel = e.name == cur
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@VoiceStudioActivity,
                if (sel) RTheme.alpha(pal.accent, 0.14f) else RTheme.alpha(Color.WHITE, 0.055f), 22,
                if (sel) pal.accent else RTheme.alpha(Color.WHITE, 0.14f), if (sel) 2 else 1)
            setPadding(Ui.dp(this@VoiceStudioActivity, 16), Ui.dp(this@VoiceStudioActivity, 14),
                Ui.dp(this@VoiceStudioActivity, 16), Ui.dp(this@VoiceStudioActivity, 14))
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(Ui.text(this, e.name, 18f, Color.WHITE, true), Ui.lp(0, Ui.WRAP, 1f))
        if (sel) top.addView(Ui.text(this, "✓ নির্বাচিত", 13f, pal.accent, true))
        c.addView(top)

        val gender = if (e.gender == VoiceCatalog.Gender.FEMALE) "Female · মেয়ে" else "Male · ছেলে"
        val tags = ArrayList<String>()
        if (e.friendly) tags.add("Friendly")
        if (e.pro) tags.add("Professional")
        c.addView(Ui.text(this, gender + (if (e.detail.isBlank()) "" else "  ·  " + e.detail) +
            (if (tags.isEmpty()) "" else "  ·  " + tags.joinToString(", ")), 13f, RTheme.alpha(Color.WHITE, 0.75f)))
        c.addView(Ui.text(this, if (e.ext) "Extended  ·  Online (Gemini 4 Live)" else "ভাষা: বাংলা, ইংরেজিসহ বহুভাষিক  ·  Online (Gemini Live)",
            12f, RTheme.alpha(Color.WHITE, 0.5f)))

        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(pill("▶ Preview", RTheme.alpha(pal.accent2, 0.55f)) { preview(e) })
        row.addView(pill(if (sel) "বাছাই করা" else "Select", if (sel) RTheme.alpha(Color.WHITE, 0.18f) else pal.accent) { select(e) },
            Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(this@VoiceStudioActivity, 8) })
        val isGood = e.name in good
        row.addView(pill(if (isGood) "বাংলা ✓" else "বাংলা?", if (isGood) Color.parseColor("#2E9E6B") else RTheme.alpha(Color.WHITE, 0.12f)) { toggleBn(e.name) },
            Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.dp(this@VoiceStudioActivity, 8) })
        c.addView(row, Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.dp(this@VoiceStudioActivity, 10) })

        val lp = Ui.lp(Ui.MATCH, Ui.WRAP).apply { bottomMargin = Ui.dp(this@VoiceStudioActivity, 10) }
        c.layoutParams = lp
        return c
    }

    private fun preview(e: Item) {
        Toast.makeText(this, "${e.name} কণ্ঠের নমুনা আসছে…", Toast.LENGTH_SHORT).show()
        val female = e.gender == VoiceCatalog.Gender.FEMALE
        VoiceDemo.playCustom(this, e.name,
            if (female) VoiceCatalog.FEMALE_DEMO else VoiceCatalog.MALE_DEMO,
            if (female) VoiceCatalog.FEMALE_WHO else VoiceCatalog.MALE_WHO,
            if (e.ext) Prefs.EXT_MODEL else null) { msg ->
            if (!isFinishing && !isDestroyed) Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
    }

    private fun select(e: Item) {
        Prefs.setVoice(this, e.name)
        Toast.makeText(this, "বর্তমান কণ্ঠ: ${e.name}", Toast.LENGTH_SHORT).show()
        render()
    }
}
