package com.ratna.app

import android.content.Context
import java.security.MessageDigest

/**
 * স্থায়ী Admin PIN (৫ সংখ্যা) — সম্পূর্ণ অফলাইন যাচাই।
 *
 * - PIN তৈরি/রেজিস্ট্রেশন/পরিবর্তনের কোনো ব্যবস্থা নেই; কোডে স্থায়ীভাবে বসানো।
 * - সোর্সে PIN সরাসরি লেখা নেই, লবণসহ SHA-256 হ্যাশ আছে (নিছক `strings` দিয়ে APK থেকে পড়া কঠিন করতে)।
 *   মনে রাখুন: ৫ সংখ্যার PIN-এর সম্ভাব্য মান মাত্র ১,০০,০০০টি, তাই কেউ APK খুলে আক্রমণ চালালে হ্যাশ তাকে আটকাবে না —
 *   এটা নিছক "স্থায়ী কোড-নির্ধারিত PIN"-এর সীমাবদ্ধতা।
 * - কোনো সার্ভার/API/ইন্টারনেট ব্যবহার হয় না। PIN-এর শোনা লেখা কোথাও সংরক্ষণ/লগ হয় না; শুধু হ্যাশ মেলানো হয়।
 * - ভুল PIN বারবার দিলে সাময়িক লকআউট (ফোন রিস্টার্টেও থাকে)।
 */
object AdminPin {
    private const val SALT = "ratna-admin-pin-v1:"
    // PIN = "25800" (ডেভেলপারের জন্য: SHA-256 of SALT + PIN)
    private const val HASH = "7a07f58ed7b245fe2d27353701773b569ce280bd3b58465199af47ce0bb0a0f7"
    const val LENGTH = 5

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-256").digest((SALT + s).toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun constEq(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var r = 0
        for (i in a.indices) r = r or (a[i].code xor b[i].code)
        return r == 0
    }

    /** ঠিক ৫ সংখ্যার স্ট্রিং PIN-এর সঙ্গে মেলে কি? */
    fun matchesDigits(d: String): Boolean = d.length == LENGTH && d.all { it in '0'..'9' } && constEq(sha(d), HASH)

    // ---------------- বলা কথা থেকে সংখ্যা ----------------
    private val DIGIT_WORDS: Map<String, Int> = mapOf(
        "zero" to 0, "oh" to 0, "nought" to 0, "naught" to 0,
        "one" to 1, "two" to 2, "to" to 2, "too" to 2, "three" to 3,
        "four" to 4, "for" to 4, "five" to 5, "six" to 6, "seven" to 7,
        "eight" to 8, "ate" to 8, "nine" to 9
    )
    private val TEENS: Map<String, Int> = mapOf(
        "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15,
        "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19
    )
    private val TENS: Map<String, Int> = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90
    )

    private fun tokens(s: String): List<String> =
        s.lowercase().replace('-', ' ').split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.isNotEmpty() }

    /** সংখ্যা-শব্দ ও অঙ্ক মিলিয়ে সম্ভাব্য ডিজিট-স্ট্রিং (এক-এক করে বলা: "two five eight zero zero" / "2 5 8 0 0" / "25800") */
    private fun spokenDigits(s: String): String {
        val sb = StringBuilder()
        for (t in tokens(s)) {
            if (t.all { Character.isDigit(it) }) {
                for (ch in t) sb.append(Character.digit(ch, 10))   // বাংলা অঙ্কও চলে
            } else DIGIT_WORDS[t]?.let { sb.append(it) }
        }
        return sb.toString()
    }

    /** "twenty five thousand eight hundred" ধরনের সংখ্যা-পড়া (৫ সংখ্যার মান) → ডিজিট-স্ট্রিং; না পারলে "" */
    private fun spokenNumber(s: String): String {
        var total = 0
        var cur = 0
        var any = false
        for (t in tokens(s)) {
            when {
                t == "and" -> {}
                TEENS.containsKey(t) -> { cur += TEENS[t]!!; any = true }
                TENS.containsKey(t) -> { cur += TENS[t]!!; any = true }
                DIGIT_WORDS.containsKey(t) && t != "oh" && t != "to" && t != "too" && t != "for" && t != "ate" -> { cur += DIGIT_WORDS[t]!!; any = true }
                t == "hundred" -> { cur = (if (cur == 0) 1 else cur) * 100; any = true }
                t == "thousand" -> { total += (if (cur == 0) 1 else cur) * 1000; cur = 0; any = true }
                else -> return ""
            }
        }
        if (!any) return ""
        val v = total + cur
        return if (v in 0..99999) v.toString().padStart(LENGTH, '0') else ""
    }

    /** অনুমানগুলোর (alternatives) মধ্যে কোনোটি PIN হলে true — শোনা লেখা কোথাও রাখা হয় না */
    fun matchesSpoken(alternatives: List<String>): Boolean {
        for (a in alternatives) {
            if (matchesDigits(spokenDigits(a))) return true
            if (matchesDigits(spokenNumber(a))) return true
        }
        return false
    }

    /** টেক্সটে হুবহু PIN (অঙ্কে/শব্দে) আছে কি? — চ্যাট/ট্রান্সক্রিপ্টে সংরক্ষণ আটকাতে */
    fun containsPin(text: String): Boolean {
        if (text.isBlank()) return false
        val toks = tokens(text)
        // একক টোকেন বা পরপর ৫টি সংখ্যা-টোকেন
        if (toks.any { it.length == LENGTH && matchesDigits(it.map { ch -> Character.digit(ch, 10) }.joinToString("")) }) return true
        if (matchesDigits(spokenDigits(text)) && text.length < 80) return true
        return false
    }

    // ---------------- লকআউট ----------------
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("ratna_pin_state", Context.MODE_PRIVATE)
    private const val FREE_TRIES = 3

    /** লকআউট চললে বাকি সেকেন্ড, নইলে 0 */
    fun lockedSeconds(c: Context): Long {
        val until = sp(c).getLong("until", 0L)
        val left = until - System.currentTimeMillis()
        return if (left > 0) (left + 999) / 1000 else 0L
    }

    fun recordFailure(c: Context): Long {
        val s = sp(c)
        val fails = s.getInt("fails", 0) + 1
        var lockSec = 0L
        var level = s.getInt("level", 0)
        var f = fails
        if (fails >= FREE_TRIES) {
            lockSec = when (level) { 0 -> 60L; 1 -> 300L; 2 -> 900L; else -> 1800L }
            level++
            f = 0
        }
        s.edit().putInt("fails", f).putInt("level", level)
            .putLong("until", if (lockSec > 0) System.currentTimeMillis() + lockSec * 1000 else s.getLong("until", 0L)).apply()
        return lockSec
    }

    fun recordSuccess(c: Context) { sp(c).edit().putInt("fails", 0).putInt("level", 0).putLong("until", 0L).apply() }

    fun triesLeft(c: Context): Int = (FREE_TRIES - sp(c).getInt("fails", 0)).coerceAtLeast(0)

    fun lockText(sec: Long): String = if (sec >= 60) "${(sec + 59) / 60} মিনিট" else "$sec সেকেন্ড"

    // ---------------- কমান্ড চেনা (স্থানীয়ভাবে, ইন্টারনেট ছাড়া) ----------------
    private fun norm(t: String) = t.lowercase().replace('\u200c', ' ').replace('\u200d', ' ')

    private val ADMIN_WORDS = listOf("admin", "অ্যাডমিন", "এডমিন", "এ্যাডমিন", "অ্যাডমিন")
    private val MODE_WORDS = listOf("mode", "মোড")

    private fun hasAdminMode(t: String) = ADMIN_WORDS.any { t.contains(it) } && MODE_WORDS.any { t.contains(it) }

    /** "PIN verify করো" / "Admin Mode চালু করো" / "অ্যাডমিন মোডে ফেরো" */
    fun isVerifyCommand(text: String): Boolean {
        val t = norm(text)
        if (isModeOffCommand(t) || isUserModeCommand(t)) return false
        val pin = t.contains("pin") || t.contains("পিন")
        val verify = listOf("verify", "ভেরিফাই", "যাচাই", "ভেরিফাই", "check", "চেক").any { t.contains(it) }
        if (pin && verify) return true
        val on = listOf("চালু", "activate", "enable", "start", "on ", "ফেরো", "ফিরে", "return", "back", "খোলো").any { t.contains(it) }
        return hasAdminMode(t) && on
    }

    /** "Admin Mode বন্ধ করো" — অ্যাডমিন সেশন সম্পূর্ণ শেষ */
    fun isModeOffCommand(text: String): Boolean {
        val t = norm(text)
        val off = listOf("বন্ধ", "deactivate", "disable", "turn off", "off", "শেষ", "logout", "log out", "exit").any { t.contains(it) }
        return hasAdminMode(t) && off
    }

    /** "ইউজার মোডে যাও" — পরিচয় না মুছে সাধারণ ব্যবহারকারী মোডে */
    fun isUserModeCommand(text: String): Boolean {
        val t = norm(text)
        val user = t.contains("user mode") || t.contains("ইউজার মোড") || t.contains("ইউজার মুড")
        val go = listOf("যাও", "যান", "switch", "go", "বদলাও", "চালু").any { t.contains(it) }
        return user && go
    }
}
