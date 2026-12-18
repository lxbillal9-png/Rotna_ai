package com.ratna.app

import android.content.Context

/** AI Agent Control Center-এর সব সুইচ। আসল সুইচ — প্রতিটির আচরণ কোডে সত্যিই কাজ করে। */
object AgentPrefs {
    private fun sp(c: Context) = Prefs.sp2(c)
    private fun b(c: Context, k: String, d: Boolean) = sp(c).getBoolean("ag_$k", d)
    private fun sb(c: Context, k: String, v: Boolean) = sp(c).edit().putBoolean("ag_$k", v).apply()

    /** মাস্টার সুইচ: বন্ধ থাকলে স্বয়ংক্রিয় স্মৃতি, এজেন্ট-টাস্ক, রিমাইন্ডার-টুল ও ব্যাকগ্রাউন্ড কাজ চলে না। চ্যাট/ভয়েস/ফোন-কন্ট্রোল আগের মতোই। */
    fun enabled(c: Context) = b(c, "enabled", true)
    fun setEnabled(c: Context, v: Boolean) = sb(c, "enabled", v)

    fun taskPlanning(c: Context) = b(c, "plan", true)
    fun setTaskPlanning(c: Context, v: Boolean) = sb(c, "plan", v)

    fun autoMemory(c: Context) = b(c, "automem", true)
    fun setAutoMemory(c: Context, v: Boolean) = sb(c, "automem", v)

    /** কথোপকথন থেকে দরকারি তথ্য বাছতে Gemini-কে জিজ্ঞেস করা (API ব্যবহার করে) */
    fun aiExtract(c: Context) = b(c, "aiext", true)
    fun setAiExtract(c: Context, v: Boolean) = sb(c, "aiext", v)

    fun lockEnabled(c: Context) = b(c, "lock", true)
    fun setLockEnabled(c: Context, v: Boolean) = sb(c, "lock", v)

    fun autoProtectNew(c: Context) = b(c, "autoprotect", false)
    fun setAutoProtectNew(c: Context, v: Boolean) = sb(c, "autoprotect", v)

    /** লাইভ ভয়েসের কথা স্থায়ী চ্যাট-ইতিহাসে সেভ করা (ডিফল্ট বন্ধ) */
    fun saveLive(c: Context) = b(c, "savelive", false)
    fun setSaveLive(c: Context, v: Boolean) = sb(c, "savelive", v)

    /** লাইভ সেশন শেষে লাইভ কথা স্ক্রিন থেকে মোছা (ডিফল্ট চালু) */
    fun clearLive(c: Context) = b(c, "clearlive", true)
    fun setClearLive(c: Context, v: Boolean) = sb(c, "clearlive", v)

    fun reminders(c: Context) = b(c, "remind", true)
    fun setReminders(c: Context, v: Boolean) = sb(c, "remind", v)

    fun automation(c: Context) = b(c, "auto", true)
    fun setAutomation(c: Context, v: Boolean) = sb(c, "auto", v)

    fun background(c: Context) = b(c, "bg", true)
    fun setBackground(c: Context, v: Boolean) = sb(c, "bg", v)

    /** এজেন্ট-ফিচার সত্যিই চালু কিনা (মাস্টার সুইচ + নিজস্ব সুইচ) */
    fun on(c: Context, own: Boolean) = enabled(c) && own
}
