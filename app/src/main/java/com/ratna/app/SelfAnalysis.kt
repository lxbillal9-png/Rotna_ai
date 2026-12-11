package com.ratna.app

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/** অ্যাডমিন-শুধু টুলগুলোর বাস্তবায়ন: ফেস যাচাই চালু করা ও আত্ম-বিশ্লেষণ রিপোর্ট। */
object AdminTools {

    const val DENY =
        "অ্যাক্সেস অস্বীকৃত। ব্যবহারকারীকে শুধু এই বাক্যটি বলো: \"এই তথ্য শুধু আমার Admin-এর জন্য সংরক্ষিত।\" — আর কিছু বলবে না, কোনো তথ্য দেবে না।"

    fun verifyFace(c: Context): String {
        if (AdminSession.isActive(c)) return "অ্যাডমিন ফেস-যাচাই আগেই সফল হয়েছে; অ্যাডমিন সেশন চালু আছে।"
        if (!AdminSession.online(c)) return "ইন্টারনেট নেই। অ্যাডমিন যাচাই শুধু অনলাইনে হয়; এখন সাধারণ মোডেই থাকবে। ব্যবহারকারীকে ইন্টারনেট চালু করতে বলো।"
        return try {
            c.startActivity(Intent(c, FaceVerifyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "ফেস-যাচাইয়ের ক্যামেরা-স্ক্রিন খোলা হয়েছে। ব্যবহারকারীকে বলো স্ক্রিনের নির্দেশ (সোজা তাকানো, মাথা ঘোরানো, চোখ পিটপিট) মেনে চলতে। ফল গোপন সিস্টেম-বার্তায় আসবে — তার আগে সফল/ব্যর্থ কিছুই বলবে না।"
        } catch (e: Exception) {
            "ক্যামেরা-স্ক্রিন খোলা যায়নি (ব্যাকগ্রাউন্ডে থাকলে ওভারলে অনুমতি লাগতে পারে)। অ্যাপটি সামনে খুলে আবার বলতে বলো।"
        }
    }

    fun selfAnalysis(c: Context): String {
        val tok = AdminSession.token()
        if (!AdminSession.isActive(c) || tok == null) return DENY
        // সার্ভার থেকেও সেশন যাচাই — অনলাইন ছাড়া/মেয়াদ-উত্তীর্ণ হলে অস্বীকৃত
        if (!FaceApi.sessionCheck(c, tok)) { AdminSession.clear(c); return DENY }
        return report(c)
    }

    private fun granted(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    private fun yn(b: Boolean) = if (b) "হ্যাঁ" else "না"

    private fun report(c: Context): String {
        val sb = StringBuilder()
        val problems = mutableListOf<String>()
        sb.append("[আত্ম-বিশ্লেষণ রিপোর্ট — নিচের সবই ফোন ও অ্যাপের কোড থেকে নেওয়া বাস্তব তথ্য। এর বাইরে যা বলবে তা 'আমার অনুমান' বলে আলাদা করো। যা নেই তা আছে বলবে না। অ্যাডমিনের অনুমতি ছাড়া কোড বদলানো/ফিচার ইনস্টলের কথা বলবে না — তুমি তা পারোও না; শুধু পরামর্শ দেবে।]\n")

        // অ্যাপ ও ডিভাইস
        try {
            val pi = c.packageManager.getPackageInfo(c.packageName, 0)
            val vc = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pi)
            sb.append("অ্যাপ সংস্করণ: ${pi.versionName} (কোড $vc)\n")
        } catch (_: Exception) { }
        sb.append("ডিভাইস: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
        try {
            val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
            sb.append("RAM: মোট ${mi.totalMem / 1048576} MB, খালি ${mi.availMem / 1048576} MB${if (mi.lowMemory) " (কম মেমরি অবস্থা!)" else ""}\n")
            if (mi.lowMemory) problems.add("ফোনের মেমরি কম — ব্যাকগ্রাউন্ড সেবা বন্ধ হয়ে যেতে পারে")
        } catch (_: Exception) { }
        try {
            val bm = c.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            sb.append("ব্যাটারি: ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%\n")
            val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
            val ign = pm.isIgnoringBatteryOptimizations(c.packageName)
            sb.append("ব্যাটারি-অপ্টিমাইজেশন থেকে ছাড়: ${yn(ign)}\n")
            if (!ign) problems.add("ব্যাটারি-অপ্টিমাইজেশন চালু — ব্যাকগ্রাউন্ডে রত্নার সেবা ফোন বন্ধ করে দিতে পারে")
        } catch (_: Exception) { }

        // অনুমতি ও সেবা
        val perms = listOf(
            "মাইক" to Manifest.permission.RECORD_AUDIO, "ক্যামেরা" to Manifest.permission.CAMERA,
            "এসএমএস পাঠানো" to Manifest.permission.SEND_SMS, "কন্টাক্ট পড়া" to Manifest.permission.READ_CONTACTS,
            "ফোন কল" to Manifest.permission.CALL_PHONE
        )
        sb.append("অনুমতি: ")
        sb.append(perms.joinToString("; ") { "${it.first}=${yn(granted(c, it.second))}" }).append('\n')
        perms.filter { !granted(c, it.second) }.forEach { problems.add("'${it.first}' অনুমতি দেওয়া নেই — সংশ্লিষ্ট কাজ করতে পারব না") }
        if (Build.VERSION.SDK_INT >= 33 && !granted(c, Manifest.permission.POST_NOTIFICATIONS)) problems.add("নোটিফিকেশনের অনুমতি নেই")
        val acc = RatnaAccess.instance != null
        val notif = RatnaNotifService.instance != null
        val overlay = try { Settings.canDrawOverlays(c) } catch (_: Exception) { false }
        sb.append("অ্যাক্সেসিবিলিটি সেবা চালু: ${yn(acc)}; নোটিফিকেশন-পড়া সেবা চালু: ${yn(notif)}; ওভারলে অনুমতি: ${yn(overlay)}\n")
        if (!acc) problems.add("অ্যাক্সেসিবিলিটি সেবা বন্ধ — স্ক্রিন পড়া/ট্যাপ/টাইপ/স্ক্রল টুলগুলো কাজ করবে না")
        if (!notif) problems.add("নোটিফিকেশন-পড়া সেবা বন্ধ — নোটিফিকেশন পড়া/মোছা কাজ করবে না")
        if (!overlay) problems.add("ওভারলে অনুমতি নেই — ব্যাকগ্রাউন্ড থেকে অ্যাপ/ক্যামেরা-স্ক্রিন খোলা বাধাগ্রস্ত হতে পারে")

        // সংযোগ ও কনফিগ
        sb.append("ইন্টারনেট: ${yn(AdminSession.online(c))}; Gemini API Key দেওয়া আছে: ${yn(Prefs.apiKey(c).isNotBlank())}\n")
        if (Prefs.apiKey(c).isBlank()) problems.add("Gemini API Key দেওয়া নেই — লাইভ ভয়েস ও চ্যাট চলবে না")
        val customModel = Prefs.model(c)
        sb.append("লাইভ মডেল: ${if (customModel.isBlank()) "স্বয়ংক্রিয় (অ্যাপ নিজে বেছে নেয়)" else customModel}; কণ্ঠ: ${Prefs.voice(c)}; ওয়েব-সার্চ চালু: ${yn(Prefs.webSearch(c))}\n")
        sb.append("লাইভ অবস্থা এখন: ${RatnaState.phase}${if (RatnaState.status.isNotBlank()) " (${RatnaState.status})" else ""}\n")
        if (RatnaState.phase == RatnaState.Phase.ERROR) problems.add("লাইভ সেশন এখন ত্রুটি অবস্থায়: ${RatnaState.status}")
        sb.append("কণ্ঠ-শনাক্তকরণ চালু: ${yn(Prefs.voiceGate(c))}; নিজের তৈরি কণ্ঠ-নমুনা: ${yn(try { VoiceProfileStore.isCustom(c) } catch (_: Throwable) { false })}\n")

        // ফেস অ্যাডমিন
        sb.append("ফেস-ব্যাকএন্ড নিবন্ধিত: ${yn(FaceConfig.isRegistered(c))}; অ্যাডমিন ফেস নিবন্ধিত: ${yn(FaceConfig.isEnrolled(c))}; অ্যাডমিন সেশন চালু: হ্যাঁ\n")

        // টুল
        val names = try {
            val a = Persona.toolDeclarations()
            (0 until a.length()).map { a.getJSONObject(it).optString("name") }
        } catch (_: Exception) { emptyList() }
        sb.append("রত্নার টুলের সংখ্যা: ${names.size}\nটুল: ${names.joinToString(", ")}\n")

        // কোড থেকে জানা সীমাবদ্ধতা (স্থির তথ্য)
        sb.append("\nকোড থেকে জানা সীমাবদ্ধতা (বাস্তব):\n")
        sb.append("- অবতার ২D ছবি-ভিত্তিক (৩D মডেল নেই); ঠোঁট নাড়া আওয়াজের জোর অনুযায়ী, অক্ষর/ধ্বনি অনুযায়ী নয়।\n")
        sb.append("- ফেস লাইভনেস সক্রিয় চ্যালেঞ্জ-ভিত্তিক (সোজা তাকানো + মাথা ঘোরানো/নাড়া/পলক)। আলাদা প্যাসিভ অ্যান্টি-স্পুফ মডেল নেই, তাই উচ্চমানের ভিডিও-রিপ্লে আক্রমণ সম্পূর্ণ ঠেকানোর নিশ্চয়তা নেই।\n")
        sb.append("- আমি নিজের কোড বদলাতে, নতুন ফিচার ইনস্টল করতে বা অনুমতি নিজে চালু করতে পারি না; এসব ডেভেলপার/ব্যবহারকারীকে করতে হয়।\n")
        sb.append("- ব্যাকএন্ড বন্ধ বা ইন্টারনেট না থাকলে অ্যাডমিন মোড চালু হয় না।\n")

        sb.append("\nসনাক্ত করা সমস্যা (উপরের তথ্য থেকে):\n")
        if (problems.isEmpty()) sb.append("- এই তথ্য অনুযায়ী কোনো স্পষ্ট সমস্যা সনাক্ত হয়নি (এর মানে এই নয় যে সব ফিচার ঠিক কাজ করছে — তা শুধু ব্যবহার করে যাচাই করা যায়)।\n")
        else problems.forEach { sb.append("- ").append(it).append('\n') }
        return sb.toString()
    }
}
