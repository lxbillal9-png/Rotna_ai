package com.ratna.app

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Extra themed Ratna screens. Uses only platform widgets; no new dependencies. */
object RatnaScreens {
    private const val PREF = "ratna_ui_theme"
    private data class Theme(val name: String, val bg: String, val accent: String, val second: String)
    private val themes = listOf(
        Theme("নীল-বেগুনি নিয়ন", "#090B18", "#8B5CF6", "#2585F7"),
        Theme("সাইবার ব্লু", "#06121D", "#00C8FF", "#2864FF"),
        Theme("রয়্যাল পার্পল", "#12091F", "#B45CFF", "#6B3DDB"),
        Theme("এমেরাল্ড", "#061712", "#20D6A0", "#087F78"),
        Theme("রোজ পিঙ্ক", "#1A0A18", "#FF6FB5", "#A45CFF"),
        Theme("গোল্ড প্রিমিয়াম", "#171208", "#F5C45E", "#B77A25")
    )

    fun show(context: MainActivity, openSettings: () -> Unit) {
        val dialog = Dialog(context)
        val theme = selected(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 12))
            background = shape(theme.bg, 24f)
        }
        val top = row(context)
        top.addView(label(context, "✦  রত্না AI", 21f, Color.WHITE, true), weight())
        top.addView(action(context, "✕", theme) { dialog.dismiss() }, fixed(context, 44))
        root.addView(top)
        root.addView(label(context, "তোমার ব্যক্তিগত AI সঙ্গী", 12f, 0xFFB9B3CC.toInt(), false))

        val body = FrameColumn(context)
        val nav = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(context, 10), 0, dp(context, 10)) }
        val pages = listOf("হোম", "ভয়েস", "চ্যাট", "ছবি", "থিম", "সেটিংস", "পরিচিতি", "চার্জ")
        fun render(page: String) {
            body.removeAllViews()
            when (page) {
                "হোম" -> {
                    body.addView(panel(context, theme, "✧  স্বাগতম", "হ্যালো! আমি রত্না। তোমার পাশে আছি সব সময়।\n\nআজ কী করতে পারি?"))
                    body.addView(panel(context, theme, "⚡ দ্রুত কাজ", "🎙  ভয়েস কমান্ড\n\n💬  AI চ্যাট\n\n🎨  AI ছবি তৈরি\n\n⚙  স্মার্ট সেটিংস"))
                    body.addView(action(context, "চ্যাট শুরু করো", theme) { dialog.dismiss(); Toast.makeText(context, "নিচের চ্যাট বক্সে রত্নাকে লিখে বলো।", Toast.LENGTH_SHORT).show() })
                }
                "ভয়েস" -> {
                    body.addView(panel(context, theme, "◉  ভয়েস অ্যাসিস্ট্যান্ট", "রত্নার সাথে কথা বলতে মাইক্রোফোন বাটন চাপো।\n\nভয়েস নির্বাচন ও পরীক্ষা করতে নিচের বাটন ব্যবহার করো।"))
                    body.addView(action(context, "ভয়েস সেটিংস খুলুন", theme) { dialog.dismiss(); openSettings() })
                }
                "চ্যাট" -> {
                    body.addView(panel(context, theme, "✦  স্মার্ট চ্যাট", "তোমার বর্তমান AI চ্যাট অপরিবর্তিত আছে। এই প্যানেল বন্ধ করে মূল স্ক্রিনের মেসেজ বক্সে লিখে পাঠাও।"))
                    body.addView(action(context, "চ্যাটে ফিরে যাও", theme) { dialog.dismiss() })
                }
                "ছবি" -> {
                    body.addView(panel(context, theme, "▧  AI ছবি তৈরি", "ছবির বর্ণনা লিখে তৈরি করার সুবিধা পরবর্তী API সংযোগের জন্য প্রস্তুত করতে হবে। এই সংস্করণে ছবি তৈরি এখনো চালু নয়।"))
                    val prompt = EditText(context).apply { hint = "কেমন ছবি তৈরি করতে চাও?"; setTextColor(Color.WHITE); setHintTextColor(0xFFAAA2BA.toInt()); background = shape("#202238", 14f); setPadding(18, 14, 18, 14) }
                    body.addView(prompt, LinearLayout.LayoutParams(-1, dp(context, 54)).apply { topMargin = dp(context, 12) })
                    body.addView(action(context, "বর্ণনা কপি করো", theme) { val s = prompt.text.toString(); if (s.isNotBlank()) { val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager; cm.setPrimaryClip(android.content.ClipData.newPlainText("Ratna prompt", s)); Toast.makeText(context, "বর্ণনা কপি হয়েছে", Toast.LENGTH_SHORT).show() } })
                }
                "থিম" -> {
                    body.addView(panel(context, theme, "🎨  থিম নির্বাচন", "পছন্দের রং নির্বাচন করো। এই থিমটি রত্নার নতুন স্ক্রিনগুলোর জন্য সংরক্ষিত হবে।"))
                    themes.forEach { t ->
                        val b = action(context, "●  ${t.name}${if (selected(context).name == t.name) "  ✓" else ""}", t) { context.getSharedPreferences("ratna_ui", Context.MODE_PRIVATE).edit().putInt(PREF, themes.indexOf(t)).apply(); Toast.makeText(context, "${t.name} নির্বাচন করা হয়েছে", Toast.LENGTH_SHORT).show(); render("থিম") }
                        body.addView(b)
                    }
                }
                "সেটিংস" -> {
                    body.addView(panel(context, theme, "⚙  সেটিংস", "Gemini API Key, ব্যক্তিগত তথ্য, নোটিফিকেশন, চার্জিং ঘোষণা এবং ফোন কন্ট্রোল আগের সেটিংসেই থাকবে।"))
                    body.addView(action(context, "সব সেটিংস খুলুন", theme) { dialog.dismiss(); openSettings() })
                }
                "পরিচিতি" -> body.addView(panel(context, theme, "✦  Ratna AI", "তোমার বাংলা AI সঙ্গী।\n\nভয়েস, স্মার্ট চ্যাট, ফোন কন্ট্রোল এবং চার্জিং অ্যালার্ট—সব এক জায়গায়।"))
                "চার্জ" -> {
                    body.addView(panel(context, theme, "⚡  চার্জিং ভয়েস", "তোমার আগের ৯টি বাংলা MP3 ঘোষণা এবং চার্জিং মনিটর সার্ভিস অক্ষত রাখা হয়েছে।\n\nচার্জার লাগানো/খোলা, ২০%, ৫০%, ৮০%, ১০০% এবং কম ব্যাটারির ঘোষণা চালু/বন্ধ করতে সেটিংস ব্যবহার করো।"))
                    body.addView(action(context, "চার্জিং সেটিংস খুলুন", theme) { dialog.dismiss(); openSettings() })
                }
            }
        }
        pages.forEach { p ->
            val b = TextView(context).apply { text = p; textSize = 10f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setPadding(dp(context, 7), dp(context, 10), dp(context, 7), dp(context, 10)); background = shape("#29233E", 12f); setOnClickListener { render(p) } }
            nav.addView(b, LinearLayout.LayoutParams(0, dp(context, 42), 1f).apply { setMargins(dp(context, 2), 0, dp(context, 2), 0) })
        }
        val scroll = ScrollView(context).apply { isFillViewport = true; addView(body) }
        root.addView(nav)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * .94f).toInt(), (context.resources.displayMetrics.heightPixels * .86f).toInt())
        render("হোম")
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * .94f).toInt(), (context.resources.displayMetrics.heightPixels * .86f).toInt())
    }

    private class FrameColumn(c: Context) : LinearLayout(c) { init { orientation = LinearLayout.VERTICAL; setPadding(0, dp(c, 4), 0, dp(c, 10)) } }
    private fun selected(c: Context) = themes[c.getSharedPreferences("ratna_ui", Context.MODE_PRIVATE).getInt(PREF, 0).coerceIn(themes.indices)]
    private fun panel(c: Context, t: Theme, title: String, text: String) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16)); background = shape("#22202D", 18f); addView(label(c, title, 17f, Color.WHITE, true)); addView(label(c, text, 14f, 0xFFD5D0E2.toInt(), false).apply { setPadding(0, dp(c, 9), 0, 0) }); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 10) } }
    private fun action(c: Context, text: String, t: Theme, click: () -> Unit) = TextView(c).apply { this.text = text; gravity = Gravity.CENTER; textSize = 14f; setTextColor(Color.WHITE); setPadding(dp(c, 12), dp(c, 13), dp(c, 12), dp(c, 13)); background = shape(t.accent, 16f); setOnClickListener { click() }; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 8) } }
    private fun label(c: Context, text: String, size: Float, color: Int, bold: Boolean) = TextView(c).apply { this.text = text; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD); setPadding(0, dp(c, 3), 0, dp(c, 3)) }
    private fun row(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun shape(color: String, radius: Float) = GradientDrawable().apply { setColor(Color.parseColor(color)); cornerRadius = radius }
    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    private fun weight() = LinearLayout.LayoutParams(0, -2, 1f)
    private fun fixed(c: Context, w: Int) = LinearLayout.LayoutParams(dp(c, w), dp(c, 42))
}
