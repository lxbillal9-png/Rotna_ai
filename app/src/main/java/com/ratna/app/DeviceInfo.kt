package com.ratna.app

import android.Manifest
import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.ContextCompat
import org.json.JSONObject

/** অ্যাডমিন-মোডের ডিভাইস-তথ্য: RAM, স্টোরেজ, ব্যাটারি, অনুমতি, ইনস্টল করা অ্যাপ, ব্লুটুথ। শুধু পড়ে/খোলে — কিছু বদলায় না। */
object DeviceInfo {

    private fun mb(b: Long) = b / 1048576
    private fun gb(b: Long) = String.format(java.util.Locale.US, "%.1f", b / 1073741824.0)

    fun ram(c: Context): String = try {
        val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        "RAM: মোট ${mb(mi.totalMem)} MB, খালি ${mb(mi.availMem)} MB${if (mi.lowMemory) " (কম-মেমরি অবস্থা)" else ""}"
    } catch (_: Exception) { "RAM: তথ্য পাওয়া যায়নি" }

    fun storage(c: Context): String = try {
        val st = StatFs(Environment.getDataDirectory().path)
        "স্টোরেজ (অভ্যন্তরীণ): মোট ${gb(st.totalBytes)} GB, খালি ${gb(st.availableBytes)} GB"
    } catch (_: Exception) { "স্টোরেজ: তথ্য পাওয়া যায়নি" }

    fun battery(c: Context): String = try {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = (i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val temp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1)
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        val thermal = if (Build.VERSION.SDK_INT >= 29) {
            val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
            when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "স্বাভাবিক"
                PowerManager.THERMAL_STATUS_LIGHT -> "হালকা গরম"
                PowerManager.THERMAL_STATUS_MODERATE -> "মাঝারি গরম"
                PowerManager.THERMAL_STATUS_SEVERE, PowerManager.THERMAL_STATUS_CRITICAL, PowerManager.THERMAL_STATUS_EMERGENCY, PowerManager.THERMAL_STATUS_SHUTDOWN -> "অতিরিক্ত গরম!"
                else -> "অজানা"
            }
        } else "জানা যায় না"
        "ব্যাটারি: ${if (lvl >= 0) lvl * 100 / scale else -1}%, ${if (charging) "চার্জ হচ্ছে" else "চার্জে নেই"}" +
            (if (temp > 0) ", তাপমাত্রা ${temp / 10.0}°C" else "") + ", তাপীয় অবস্থা: $thermal"
    } catch (_: Exception) { "ব্যাটারি: তথ্য পাওয়া যায়নি" }

    private fun granted(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

    /** অনুমতির অবস্থা — রানটাইম + বিশেষ অনুমতি */
    fun permissions(c: Context): String {
        val rt = mutableListOf(
            "মাইক" to Manifest.permission.RECORD_AUDIO, "এসএমএস পাঠানো" to Manifest.permission.SEND_SMS,
            "কন্টাক্ট পড়া" to Manifest.permission.READ_CONTACTS, "ফোন কল" to Manifest.permission.CALL_PHONE,
            "কল ধরা" to Manifest.permission.ANSWER_PHONE_CALLS
        )
        if (Build.VERSION.SDK_INT >= 33) rt.add("নোটিফিকেশন" to Manifest.permission.POST_NOTIFICATIONS)
        val sb = StringBuilder("অনুমতি: ")
        sb.append(rt.joinToString("; ") { "${it.first}=${if (granted(c, it.second)) "আছে" else "নেই"}" })
        val overlay = try { Settings.canDrawOverlays(c) } catch (_: Exception) { false }
        val writeSettings = try { Settings.System.canWrite(c) } catch (_: Exception) { false }
        val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
        val ign = try { pm.isIgnoringBatteryOptimizations(c.packageName) } catch (_: Exception) { false }
        sb.append("\nবিশেষ: অ্যাক্সেসিবিলিটি=${if (RatnaAccess.instance != null) "চালু" else "বন্ধ"}; নোটিফিকেশন-অ্যাক্সেস=${if (RatnaNotifService.instance != null) "চালু" else "বন্ধ"}; ")
        sb.append("ওভারলে=${if (overlay) "আছে" else "নেই"}; সিস্টেম-সেটিংস-লেখা=${if (writeSettings) "আছে" else "নেই"}; ব্যাটারি-অপ্টিমাইজেশন-ছাড়=${if (ign) "আছে" else "নেই"}")
        return sb.toString()
    }

    fun apps(c: Context, query: String?): String {
        val n = try { c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).size } catch (_: Exception) { -1 }
        return "ইনস্টল করা (লঞ্চারে দেখা যায় এমন) অ্যাপ: $n টি। " + AppFinder.listInstalled(c, query, if (query.isNullOrBlank()) 40 else 20)
    }

    /** action: status | settings | on | off */
    fun bluetooth(c: Context, action: String): String {
        val state = try {
            val bm = c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val ad = bm?.adapter
            if (ad == null) "এই ফোনে ব্লুটুথ নেই" else if (ad.isEnabled) "ব্লুটুথ এখন চালু" else "ব্লুটুথ এখন বন্ধ"
        } catch (_: SecurityException) { "ব্লুটুথের অবস্থা পড়ার অনুমতি নেই" } catch (_: Exception) { "ব্লুটুথের অবস্থা জানা যায়নি" }
        return when (action.lowercase().trim()) {
            "on", "off" -> {
                // Android 13+ এ সাধারণ অ্যাপ সরাসরি ব্লুটুথ চালু/বন্ধ করতে পারে না — কুইক-সেটিংস টাইল (অ্যাক্সেসিবিলিটি) চেপে চেষ্টা
                val r = MoreTools.run(c, "quick_toggle", JSONObject().put("name", "bluetooth")) ?: "টগল সম্ভব হয়নি"
                "$state। অনুরোধ: ${action}। (অ্যান্ড্রয়েড সরাসরি টগল করতে দেয় না; কুইক-সেটিংসের টাইল চাপার চেষ্টা) $r"
            }
            "settings" -> if (Tools.launchIntent(c, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))) "$state। ব্লুটুথ সেটিংস খোলা হয়েছে।" else "$state। সেটিংস খোলা যায়নি।"
            else -> state
        }
    }

    fun wifiSettings(c: Context): String =
        if (Tools.launchIntent(c, Intent(Settings.ACTION_WIFI_SETTINGS))) "ওয়াইফাই সেটিংস খোলা হয়েছে" else "ওয়াইফাই সেটিংস খোলা যায়নি"

    fun all(c: Context): String =
        listOf(battery(c), ram(c), storage(c), AdminSession.online(c).let { "ইন্টারনেট: ${if (it) "আছে" else "নেই"}" }, permissions(c)).joinToString("\n")
}
