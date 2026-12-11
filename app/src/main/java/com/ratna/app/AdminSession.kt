package com.ratna.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * অ্যাডমিন সেশন — শুধু প্রসেসের মেমরিতে (ডিস্কে লেখা হয় না)। অ্যাপ/প্রসেস বন্ধ হলে সেশন শেষ, পরের বার আবার ফেস যাচাই লাগবে।
 * ইন্টারনেট না থাকলে isActive() false — তখন শুধু User Mode।
 */
object AdminSession {
    @Volatile private var token: String? = null
    @Volatile private var expiresAtMs = 0L

    fun token(): String? = token

    fun activate(ctx: Context, t: String, expiresInSec: Long) {
        token = t
        expiresAtMs = System.currentTimeMillis() + expiresInSec * 1000
        RatnaState.system("• ফেস যাচাই সফল: অ্যাডমিন মোড চালু")
        RatnaLiveService.instance?.pushText(
            "[গোপন সিস্টেম-নির্দেশ — এটি ব্যবহারকারীকে পড়ে শোনাবে না] ফেস-যাচাই সফল: ক্যামেরার সামনে যিনি আছেন তিনি নিবন্ধিত অ্যাডমিন বস বিলাল। এখন থেকে অ্যাডমিন মোড চালু। এক বাক্যে বলো যে তাঁর ফেস যাচাই হয়েছে এবং অ্যাডমিন মোড চালু, তারপর 'বস' বলে ডেকে সাহায্য করো।"
        )
    }

    fun clear(ctx: Context) {
        val t = token
        token = null; expiresAtMs = 0L
        if (t != null) Thread { try { FaceApi.sessionEnd(ctx.applicationContext, t) } catch (_: Throwable) { } }.start()
    }

    fun online(ctx: Context): Boolean = try {
        val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Throwable) { false }

    /** অ্যাডমিন মোড এখন সক্রিয়? (সেশন আছে, মেয়াদ বাকি, ইন্টারনেট আছে) */
    fun isActive(ctx: Context): Boolean {
        val t = token ?: return false
        if (System.currentTimeMillis() > expiresAtMs) { token = null; return false }
        return online(ctx) && t.isNotEmpty()
    }
}
