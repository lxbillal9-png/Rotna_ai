package com.ratna.app

import android.app.NotificationManager
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** রত্নার বাড়তি ক্ষমতা: ইন্টারনেট, ছবি, গান, ম্যাপ, ক্যালেন্ডার, ইমেইল, টগল, জেসচার ইত্যাদি। */
object MoreTools {

    private fun acc() = RatnaAccess.instance
    private const val NEED_ACC = "অ্যাক্সেসিবিলিটি চালু নেই। সেটিংস থেকে রত্নার ফোন কন্ট্রোল চালু করতে হবে।"

    private fun view(c: Context, url: String, pkg: String? = null): Boolean {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (pkg != null) i.setPackage(pkg)
        return Tools.launchIntent(c, i)
    }

    private fun installed(c: Context, pkg: String) = c.packageManager.getLaunchIntentForPackage(pkg) != null

    fun run(c: Context, name: String, a: JSONObject): String? = when (name) {
        "web_search" -> ChatEngine.webSearch(c, a.optString("query"))
        "generate_image" -> ChatEngine.generateImage(c, a.optString("prompt"))
        "write_in_chat" -> {
            val r = a.optString("request")
            if (r.isBlank()) "কী লিখব বলো" else { ChatEngine.sendAsync(c, r); "চ্যাটে লিখছি — হোম স্ক্রিনের চ্যাটে দেখা যাবে" }
        }
        "list_apps" -> "ফোনের অ্যাপ: " + AppFinder.listInstalled(c, a.optString("query").ifBlank { null }, 80)
        "google_search" -> if (view(c, "https://www.google.com/search?q=" + Uri.encode(a.optString("query")))) "গুগলে সার্চ খোলা হয়েছে" else "খোলা যায়নি"
        "show_creator_photo" -> showCreator(c)
        "set_persona" -> setPersonaTool(c, a.optString("mode"))
        "youtube_play" -> youtubePlay(c, a.optString("query"))
        "youtube_search" -> if (view(c, "https://www.youtube.com/results?search_query=" + Uri.encode(a.optString("query")))) "ইউটিউবে সার্চ খোলা হয়েছে" else "খোলা যায়নি"
        "play_music" -> playMusic(c, a.optString("query"))
        "navigate" -> navigate(c, a.optString("place"))
        "show_map" -> showMap(c, a.optString("place"))
        "compose_email" -> composeEmail(c, a)
        "add_calendar_event" -> addEvent(c, a)
        "take_photo" -> takePhoto(c, a.optString("mode", "photo"), a.optBoolean("capture", true))
        "share_text" -> shareText(c, a.optString("text"), a.optString("app"))
        "clipboard" -> clipboard(c, a.optString("action", "copy"), a.optString("text"))
        "brightness" -> brightness(c, a.optInt("percent", 50))
        "quick_toggle" -> quickToggle(a.optString("name"))
        "do_not_disturb" -> dnd(c, a.optBoolean("on"))
        "ringer_mode" -> ringer(c, a.optString("mode"))
        "volume_adjust" -> volumeAdjust(c, a.optString("direction", "up"), a.optString("stream", "music"), a.optInt("steps", 2))
        "speakerphone" -> speaker(c, a.optBoolean("on", true))
        "dial" -> if (Tools.launchIntent(c, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(a.optString("number")))))) "ডায়ালারে নম্বর বসানো হয়েছে" else "ডায়ালার খোলা যায়নি"
        "app_info" -> appInfo(c, a.optString("name"))
        "uninstall_app" -> uninstall(c, a.optString("name"))
        "force_stop_app" -> forceStop(c, a.optString("name"))
        "play_store" -> playStore(c, a.optString("query"))
        "wait_for_text" -> waitForText(a.optString("text"), a.optDouble("seconds", 6.0))
        "double_tap" -> acc()?.let { if (it.doubleTap(a.optDouble("x").toFloat(), a.optDouble("y").toFloat())) "ডাবল ট্যাপ হয়েছে" else "ব্যর্থ" } ?: NEED_ACC
        "pinch" -> acc()?.let { if (it.pinch(a.optString("direction", "out") == "out")) "পিঞ্চ হয়েছে" else "পিঞ্চ ব্যর্থ" } ?: NEED_ACC
        "edit_text" -> acc()?.let { if (it.editText(a.optString("action"))) "হয়েছে" else "লেখার ঘর পাইনি বা কাজ হয়নি" } ?: NEED_ACC
        "clear_notifications" -> if (RatnaNotifService.clearAll()) "নোটিফিকেশন মুছে ফেলা হয়েছে" else "নোটিফিকেশন অ্যাক্সেস চালু নেই"
        else -> null
    }

    // ---------- মিডিয়া ও ম্যাপ ----------
    private fun setPersonaTool(c: Context, mode: String): String {
        val idx = Prefs.PERSONA_KEYS.indexOf(mode.lowercase().trim())
        if (idx < 0) return "অজানা ধরন '$mode'। আছে: " + Prefs.PERSONA_KEYS.joinToString(", ")
        Prefs.setPersona(c, idx)
        return "ঠিক আছে — এখন থেকে " + Prefs.PERSONAS[idx].substringBefore(" (") + " ধরনে কথা বলো। নির্দেশ: " + Persona.styleFor(idx) +
            if (Regional.isActive(c)) " তবে ভাষার রূপে কেন্দ্রীয় আঞ্চলিক ভাষা নীতিই চূড়ান্ত — বাছাই করা আঞ্চলিক ভাষাতেই কথা বলো।" else ""
    }

    /** "তোমাকে কে বানিয়েছে, তার ছবি দেখাও" — নির্মাতার ছবি চ্যাটে দেখায় */
    private fun showCreator(c: Context): String {
        return try {
            val dir = File(c.filesDir, "images").apply { mkdirs() }
            val f = File(dir, "creator_photo.jpg")
            if (!f.exists() || f.length() < 1000) {
                c.resources.openRawResource(R.drawable.creator_photo).use { ins ->
                    f.outputStream().use { out -> ins.copyTo(out) }
                }
            }
            ChatStore.add(c, "model", "আমার নির্মাতা — বস বিল্লাল", f.absolutePath, null, notify = true)
            Tools.launchIntent(c, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            "নির্মাতার ছবি চ্যাটে দেখানো হয়েছে"
        } catch (e: Exception) { "ছবি দেখানো যায়নি: ${e.message}" }
    }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
    }

    /** ইউটিউবে খুঁজে প্রথম ভিডিওর আইডি বের করে সরাসরি YouTube অ্যাপে চালায় — ট্যাপ করার ঝামেলা নেই। */
    private fun youtubePlay(c: Context, q: String): String {
        if (q.isBlank()) return "কী চালাব বলো"
        var id: String? = null
        var title = ""
        try {
            val req = Request.Builder()
                .url("https://www.youtube.com/results?search_query=" + Uri.encode(q) + "&sp=EgIQAQ%253D%253D")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36")
                .header("Accept-Language", "en-US,en;q=0.8")
                .header("Cookie", "CONSENT=YES+1; SOCS=CAI")
                .build()
            http.newCall(req).execute().use { r ->
                val body = r.body?.string().orEmpty()
                val m = Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"").find(body)
                if (m != null) {
                    id = m.groupValues[1]
                    val t = Regex("\"title\":\\{\"runs\":\\[\\{\"text\":\"([^\"]+)\"").find(body, m.range.last)
                    title = t?.groupValues?.get(1).orEmpty()
                }
            }
        } catch (_: Exception) { }
        val vid = id
        if (vid == null) {
            // ফলাফল আনা যায়নি — সার্চের পাতা খুলে দিই
            return if (view(c, "https://www.youtube.com/results?search_query=" + Uri.encode(q)))
                "ভিডিও খুঁজে পাইনি, ইউটিউবের সার্চ খুলেছি — read_screen দিয়ে দেখে প্রথম ফলাফলে tap_text করো" else "ইউটিউব খোলা যায়নি"
        }
        val yt = "com.google.android.youtube"
        val ok = view(c, "https://www.youtube.com/watch?v=$vid", if (installed(c, yt)) yt else null)
        return if (ok) "ইউটিউবে চালানো হচ্ছে" + if (title.isNotEmpty()) ": $title" else "" else "ইউটিউব খোলা যায়নি"
    }

    private fun playMusic(c: Context, q: String): String {
        if (q.isBlank()) return "কোন গান বলো"
        val r = youtubePlay(c, q)
        if (r.startsWith("ইউটিউবে চালানো")) return r
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, q)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        return if (Tools.launchIntent(c, i)) "'$q' চালানোর চেষ্টা করছি" else r
    }

    private fun navigate(c: Context, place: String): String {
        if (place.isBlank()) return "কোথায় যাবে বলো"
        val maps = "com.google.android.apps.maps"
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place)))
        if (installed(c, maps)) i.setPackage(maps)
        return if (Tools.launchIntent(c, i)) "'$place' -এর নেভিগেশন চালু" else "ম্যাপ খোলা যায়নি"
    }

    private fun showMap(c: Context, place: String): String {
        if (place.isBlank()) return "কোন জায়গা বলো"
        return if (view(c, "geo:0,0?q=" + Uri.encode(place))) "ম্যাপে '$place' দেখানো হচ্ছে" else "ম্যাপ খোলা যায়নি"
    }

    private fun playStore(c: Context, q: String): String {
        if (q.isBlank()) return "কী খুঁজব বলো"
        if (view(c, "market://search?q=" + Uri.encode(q))) return "প্লে স্টোরে '$q' খোঁজা হচ্ছে"
        return if (view(c, "https://play.google.com/store/search?q=" + Uri.encode(q))) "প্লে স্টোর খোলা হয়েছে" else "খোলা যায়নি"
    }

    // ---------- ইমেইল, ক্যালেন্ডার, ক্যামেরা, শেয়ার ----------
    private fun composeEmail(c: Context, a: JSONObject): String {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(a.optString("to")))
            .putExtra(Intent.EXTRA_SUBJECT, a.optString("subject"))
            .putExtra(Intent.EXTRA_TEXT, a.optString("body"))
        return if (Tools.launchIntent(c, i)) "ইমেইল লেখা তৈরি — পাঠাতে Send চাপতে হবে" else "ইমেইল অ্যাপ পাইনি"
    }

    private fun addEvent(c: Context, a: JSONObject): String {
        val title = a.optString("title")
        if (title.isBlank()) return "ইভেন্টের নাম দাও"
        val date = a.optString("date")
        val time = a.optString("time").ifBlank { "09:00" }
        val start: Long = try {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse("$date $time")?.time
        } catch (_: Exception) { null } ?: return "তারিখ বুঝিনি — date=YYYY-MM-DD এবং time=HH:mm দাও"
        val dur = a.optInt("duration_minutes", 60).coerceIn(5, 1440)
        val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + dur * 60000L)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.Events.EVENT_LOCATION, a.optString("location"))
            .putExtra(CalendarContract.Events.DESCRIPTION, a.optString("notes"))
        if (!Tools.launchIntent(c, i)) return "ক্যালেন্ডার খোলা যায়নি"
        val ac = acc() ?: return "ক্যালেন্ডারে ফর্ম খুলেছে, Save চাপা বাকি"
        Thread.sleep(1800)
        for (l in listOf("Save", "সেভ", "সংরক্ষণ", "Done", "সম্পন্ন")) if (ac.tapText(l, 0)) return "ইভেন্ট সেভ করা হয়েছে: $title"
        return "ক্যালেন্ডারে ফর্ম খুলেছে, Save চাপা বাকি — read_screen দিয়ে দেখো"
    }

    private fun takePhoto(c: Context, mode: String, capture: Boolean): String {
        val i = when (mode) {
            "video" -> Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA)
            "selfie" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                .putExtra("android.intent.extras.CAMERA_FACING", 1)
                .putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                .putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
            else -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        }
        if (!Tools.launchIntent(c, i)) return "ক্যামেরা খোলা যায়নি"
        val ac = acc()
        if (!capture || ac == null) return "ক্যামেরা খোলা হয়েছে"
        Thread.sleep(1800)
        val labels = listOf("Shutter", "Take picture", "Take photo", "Capture", "Record", "Start recording", "শাটার", "ছবি তুলুন", "ক্যাপচার")
        for (l in labels) if (ac.tapText(l, 0)) return if (mode == "video") "ভিডিও রেকর্ড শুরু" else "ছবি তোলা হয়েছে"
        return "ক্যামেরা খুলেছে কিন্তু শাটার বোতাম খুঁজে পাইনি — read_screen দিয়ে দেখো"
    }

    private fun shareText(c: Context, text: String, app: String): String {
        if (text.isBlank()) return "কী শেয়ার করব বলো"
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        if (app.isNotBlank()) {
            val pkg = AppFinder.findPackage(c, app) ?: return "'$app' অ্যাপ পাইনি"
            send.setPackage(pkg)
            return if (Tools.launchIntent(c, send)) "$app -এ শেয়ারের পাতা খোলা হয়েছে — প্রাপক বেছে Send চাপতে হবে" else "শেয়ার করা যায়নি"
        }
        return if (Tools.launchIntent(c, Intent.createChooser(send, "শেয়ার"))) "শেয়ারের তালিকা খোলা হয়েছে" else "শেয়ার করা যায়নি"
    }

    private fun clipboard(c: Context, action: String, text: String): String {
        val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return try {
            if (action == "read") {
                val t = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString().orEmpty()
                if (t.isBlank()) "ক্লিপবোর্ড খালি বা অ্যান্ড্রয়েড ব্যাকগ্রাউন্ডে পড়তে দেয়নি" else "ক্লিপবোর্ডে আছে: ${t.take(500)}"
            } else {
                cm.setPrimaryClip(ClipData.newPlainText("রত্না", text)); "কপি করা হয়েছে"
            }
        } catch (e: Exception) { "ক্লিপবোর্ড ব্যর্থ: ${e.message}" }
    }

    // ---------- সিস্টেম সেটিং ----------
    private fun brightness(c: Context, p: Int): String {
        if (!Settings.System.canWrite(c)) {
            Tools.launchIntent(c, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + c.packageName)))
            return "উজ্জ্বলতা বদলাতে 'সিস্টেম সেটিং পরিবর্তন' অনুমতি দিতে হবে — পাতা খুলেছি, রত্নাকে অনুমতি দিন"
        }
        return try {
            Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (p.coerceIn(1, 100) * 255 / 100))
            "উজ্জ্বলতা $p%"
        } catch (e: Exception) { "উজ্জ্বলতা বদলানো যায়নি: ${e.message}" }
    }

    private val toggles: Map<String, List<String>> = mapOf(
        "wifi" to listOf("Wi-Fi", "Wi‑Fi", "WiFi", "Internet", "ওয়াই-ফাই", "ওয়াইফাই", "ইন্টারনেট"),
        "bluetooth" to listOf("Bluetooth", "ব্লুটুথ"),
        "mobile_data" to listOf("Mobile data", "Mobile Data", "Data", "মোবাইল ডেটা", "ডেটা"),
        "airplane" to listOf("Airplane mode", "Flight mode", "Airplane", "এয়ারপ্লেন মোড", "ফ্লাইট মোড", "বিমান মোড"),
        "location" to listOf("Location", "GPS", "লোকেশন", "অবস্থান"),
        "auto_rotate" to listOf("Auto-rotate", "Auto rotate", "Rotation", "Portrait", "Landscape", "অটো রোটেট", "স্বয়ংক্রিয় ঘূর্ণন"),
        "dnd" to listOf("Do not disturb", "Do Not Disturb", "DND", "বিরক্ত করবেন না"),
        "hotspot" to listOf("Hotspot", "Mobile Hotspot", "হটস্পট"),
        "battery_saver" to listOf("Battery Saver", "Battery saver", "Power saving", "ব্যাটারি সেভার"),
        "nfc" to listOf("NFC"),
        "screen_record" to listOf("Screen record", "Screen recorder", "স্ক্রিন রেকর্ড"),
        "dark_mode" to listOf("Dark theme", "Dark mode", "ডার্ক থিম", "ডার্ক মোড")
    )

    private fun quickToggle(name: String): String {
        val a = acc() ?: return NEED_ACC
        val labels = toggles[name.lowercase().trim().replace(" ", "_").replace("-", "_")]
            ?: return "অজানা টগল '$name'। আছে: " + toggles.keys.joinToString(", ")
        a.press("quick_settings")
        Thread.sleep(1000)
        var done = labels.any { a.tapText(it, 0) }
        if (!done) {
            a.press("quick_settings")
            Thread.sleep(800)
            done = labels.any { a.tapText(it, 0) }
        }
        return if (done) "কুইক সেটিংসে '$name' টাইল চাপা হয়েছে (চালু/বন্ধ উল্টেছে)। নিশ্চিত হতে read_screen দাও, শেষে press back দিয়ে প্যানেল বন্ধ করো"
        else "কুইক সেটিংসে '$name' টাইল পাইনি — read_screen দিয়ে দেখো, দরকারে open_settings ব্যবহার করো"
    }

    private fun dnd(c: Context, on: Boolean): String {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            Tools.launchIntent(c, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return "'বিরক্ত করবেন না' নিয়ন্ত্রণের অনুমতি দিতে হবে — পাতা খুলেছি, রত্নাকে অনুমতি দিন"
        }
        nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return if (on) "বিরক্ত করবেন না চালু" else "বিরক্ত করবেন না বন্ধ"
    }

    private fun ringer(c: Context, mode: String): String {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return try {
            when (mode) {
                "silent" -> { am.ringerMode = AudioManager.RINGER_MODE_SILENT; "সাইলেন্ট মোড" }
                "vibrate" -> { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE; "ভাইব্রেট মোড" }
                else -> { am.ringerMode = AudioManager.RINGER_MODE_NORMAL; "সাধারণ রিংটোন মোড" }
            }
        } catch (e: Exception) { "বদলানো যায়নি — 'বিরক্ত করবেন না' অনুমতি লাগতে পারে (${e.message})" }
    }

    private fun volumeAdjust(c: Context, dir: String, stream: String, steps: Int): String {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val st = when (stream) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "call" -> AudioManager.STREAM_VOICE_CALL
            "notification" -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        val d = if (dir == "down") AudioManager.ADJUST_LOWER else AudioManager.ADJUST_RAISE
        repeat(steps.coerceIn(1, 15)) { am.adjustStreamVolume(st, d, 0) }
        val pct = am.getStreamVolume(st) * 100 / am.getStreamMaxVolume(st).coerceAtLeast(1)
        return "ভলিউম এখন $pct%"
    }

    @Suppress("DEPRECATION")
    private fun speaker(c: Context, on: Boolean): String {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return try { am.isSpeakerphoneOn = on; if (on) "স্পিকার চালু" else "স্পিকার বন্ধ" } catch (e: Exception) { "ব্যর্থ: ${e.message}" }
    }

    // ---------- অ্যাপ ব্যবস্থাপনা ----------
    private fun appInfo(c: Context, name: String): String {
        val pkg = AppFinder.findPackage(c, name) ?: return "'$name' অ্যাপ পাইনি"
        return if (Tools.launchIntent(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))) "অ্যাপের তথ্যের পাতা খোলা হয়েছে" else "খোলা যায়নি"
    }

    private fun uninstall(c: Context, name: String): String {
        val pkg = AppFinder.findPackage(c, name) ?: return "'$name' অ্যাপ পাইনি"
        return if (Tools.launchIntent(c, Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))) "আনইনস্টলের নিশ্চিতকরণ পাতা খোলা হয়েছে — ব্যবহারকারীকে নিজে OK চাপতে বলো" else "আনইনস্টল পাতা খোলা যায়নি"
    }

    private fun forceStop(c: Context, name: String): String {
        val a = acc() ?: return NEED_ACC
        val pkg = AppFinder.findPackage(c, name) ?: return "'$name' অ্যাপ পাইনি"
        if (!Tools.launchIntent(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))) return "অ্যাপ-তথ্য খোলা যায়নি"
        Thread.sleep(1500)
        val stop = listOf("Force stop", "Force Stop", "জোর করে বন্ধ করুন", "জোরপূর্বক বন্ধ", "ফোর্স স্টপ", "বন্ধ করুন")
        if (!stop.any { a.tapText(it, 0) }) return "'Force stop' বোতাম পাইনি — read_screen দিয়ে দেখো"
        Thread.sleep(700)
        val ok = listOf("OK", "Ok", "ঠিক আছে", "ওকে", "Force stop", "বন্ধ করুন")
        ok.any { a.tapText(it, 0) }
        return "$name বন্ধ করার চেষ্টা হয়েছে"
    }

    private fun waitForText(text: String, seconds: Double): String {
        val a = acc() ?: return NEED_ACC
        if (text.isBlank()) return "কোন লেখার অপেক্ষা করব?"
        val end = System.currentTimeMillis() + (seconds.coerceIn(1.0, 20.0) * 1000).toLong()
        while (System.currentTimeMillis() < end) {
            if (a.hasText(text)) return "'$text' স্ক্রিনে এসেছে"
            Thread.sleep(400)
        }
        return "'$text' স্ক্রিনে আসেনি"
    }
}
