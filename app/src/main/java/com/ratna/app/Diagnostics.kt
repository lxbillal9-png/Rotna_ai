package com.ratna.app

import android.content.Context
import android.os.Build
import android.os.Debug
import android.speech.SpeechRecognizer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * সম্পূর্ণ ডায়াগনস্টিক রিপোর্ট ও আত্ম-বিশ্লেষণ (১৬ ভাগ)।
 *
 * লেবেলের অর্থ (কঠোরভাবে):
 *   Tested      = এই রিপোর্ট বানানোর মুহূর্তে বাস্তবে পরীক্ষা চালানো হয়েছে এবং পাস করেছে,
 *                 অথবা এই ইনস্টলে আগে সফল ব্যবহারের নথি আছে (কারণ লেখা থাকে)।
 *   Not Tested  = পরীক্ষা করা হয়নি / ফোনের ভেতর থেকে করা যায় না।
 *   Failed      = পরীক্ষা চালানো হয়েছে, কাজ করেনি।
 *   Unsupported = Android বা ফোনের হার্ডওয়্যারের কারণে সম্ভব নয়।
 * সোর্স-ভিত্তিক তথ্য (ফাইল-তালিকা, Gradle) প্যাকেজ বানানোর সময়ের স্ন্যাপশট (assets/ratna_selfmap.txt) — ফোনে সোর্স নেই।
 */
object Diagnostics {
    private enum class S(val t: String) { TESTED("Tested"), NOT_TESTED("Not Tested"), FAILED("Failed"), UNSUPPORTED("Unsupported") }
    private class L(val name: String, val s: S, val note: String)

    private fun fmt(ts: Long) = SimpleDateFormat("d MMM yyyy, hh:mm a", Locale("bn", "BD")).format(Date(ts))

    private fun asset(c: Context, name: String): String? = try { c.assets.open(name).bufferedReader().use { it.readText() } } catch (_: Exception) { null }

    private fun classOk(n: String) = try { Class.forName(n); true } catch (_: Throwable) { false }

    private fun lines(c: Context): List<L> {
        val out = ArrayList<L>()
        // Keystore (বাস্তব পরীক্ষা)
        val ks = try {
            val probe = "ratna-selftest"
            val e = KeyVault.encrypt(probe)
            e != null && KeyVault.decrypt(e) == probe
        } catch (_: Throwable) { false }
        out.add(L("Android Keystore (API Key এনক্রিপশন)", if (ks) S.TESTED else S.FAILED, if (ks) "এনক্রিপ্ট→ডিক্রিপ্ট ঘুরে ঠিক এসেছে" else "Keystore চলছে না — Key সংরক্ষণ করা যাবে না"))

        // অফলাইন PIN
        val recAvail = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(c)
        out.add(L("অফলাইন PIN: on-device স্পিচ রিকগনাইজার", if (recAvail) S.TESTED else S.UNSUPPORTED,
            if (recAvail) "সার্ভিস আছে (ইংরেজি ভাষা-প্যাক ইনস্টল আছে কিনা শুধু আসল PIN-চেষ্টায় জানা যায়)" else "এই ফোন/Android-এ on-device রিকগনিশন নেই (Android 12+ ও Google ভয়েস প্যাক লাগে) — PIN যাচাই চলবে না"))
        out.add(L("অফলাইন PIN: ইংরেজি ভাষা-প্যাক ও সঠিক PIN শনাক্ত", S.NOT_TESTED, "ফোনে সত্যিকারের PIN বলে দেখতে হবে — এই রিপোর্ট PIN শোনে না"))
        val lock = AdminPin.lockedSeconds(c)
        out.add(L("PIN লকআউট অবস্থা", S.TESTED, if (lock > 0) "এখন লক: ${AdminPin.lockText(lock)} বাকি" else "লক নেই (বাকি চেষ্টা: ${AdminPin.triesLeft(c)})"))
        out.add(L("Admin সেশন", S.TESTED, when (AdminSession.stateKey()) { "admin" -> "অ্যাডমিন মোড চালু"; "user" -> "ইউজার মোড (পরিচয় সেশনে আছে)"; else -> "PIN যাচাই হয়নি" }))

        // নেটওয়ার্ক
        val online = AdminSession.online(c)
        out.add(L("ইন্টারনেট", S.TESTED, if (online) "সংযুক্ত (ক্ষমতা আছে; গতি/স্থিতি পরীক্ষা হয়নি)" else "নেই"))

        // প্রোভাইডার
        for (id in Providers.Id.values()) {
            val lt = ProviderChat.lastTest(c, id)
            val st = Providers.statusLine(c, id)
            val s = when {
                lt == null -> S.NOT_TESTED
                lt.first -> S.TESTED
                else -> S.FAILED
            }
            out.add(L("প্রোভাইডার: ${id.label}", s, "$st" + (if (lt != null) "; শেষ সংযোগ-পরীক্ষা ${fmt(lt.second)} → ${if (lt.first) "সফল" else "ব্যর্থ"}" else "; সংযোগ-পরীক্ষা কখনো চালানো হয়নি (সেটিংস > AI Providers > পরীক্ষা)")))
        }
        out.add(L("চ্যাট (Gemini)", if (Prefs.textModel(c).isNotBlank()) S.TESTED else S.NOT_TESTED,
            if (Prefs.textModel(c).isNotBlank()) "এই ইনস্টলে আগে সফল চ্যাট হয়েছে (মডেল ${Prefs.textModel(c)})" else "এই ইনস্টলে এখনো সফল চ্যাটের নথি নেই"))
        val lg = Prefs.lastGood(c)
        out.add(L("লাইভ ভয়েস (Gemini Live)", if (lg.isNotBlank()) S.TESTED else S.NOT_TESTED,
            if (lg.isNotBlank()) "এই ইনস্টলে আগে সফল সংযোগ হয়েছে (${lg.substringBefore('|')}); এখনকার অবস্থা: ${RatnaState.phase}" else "এই ইনস্টলে এখনো সফল লাইভ সংযোগের নথি নেই"))
        out.add(L("ফোন-কন্ট্রোল (Accessibility)", if (RatnaAccess.instance != null) S.TESTED else S.FAILED,
            if (RatnaAccess.instance != null) "সেবা চালু" else "সেবা বন্ধ — ট্যাপ/স্ক্রিন-পড়া চলবে না (সেটিংসে চালু করুন)"))
        out.add(L("নোটিফিকেশন-পড়া সেবা", if (RatnaNotifService.instance != null) S.TESTED else S.FAILED, if (RatnaNotifService.instance != null) "চালু" else "বন্ধ"))

        // গান
        val hasSingerKey = Prefs.singerKey(c).isNotBlank()
        out.add(L("গান (Singing Engine — ElevenLabs Music)", S.NOT_TESTED,
            "Singer Mode ${if (Prefs.singerEnabled(c)) "চালু" else "বন্ধ"}; আলাদা Key ${if (hasSingerKey) "দেওয়া আছে" else "নেই"}; এটি পেইড বহিঃসেবা — আসল গান তৈরি করে দেখা হয়নি"))

        // অবতার
        val faceRes = c.resources.getIdentifier("ratna_face", "drawable", c.packageName) != 0
        val mouthRes = (1..4).all { c.resources.getIdentifier("ratna_mouth$it", "drawable", c.packageName) != 0 }
        out.add(L("অবতার (২D ছবি, পলক, ঠোঁট-নড়া)", if (faceRes && mouthRes) S.TESTED else S.FAILED,
            if (faceRes && mouthRes) "ছবি-রিসোর্স সব আছে; আসলে পর্দায় কেমন দেখায়/নড়ে তা ফোনে দেখতে হবে" else "অবতারের ছবি-রিসোর্স কম"))
        val glb = try { (c.assets.list("") ?: emptyArray()).any { it.endsWith(".glb", true) } } catch (_: Exception) { false }
        out.add(L("৩D অবতার (GLB)", if (glb) S.NOT_TESTED else S.FAILED, if (glb) "GLB আছে, কিন্তু রেন্ডার-পরীক্ষা হয়নি" else "এই বিল্ডে ৩D মডেল/Filament নেই — শুধু ২D অবতার"))
        out.add(L("ঠোঁট-মেলানো (Lip Sync)", S.NOT_TESTED, "আওয়াজের জোর (RatnaState.level) অনুযায়ী মুখ খোলে — ধ্বনি/অক্ষর অনুযায়ী নয়; ফোনে দেখে যাচাই করতে হবে"))
        val audio = try { c.assets.list("ratna_audio")?.size ?: 0 } catch (_: Exception) { 0 }
        out.add(L("চার্জ/ব্যাটারি MP3 ঘোষণা", if (audio >= 9) S.TESTED else S.FAILED, "assets-এ $audio টি ফাইল (প্রত্যাশিত ৯); বাজানো ফোনে পরীক্ষা হয়নি"))

        // স্মৃতি ও অফলাইন
        out.add(L("স্মৃতি", S.TESTED, "সংরক্ষিত তথ্য ${Prefs.memory(c).size} টি; চ্যাট-ইতিহাস ${ChatStore.count(c)} টি বার্তা"))
        out.add(L("অফলাইন নোট/টাস্ক", S.TESTED, "নোট ${LocalStore.count(c, "notes")} টি, খোলা টাস্ক ${LocalStore.openTasks(c)} টি (ফাইলে সংরক্ষিত, ইন্টারনেট লাগে না)"))
        out.add(L("অফলাইন ব্রেন (স্থানীয় উত্তর)", S.NOT_TESTED, "সময়/তারিখ/ব্যাটারি/নোট/টাস্ক/অ্যাপ-খোলা/টর্চ ইত্যাদি নিয়মভিত্তিক — কোনো এআই মডেল নয়"))
        out.add(L("অফলাইন মোড সুইচ", S.TESTED, if (Prefs.offlineMode(c)) "চালু" else "বন্ধ"))
        return out
    }

    private fun depLine(c: Context): String {
        val deps = listOf("okhttp3.OkHttpClient" to "OkHttp", "androidx.appcompat.app.AppCompatActivity" to "AppCompat", "androidx.core.app.NotificationCompat" to "Core-KTX")
        return deps.joinToString("; ") { "${it.second}=${if (classOk(it.first)) "লোড হয়" else "পাওয়া যায়নি"}" }
    }

    /** পরিচিত সীমাবদ্ধতা ও বাগ (কোড থেকে জানা, স্থির) */
    private val KNOWN_BUGS = listOf(
        "ঠোঁট-মেলানো আওয়াজের জোর অনুযায়ী; অক্ষর-ধ্বনি অনুযায়ী নয়।",
        "অ্যাডমিন PIN সোর্সে স্থায়ী (হ্যাশসহ); ৫ সংখ্যার PIN APK খুলে ব্রুট-ফোর্সে বের করা যায় — নিছক কোড-নির্ধারিত PIN-এর সীমা।",
        "লাইভ ভয়েসে আপনার কথা Gemini-তে যায়; তাই PIN কখনো লাইভ মাইক খোলা রেখে বলবেন না — শুধু রত্না PIN চাইলে (তখন মাইক-স্ট্রিম বন্ধ থাকে)।",
        "ফোন-টুল ও লাইভ ভয়েস শুধু Gemini-তে; OpenAI/Claude/OpenRouter/Local-এ শুধু টেক্সট-চ্যাট।",
        "ছবি-সংযুক্তি দিয়ে 'ছবি বুঝে উত্তর' চ্যাটে নেই; শুধু স্ক্রিন দেখা (look_at_screen) Gemini-তে আছে।",
        "ব্লুটুথ/ওয়াইফাই সরাসরি চালু-বন্ধ Android 13+ এ সাধারণ অ্যাপ পারে না; কুইক-সেটিংস টাইল চেপে চেষ্টা করা হয়, সব ফোনে মেলে না।"
    )

    private fun improvementsFrom(c: Context, ls: List<L>): List<String> {
        val imp = ArrayList<String>()
        if (RatnaAccess.instance == null) imp.add("[অনুমতি] Accessibility চালু করুন — ফোন-কন্ট্রোল (ট্যাপ/স্ক্রল/টাইপ) এর ওপর নির্ভর করে।")
        if (RatnaNotifService.instance == null) imp.add("[অনুমতি] নোটিফিকেশন-অ্যাক্সেস চালু করুন — নোটিফিকেশন পড়া/জানানোর জন্য।")
        if (Build.VERSION.SDK_INT >= 31 && !SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) imp.add("[প্যাক] Google ভয়েস ইনপুটে অফলাইন ইংরেজি ভাষা-প্যাক নামান — নইলে অফলাইন PIN যাচাই চলবে না।")
        if (Prefs.apiKey(c).isBlank() && !Providers.anyUsable(c)) imp.add("[API] অন্তত একটি প্রোভাইডারের Key দিন (Gemini ছাড়া লাইভ ভয়েস চলে না)।")
        val pm = c.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        if (!pm.isIgnoringBatteryOptimizations(c.packageName)) imp.add("[অনুমতি/ব্যাটারি] ব্যাটারি-অপ্টিমাইজেশন থেকে ছাড় দিন — নইলে ব্যাকগ্রাউন্ডে সেবা বন্ধ হতে পারে।")
        if (Providers.Id.values().any { it != Providers.Id.GEMINI && Providers.configured(c, it) && ProviderChat.lastTest(c, it) == null })
            imp.add("[পরীক্ষা] Key দেওয়া প্রোভাইডারগুলোর 'সংযোগ-পরীক্ষা' একবার চালান।")
        if (ls.any { it.name.startsWith("৩D") && it.s == S.FAILED }) imp.add("[ফিচার] ৩D অবতার (GLB + Filament) এই বিল্ডে নেই; চাইলে আলাদা আপডেটে যুক্ত করতে হবে (Redmi 12C-র জন্য ছোট করা মডেল সহ)।")
        imp.add("[ফিচার] চ্যাটে ছবি-সংযুক্তি (Image Understanding) যুক্ত করা সম্ভব: Gemini/OpenAI/Claude তিনটিই ছবি নেয় — ডেভেলপার-আপডেট লাগবে।")
        imp.add("[ফিচার] OpenAI/Claude-তে টুল-কলিং যোগ করলে ফোন-কন্ট্রোল Gemini ছাড়াও চলবে — ডেভেলপার-আপডেট লাগবে।")
        imp.add("[ব্যাটারি/পারফরম্যান্স] \"হে রত্না\" সবসময়-শোনা ও লাইভ ভয়েস ব্যাটারি খায়; যখন দরকার নেই বন্ধ রাখুন। বড় লোকাল মডেল ফোনে নয়, নিজের কম্পিউটারে চালিয়ে Local প্রোভাইডারে সংযোগ দিন।")
        return imp
    }

    fun improvements(c: Context): List<String> = improvementsFrom(c, lines(c))

    /** full = true হলে সোর্স-মানচিত্র পুরোটা; নইলে সংক্ষিপ্ত (মডেলকে দেওয়ার জন্য) */
    fun build(c: Context, full: Boolean = true): String {
        val ls = lines(c)
        val sb = StringBuilder()
        val ver = try { val pi = c.packageManager.getPackageInfo(c.packageName, 0); "${pi.versionName}" } catch (_: Exception) { "?" }
        sb.append("রত্না AI — ডায়াগনস্টিক রিপোর্ট (সংস্করণ $ver) — ${fmt(System.currentTimeMillis())}\n")
        sb.append("লেবেল: Tested = এই মুহূর্তে বাস্তবে পরীক্ষিত/সফল নথি আছে; Not Tested = পরীক্ষা হয়নি; Failed = কাজ করেনি; Unsupported = Android/হার্ডওয়্যারে সম্ভব নয়।\n\n")

        sb.append("১. সিস্টেম স্বাস্থ্য\n")
        sb.append("ডিভাইস: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
        sb.append(DeviceInfo.battery(c)).append('\n').append(DeviceInfo.ram(c)).append('\n').append(DeviceInfo.storage(c)).append('\n')
        val rt = Runtime.getRuntime()
        sb.append("রত্নার প্রসেস-মেমরি: হিপ ${(rt.totalMemory() - rt.freeMemory()) / 1048576} / ${rt.maxMemory() / 1048576} MB, নেটিভ ${Debug.getNativeHeapAllocatedSize() / 1048576} MB\n")
        sb.append("ব্যাটারি-ব্যবহার (অ্যাপ-ভিত্তিক) ও ফোনের ভেতরের অ্যাপ-স্টোরেজ বিশ্লেষণ: Unsupported — Usage Access অনুমতি/সিস্টেম-API ছাড়া সাধারণ অ্যাপ এটা জানতে পারে না।\n\n")

        fun sect(title: String, pick: (L) -> Boolean) {
            sb.append(title).append('\n')
            val l = ls.filter(pick)
            if (l.isEmpty()) sb.append("- (কিছু নেই)\n") else l.forEach { sb.append("- [${it.s.t}] ${it.name}: ${it.note}\n") }
            sb.append('\n')
        }
        sect("২. কাজ করছে (Tested) ") { it.s == S.TESTED }
        sect("৩. কাজ করছে না (Failed)") { it.s == S.FAILED }

        sb.append("৪. অনুপস্থিত/অসম্পূর্ণ ফিচার\n")
        sb.append("- ৩D অবতার: এই বিল্ডে নেই (২D আছে)\n- চ্যাটে ছবি-সংযুক্তি/Image Understanding: নেই\n- OpenAI/Claude/OpenRouter/Local-এ ফোন-টুল ও ভয়েস: নেই (শুধু টেক্সট)\n- On-device বড় এআই মডেল: নেই (ইচ্ছাকৃত; Redmi 12C-র জন্য)\n- Face/Voice Identity: ইচ্ছাকৃতভাবে সরানো হয়েছে\n\n")

        sb.append("৫. পরিচিত বাগ/সীমাবদ্ধতা\n")
        KNOWN_BUGS.forEach { sb.append("- ").append(it).append('\n') }
        val crashes = CrashLog.recent(c, 3)
        if (crashes.isEmpty()) sb.append("- সাম্প্রতিক ক্র্যাশ নথি: নেই (এই নথি শুধু এই ইনস্টলের ক্র্যাশ ধরে)\n")
        else { sb.append("- সাম্প্রতিক ক্র্যাশ (Runtime Errors):\n"); crashes.forEach { sb.append("  ").append(it.lines().firstOrNull().orEmpty().take(200)).append('\n') } }
        sb.append("- কম্পাইল-ত্রুটি: ফোনে কম্পাইল হয় না, তাই এখান থেকে জানা যায় না (Unsupported) — GitHub Actions-এর build.log দেখুন।\n\n")

        sb.append("৬. প্রোভাইডার\n")
        ls.filter { it.name.startsWith("প্রোভাইডার") || it.name.startsWith("চ্যাট") }.forEach { sb.append("- [${it.s.t}] ${it.name}: ${it.note}\n") }
        val cur = Providers.current(c)
        sb.append("- বর্তমান বাছাই: ${cur.label}; অটো-রাউটিং: ${if (Prefs.autoRoute(c)) "চালু" else "বন্ধ"}; অফলাইন মোড: ${if (Prefs.offlineMode(c)) "চালু" else "বন্ধ"}\n\n")

        sect("৭. ভয়েস") { it.name.startsWith("লাইভ") || it.name.startsWith("অফলাইন PIN") || it.name.startsWith("চার্জ") }
        sect("৮. অবতার") { it.name.startsWith("অবতার") || it.name.startsWith("৩D") || it.name.startsWith("ঠোঁট") }
        sect("৯. স্মৃতি") { it.name.startsWith("স্মৃতি") || it.name.startsWith("অফলাইন নোট") }
        sect("১০. অফলাইন ক্ষমতা") { it.name.startsWith("অফলাইন") }

        sb.append("১১. হার্ডওয়্যার সীমা\n")
        sb.append("- ${Build.MODEL}: সীমিত RAM/CPU। বড় এআই মডেল ফোনে চালানো হয় না (গরম ও ধীর হবে) — লোকাল এআই চাইলে নিজের কম্পিউটারে চালিয়ে Local প্রোভাইডারে সংযোগ দিন।\n")
        sb.append("- APK শুধু arm64-v8a ফোনের জন্য।\n- on-device PIN রিকগনিশনে Android 12+ (API 31+) লাগে।\n\n")

        sb.append("১২. ডিপেন্ডেন্সি\n")
        sb.append("- রানটাইম ক্লাস-পরীক্ষা: ${depLine(c)}\n")
        val map = asset(c, "ratna_selfmap.txt")
        if (map == null) sb.append("- সোর্স-মানচিত্র (assets/ratna_selfmap.txt) পাওয়া যায়নি।\n")
        else {
            val mapLines = map.lines()
            val gradleStart = mapLines.indexOfFirst { it.startsWith("[Gradle]") }
            val gradle = if (gradleStart >= 0) mapLines.drop(gradleStart).takeWhile { it.isNotBlank() } else emptyList()
            gradle.forEach { sb.append("- ").append(it).append('\n') }
        }
        sb.append('\n')

        sb.append("১৩. অনুমতি\n").append(DeviceInfo.permissions(c)).append("\n\n")

        sb.append("১৪. উন্নতির পরামর্শ (রত্না নিজে সোর্স কোড বদলায় না; এগুলো শুধু প্রস্তাব)\n")
        improvementsFrom(c, ls).forEach { sb.append("- ").append(it).append('\n') }
        sb.append('\n')

        sb.append("১৫. ফ্রি ও পেইড সেবার পার্থক্য\n")
        Providers.Id.values().forEach { sb.append("- ${it.label}: ${it.costNote}\n") }
        sb.append("- Singing Engine (ElevenLabs Music): আলাদা Key; প্ল্যান/পেইড শর্ত ElevenLabs ঠিক করে — ফ্রি ধরে নেবেন না।\n\n")

        sb.append("১৬. ভবিষ্যৎ রোডম্যাপ (প্রস্তাব)\n")
        sb.append("- ছবি-সংযুক্তি (Image Understanding)\n- OpenAI/Claude-তে টুল-কলিং\n- ফোনে বাস্তব পরীক্ষা-ফল সংগ্রহ (Tested তালিকা বাড়ানো)\n- ছোট ৩D অবতার (Redmi 12C-র জন্য)\n- স্ট্রিমিং রেসপন্স অন্য প্রোভাইডারে\n")

        if (full) {
            sb.append("\n— সোর্স-মানচিত্র (প্যাকেজিংয়ের সময়ের স্ন্যাপশট) —\n")
            sb.append(map ?: "(নেই)").append('\n')
        } else if (map != null) {
            val head = map.lines().take(6).joinToString("\n")
            sb.append("\nসোর্স-মানচিত্র (সংক্ষিপ্ত):\n").append(head).append('\n')
        }
        return sb.toString()
    }

    fun save(c: Context): File? = try {
        val f = File(c.filesDir, "ratna_diagnostic.txt")
        f.writeText(build(c, true))
        f
    } catch (_: Exception) { null }
}
