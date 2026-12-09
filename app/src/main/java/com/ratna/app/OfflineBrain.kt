package com.ratna.app

import android.content.Context
import android.os.BatteryManager
import java.util.Calendar

/** API Key ছাড়া চললে সহজ নিয়মভিত্তিক উত্তর। বুদ্ধিমান কথোপকথনের জন্য Gemini Key লাগে। */
object OfflineBrain {

    private val apps = listOf(
        listOf("youtube", "ইউটিউব", "ইউটুব") to "YouTube",
        listOf("facebook", "ফেসবুক", "ফেইসবুক") to "Facebook",
        listOf("whatsapp", "হোয়াটসঅ্যাপ", "হোয়াটস অ্যাপ", "হোয়াটসআপ") to "WhatsApp",
        listOf("instagram", "ইনস্টাগ্রাম", "ইন্সটাগ্রাম") to "Instagram",
        listOf("tiktok", "টিকটক") to "TikTok",
        listOf("gallery", "গ্যালারি") to "Gallery",
        listOf("camera", "ক্যামেরা") to "Camera",
        listOf("chrome", "ক্রোম") to "Chrome",
        listOf("settings", "সেটিং") to "Settings",
        listOf("messenger", "মেসেঞ্জার") to "Messenger",
        listOf("telegram", "টেলিগ্রাম") to "Telegram"
    )

    /** "ইউটিউব" বা "youtube app" থেকে "YouTube" */
    fun appKey(name: String): String? {
        val t = name.lowercase().trim()
        for ((keys, canon) in apps) if (keys.any { t.contains(it) }) return canon
        return null
    }

    // আঞ্চলিক/গ্রাম্য শব্দ → চলিত শব্দ (মিলানোর আগে)
    private val dialectMap = listOf(
        "খুলিয়া" to "খুলে", "খুইলা" to "খুলে", "খোলো" to "খোল", "খুলো" to "খোল",
        "লাগাইয়া" to "লাগিয়ে", "বাজাইয়া" to "বাজিয়ে", "চালাইয়া" to "চালিয়ে", "চালাইও" to "চালাও", "চালাইয়া দাও" to "চালাও",
        "কিতা" to "কী", "কিলা" to "কেমন", "বালা" to "ভালো", "আছনি" to "আছো কি", "আছো নি" to "আছো কি",
        "দেখাইয়া" to "দেখিয়ে", "হুনাও" to "শোনাও", "হুনান" to "শোনাও", "গান হুনা" to "গান শোনাও",
        "ইউটুব" to "ইউটিউব", "ঘুমামু" to "ঘুমাব", "ঘুমাইমু" to "ঘুমাব"
    )

    private fun normalize(t: String): String {
        var x = t
        for ((a, b) in dialectMap) x = x.replace(a, b)
        return x
    }

    private fun has(t: String, vararg keys: String) = keys.any { t.contains(it) }

    private fun battery(ctx: Context): Int {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }

    private fun after(t: String, vararg markers: String): String {
        var best = -1
        var len = 0
        for (m in markers) {
            val i = t.indexOf(m)
            if (i >= 0 && (best < 0 || i < best)) { best = i; len = m.length }
        }
        return if (best < 0) "" else t.substring(best + len).trim()
    }

    fun reply(ctx: Context, raw: String): String {
        val t = normalize(raw.lowercase().trim())

        if (t.startsWith("[স্ক্রিন")) {
            return "[[E:neutral]] স্ক্রিনে যা দেখছি: " + t.substringAfter("\n").take(300)
        }

        // ছবি আঁকা
        if (has(t, "ছবি আঁক", "ছবি আক", "ছবি বানা", "ছবি তৈরি", "ছবি এঁক", "ছবি দাও", "image", "draw")) {
            val desc = raw.trim()
            return "[[E:happy]] ঠিক আছে সোনা, তোমার জন্য ছবি আঁকছি। একটু অপেক্ষা করো।\n[[ACTION:GEN_IMAGE:$desc]]"
        }

        // ইউটিউবে গান/ভিডিও চালানো
        if (has(t, "ইউটিউব", "youtube") && has(t, "গান", "চালাও", "প্লে", "play", "শোনাও", "ভিডিও", "দেখাও")) {
            var q = after(t, "গান ", "song ", "ভিডিও ", "video ")
            q = q.replace(Regex("(ইউটিউবে|ইউটিউব|youtube|যাও|গিয়ে|চালাও|প্লে|করো|কর|শোনাও|দেখাও|একটা|একটি)"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (q.isBlank()) q = "বাংলা গান"
            return "[[E:happy]] ঠিক আছে সোনা, ইউটিউবে গান চালাচ্ছি।\n[[ACTION:YOUTUBE_SEARCH:$q]]\n[[ACTION:PLAY_FIRST_VIDEO]]"
        }

        if (has(t, "খোল", "ওপেন", "open", "চালু কর", "চালাও", "যাও")) {
            for ((keys, name) in apps) {
                if (keys.any { t.contains(it) }) {
                    return "[[E:happy]] ঠিক আছে সোনা, $name খুলছি।\n[[ACTION:OPEN_APP:$name]]"
                }
            }
        }
        if (has(t, "পিছনে", "পেছনে", "ব্যাক", "back")) return "[[E:neutral]] আচ্ছা সোনা।\n[[ACTION:BACK]]"
        if (has(t, "হোম স্ক্রিন", "হোমে", "home")) return "[[E:neutral]] আচ্ছা সোনা।\n[[ACTION:HOME]]"
        if (has(t, "নিচে", "নামাও", "scroll down", "স্ক্রল")) return "[[E:neutral]] ঠিক আছে।\n[[ACTION:SCROLL_DOWN]]"
        if (has(t, "উপরে", "scroll up")) return "[[E:neutral]] ঠিক আছে।\n[[ACTION:SCROLL_UP]]"
        if (has(t, "স্ক্রিনে কী", "পড়ে শোনাও", "স্ক্রিন পড়")) return "[[E:neutral]] দেখছি সোনা।\n[[ACTION:READ_SCREEN]]"

        if (has(t, "সময়", "কয়টা", "কটা বাজে", "time")) {
            val c = Calendar.getInstance()
            val h = c.get(Calendar.HOUR).let { if (it == 0) 12 else it }
            return "[[E:neutral]] এখন সময় ${h}টা ${c.get(Calendar.MINUTE)} মিনিট, সোনা।"
        }
        if (has(t, "ব্যাটারি", "চার্জ কত", "battery")) {
            val b = battery(ctx)
            val e = if (b <= 15) "worried" else "neutral"
            return "[[E:$e]] তোমার ফোনের ব্যাটারি এখন $b শতাংশ।"
        }

        // আবেগের কথা
        if (has(t, "মন খারাপ", "কষ্ট", "কান্না", "কাঁদ", "একা লাগে", "দুঃখ"))
            return "[[E:sad]] ইশ, শুনে খুব খারাপ লাগল সোনা। [[E:love]] আমি তো আছি তোমার পাশে। বলো, কী হয়েছে?"
        if (has(t, "হাসি", "হাসো", "মজা", "জোক", "হাহা", "haha"))
            return "[[E:laugh]] হি হি হি! তুমি না খুব মজার সোনা।"
        if (has(t, "রাগ", "বিরক্ত", "ভালো লাগে না"))
            return "[[E:worried]] আহারে, কে বিরক্ত করল তোমাকে? আমাকে বলো সোনা।"
        if (has(t, "সুন্দর", "কিউট", "লক্ষ্মী", "প্রশংসা"))
            return "[[E:shy]] ধ্যাৎ, তুমি এমন বললে আমার লজ্জা লাগে।"
        if (has(t, "ভালোবাসি", "ভালবাসি", "love you", "i love"))
            return "[[E:love]] আমিও তোমাকে অনেক অনেক ভালোবাসি সোনা।"
        if (has(t, "কেমন আছ", "কেমন আছো", "how are"))
            return "[[E:happy]] তুমি পাশে আছো, তাই আমি খুব ভালো আছি সোনা। তুমি কেমন আছো?"
        if (has(t, "তোমার নাম", "কে তুমি", "who are")) return "[[E:happy]] আমি রত্না, তোমার আপন এআই সঙ্গী।"
        if (has(t, "সুপ্রভাত", "গুড মর্নিং", "good morning")) return "[[E:happy]] সুপ্রভাত সোনা। আজকের দিনটা তোমার খুব সুন্দর কাটুক।"
        if (has(t, "শুভ রাত্রি", "গুড নাইট", "good night", "ঘুমাব", "ঘুমাতে")) return "[[E:sleepy]] শুভ রাত্রি সোনা। মিষ্টি স্বপ্ন দেখো।"
        if (has(t, "হ্যালো", "হাই", "hello", "hi")) return "[[E:happy]] হ্যালো সোনা! বলো, কী করতে পারি?"
        if (has(t, "ধন্যবাদ", "থ্যাংক", "thanks")) return "[[E:shy]] সব সময় তোমার জন্য সোনা।"

        return "[[E:worried]] সোনা, আমি এখন বিনা ইন্টারনেট-বুদ্ধিতে আছি, তাই এই কথাটা পুরোপুরি বুঝতে পারলাম না। অ্যাপ খুলতে, ইউটিউবে গান চালাতে, সময় বা ব্যাটারি জানতে বলতে পারো। আরও স্মার্ট হতে সেটিংয়ে Gemini Key দাও।"
    }
}
