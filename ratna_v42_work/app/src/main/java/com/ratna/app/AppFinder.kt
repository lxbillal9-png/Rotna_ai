package com.ratna.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.provider.MediaStore

/**
 * অ্যাপ খোঁজার ইঞ্জিন — বাংলা/ইংরেজি নাম, বানান-ভুল, প্যাকেজ-নাম, ক্যাটাগরি (ক্যামেরা, গ্যালারি…) সব ধরে।
 * না পেলে ফোনে থাকা অ্যাপের তালিকা ফেরত দেয়, যাতে রত্না সঠিক নামে আবার চেষ্টা করতে পারে।
 */
object AppFinder {

    class Hit(val pkg: String?, val label: String, val intent: Intent?)

    private fun norm(s: String): String {
        val sb = StringBuilder()
        for (ch in s.lowercase()) {
            val t = Character.getType(ch)
            if (ch.isLetterOrDigit() || t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt()) sb.append(ch)
        }
        return sb.toString()
    }

    private val pkgs: Map<String, List<String>> = mapOf(
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "messenger" to listOf("com.facebook.orca", "com.facebook.mlite"),
        "instagram" to listOf("com.instagram.android"),
        "youtube" to listOf("com.google.android.youtube", "app.revanced.android.youtube"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "telegram" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        "imo" to listOf("com.imo.android.imoim", "com.imo.android.imoimbeta"),
        "snapchat" to listOf("com.snapchat.android"),
        "twitter" to listOf("com.twitter.android"),
        "linkedin" to listOf("com.linkedin.android"),
        "gmail" to listOf("com.google.android.gm"),
        "chrome" to listOf("com.android.chrome"),
        "maps" to listOf("com.google.android.apps.maps"),
        "playstore" to listOf("com.android.vending"),
        "photos" to listOf("com.google.android.apps.photos"),
        "drive" to listOf("com.google.android.apps.docs"),
        "meet" to listOf("com.google.android.apps.tachyon"),
        "zoom" to listOf("us.zoom.videomeetings"),
        "spotify" to listOf("com.spotify.music"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "bkash" to listOf("com.bKash.customerapp"),
        "nagad" to listOf("com.konasl.nagad"),
        "rocket" to listOf("com.dbbl.mbs.apps.main"),
        "pathao" to listOf("com.pathao.user"),
        "uber" to listOf("com.ubercab"),
        "foodpanda" to listOf("com.global.foodpanda.android"),
        "daraz" to listOf("com.daraz.android"),
        "gemini" to listOf("com.google.android.apps.bard"),
        "chatgpt" to listOf("com.openai.chatgpt"),
        "google" to listOf("com.google.android.googlequicksearchbox"),
        "translate" to listOf("com.google.android.apps.translate"),
        "weather" to listOf("com.google.android.apps.weather", "com.miui.weather2", "com.samsung.android.weather")
    )

    private val bn: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        fun add(key: String, vararg names: String) { for (n in names) m[norm(n)] = key }
        add("whatsapp", "হোয়াটসঅ্যাপ", "হোয়াটস অ্যাপ", "হোয়াটসএপ", "ওয়াটসঅ্যাপ", "হোয়াটসআপ", "হুয়াটসঅ্যাপ", "হোয়াটস্অ্যাপ", "ওয়াটস অ্যাপ", "হোয়াটসঅ্যাপ")
        add("facebook", "ফেসবুক", "ফেইসবুক", "ফেসবুক লাইট", "ফেস বুক")
        add("messenger", "মেসেঞ্জার", "মেসেনজার", "মেসেঞ্জার")
        add("instagram", "ইনস্টাগ্রাম", "ইন্সটাগ্রাম", "ইনস্টা", "ইন্সটা", "ইনষ্টাগ্রাম")
        add("youtube", "ইউটিউব", "ইউটিউভ", "ইউ টিউব", "ইউটিউব")
        add("tiktok", "টিকটক", "টিক টক")
        add("telegram", "টেলিগ্রাম", "টেলিগ্রাম")
        add("imo", "ইমো", "আইমো")
        add("snapchat", "স্ন্যাপচ্যাট", "স্ন্যাপ চ্যাট", "স্ন্যাপচ্যাট")
        add("twitter", "টুইটার", "এক্স", "টুইটার")
        add("linkedin", "লিংকডইন", "লিঙ্কডইন")
        add("gmail", "জিমেইল", "জিমেল", "জি মেইল", "গুগল মেইল")
        add("chrome", "ক্রোম", "গুগল ক্রোম", "ক্রম")
        add("maps", "ম্যাপ", "ম্যাপস", "গুগল ম্যাপ", "গুগল ম্যাপস", "মানচিত্র")
        add("playstore", "প্লে স্টোর", "প্লেস্টোর", "গুগল প্লে", "প্লে-স্টোর")
        add("photos", "গুগল ফটোজ", "গুগল ফটোস", "ফটোজ", "ফটোস")
        add("drive", "ড্রাইভ", "গুগল ড্রাইভ")
        add("meet", "মিট", "গুগল মিট")
        add("zoom", "জুম")
        add("spotify", "স্পটিফাই")
        add("netflix", "নেটফ্লিক্স")
        add("bkash", "বিকাশ", "বিকাশ অ্যাপ")
        add("nagad", "নগদ")
        add("rocket", "রকেট")
        add("pathao", "পাঠাও")
        add("uber", "উবার")
        add("foodpanda", "ফুডপান্ডা")
        add("daraz", "দারাজ")
        add("gemini", "জেমিনি", "জেমিনাই", "গুগল জেমিনি")
        add("chatgpt", "চ্যাটজিপিটি", "চ্যাট জিপিটি")
        add("google", "গুগল", "গুগল সার্চ", "গুগল অ্যাপ")
        add("translate", "ট্রান্সলেট", "অনুবাদ", "গুগল ট্রান্সলেট")
        add("weather", "আবহাওয়া", "ওয়েদার")
        add("camera", "ক্যামেরা", "ক্যামেরা অ্যাপ")
        add("gallery", "গ্যালারি", "গ্যালারী", "ছবি", "ছবিগুলো", "ফটো গ্যালারি")
        add("settings", "সেটিং", "সেটিংস", "সেটিং অ্যাপ", "সেটিংস অ্যাপ")
        add("phone", "ফোন", "ডায়ালার", "কল", "ফোন অ্যাপ", "ডায়াল")
        add("messages", "মেসেজ", "মেসেজিং", "এসএমএস", "বার্তা", "মেসেজ অ্যাপ")
        add("contacts", "কন্টাক্ট", "কন্টাক্টস", "যোগাযোগ", "কনটাক্ট", "ফোনবুক")
        add("calculator", "ক্যালকুলেটর", "হিসাব", "ক্যালকুলেটার")
        add("clock", "ঘড়ি", "অ্যালার্ম", "ক্লক", "সময়")
        add("calendar", "ক্যালেন্ডার", "ক্যালেণ্ডার", "পঞ্জিকা")
        add("files", "ফাইল", "ফাইলস", "ফাইল ম্যানেজার", "ফাইলম্যানেজার")
        add("notes", "নোট", "নোটস", "নোটপ্যাড")
        add("music", "মিউজিক", "গান", "মিউজিক প্লেয়ার")
        add("browser", "ব্রাউজার", "ইন্টারনেট")
        add("email", "ইমেইল", "ইমেল", "মেইল")
        m
    }

    private fun categoryIntent(key: String): Intent? {
        fun cat(c: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, c)
        return when (key) {
            "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "gallery", "photos" -> cat(Intent.CATEGORY_APP_GALLERY)
            "messages" -> cat(Intent.CATEGORY_APP_MESSAGING)
            "contacts" -> cat(Intent.CATEGORY_APP_CONTACTS)
            "calculator" -> cat(Intent.CATEGORY_APP_CALCULATOR)
            "calendar" -> cat(Intent.CATEGORY_APP_CALENDAR)
            "browser", "chrome" -> cat(Intent.CATEGORY_APP_BROWSER)
            "email", "gmail" -> cat(Intent.CATEGORY_APP_EMAIL)
            "music" -> cat(Intent.CATEGORY_APP_MUSIC)
            "maps" -> cat(Intent.CATEGORY_APP_MAPS)
            "phone" -> Intent(Intent.ACTION_DIAL)
            "settings" -> Intent(android.provider.Settings.ACTION_SETTINGS)
            "clock" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            else -> null
        }
    }

    private class App(val label: String, val pkg: String) { val n = norm(label) }

    private fun installed(pm: PackageManager): List<App> {
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val seen = HashSet<String>()
        val out = ArrayList<App>()
        for (r in pm.queryIntentActivities(q, 0)) {
            val p = r.activityInfo.packageName
            if (seen.add(p)) out.add(App(r.loadLabel(pm).toString(), p))
        }
        return out
    }

    private fun lev(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }

    fun find(c: Context, raw: String): Hit? {
        val q0 = norm(raw)
        if (q0.isEmpty()) return null
        // "ফেসবুকটা/ফেসবুকে/হোয়াটসঅ্যাপকে" — বাংলা প্রত্যয় ছাড়িয়ে আবার খোঁজা
        val q = if (bn[q0] != null || pkgs[q0] != null) q0 else norm(PhoneCmdCore.stripSuffix(raw.trim()))
        val key = bn[q] ?: q
        val pm = c.packageManager

        // ১) জানা প্যাকেজ
        pkgs[key]?.let { list ->
            for (p in list) if (pm.getLaunchIntentForPackage(p) != null) return Hit(p, labelOf(pm, p), null)
        }
        // ২) লেবেল মেলানো
        val apps = installed(pm)
        apps.firstOrNull { it.n == key }?.let { return Hit(it.pkg, it.label, null) }
        if (key.length >= 3) apps.firstOrNull { it.n.startsWith(key) }?.let { return Hit(it.pkg, it.label, null) }
        if (key.length >= 3) apps.firstOrNull { it.n.contains(key) }?.let { return Hit(it.pkg, it.label, null) }
        apps.firstOrNull { it.n.length >= 4 && key.contains(it.n) }?.let { return Hit(it.pkg, it.label, null) }
        if (key.length >= 4) apps.firstOrNull { it.pkg.lowercase().contains(key) }?.let { return Hit(it.pkg, it.label, null) }
        // ৩) বানান-ভুল সহ (fuzzy)
        if (key.length >= 4) {
            var best: App? = null
            var bd = Int.MAX_VALUE
            for (a in apps) {
                val d = lev(a.n, key)
                if (d < bd) { bd = d; best = a }
            }
            if (best != null && bd <= maxOf(1, key.length / 4)) return Hit(best.pkg, best.label, null)
        }
        // ৪) ক্যাটাগরি (ক্যামেরা, গ্যালারি, মেসেজ…)
        categoryIntent(key)?.let { return Hit(null, raw, it) }
        return null
    }

    fun findPackage(c: Context, raw: String): String? = find(c, raw)?.pkg

    private fun labelOf(pm: PackageManager, pkg: String): String = try {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    fun listInstalled(c: Context, query: String?, max: Int): String {
        var apps = installed(c.packageManager).map { it.label }.distinct().sortedBy { it.lowercase() }
        if (!query.isNullOrBlank()) {
            val q = norm(query)
            apps = apps.filter { norm(it).contains(q) }
        }
        return if (apps.isEmpty()) "কিছু পাইনি" else apps.take(max).joinToString(", ")
    }

    fun open(c: Context, raw: String): String {
        if (raw.isBlank()) return "অ্যাপের নাম পাইনি"
        val hit = find(c, raw)
            ?: return "'$raw' নামে অ্যাপ পাইনি। ফোনে এই অ্যাপগুলো আছে: ${listInstalled(c, null, 70)}। এর মধ্যে সঠিক নামটি দিয়ে আবার open_app চালাও।"
        val i = hit.intent ?: hit.pkg?.let { c.packageManager.getLaunchIntentForPackage(it) } ?: return "অ্যাপ চালু করা গেল না"
        val before = RatnaAccess.instance?.currentPackage().orEmpty()
        return if (Tools.launchIntent(c, i)) confirmLaunch(hit.label, hit.pkg, before) else "খুলতে পারিনি — সেটিংসে 'অন্য অ্যাপের উপরে দেখানো' অনুমতি দিন"
    }

    /** খোলার নির্দেশ পাঠানোর পর স্ক্রিনে সত্যিই অ্যাপটি এল কিনা দেখে সত্য বার্তা দেয় */
    fun confirmLaunch(label: String, pkg: String?, before: String): String {
        val a = RatnaAccess.instance
            ?: return "$label খোলার নির্দেশ পাঠানো হয়েছে, কিন্তু অ্যাক্সেসিবিলিটি বন্ধ তাই খুলেছে কিনা নিশ্চিত নই।"
        val end = System.currentTimeMillis() + 3500
        while (System.currentTimeMillis() < end) {
            val p = a.currentPackage()
            if (p.isNotEmpty() && (if (pkg != null) p.startsWith(pkg) else p != before)) return "$label খোলা হয়েছে (যাচাই করা)।"
            try { Thread.sleep(120) } catch (_: InterruptedException) { break }
        }
        return "$label খোলার নির্দেশ পাঠানো হয়েছে, কিন্তু স্ক্রিনে এখনো দেখা যায়নি — নিশ্চিত নই।"
    }
}
