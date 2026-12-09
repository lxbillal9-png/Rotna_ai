package com.ratna.app

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Ratna AI full-screen, multi-page neon UI.
 * Each destination has its own layout; existing chat, voice and battery services stay in MainActivity.
 */
object RatnaScreens {
    private const val PREF = "ratna_ui"
    private const val THEME_KEY = "ratna_ui_theme"

    private data class Theme(
        val name: String,
        val bgTop: String,
        val bgBottom: String,
        val accent: String,
        val second: String,
        val preview: Int
    )

    private val themes = listOf(
        Theme("নিয়ন ডার্ক", "#03091C", "#071B43", "#7B42FF", "#00CFFF", R.drawable.theme_neon),
        Theme("পার্পল গ্লো", "#10051F", "#210A46", "#C044FF", "#6A4CFF", R.drawable.theme_purple),
        Theme("নীল সাগর", "#031326", "#063C66", "#00CFFF", "#286BFF", R.drawable.theme_blue),
        Theme("সবুজ নেচার", "#041A17", "#063C2D", "#19D89A", "#00A878", R.drawable.theme_green),
        Theme("গোল্ডেন প্রিমিয়াম", "#1A1104", "#3A2608", "#FFC247", "#E68A20", R.drawable.theme_gold),
        Theme("রোজ পিংক", "#20091D", "#3D0C3C", "#FF58B6", "#A64CFF", R.drawable.theme_pink)
    )

    fun show(context: MainActivity, openSettings: () -> Unit, openVoice: () -> Unit) {
        val dialog = Dialog(context)
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        fun selected(): Theme {
            val index = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt(THEME_KEY, 0).coerceIn(themes.indices)
            return themes[index]
        }
        fun gradient(t: Theme, radius: Float = 22f) = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(t.bgTop), Color.parseColor(t.bgBottom))
        ).apply { cornerRadius = dp(radius.toInt()).toFloat() }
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
        fun addGap(parent: LinearLayout, height: Int = 12) {
            parent.addView(View(context), LinearLayout.LayoutParams(1, dp(height)))
        }
        fun card(parent: LinearLayout, title: String, subtitle: String? = null, t: Theme = selected()): LinearLayout {
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(15), dp(14), dp(15), dp(14))
                background = rounded("#171D38", 19, "#394C8A")
            }
            box.addView(label(title, 16f, Color.WHITE, true))
            if (!subtitle.isNullOrBlank()) {
                addGap(box, 6)
                box.addView(label(subtitle, 13f, Color.rgb(205, 211, 238)))
            }
            parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(11)
            })
            return box
        }
        fun button(parent: LinearLayout, title: String, t: Theme = selected(), onClick: () -> Unit) {
            val b = TextView(context).apply {
                text = title
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor(t.accent), Color.parseColor(t.second))
                ).apply { cornerRadius = dp(24).toFloat() }
                setOnClickListener { onClick() }
            }
            parent.addView(b, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            })
        }
        fun tile(parent: LinearLayout, symbol: String, title: String, t: Theme, onClick: () -> Unit) {
            val b = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(12), dp(5), dp(12))
                background = rounded("#151D3B", 17, t.accent)
                setOnClickListener { onClick() }
                addView(label(symbol, 27f, Color.parseColor(t.second), true, Gravity.CENTER))
                addGap(this, 6)
                addView(label(title, 12f, Color.WHITE, true, Gravity.CENTER))
            }
            parent.addView(b, LinearLayout.LayoutParams(0, dp(94), 1f).apply {
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
        fun row(parent: LinearLayout, weight: Boolean = false): LinearLayout {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            parent.addView(r, if (weight) LinearLayout.LayoutParams(-1, 0, 1f)
                else LinearLayout.LayoutParams(-1, -2))
            return r
        }
        fun pageImage(parent: LinearLayout, res: Int, height: Int, radius: Int = 18) {
            val iv = ImageView(context).apply {
                setImageResource(res)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded("#202747", radius, "#5269B8")
                clipToOutline = true
            }
            parent.addView(iv, LinearLayout.LayoutParams(-1, dp(height)).apply {
                bottomMargin = dp(12)
            })
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(17), dp(12), dp(17), dp(12))
            background = gradient(selected(), 0f)
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = label("‹", 34f, Color.WHITE, false, Gravity.CENTER).apply {
            background = rounded("#20294B", 16, "#5269B8")
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(42), dp(42)))
        val titleBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        val title = label("Ratna AI", 19f, Color.WHITE, true)
        val subtitle = label("Smart AI Assistant", 10f, Color.rgb(170, 190, 235))
        titleBox.addView(title)
        titleBox.addView(subtitle)
        header.addView(titleBox, LinearLayout.LayoutParams(0, -2, 1f))
        val gear = label("⚙", 23f, Color.WHITE, false, Gravity.CENTER).apply {
            background = rounded("#20294B", 16, "#5269B8")
            setOnClickListener { dialog.dismiss(); openSettings() }
        }
        header.addView(gear, LinearLayout.LayoutParams(dp(42), dp(42)))
        root.addView(header)
        addGap(root, 10)

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(3), 0, dp(22))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        fun render(page: String) {
            val t = selected()
            root.background = gradient(t, 0f)
            body.removeAllViews()
            title.text = when (page) {
                "home" -> "Ratna AI"
                "voice" -> "ভয়েস কমান্ড"
                "chat" -> "Ratna AI • Chat"
                "image" -> "ছবি তৈরি করুন"
                "settings" -> "সেটিংস"
                "theme" -> "থিম নির্বাচন"
                "about" -> "অ্যাপ সম্পর্কে"
                else -> "চার্জিং অ্যালার্ট সেটিংস"
            }
            subtitle.text = when (page) {
                "home" -> "Smart AI Assistant"
                "voice" -> "আমি শুনছি..."
                "chat" -> "Online • তোমার AI সঙ্গী"
                "image" -> "তোমার কল্পনার ছবি"
                "settings" -> "অ্যাপ নিজের মতো সাজাও"
                "theme" -> "পছন্দের রং বেছে নাও"
                "about" -> "Smart • Friendly • Powerful"
                else -> "ব্যাটারি ও চার্জিং ঘোষণা"
            }
            back.setOnClickListener {
                if (page == "home") dialog.dismiss() else render("home")
            }

            when (page) {
                "home" -> {
                    val logo = row(body)
                    logo.gravity = Gravity.CENTER
                    logo.addView(label("💎  Ratna AI", 22f, Color.WHITE, true, Gravity.CENTER))
                    addGap(body, 7)
                    pageImage(body, R.drawable.ratna_portrait, 230, 24)
                    val welcome = card(body, "স্বাগতম! আমি রত্না ❤️",
                        "আপনার ব্যক্তিগত AI সহকারী। কীভাবে সাহায্য করতে পারি?", t)
                    welcome.gravity = Gravity.CENTER
                    addGap(body, 3)
                    val r1 = row(body)
                    tile(r1, "🎙", "ভয়েস কমান্ড", t) { render("voice") }
                    tile(r1, "💬", "চ্যাট করুন", t) { dialog.dismiss() }
                    tile(r1, "▧", "ছবি তৈরি করুন", t) { render("image") }
                    val r2 = row(body)
                    tile(r2, "⚙", "সেটিংস", t) { render("settings") }
                    tile(r2, "🎨", "থিম", t) { render("theme") }
                    tile(r2, "⚡", "চার্জিং", t) { render("charge") }
                    val r3 = row(body)
                    tile(r3, "✦", "পরিচিতি", t) { render("about") }
                    tile(r3, "🎤", "ভয়েস সেটিং", t) { dialog.dismiss(); openSettings() }
                    tile(r3, "⌂", "হোম", t) { render("home") }
                    addGap(body, 8)
                    val footer = card(body, "স্মার্ট AI, সবসময় আপনার সাথে",
                        "ভয়েস • চ্যাট • ছবি • চার্জিং অ্যালার্ট", t)
                    footer.gravity = Gravity.CENTER
                }
                "voice" -> {
                    addGap(body, 18)
                    val micWrap = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(18), dp(22), dp(18), dp(22))
                    }
                    val mic = label("🎙", 58f, Color.WHITE, true, Gravity.CENTER).apply {
                        background = GradientDrawable(
                            GradientDrawable.Orientation.TL_BR,
                            intArrayOf(Color.parseColor(t.accent), Color.parseColor(t.second))
                        ).apply { shape = GradientDrawable.OVAL; setStroke(dp(3), Color.WHITE) }
                    }
                    micWrap.addView(mic, LinearLayout.LayoutParams(dp(170), dp(170)))
                    addGap(micWrap, 18)
                    micWrap.addView(label("এখন কথা বলুন...", 21f, Color.WHITE, true, Gravity.CENTER))
                    addGap(micWrap, 5)
                    micWrap.addView(label("আমি শুনছি...", 14f, Color.rgb(198, 205, 238), false, Gravity.CENTER))
                    addGap(micWrap, 18)
                    micWrap.addView(label("▂ ▄ ▆ ▇ ▅ ▃ ▅ ▇ ▆ ▄ ▂", 24f, Color.parseColor(t.second), true, Gravity.CENTER))
                    body.addView(micWrap)
                    card(body, "💡 উদাহরণ",
                        "“ইউটিউবে একটা গান চালাও”\n“একটা সুন্দর সূর্যাস্তের ছবি আঁকো”\n“আমার মন খারাপ”", t)
                    button(body, "🎙  কথা বলা শুরু করুন", t) {
                        dialog.dismiss()
                        openVoice()
                    }
                    button(body, "ভয়েস সেটিংস", t) { dialog.dismiss(); openSettings() }
                }
                "chat" -> {
                    card(body, "● Ratna AI  •  Online",
                        "হ্যালো! আমি রত্না ❤️\nকীভাবে সাহায্য করতে পারি?", t)
                    val user = card(body, "আপনার মেসেজ",
                        "আমার জন্য একটা সুন্দর কবিতা বলো 😊", t)
                    user.background = rounded("#382071", 18, t.accent)
                    card(body, "Ratna AI",
                        "জীবন হলো একটি পথ,\nস্বপ্ন হলো তার আলো,\nতুমি যদি চেষ্টা করো,\nসফলতা আসবে ভালো... 🌸", t)
                    addGap(body, 8)
                    button(body, "💬  আসল চ্যাটে যান", t) { dialog.dismiss() }
                    label("এখানে গেলে আপনার আগের AI কথোপকথন চালু থাকবে।", 12f,
                        Color.rgb(185, 194, 226)).also { body.addView(it) }
                }
                "image" -> {
                    card(body, "বর্ণনা দিন:",
                        "আপনি কী ধরনের ছবি তৈরি করতে চান, তা বাংলায় বা ইংরেজিতে লিখুন।", t)
                    val prompt = EditText(context).apply {
                        hint = "একটি সুন্দর নীল আকাশ ও সবুজ মাঠ..."
                        setHintTextColor(Color.rgb(166, 175, 208))
                        setTextColor(Color.WHITE)
                        textSize = 15f
                        minLines = 3
                        gravity = Gravity.TOP
                        setPadding(dp(14), dp(13), dp(14), dp(13))
                        background = rounded("#171D38", 16, "#5269B8")
                    }
                    body.addView(prompt, LinearLayout.LayoutParams(-1, dp(105)).apply {
                        bottomMargin = dp(12)
                    })
                    val preview = ImageView(context).apply {
                        setImageResource(R.drawable.ratna_preview)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = rounded("#202747", 18, "#5269B8")
                        clipToOutline = true
                    }
                    body.addView(preview, LinearLayout.LayoutParams(-1, dp(260)).apply { bottomMargin = dp(8) })
                    val msg = label("", 13f, Color.rgb(205, 211, 238), false, Gravity.CENTER)
                    body.addView(msg, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
                    var busy = false
                    button(body, "▧  ছবি তৈরি করুন", t) {
                        val text = prompt.text.toString().trim()
                        if (text.isBlank()) {
                            Toast.makeText(context, "আগে ছবির বর্ণনা লিখুন", Toast.LENGTH_SHORT).show()
                        } else if (busy) {
                            Toast.makeText(context, "একটু অপেক্ষা করো, ছবি আঁকা চলছে", Toast.LENGTH_SHORT).show()
                        } else {
                            busy = true
                            msg.text = "ছবি আঁকছি... ১০–৩০ সেকেন্ড লাগতে পারে"
                            Thread {
                                val bmp = ImageGen.generate(context, text)
                                context.runOnUiThread {
                                    busy = false
                                    if (bmp != null) {
                                        preview.scaleType = ImageView.ScaleType.FIT_CENTER
                                        preview.setImageBitmap(bmp)
                                        msg.text = "ছবি তৈরি হয়েছে ✓"
                                    } else {
                                        msg.text = "ছবি তৈরি হয়নি। ইন্টারনেট ও Gemini Key দেখো।\n" + ImageGen.lastError.take(200)
                                    }
                                }
                            }.start()
                        }
                    }
                    button(body, "⬇  গ্যালারিতে সেভ করুন", t) {
                        val bmp = ImageGen.lastBitmap
                        if (bmp == null) Toast.makeText(context, "আগে একটি ছবি তৈরি করুন", Toast.LENGTH_SHORT).show()
                        else Toast.makeText(context,
                            if (ImageGen.saveToGallery(context, bmp)) "ছবি সেভ হয়েছে (Pictures/Ratna)" else "সেভ করা যায়নি",
                            Toast.LENGTH_SHORT).show()
                    }
                    button(body, "↻  বর্ণনা মুছুন", t) { prompt.setText("") }
                }
                "settings" -> {
                    pageImage(body, R.drawable.ratna_portrait, 145, 18)
                    card(body, "Ratna AI  •  v1.2",
                        "তোমার ব্যক্তিগত AI সহকারী", t)
                    val items = listOf(
                        "🎙  ভয়েস সেটিংস",
                        "🌐  এলাকার ভাষা (সিলেটি ইত্যাদি)",
                        "✦  AI ব্যক্তিত্ব",
                        "🔔  নোটিফিকেশন",
                        "🎨  থিম ও ডিজাইন",
                        "🔒  গোপনীয়তা ও নিরাপত্তা",
                        "ⓘ  অ্যাপ সম্পর্কে"
                    )
                    items.forEachIndexed { index, item ->
                        val c = card(body, item, "›", t)
                        c.setOnClickListener {
                            when (index) {
                                2 -> context.showPersona()
                                3 -> { try { context.startActivity(android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) } catch (_: Exception) { } }
                                4 -> render("theme")
                                5 -> context.showPrivacy()
                                6 -> render("about")
                                else -> { dialog.dismiss(); openSettings() }
                            }
                        }
                    }
                    button(body, "সব সেটিংস খুলুন", t) { dialog.dismiss(); openSettings() }
                }
                "theme" -> {
                    card(body, "থিম নির্বাচন",
                        "তোমার পছন্দের ডিজাইনটি নির্বাচন করে প্রয়োগ করো।", t)
                    themes.chunked(2).forEach { pair ->
                        val r = row(body)
                        pair.forEach { option ->
                            val tile = LinearLayout(context).apply {
                                orientation = LinearLayout.VERTICAL
                                setPadding(dp(6), dp(6), dp(6), dp(8))
                                background = rounded("#171D38", 17,
                                    if (selected().name == option.name) option.accent else "#394C75")
                            }
                            val img = ImageView(context).apply {
                                setImageResource(option.preview)
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                background = rounded("#202747", 12)
                                clipToOutline = true
                            }
                            tile.addView(img, LinearLayout.LayoutParams(-1, dp(95)))
                            addGap(tile, 5)
                            tile.addView(label(
                                option.name + if (selected().name == option.name) "  ✓" else "",
                                12f, Color.WHITE, true, Gravity.CENTER
                            ))
                            tile.setOnClickListener {
                                val idx = themes.indexOf(option)
                                context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                                    .edit().putInt(THEME_KEY, idx).apply()
                                render("theme")
                            }
                            r.addView(tile, LinearLayout.LayoutParams(0, -2, 1f).apply {
                                setMargins(dp(4), dp(4), dp(4), dp(4))
                            })
                        }
                        if (pair.size == 1) r.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                    }
                    button(body, "✓  এই থিম প্রয়োগ করুন", selected()) {
                        render("home")
                        Toast.makeText(context, "${selected().name} প্রয়োগ হয়েছে", Toast.LENGTH_SHORT).show()
                    }
                }
                "about" -> {
                    addGap(body, 20)
                    val gem = label("💎", 76f, Color.WHITE, true, Gravity.CENTER)
                    body.addView(gem, LinearLayout.LayoutParams(-1, dp(105)))
                    body.addView(label("Ratna AI", 30f, Color.WHITE, true, Gravity.CENTER))
                    body.addView(label("Smart • Friendly • Powerful", 14f,
                        Color.rgb(187, 198, 237), false, Gravity.CENTER))
                    addGap(body, 22)
                    listOf(
                        "✓  আবেগসহ বাংলা মেয়েকণ্ঠ",
                        "✓  লাইভ অ্যানিমেটেড রত্না",
                        "✓  আঞ্চলিক ভাষা বোঝা",
                        "✓  ছবি তৈরি",
                        "✓  ফোন কন্ট্রোল ও চার্জার অ্যালার্ট",
                        "✓  এবং আরও অনেক কিছু..."
                    ).forEach { item ->
                        card(body, item, null, t)
                    }
                    card(body, "সবসময় আপনার পাশে",
                        "— রত্না AI ❤️", t)
                }
                "charge" -> {
                    val switch = Switch(context).apply {
                        text = "চার্জিং অ্যালার্ট চালু রাখুন"
                        textSize = 15f
                        setTextColor(Color.WHITE)
                        isChecked = Prefs.chargeTalk(context)
                        setOnCheckedChangeListener { _: CompoundButton, checked: Boolean ->
                            Prefs.setChargeTalk(context, checked)
                        }
                    }
                    val switchCard = card(body, "⚡ চার্জিং ভয়েস", null, t)
                    switchCard.addView(switch)
                    card(body, "চার্জার লাগালে বলবে",
                        "“চার্জার লাগানো হয়েছে”", t).setOnClickListener {
                        RatnaAudio.play(context, 2)
                    }
                    card(body, "চার্জার খুললে বলবে",
                        "“চার্জার খুলে নেওয়া হয়েছে”", t).setOnClickListener {
                        RatnaAudio.play(context, 7)
                    }
                    card(body, "চার্জ ২০%, ৫০%, ৮০%, ১০০%",
                        "প্রতিটি ধাপে রত্না কণ্ঠে জানাবে। নিচে চাপলে নমুনা শুনতে পারো।", t)
                    val levels = row(body)
                    listOf("২০%" to 3, "৫০%" to 4, "৮০%" to 5, "১০০%" to 6).forEach { (name, audio) ->
                        val b = label("🔋\n$name", 13f, Color.WHITE, true, Gravity.CENTER).apply {
                            background = rounded("#17264A", 15, t.second)
                            setOnClickListener { RatnaAudio.play(context, audio) }
                        }
                        levels.addView(b, LinearLayout.LayoutParams(0, dp(74), 1f).apply {
                            setMargins(dp(3), dp(3), dp(3), dp(3))
                        })
                    }
                    card(body, "কম ব্যাটারি রিমাইন্ডার",
                        "১৫% হলে loud_08 এবং ১০% হলে loud_09 বাজবে।", t)
                    button(body, "✓  সেটিংস সেভ", t) {
                        Toast.makeText(context, "চার্জিং সেটিংস সেভ হয়েছে", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        dialog.setContentView(root)
        dialog.setCancelable(true)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        )
        dialog.window?.statusBarColor = Color.rgb(3, 9, 28)
        dialog.window?.navigationBarColor = Color.rgb(3, 9, 28)
        render("home")
    }
}
