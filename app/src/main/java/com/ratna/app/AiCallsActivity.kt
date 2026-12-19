package com.ratna.app

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.Calendar

/** শিডিউল্ড এআই কল: তালিকা, যোগ/সম্পাদনা/মোছা, অফলাইন প্রস্তুতি, অনুমতি ও টেস্ট */
class AiCallsActivity : AppCompatActivity() {
    private lateinit var body: LinearLayout
    private val accent = Color.parseColor("#C77DFF")

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { render() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sv = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0A0014")); isFillViewport = true }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(36), dp(16), dp(32)) }
        sv.addView(body)
        setContentView(sv)
    }

    override fun onResume() { super.onResume(); render() }

    // ---------------- সাহায্যকারী ----------------
    private fun label(s: String, size: Float = 15f, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply { text = s; textSize = size; setTextColor(color); if (bold) setTypeface(typeface, Typeface.BOLD) }

    private fun card(title: String, build: LinearLayout.() -> Unit) {
        body.addView(label("◆  $title", 13f, accent, true).apply { setPadding(dp(6), dp(20), 0, dp(8)) })
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(Color.parseColor("#17FFFFFF")); setStroke(dp(1), Color.parseColor("#55C77DFF")) }
        }
        c.build()
        body.addView(c)
    }

    private fun LinearLayout.row(title: String, sub: String? = null, action: String? = null, onClick: (() -> Unit)? = null) {
        val r = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(10)) }
        val t = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        t.addView(label(title, 15f, Color.WHITE, true))
        if (sub != null) t.addView(label(sub, 12.5f, Color.parseColor("#BFA3E8")))
        r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) r.addView(label(action, 13f, accent, true).apply { setPadding(dp(10), 0, 0, 0) })
        if (onClick != null) r.setOnClickListener { onClick() }
        addView(r)
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun open(i: Intent) { try { startActivity(i) } catch (_: Throwable) { toast("সেটিংস খোলা গেল না") } }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun ok(b: Boolean) = if (b) "✓ আছে" else "✗ নেই"

    // ---------------- পর্দা ----------------
    private fun render() {
        body.removeAllViews()
        body.addView(label("রত্নার শিডিউল্ড এআই কল", 22f, Color.WHITE, true))
        body.addView(label("রত্না নিজে থেকে অ্যাপের ভেতরে ভয়েস-কল করবে (সিম কল নয়)। বলতে পারো: \"রত্না, রাত ১০টায় আমাকে কল করো\"", 13f, Color.parseColor("#BFA3E8")).apply { setPadding(0, dp(6), 0, 0) })

        val calls = AiCalls.list(this)
        card("কল তালিকা (${calls.size})") {
            row("নতুন কল শিডিউল", "তারিখ ও সময় বেছে নাও; একবার/প্রতিদিন/প্রতি সপ্তাহে", "যোগ") { pick(null) }
            if (calls.isEmpty()) row("কোনো কল শিডিউল করা নেই")
            for (c in calls) {
                val status = when {
                    !c.enabled && c.lastResult.startsWith("missed") -> "মিসড"
                    !c.enabled -> "বন্ধ/শেষ"
                    else -> "সক্রিয়"
                }
                row((if (c.title.isBlank()) "এআই কল" else c.title), "${AiCalls.whenText(c.triggerAt)} • ${AiCalls.repeatText(c.repeat)} • $status",
                    if (c.enabled) "বন্ধ করো" else "চালু করো",
                    onClick = { menu(c) })
            }
        }

        card("অনলাইন / অফলাইন প্রস্তুতি") {
            val online = Net.online(this@AiCallsActivity) && !Prefs.offlineMode(this@AiCallsActivity)
            row("এখনকার অবস্থা", if (online) "অনলাইন — ক্লাউড এআই ব্যবহার হবে" else "অফলাইন — শুধু ফোনে/নিজের সার্ভারে থাকা এআই", null)
            row("জোর করে অফলাইন মোড", "চালু থাকলে ইন্টারনেট থাকলেও ক্লাউড ব্যবহার হবে না", if (Prefs.offlineMode(this@AiCallsActivity)) "চালু" else "বন্ধ", {
                Prefs.setOfflineMode(this@AiCallsActivity, !Prefs.offlineMode(this@AiCallsActivity)); render()
            })
            val localOk = Providers.configured(this@AiCallsActivity, Providers.Id.LOCAL)
            row("অফলাইন এআই মডেল (লোকাল সার্ভার)", if (localOk) "ঠিকানা: ${Prefs.localUrl(this@AiCallsActivity)} • মডেল: ${Providers.model(this@AiCallsActivity, Providers.Id.LOCAL)}" else "সেট করা নেই — Termux-এ llama.cpp সার্ভার চালিয়ে ঠিকানা দাও", "সেট করো", { localDialog() })
            if (localOk) row("সংযোগ পরীক্ষা", "সার্ভার সত্যিই উত্তর দিচ্ছে কিনা", "পরীক্ষা", { testLocal() })
            val onDev = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this@AiCallsActivity)
            row("অফলাইন স্পিচ-টু-টেক্সট", if (onDev) "ফোনে অন-ডিভাইস রিকগনাইজার আছে (বাংলা প্যাক নামানো আছে কিনা কলের সময়ই বোঝা যায়)" else "অন-ডিভাইস রিকগনাইজার পাওয়া যায়নি — অফলাইনে টাইপ করে কথা বলতে হবে", null)
            row("বাংলা কণ্ঠ (TTS) পরীক্ষা", "ফোনের বাংলা ভয়েস বাজিয়ে দেখো", "শোনো", {
                RegionalTts.callUsage = false
                RegionalTts.speak(this@AiCallsActivity, "হ্যালো, আমি রত্না। আমার কথা শুনতে পাচ্ছো?", { e -> runOnUiThread { toast(e) } })
            })
        }

        card("অনুমতি ও নির্ভরযোগ্যতা") {
            row("মাইক্রোফোন", ok(granted(Manifest.permission.RECORD_AUDIO)), "দাও", { permLauncher.launch(Manifest.permission.RECORD_AUDIO) })
            row("নোটিফিকেশন", ok(Notifier.enabled(this@AiCallsActivity)), "খোলো", {
                if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            })
            if (Build.VERSION.SDK_INT >= 34) row("লক-স্ক্রিনে ফুল-স্ক্রিন কল", ok(AiCallService.canFullScreen(this@AiCallsActivity)), "খোলো", {
                open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            })
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            row("ব্যাটারি অপ্টিমাইজেশন থেকে বাদ", if (pm.isIgnoringBatteryOptimizations(packageName)) "✓ বাদ দেওয়া আছে" else "✗ চালু — কিছু ফোনে (Xiaomi/Redmi ইত্যাদি) কল দেরিতে/না আসতে পারে", "খোলো", {
                open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            })
            row("অটো-স্টার্ট (Xiaomi/Redmi, Oppo, Vivo)", "ফোনের নিজস্ব সেটিংসে রত্নাকে Autostart/Background-এ অনুমতি দাও। Android এটা অ্যাপ থেকে দেওয়া যায় না", "অ্যাপ সেটিংস", {
                open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            })
            addView(label("নোট: কল ঠিক সময়ে আসার জন্য Android-এর অ্যালার্ম-ক্লক ব্যবস্থা ব্যবহার হয় (স্ট্যাটাস বারে অ্যালার্ম আইকন দেখাবে)। তবু কোম্পানির ব্যাটারি-সেভার কখনো অ্যাপ আটকে দিলে কল দেরি/মিস হতে পারে — গ্যারান্টি দেওয়া যায় না।", 12f, Color.parseColor("#FFC857")).apply { setPadding(0, dp(6), 0, dp(6)) })
        }

        card("টেস্ট") {
            row("এখনই ইনকামিং কল-স্ক্রিন দেখো", "রিং, ফুল-স্ক্রিন ও ধরা/কাটা পরীক্ষা", "শুরু", {
                AiCallService.ring(this@AiCallsActivity, 0L, "টেস্ট কল")
            })
            row("৩০ সেকেন্ড পরে শিডিউল-টেস্ট", "আসল অ্যালার্ম পথে কল আসে কিনা দেখতে (ফোন লক করে রাখো)", "সেট", {
                val id = AiCalls.add(this@AiCallsActivity, "টেস্ট কল", System.currentTimeMillis() + 30_000L, "NONE")
                toast(if (id >= 0) "৩০ সেকেন্ড পরে রত্না কল করবে" else "সেট করা গেল না"); render()
            })
        }
    }

    // ---------------- কল মেনু ও পিকার ----------------
    private fun menu(c: AiCalls.Call) {
        val items = arrayOf(if (c.enabled) "বন্ধ করো" else "চালু করো", "সময়/পুনরাবৃত্তি বদলাও", "মুছে ফেলো")
        AlertDialog.Builder(this).setTitle(if (c.title.isBlank()) "এআই কল" else c.title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> { AiCalls.setEnabled(this, c.id, !c.enabled); render() }
                    1 -> pick(c)
                    2 -> AlertDialog.Builder(this).setMessage("এই কলটি মুছে ফেলবে?")
                        .setPositiveButton("মুছো") { _, _ -> AiCalls.delete(this, c.id); render() }
                        .setNegativeButton("না", null).show()
                }
            }.show()
    }

    private fun pick(existing: AiCalls.Call?) {
        val cal = Calendar.getInstance().apply { timeInMillis = existing?.triggerAt ?: (System.currentTimeMillis() + 3_600_000L) }
        DatePickerDialog(this, { _, y, m, d ->
            TimePickerDialog(this, { _, hh, mm ->
                cal.set(y, m, d, hh, mm, 0); cal.set(Calendar.MILLISECOND, 0)
                finishPick(existing, cal.timeInMillis)
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun finishPick(existing: AiCalls.Call?, at: Long) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val title = EditText(this).apply { hint = "কেন কল? (ঐচ্ছিক, যেমন: ঘুমের আগে গল্প)"; setText(existing?.title.orEmpty()); inputType = InputType.TYPE_CLASS_TEXT }
        val reps = listOf("একবার" to "NONE", "প্রতিদিন" to "DAILY", "প্রতি সপ্তাহে" to "WEEKLY")
        val sp = Spinner(this).apply {
            adapter = ArrayAdapter(this@AiCallsActivity, android.R.layout.simple_spinner_dropdown_item, reps.map { it.first })
            setSelection(reps.indexOfFirst { it.second == (existing?.repeat ?: "NONE") }.coerceAtLeast(0))
        }
        box.addView(title); box.addView(sp)
        AlertDialog.Builder(this).setTitle("কল: ${AiCalls.whenText(at)}").setView(box)
            .setPositiveButton("সেভ") { _, _ ->
                val rep = reps[sp.selectedItemPosition].second
                val t = title.text.toString()
                val id = if (existing == null) AiCalls.add(this, t, at, rep) else AiCalls.update(this, existing.id, t, at, rep)
                when {
                    id == -1L -> toast("ওই সময় পার হয়ে গেছে")
                    id < 0 -> toast("সেভ করা গেল না")
                    !Notifier.enabled(this) -> toast("সেভ হয়েছে, কিন্তু নোটিফিকেশনের অনুমতি বন্ধ — কল দেখা যাবে না")
                    else -> toast("কল শিডিউল হয়েছে")
                }
                render()
            }.setNegativeButton("বাতিল", null).show()
    }

    // ---------------- লোকাল মডেল ----------------
    private fun localDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val url = EditText(this).apply { hint = "http://127.0.0.1:8080/v1"; setText(Prefs.localUrl(this@AiCallsActivity).ifBlank { "http://127.0.0.1:8080/v1" }); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
        val model = EditText(this).apply { hint = "মডেলের নাম (llama.cpp-এ যেকোনো নাম চলে)"; setText(Providers.model(this@AiCallsActivity, Providers.Id.LOCAL)); inputType = InputType.TYPE_CLASS_TEXT }
        box.addView(url); box.addView(model)
        AlertDialog.Builder(this).setTitle("অফলাইন এআই সার্ভার").setView(box)
            .setPositiveButton("সেভ") { _, _ ->
                Prefs.setLocalUrl(this, url.text.toString())
                Prefs.setProviderModel(this, Providers.Id.LOCAL.key, model.text.toString())
                render()
            }.setNegativeButton("বাতিল", null).show()
    }

    private fun testLocal() {
        toast("পরীক্ষা চলছে...")
        Thread {
            val r = try { ProviderChat.test(this, Providers.Id.LOCAL) } catch (e: Throwable) { "ত্রুটি: ${e.message}" }
            runOnUiThread { AlertDialog.Builder(this).setTitle("লোকাল সার্ভার").setMessage(r).setPositiveButton("ঠিক আছে", null).show() }
        }.apply { isDaemon = true; start() }
    }
}
