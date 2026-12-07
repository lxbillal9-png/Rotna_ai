package com.ratna.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.provider.ContactsContract
import android.telephony.SmsManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object JarvisCore {

    private val appAliases = mapOf(
        "ইউটিউব" to "youtube",
        "ফেসবুক" to "facebook",
        "হোয়াটসঅ্যাপ" to "whatsapp",
        "মেসেঞ্জার" to "messenger",
        "ইনস্টাগ্রাম" to "instagram",
        "টিকটক" to "tiktok",
        "ক্রোম" to "chrome",
        "গ্যালারি" to "gallery",
        "ক্যামেরা" to "camera",
        "সেটিং" to "settings",
        "টেলিগ্রাম" to "telegram",
        "ফোন" to "phone",
        "ডায়ালার" to "dialer"
    )

    fun tryInstantCommand(ctx: Context, raw: String): String? {
        val t = raw.trim().lowercase()
        val svc = RatnaService.instance

        if (t.contains("নিচে স্ক্রল") || t.contains("scroll down") || t == "নিচে নামাও") {
            return if (svc?.swipeScroll(true) == true) "নিচে স্ক্রল করেছি বস।" else "স্ক্রল করতে সেটিংস থেকে ফোন কন্ট্রোল অন করুন।"
        }
        if (t.contains("উপরে স্ক্রল") || t.contains("scroll up") || t == "উপরে ওঠাও") {
            return if (svc?.swipeScroll(false) == true) "উপরে স্ক্রল করেছি বস।" else "স্ক্রল করতে সেটিংস থেকে ফোন কন্ট্রোল অন করুন।"
        }
        if (t == "ব্যাক" || t.contains("পিছনে যাও") || t == "back") {
            return if (svc?.back() == true) "পিছনে ফিরেছি।" else "ফোন কন্ট্রোল সার্ভিস চালু নেই।"
        }
        if (t == "হোম" || t.contains("হোমে যাও") || t == "home") {
            return if (svc?.home() == true) "হোম স্ক্রিনে চলে এসেছি।" else "ফোন কন্ট্রোল সার্ভিস চালু নেই।"
        }
        if (t.contains("নোটিফিকেশন নামাও") || t.contains("notifications")) {
            return if (svc?.openNotifications() == true) "নোটিফিকেশন প্যানেল খুলেছি।" else "ফোন কন্ট্রোল সার্ভিস চালু নেই।"
        }

        val openPrefixes = listOf("ওপেন ", "খোলো ", "খোল ", "চালু করো ", "open ", "launch ")
        val matchedPrefix = openPrefixes.firstOrNull { t.startsWith(it) }
        if (matchedPrefix != null) {
            val target = t.removePrefix(matchedPrefix).replace("করো", "").replace("অ্যাপ", "").trim()
            if (target.isNotEmpty()) {
                val ok = openApp(ctx, target)
                return if (ok) "$target ওপেন করছি বস।" else "$target অ্যাপটি ফোনে খুঁজে পাইনি।"
            }
        }

        if (t.startsWith("ক্লিক ") || t.startsWith("ট্যাপ ") || t.startsWith("click ")) {
            val label = raw.substringAfter(" ").trim()
            return if (svc?.clickText(label) == true) "$label-এ ক্লিক করেছি।" else "$label খুঁজে পাইনি।"
        }
        if (t.startsWith("টাইপ ") || t.startsWith("লিখো ") || t.startsWith("type ")) {
            val msg = raw.substringAfter(" ").trim()
            return if (svc?.typeText(msg, autoSend = false) == true) "লিখে দিয়েছি বস।" else "লেখার বক্স খুঁজে পাইনি।"
        }

        if (t.startsWith("মেসেজ ") || t.startsWith("sms ")) {
            val rest = raw.substringAfter(" ").trim()
            val parts = rest.split(" ", limit = 2)
            if (parts.size == 2) {
                val number = findPhoneNumber(ctx, parts[0]) ?: parts[0]
                return sendSmsDirect(ctx, number, parts[1])
            }
        }

        if (t.contains("কয়টা বাজে") || t.contains("সময় কত") || t == "time") {
            val timeStr = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            return "বস, এখন সময় $timeStr।"
        }
        if (t.contains("ব্যাটারি কত") || t.contains("চার্জ কত")) {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            return "সিস্টেম রিপোর্ট: ব্যাটারি এখন $pct শতাংশ আছে।"
        }

        return null
    }

    fun openApp(ctx: Context, rawName: String): Boolean {
        val clean = rawName.lowercase().trim()
        val mapped = appAliases[clean] ?: clean
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
        val match = apps.firstOrNull {
            val label = it.loadLabel(pm).toString().lowercase()
            val pkg = it.activityInfo.packageName.lowercase()
            label.contains(mapped) || pkg.contains(mapped)
        } ?: return false

        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        ctx.startActivity(launch)
        return true
    }

    private fun findPhoneNumber(ctx: Context, name: String): String? {
        return try {
            val cursor = ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$name%"),
                null
            )
            cursor?.use {
                if (it.moveToFirst()) it.getString(0)?.replace(" ", "") else null
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun sendSmsDirect(ctx: Context, number: String, text: String): String {
        return try {
            SmsManager.getDefault().sendTextMessage(number, null, text, null, null)
            "$number নম্বরে মেসেজ পাঠিয়ে দিয়েছি বস।"
        } catch (_: Exception) {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
                putExtra("sms_body", text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            "মেসেজ অ্যাপ ওপেন করে লিখে দিয়েছি বস।"
        }
    }
}
