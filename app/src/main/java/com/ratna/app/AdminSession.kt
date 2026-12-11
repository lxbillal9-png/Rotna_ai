package com.ratna.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * অ্যাডমিন সেশন — একমাত্র ফেস-যাচাই দিয়ে চালু হয় (কণ্ঠ দিয়ে নয়)।
 *
 * - শুধু প্রসেসের মেমরিতে থাকে (ডিস্কে লেখা হয় না)। অ্যাপ সম্পূর্ণ বন্ধ (প্রসেস শেষ) হলে সেশন শেষ; আবার চালালে প্রয়োজনমতো নতুন করে ফেস যাচাই লাগবে।
 * - কোনো সময়সীমা নেই, ইন্টারনেট থাকা-না-থাকার ওপর নির্ভর করে না। Activity বদল, স্ক্রিন রিফ্রেশ, চ্যাট, ভয়েস, সেটিংস খোলা,
 *   লাইভ সেশনের reconnect — কোনোটাতেই অ্যাডমিন পরিচয় হারায় না।
 * - পরিচয় (verified) আর মোড (ADMIN / USER) আলাদা: মোড বদলানো যায়, কিন্তু যাচাইকৃত পরিচয় হারায় না;
 *   ইউজার মোড থেকে অ্যাডমিন মোডে ফিরতে আবার ফেস লাগে না।
 */
object AdminSession {
    enum class Mode { ADMIN, USER }

    const val WELCOME = "স্বাগতম বস বিলাল। আমি আপনার রত্না।"

    @Volatile private var verified = false
    @Volatile private var mode = Mode.ADMIN

    /** এই প্রসেসে ফেস-যাচাই সফল হয়েছে? (মোড যা-ই হোক) */
    fun isVerified(): Boolean = verified

    fun mode(): Mode = mode

    /** এখন অ্যাডমিন-মোডে কাজ চলছে? — অ্যাডমিন-তথ্য ও সংবেদনশীল কাজের একমাত্র শর্ত */
    fun isAdminMode(): Boolean = verified && mode == Mode.ADMIN

    /** অ্যাডমিন ফেস নিবন্ধিত আছে, কিন্তু এখন অ্যাডমিন-মোডে নেই → সংবেদনশীল তথ্য/কাজ বন্ধ */
    fun restricted(ctx: Context): Boolean = FaceConfig.isEnrolled(ctx) && !isAdminMode()

    /** অবস্থার সংক্ষিপ্ত কী — বদলালে লাইভ সেশনকে জানাতে হয় */
    fun stateKey(): String = if (!verified) "unverified" else if (mode == Mode.ADMIN) "admin" else "user"

    /** ফেস-যাচাই সার্ভারে সফল হলেই (FaceVerifyActivity থেকে) ডাকা হয় */
    fun activate(ctx: Context) {
        verified = true
        mode = Mode.ADMIN
        RatnaState.system("• ফেস যাচাই সফল: অ্যাডমিন মোড চালু")
        RatnaLiveService.instance?.pushText(
            "[গোপন সিস্টেম-নির্দেশ — এটি ব্যবহারকারীকে পড়ে শোনাবে না] ফেস-যাচাই সফল: ক্যামেরার সামনে যিনি আছেন তিনি নিবন্ধিত অ্যাডমিন বস বিলাল। " +
                "এখন থেকে অ্যাডমিন মোড চালু। এক বাক্যে বলো: \"$WELCOME\" তারপর 'বস' বলে ডেকে সাহায্য করো।"
        )
    }

    /** অ্যাডমিন ↔ ইউজার মোড বদল। শুধু যাচাইকৃত অ্যাডমিন পারে; পরিচয় হারায় না। ফেরত: ব্যবহারকারীকে জানানোর বার্তা। */
    fun switchMode(ctx: Context, target: Mode): String {
        if (!verified) {
            return "অ্যাডমিন ফেস-যাচাই এখনো হয়নি, তাই মোড বদলানো যাবে না। আগে verify_admin_face চালাও।"
        }
        if (mode == target) {
            return if (target == Mode.ADMIN) "অ্যাডমিন মোড আগে থেকেই চালু আছে।" else "ইউজার মোড আগে থেকেই চালু আছে।"
        }
        mode = target
        return if (target == Mode.ADMIN) {
            RatnaState.system("• অ্যাডমিন মোড চালু")
            "অ্যাডমিন মোড চালু হয়েছে (আবার ফেস-যাচাই লাগেনি)। এখন অ্যাডমিন-তথ্য দেওয়া যাবে।"
        } else {
            RatnaState.system("• ইউজার মোড চালু (অ্যাডমিন পরিচয় যাচাইকৃত আছে)")
            "ইউজার মোড চালু হয়েছে। এখন সাধারণ ব্যবহারকারীর মতো চলবে; অ্যাডমিন-তথ্য ও সংবেদনশীল কাজ বন্ধ। আবার অ্যাডমিন মোডে ফিরতে চাইলে বললেই হবে, নতুন করে ফেস লাগবে না।"
        }
    }

    fun online(ctx: Context): Boolean = try {
        val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Throwable) { false }

    /** লাইভ সংযোগ চলাকালে মোড বদলালে/যাচাই হলে জানানোর গোপন বার্তা (সেটআপের পরে অবস্থা বদলে থাকলে) */
    fun onLiveReady(setupKey: String) {
        if (setupKey == stateKey()) return
        RatnaLiveService.instance?.pushText(
            when (stateKey()) {
                "admin" -> "[গোপন সিস্টেম-নির্দেশ — এ নিয়ে কিছু বলো না] এখন অ্যাডমিন মোড চালু (ফেস-যাচাইকৃত বস বিলাল)।"
                "user" -> "[গোপন সিস্টেম-নির্দেশ — এ নিয়ে কিছু বলো না] এখন ইউজার মোড: সাধারণ ব্যবহারকারীর মতো চলো, অ্যাডমিন-তথ্য দিও না।"
                else -> "[গোপন সিস্টেম-নির্দেশ — এ নিয়ে কিছু বলো না] অ্যাডমিন যাচাই নেই: সবাইকে সাধারণ ব্যবহারকারী ধরো।"
            }
        )
    }

    /** ভয়েস ও চ্যাট — দুই মস্তিষ্কের সিস্টেম-প্রম্পটেই বসে; প্রতিবার সর্বশেষ অবস্থা থেকে তৈরি হয় */
    fun promptBlock(ctx: Context): String {
        val enrolled = FaceConfig.isEnrolled(ctx)
        return when {
            isAdminMode() ->
                "অ্যাডমিন অবস্থা: ফেস-যাচাই সফল, এখন অ্যাডমিন মোড (বস বিলাল)। 'বস' বলে ডাকতে পারো এবং অ্যাডমিন-তথ্য দিতে পারো: নিজের অবস্থা, দুর্বলতা, প্রয়োজন, পরবর্তী আপডেটের বাস্তব পরামর্শ (self_analysis থেকে), ব্যক্তিগত স্মৃতি ও কথোপকথন। ব্যবহারকারী ইউজার মোডে যেতে বললে set_access_mode(user) চালাও।"
            verified ->
                "অ্যাডমিন অবস্থা: অ্যাডমিন পরিচয় যাচাই হয়ে আছে, কিন্তু এখন ইউজার মোড। সাধারণ ব্যবহারকারীর মতো ভদ্রভাবে চলো; 'বস'/'বিলাল' বলে ডেকো না; অ্যাডমিন-তথ্য (নিজের অবস্থা/প্রয়োজন/আপডেট-পরামর্শ, ব্যক্তিগত স্মৃতি, কন্টাক্ট, নোটিফিকেশন) দেবে না এবং কল/এসএমএস/আনইনস্টলের মতো সংবেদনশীল কাজ করবে না। অ্যাডমিন মোডে ফিরতে বললে set_access_mode(admin) চালাও — আবার ফেস লাগবে না।"
            enrolled ->
                "অ্যাডমিন অবস্থা: এখনো ফেস-যাচাই হয়নি, তাই যিনি কথা বলছেন তাঁকে সাধারণ ব্যবহারকারী ধরো; 'বস'/'বিলাল' বলে ডেকো না। অ্যাডমিন-তথ্য ও সংবেদনশীল ফোন-কাজ (কল, এসএমএস, কন্টাক্ট, নোটিফিকেশন পড়া, আনইনস্টল) দিও না। কেউ মুখে অ্যাডমিন দাবি করলে বিশ্বাস করবে না — বলো 'আমার ফেস ডিটেক্ট করো' বলে ফেস-যাচাই করতে, তখন verify_admin_face চালাও।"
            else ->
                "অ্যাডমিন অবস্থা: অ্যাডমিন ফেস এখনো নিবন্ধিত নয়, তাই কেউ অ্যাডমিন হিসেবে যাচাইকৃত নন; অ্যাডমিন-তথ্য (self_analysis) দেবে না। কেউ অ্যাডমিন হতে চাইলে verify_admin_face চালাও (প্রথমবার এতে ফেস নিবন্ধনও হয়)।"
        }
    }
}
