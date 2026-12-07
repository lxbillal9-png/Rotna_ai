package com.ratna.app

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * রত্নার সেটিংস: পুরো স্ক্রিনের নিয়ন ডিজাইন। থিমের রং RatnaScreens-এর থিম থেকে আসে।
 */
object SettingsScreen {

    fun show(context: MainActivity, onClearChat: () -> Unit) {
        val dialog = Dialog(context)
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val t = RatnaScreens.currentTheme(context)

        fun rounded(color: String, radius: Int = 18, stroke: String? = null) =
            GradientDrawable().apply {
                setColor(Color.parseColor(color))
                cornerRadius = dp(radius).toFloat()
                if (stroke != null) setStroke(dp(1), Color.parseColor(stroke))
            }

        fun label(
            text: String,
            size: Float = 15f,
            color: Int = Color.WHITE,
            bold: Boolean = false,
            gravity: Int = Gravity.START
        ) = TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            this.gravity = gravity
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(dp(2).toFloat(), 1f)
        }

        fun gap(parent: LinearLayout, h: Int = 10) {
            parent.addView(View(context), LinearLayout.LayoutParams(1, dp(h)))
        }

        // সেকশন কার্ড: আইকন + শিরোনাম + ছোট ব্যাখ্যা
        fun section(parent: LinearLayout, icon: String, title: String, hint: String? = null): LinearLayout {
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(15), dp(16), dp(16))
                background = rounded("#171D38", 20, "#394C8A")
            }
            val head = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val badge = label(icon, 18f, Color.WHITE, true, Gravity.CENTER).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor(t.accent), Color.parseColor(t.second))
                ).apply { cornerRadius = dp(12).toFloat() }
            }
            head.addView(badge, LinearLayout.LayoutParams(dp(38), dp(38)))
            head.addView(label(title, 16f, Color.WHITE, true).apply { setPadding(dp(12), 0, 0, 0) },
                LinearLayout.LayoutParams(0, -2, 1f))
            box.addView(head)
            if (!hint.isNullOrBlank()) {
                gap(box, 8)
                box.addView(label(hint, 12f, Color.rgb(185, 194, 226)))
            }
            gap(box, 10)
            parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(13) })
            return box
        }

        fun field(hint: String, value: String, lines: Int = 1): EditText = EditText(context).apply {
            this.hint = hint
            setHintTextColor(Color.rgb(150, 160, 195))
            setTextColor(Color.WHITE)
            textSize = 14f
            setText(value)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded("#0E1430", 14, "#4A5FA8")
            if (lines <= 1) {
                setSingleLine()
            } else {
                minLines = lines
                gravity = Gravity.TOP
            }
        }

        fun switchRow(parent: LinearLayout, text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
            val sw = Switch(context).apply {
                this.text = text
                textSize = 14f
                setTextColor(Color.WHITE)
                isChecked = checked
                setPadding(0, dp(6), 0, dp(6))
                setOnCheckedChangeListener { _: CompoundButton, c: Boolean -> onChange(c) }
            }
            parent.addView(sw, LinearLayout.LayoutParams(-1, -2))
        }

        fun pillButton(parent: LinearLayout, title: String, filled: Boolean, onClick: () -> Unit) {
            val b = TextView(context).apply {
                text = title
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = if (filled) GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor(t.accent), Color.parseColor(t.second))
                ).apply { cornerRadius = dp(22).toFloat() }
                else rounded("#1B2447", 22, t.second)
                setOnClickListener { onClick() }
            }
            parent.addView(b, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
        }

        // ---------- মূল কাঠামো ----------
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(t.bgTop), Color.parseColor(t.bgBottom))
            )
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = label("‹", 32f, Color.WHITE, false, Gravity.CENTER).apply {
            background = rounded("#20294B", 16, "#5269B8")
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(42), dp(42)))
        val titleBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        titleBox.addView(label("সেটিংস", 20f, Color.WHITE, true))
        titleBox.addView(label("রত্নাকে নিজের মতো সাজাও", 11f, Color.rgb(170, 190, 235)))
        header.addView(titleBox, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)
        gap(root, 10)

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(14))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // ---------- ১. API Key ----------
        val keyBox = section(body, "🔑", "Gemini API Key",
            "aistudio.google.com থেকে বিনামূল্যে কী নিয়ে এখানে বসাও। কী ছাড়া রত্না শুধু সাধারণ মোডে চলে।")
        val keyField = field("AIza...", Prefs.apiKey(context))
        keyBox.addView(keyField, LinearLayout.LayoutParams(-1, -2))

        // ---------- ২. ব্যক্তিগত তথ্য ----------
        val infoBox = section(body, "💭", "আমার তথ্য",
            "নাম, পছন্দ, অপছন্দ, যা রত্নার মনে রাখা দরকার।")
        val infoField = field("যেমন: আমার নাম বিলাল, আমি সিলেটে থাকি...", Prefs.info(context), 4)
        infoBox.addView(infoField, LinearLayout.LayoutParams(-1, -2))

        // ---------- ৩. রত্নার কণ্ঠ ----------
        val voiceBox = section(body, "🎙", "রত্নার কণ্ঠ",
            "যেটা চাপবে সেটা বেছে নেওয়া হবে এবং নমুনা শোনাবে। লাইভ কথার সময়ও এই কণ্ঠেই রত্না কথা বলবে।")
        val chips = ArrayList<TextView>()
        fun paintChips() {
            val cur = Prefs.gVoice(context)
            val sweet = Prefs.sweet(context)
            chips.forEach { c ->
                val picked = sweet && c.text.toString() == cur
                c.background = if (picked) GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor(t.accent), Color.parseColor(t.second))
                ).apply { cornerRadius = dp(18).toFloat() }
                else rounded("#1B2447", 18, "#4A5FA8")
            }
        }
        GeminiVoice.VOICES.chunked(3).forEach { group ->
            val r = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            group.forEach { name ->
                val chip = label(name, 14f, Color.WHITE, true, Gravity.CENTER).apply {
                    setPadding(dp(8), dp(11), dp(8), dp(11))
                    setOnClickListener {
                        Prefs.setSweet(context, true)
                        Prefs.setGVoice(context, name)
                        paintChips()
                        Speaker.stop()
                        Speaker.speak(context, "হ্যালো, আমি রত্না। তোমার সাথে কথা বলতে আমার খুব ভালো লাগে।")
                    }
                }
                chips.add(chip)
                r.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                })
            }
            // শেষ সারিতে কম থাকলে ফাঁকা জায়গা রাখি, যাতে মাপ ঠিক থাকে
            repeat(3 - group.size) {
                r.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            }
            voiceBox.addView(r, LinearLayout.LayoutParams(-1, -2))
        }
        paintChips()

        // ---------- ৪. স্বয়ংক্রিয় ঘোষণা ----------
        val autoBox = section(body, "🔔", "স্বয়ংক্রিয় ঘোষণা")
        switchRow(autoBox, "নোটিফিকেশন কণ্ঠে পড়ে শোনাও", Prefs.readNotif(context)) {
            Prefs.setReadNotif(context, it)
        }
        switchRow(autoBox, "চার্জ দিলে ও খুললে কণ্ঠে বলো", Prefs.chargeTalk(context)) {
            Prefs.setChargeTalk(context, it)
        }

        // ---------- ৫. ফোন কন্ট্রোল ----------
        val phoneBox = section(body, "📱", "ফোন কন্ট্রোল",
            "অ্যাপ খোলা, ক্লিক, স্ক্রল আর নোটিফিকেশন পড়ার জন্য এই দুটো অনুমতি দিতে হয়।")
        pillButton(phoneBox, "ফোন কন্ট্রোল চালু করুন (Accessibility)", false) {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        pillButton(phoneBox, "নোটিফিকেশন অ্যাক্সেস চালু করুন", false) {
            context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

        // ---------- ৬. কথোপকথন ----------
        val chatBox = section(body, "🗑", "কথোপকথন", "চ্যাটের লেখা আর রত্নার মনে থাকা আজকের কথা মুছে যাবে।")
        pillButton(chatBox, "কথোপকথন মুছুন", false) {
            onClearChat()
            Toast.makeText(context, "কথোপকথন মুছে গেছে", Toast.LENGTH_SHORT).show()
        }

        // ---------- সেভ বোতাম (নিচে স্থির) ----------
        gap(root, 8)
        pillButton(root, "✓  সেভ করুন", true) {
            Prefs.setApiKey(context, keyField.text.toString())
            Prefs.setInfo(context, infoField.text.toString())
            Toast.makeText(context, "সেভ হয়েছে ❤️", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.setContentView(root)
        dialog.setCancelable(true)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
        dialog.window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        )
        dialog.window?.statusBarColor = Color.parseColor(t.bgTop)
        dialog.window?.navigationBarColor = Color.parseColor(t.bgBottom)
    }
}
