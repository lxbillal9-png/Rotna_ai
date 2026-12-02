package com.ratna.app

import android.content.Context
import android.os.BatteryManager
import java.util.Calendar

/** API Key ছাড়া চললে সহজ নিয়মভিত্তিক উত্তর। বুদ্ধিমান কথোপকথনের জন্য Gemini Key লাগে। */
object OfflineBrain {

    private val apps = listOf(
        listOf("youtube", "ইউটিউব") to "YouTube",
        listOf("facebook", "ফেসবুক") to "Facebook",
        listOf("whatsapp", "হোয়াটসঅ্যাপ", "হোয়াটস অ্যাপ") to "WhatsApp",
        listOf("instagram", "ইনস্টাগ্রাম", "ইন্সটাগ্রাম") to "Instagram",
        listOf("tiktok", "টিকটক") to "TikTok",
        listOf("gallery", "গ্যালারি") to "Gallery",
        listOf("camera", "ক্যামেরা") to "Camera",
        listOf("chrome", "ক্রোম") to "Chrome",
        listOf("settings", "সেটিং") to "Settings",
        listOf("messenger", "মেসেঞ্জার") to "Messenger",
        listOf("telegram", "টেলিগ্রাম") to "Telegram"
    )

    private fun has(t: String, vararg keys: String) = keys.any { t.contains(it) }

    private fun battery(ctx: Context): Int {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }

    fun reply(ctx: Context, raw: String): String {
        val t = raw.lowercase().trim()

        if (t.startsWith("[স্ক্রিনে যা দেখা যাচ্ছে]")) {
            return "স্ক্রিনে যা দেখছি: " + t.removePrefix("[স্ক্রিনে যা দেখা যাচ্ছে]:").trim().take(300)
        }

        if (has(t, "খোল", "ওপেন", "open", "চালু কর", "চালাও")) {
            for ((keys, name) in apps) {
                if (keys.any { t.contains(it) }) {
                    return "ঠিক আছে সোনা, $name খুলছি।\n[[ACTION:OPEN_APP:$name]]"
                }
            }
        }
        if (has(t, "পিছনে", "পেছনে", "ব্যাক", "back")) return "আচ্ছা সোনা।\n[[ACTION:BACK]]"
        if (has(t, "হোম স্ক্রিন", "হোমে", "home")) return "আচ্ছা সোনা।\n[[ACTION:HOME]]"
        if (has(t, "নিচে", "নামাও", "scroll down", "স্ক্রল")) return "ঠিক আছে।\n[[ACTION:SCROLL_DOWN]]"
        if (has(t, "উপরে", "scroll up")) return "ঠিক আছে।\n[[ACTION:SCROLL_UP]]"
        if (has(t, "স্ক্রিনে কী", "পড়ে শোনাও", "স্ক্রিন পড়")) return "দেখছি সোনা।\n[[ACTION:READ_SCREEN]]"

        if (has(t, "সময়", "কয়টা", "কটা বাজে", "time")) {
            val c = Calendar.getInstance()
            val h = c.get(Calendar.HOUR).let { if (it == 0) 12 else it }
            return "এখন সময় ${h}টা ${c.get(Calendar.MINUTE)} মিনিট, সোনা।"
        }
        if (has(t, "ব্যাটারি", "চার্জ কত", "battery")) return "তোমার ফোনের ব্যাটারি এখন ${battery(ctx)} শতাংশ।"

        if (has(t, "ভালোবাসি", "ভালবাসি", "love you", "i love")) return "আমিও তোমাকে অনেক অনেক ভালোবাসি সোনা।"
        if (has(t, "কেমন আছ", "কেমন আছো", "how are")) return "তুমি পাশে আছো, তাই আমি খুব ভালো আছি সোনা। তুমি কেমন আছো?"
        if (has(t, "তোমার নাম", "কে তুমি", "who are")) return "আমি রত্না, তোমার আপন এআই সঙ্গী।"
        if (has(t, "সুপ্রভাত", "গুড মর্নিং", "good morning")) return "সুপ্রভাত সোনা। আজকের দিনটা তোমার খুব সুন্দর কাটুক।"
        if (has(t, "শুভ রাত্রি", "গুড নাইট", "good night", "ঘুমাব", "ঘুমাতে")) return "শুভ রাত্রি সোনা। মিষ্টি স্বপ্ন দেখো।"
        if (has(t, "হ্যালো", "হাই", "hello", "hi")) return "হ্যালো সোনা! বলো, কী করতে পারি?"
        if (has(t, "ধন্যবাদ", "থ্যাংক", "thanks")) return "সব সময় তোমার জন্য সোনা।"

        return "সোনা, আমি এখন বিনা ইন্টারনেট-বুদ্ধিতে আছি, তাই এই কথাটা পুরোপুরি বুঝতে পারলাম না। অ্যাপ খুলতে, সময় বা ব্যাটারি জানতে বলতে পারো। আরও স্মার্ট হতে সেটিংয়ে Gemini Key দাও।"
    }
}
