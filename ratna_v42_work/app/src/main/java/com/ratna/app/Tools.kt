package com.ratna.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** রত্নার সব টুল। Gemini যে ফাংশন ডাকে, এখানে সেটা ফোনে চলে। */
object Tools {

    private fun has(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    private fun acc() = RatnaAccess.instance
    private const val NEED_ACC = "অ্যাক্সেসিবিলিটি চালু নেই। সেটিংস থেকে রত্নার ফোন কন্ট্রোল চালু করতে হবে।"

    /** ভেতরের টুলের নাম/ফল স্ক্রিনের সিস্টেম-লাইনে দেখানো হবে না (null = কিছু দেখাবে না) */
    fun logLine(name: String, result: String, max: Int = 70): String? =
        if (name in HIDDEN_LOG) null
        else "• $name → ${result.take(max)}"

    private val HIDDEN_LOG = setOf("self_analysis", "ratna_settings", "device_info", "improvement_plan", "bluetooth_control")

    fun run(c: Context, name: String, a: JSONObject): String {
        return CmdGuard.once(name, a) {
            val blocked = AgentGuard.pre(c, name, a)
            if (blocked != null) blocked
            else {
                val result = dispatch(c, name, a)
                try { AgentGuard.post(c, name, result) } catch (_: Throwable) { }
                result
            }
        }
    }

    private val FAIL_MARKS = listOf("ব্যর্থ", "পাইনি", "পারিনি", "চালু নেই", "ত্রুটি", "যায়নি", "হয়নি", "অনুমতি", "বন্ধ আছে", "নিশ্চিত নই", "বদলায়নি", "মিলল না")

    /** টুলের ফল দেখে মনে হচ্ছে কাজটা সফল নিশ্চিত হয়নি */
    fun looksFailed(r: String): Boolean = FAIL_MARKS.any { r.contains(it) }

    private fun dispatch(c: Context, name: String, a: JSONObject): String = when (name) {
        "open_app" -> AppFinder.open(c, a.optString("name"))
        "open_url" -> openUrl(c, a.optString("url"))
        "read_screen" -> acc()?.readScreen() ?: NEED_ACC
        "look_at_screen" -> lookAtScreen()
        "tap" -> acc()?.let { ac -> ac.tapChecked { ac.tapElement(a.optInt("element_id", -1)) } ?: "ট্যাপ হয়নি — আবার look_at_screen দিয়ে নতুন নম্বর দেখো (স্ক্রিন বদলে গেছে হতে পারে)" } ?: NEED_ACC
        "tap_text" -> acc()?.let { ac -> ac.tapChecked { ac.tapText(a.optString("text"), a.optInt("index", 0)) } ?: "'${a.optString("text")}' খুঁজে পাইনি — look_at_screen দিয়ে দেখে নম্বর ধরে tap করো" } ?: NEED_ACC
        "tap_xy" -> acc()?.let { ac -> ac.tapChecked { ac.tapSmart(a.optDouble("x").toFloat(), a.optDouble("y").toFloat(), a.optBoolean("long_press"), !a.optBoolean("real_pixels")) } ?: "ট্যাপ ব্যর্থ" } ?: NEED_ACC
        "type_text" -> acc()?.typeChecked(a.optString("text"), a.optBoolean("submit"), a.optBoolean("append")) ?: NEED_ACC
        "scroll" -> acc()?.scrollChecked(a.optString("direction", "down"), a.optInt("times", 1)) ?: NEED_ACC
        "swipe" -> acc()?.let {
            if (it.swipe(a.optDouble("x1").toFloat(), a.optDouble("y1").toFloat(), a.optDouble("x2").toFloat(), a.optDouble("y2").toFloat())) "সোয়াইপ হয়েছে" else "সোয়াইপ ব্যর্থ"
        } ?: NEED_ACC
        "press" -> acc()?.pressChecked(a.optString("button")) ?: NEED_ACC
        "wait" -> { Thread.sleep((a.optDouble("seconds", 1.0).coerceIn(0.2, 10.0) * 1000).toLong()); "অপেক্ষা শেষ" }
        "send_sms" -> sendSms(c, a.optString("to"), a.optString("message"))
        "send_whatsapp" -> sendWhatsapp(c, a.optString("to"), a.optString("message"))
        "call" -> call(c, a.optString("to"))
        "whatsapp_call" -> WhatsAppActions.call(c, a.optString("to"), a.optBoolean("video"))
        "whatsapp_open_chat" -> WhatsAppActions.openChat(c, a.optString("to"))
        "call_control" -> callControl(c, a.optString("action"))
        "find_contact" -> findContact(c, a.optString("name"))
        "set_alarm" -> setAlarm(c, a.optInt("hour"), a.optInt("minute"), a.optString("label", "রত্না"))
        "set_timer" -> setTimer(c, a.optInt("seconds"), a.optString("label", "রত্না"))
        "flashlight" -> flashlight(c, a.optBoolean("on"))
        "set_volume" -> setVolume(c, a.optInt("percent"))
        "media" -> media(c, a.optString("action"))
        "open_settings" -> openSettings(c, a.optString("page"))
        "phone_status" -> status(c)
        "read_notifications" -> RatnaNotifService.summary(a.optInt("limit", 5))
        "remember" -> AgentTools.remember(c, a)
        "forget" -> AgentTools.forget(c, a)
        "stop_assistant" -> { RatnaLiveService.instance?.stopSoon(3500); "বন্ধ করছি" }
        "self_analysis" -> SelfTools.selfAnalysis(c)
        "improvement_plan" -> SelfTools.improvementPlan(c)
        "ratna_settings" -> SelfTools.settings(c, a)
        "device_info" -> SelfTools.deviceInfo(c, a.optString("what", "all"), a.optString("query"))
        "bluetooth_control" -> SelfTools.bluetooth(c, a.optString("action", "status"))
        "daily_feature" -> DailyFeatures.tool(c, a.optString("command"))
        "islamic_library" -> IslamicCommands.tool(c, a.optString("action", "open"),
            a.optInt("surah", 0), a.optInt("ayah", 0), a.optString("collection"),
            a.optString("query"), a.optString("mode"))
        "note" -> SelfTools.note(c, a)
        "task" -> SelfTools.task(c, a)
        else -> AgentTools.run(c, name, a) ?: MoreTools.run(c, name, a) ?: "অজানা টুল: $name"
    }

    // ---------- অ্যাপ ও লিংক ----------
    private val aliases = mapOf(
        "ইউটিউব" to "youtube", "ফেসবুক" to "facebook", "হোয়াটসঅ্যাপ" to "whatsapp", "হোয়াটস অ্যাপ" to "whatsapp",
        "ইনস্টাগ্রাম" to "instagram", "ইন্সটাগ্রাম" to "instagram", "টিকটক" to "tiktok", "গ্যালারি" to "gallery",
        "ক্যামেরা" to "camera", "ক্রোম" to "chrome", "সেটিং" to "settings", "সেটিংস" to "settings",
        "মেসেঞ্জার" to "messenger", "টেলিগ্রাম" to "telegram", "জিমেইল" to "gmail", "ম্যাপস" to "maps",
        "গুগল ম্যাপ" to "maps", "ফোন" to "phone", "মেসেজ" to "messages", "ক্যালকুলেটর" to "calculator",
        "ঘড়ি" to "clock", "প্লে স্টোর" to "play store", "স্পটিফাই" to "spotify", "বিকাশ" to "bkash", "নগদ" to "nagad"
    )

    fun launchIntent(c: Context, i: Intent): Boolean = acc()?.launch(i) ?: try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); true
    } catch (_: Exception) { false }

    private fun openApp(c: Context, raw: String): String {
        val q0 = raw.lowercase().trim()
        if (q0.isEmpty()) return "অ্যাপের নাম পাইনি"
        val q = aliases[q0] ?: q0
        val pm = c.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        fun label(r: android.content.pm.ResolveInfo) = r.loadLabel(pm).toString().lowercase()
        val m = apps.firstOrNull { label(it) == q } ?: apps.firstOrNull { label(it).startsWith(q) }
            ?: apps.firstOrNull { label(it).contains(q) } ?: apps.firstOrNull { it.activityInfo.packageName.contains(q) }
            ?: return "'$raw' নামে অ্যাপ পাইনি"
        val i = pm.getLaunchIntentForPackage(m.activityInfo.packageName) ?: return "অ্যাপ চালু করা গেল না"
        return if (launchIntent(c, i)) "${m.loadLabel(pm)} খোলা হয়েছে" else "খুলতে পারিনি — সেটিংসে 'অন্য অ্যাপের উপরে দেখানো' অনুমতি দিন"
    }

    private fun openUrl(c: Context, url: String): String {
        val u = if (url.startsWith("http")) url else "https://$url"
        val before = acc()?.currentPackage().orEmpty()
        return if (launchIntent(c, Intent(Intent.ACTION_VIEW, Uri.parse(u)))) AppFinder.confirmLaunch("লিংক", null, before) else "লিংক খোলা যায়নি"
    }

    private fun lookAtScreen(): String {
        val a = acc() ?: return NEED_ACC
        if (Build.VERSION.SDK_INT < 30) return "এই ফোনে স্ক্রিনশট-দেখা সম্ভব নয়। নম্বর-তালিকা:\n" + a.readScreen()
        val r = a.lookMarked() ?: return "স্ক্রিনশট নেওয়া যায়নি (নিরাপদ স্ক্রিন হতে পারে)। read_screen-এর তালিকা:\n" + a.readScreen()
        RatnaLiveService.instance?.pushJpeg(r.first)
        return r.second
    }

    // ---------- কন্টাক্ট ----------
    private data class Contact(val name: String, val number: String)

    private fun contacts(c: Context, query: String): List<Contact> {
        if (!has(c, Manifest.permission.READ_CONTACTS)) return emptyList()
        val out = ArrayList<Contact>()
        try {
            c.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$query%"), null
            )?.use { cur ->
                while (cur.moveToNext() && out.size < 8) out.add(Contact(cur.getString(0) ?: "", cur.getString(1) ?: ""))
            }
        } catch (_: Exception) { }
        return out
    }

    /** বাংলা সংখ্যা (০-৯) ইংরেজিতে — "০১৭..." বললে/লিখলে নম্বর মিলবে */
    private fun bnDigits(s: String): String = s.map { ch ->
        if (ch in '০'..'৯') ('0' + (ch - '০')) else ch
    }.joinToString("")

    private fun normalize(c: Context, num: String): String {
        val d = bnDigits(num).filter { it.isDigit() || it == '+' }
        if (d.startsWith("+")) return d
        val cc = Prefs.countryCode(c)
        return if (d.startsWith("0")) "+$cc${d.substring(1)}" else if (d.startsWith(cc)) "+$d" else d
    }

    /** নাম বা নম্বর থেকে নম্বর বের করে; না পেলে null। */
    internal fun resolve(c: Context, to: String): Pair<String?, String> {
        val digits = bnDigits(to).filter { it.isDigit() || it == '+' }
        if (digits.length >= 7 && digits.length >= to.trim().length - 3) return normalize(c, digits) to to
        if (!has(c, Manifest.permission.READ_CONTACTS)) return null to "কন্টাক্ট পড়ার অনুমতি নেই"
        val l = contacts(c, to.trim())
        if (l.isEmpty()) return null to "'$to' নামে কন্টাক্ট পাইনি"
        val q = to.trim()
        val exact = l.filter { it.name.equals(q, true) }
        val starts = l.filter { it.name.startsWith(q, true) }
        val pool = when {
            exact.isNotEmpty() -> exact
            starts.isNotEmpty() -> starts
            else -> l
        }
        val names = pool.map { it.name }.distinct()
        // একই নামে একাধিক আলাদা মানুষ মিললে ভুল জনের কাছে কল/মেসেজ যাবে — জিজ্ঞেস করা নিরাপদ
        if (exact.isEmpty() && names.size > 1)
            return null to "'$to' নামে একাধিক কন্টাক্ট পেয়েছি: ${names.take(5).joinToString(", ")}। পুরো নাম বলুন, তারপর আবার চেষ্টা করব।"
        val best = pool.first()
        return normalize(c, best.number) to best.name
    }

    private fun findContact(c: Context, name: String): String {
        if (!has(c, Manifest.permission.READ_CONTACTS)) return "কন্টাক্ট পড়ার অনুমতি নেই"
        val l = contacts(c, name)
        return if (l.isEmpty()) "পাইনি" else l.joinToString("; ") { "${it.name}: ${it.number}" }
    }

    // ---------- মেসেজ ও কল ----------
    private fun sendSms(c: Context, to: String, msg: String): String {
        if (msg.isBlank()) return "মেসেজ খালি"
        if (!has(c, Manifest.permission.SEND_SMS)) return "এসএমএস পাঠানোর অনুমতি নেই — সেটিংস থেকে দিন"
        val (num, who) = resolve(c, to)
        if (num == null) return who
        return try {
            @Suppress("DEPRECATION")
            val sm: SmsManager = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
            sm.sendMultipartTextMessage(num, null, sm.divideMessage(msg), null, null)
            // sentIntent ছাড়া ডেলিভারির প্রমাণ নেই — সৎভাবে তাই বলা হয়
            "$who -কে এসএমএস পাঠানোর নির্দেশ দেওয়া হয়েছে (নেটওয়ার্ক ডেলিভারি নিশ্চিত করেনি)"
        } catch (e: Exception) { "এসএমএস ব্যর্থ: ${e.message}" }
    }

    private fun sendWhatsapp(c: Context, to: String, msg: String): String {
        if (msg.isBlank()) return "মেসেজ খালি"
        val (num, who) = resolve(c, to)
        if (num == null) return who
        val pm = c.packageManager
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
            try { pm.getPackageInfo(it, 0); true } catch (_: Exception) { false }
        } ?: return "হোয়াটসঅ্যাপ ইনস্টল নেই"
        val uri = Uri.parse("https://wa.me/${num.filter { it.isDigit() }}?text=${Uri.encode(msg)}")
        if (!launchIntent(c, Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))) return "হোয়াটসঅ্যাপ খোলা যায়নি"
        val a = acc() ?: return "চ্যাট খুলে মেসেজ লেখা আছে, কিন্তু পাঠাতে অ্যাক্সেসিবিলিটি দরকার"
        Thread.sleep(1200)
        return if (a.clickSendInWhatsApp(9000)) "$who -কে হোয়াটসঅ্যাপে পাঠানো হয়েছে" else "চ্যাট খুলেছে কিন্তু Send চাপা যায়নি — read_screen দিয়ে দেখো"
    }

    private fun call(c: Context, to: String): String {
        val (num, who) = resolve(c, to)
        if (num == null) return who
        val uri = Uri.parse("tel:" + Uri.encode(num))
        val canCall = has(c, Manifest.permission.CALL_PHONE)
        val i = if (canCall) Intent(Intent.ACTION_CALL, uri) else Intent(Intent.ACTION_DIAL, uri)
        return if (launchIntent(c, i))
            if (canCall) "$who -কে কল করা হচ্ছে" else "$who-র নম্বর ডায়ালারে বসানো হয়েছে — কল করতে সবুজ বোতাম চাপুন (সরাসরি কলের অনুমতি নেই)"
        else "কল শুরু করা যায়নি"
    }

    private fun callControl(c: Context, action: String): String {
        if (!has(c, Manifest.permission.ANSWER_PHONE_CALLS)) return "কল ধরা/কাটার অনুমতি নেই"
        return try {
            val tm = c.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            if (action == "answer") { tm.acceptRingingCall(); "কল ধরা হয়েছে" }
            else if (Build.VERSION.SDK_INT >= 28) { tm.endCall(); "কল কাটা হয়েছে" } else "এই ফোনে কল কাটা যাবে না"
        } catch (e: Exception) { "ব্যর্থ: ${e.message}" }
    }

    // ---------- অ্যালার্ম, টর্চ, ভলিউম, মিডিয়া ----------
    private fun setAlarm(c: Context, h: Int, m: Int, label: String): String {
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h.coerceIn(0, 23)).putExtra(AlarmClock.EXTRA_MINUTES, m.coerceIn(0, 59))
            .putExtra(AlarmClock.EXTRA_MESSAGE, label).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return if (launchIntent(c, i)) "অ্যালার্ম সেট: %02d:%02d".format(h, m) else "অ্যালার্ম সেট করা যায়নি"
    }

    private fun setTimer(c: Context, sec: Int, label: String): String {
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, sec.coerceIn(1, 86400)).putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return if (launchIntent(c, i)) "টাইমার সেট: $sec সেকেন্ড" else "টাইমার সেট করা যায়নি"
    }

    private fun flashlight(c: Context, on: Boolean): String = try {
        val cm = c.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            val ch = cm.getCameraCharacteristics(it)
            ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        }
        if (id == null) "টর্চ নেই" else { cm.setTorchMode(id, on); if (on) "টর্চ জ্বলছে" else "টর্চ নিভেছে" }
    } catch (e: Exception) { "টর্চ ব্যর্থ: ${e.message}" }

    private fun setVolume(c: Context, p: Int): String {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val k = p.coerceIn(0, 100) / 100f
        for (s in listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_VOICE_CALL)) {
            try { am.setStreamVolume(s, Math.round(am.getStreamMaxVolume(s) * k), 0) } catch (_: Exception) { }
        }
        return "ভলিউম $p%"
    }

    private fun media(c: Context, action: String): String {
        val code = when (action) {
            "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return "অজানা অ্যাকশন"
        }
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return "হয়েছে"
    }

    private fun openSettings(c: Context, page: String): String {
        val action = when (page) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "nfc" -> Settings.ACTION_NFC_SETTINGS
            "hotspot" -> Settings.ACTION_WIRELESS_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "date" -> Settings.ACTION_DATE_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return if (launchIntent(c, Intent(action))) "সেটিংস খোলা হয়েছে" else "সেটিংস খোলা যায়নি"
    }

    // ---------- স্ট্যাটাস ----------
    private fun status(c: Context): String {
        val sb = StringBuilder()
        sb.append("সময়: ").append(SimpleDateFormat("EEEE d MMMM yyyy, hh:mm a", Locale("bn", "BD")).format(Date())).append('\n')
        try {
            val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            sb.append("ব্যাটারি: ").append(if (lvl >= 0) lvl * 100 / scale.coerceAtLeast(1) else -1).append("%, ")
                .append(if (charging) "চার্জ হচ্ছে" else "চার্জে নেই").append('\n')
        } catch (_: Exception) { }
        try {
            val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val net = when {
                caps == null -> "নেই"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "ওয়াইফাই"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "মোবাইল ডেটা"
                else -> "অন্য"
            }
            sb.append("ইন্টারনেট: ").append(net).append('\n')
        } catch (_: Exception) { }
        sb.append("বর্তমান অ্যাপ: ").append(RatnaAccess.instance?.currentPackage()?.ifEmpty { null } ?: RatnaAccess.lastPackage.ifEmpty { "অজানা" }).append('\n')
        sb.append("ফোন কন্ট্রোল: ").append(if (RatnaAccess.instance != null) "চালু" else "বন্ধ")
        return sb.toString()
    }
}
