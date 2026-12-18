package com.ratna.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * ব্যাকগ্রাউন্ড এজেন্ট (WorkManager): Android-এর ব্যাটারি/ব্যাকগ্রাউন্ড নিয়ম মেনে চলে — সময় ও নির্ভুলতার গ্যারান্টি নেই।
 * - "ask": রিমাইন্ডারের সাথে জোড়া প্রশ্ন (যেমন আজকের আবহাওয়া) নেট থাকলে খুঁজে নোটিফিকেশনে দেয়।
 * - "maint": দৈনিক রক্ষণাবেক্ষণ — স্মৃতির ব্যাকআপ, রিমাইন্ডার আবার বসানো।
 */
class AgentWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    override fun doWork(): Result {
        val c = applicationContext
        return try {
            when (inputData.getString("kind")) {
                "ask" -> runAsk(c, inputData.getLong("rid", -1L))
                "maint" -> maintenance(c)
            }
            Result.success()
        } catch (_: Throwable) { Result.failure() }
    }

    private fun runAsk(c: Context, rid: Long) {
        if (!AgentPrefs.on(c, AgentPrefs.background(c))) return
        val r = Reminders.get(c, rid) ?: return
        val prompt = r.actionPrompt.trim()
        if (prompt.isEmpty()) return
        val out: String? = try {
            val t = if (Prefs.webSearch(c)) ChatEngine.webSearch(c, prompt) else ChatEngine.generate(c, prompt)
            if (t.isBlank() || t.startsWith("সার্চ ব্যর্থ")) null else t
        } catch (_: Throwable) { null }
        if (out == null) {
            Notifier.show(c, Notifier.CH_AGENT, 7900 + (rid % 90).toInt(), "কাজটি করা যায়নি: ${r.title}", "তথ্য আনা গেল না (ইন্টারনেট/Key/কোটা দেখুন)।")
            AgentLog.add(c, "background", "ব্যাকগ্রাউন্ড কাজ ব্যর্থ: ${r.title.take(40)}", "তথ্য আনা যায়নি", "FAILED")
        } else {
            Notifier.show(c, Notifier.CH_AGENT, 7900 + (rid % 90).toInt(), r.title, out.take(900))
            try { ChatStore.add(c, "model", "[${r.title}] $out") } catch (_: Throwable) { }
            AgentLog.add(c, "background", "ব্যাকগ্রাউন্ড কাজ সম্পন্ন: ${r.title.take(40)}", "", "OK")
        }
    }

    private fun maintenance(c: Context) {
        MemoryStore.backup(c, "daily")
        Reminders.rescheduleAll(c)
        AgentLog.add(c, "background", "দৈনিক রক্ষণাবেক্ষণ হয়েছে", "স্মৃতি-ব্যাকআপ, রিমাইন্ডার পুনঃসূচি", "OK")
    }

    companion object {
        fun enqueueAsk(c: Context, rid: Long) {
            try {
                val req = OneTimeWorkRequest.Builder(AgentWorker::class.java)
                    .setInputData(Data.Builder().putString("kind", "ask").putLong("rid", rid).build())
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                WorkManager.getInstance(c.applicationContext).enqueue(req)
            } catch (_: Throwable) { AgentLog.add(c, "background", "ব্যাকগ্রাউন্ড কাজ সারিবদ্ধ করা যায়নি", "", "FAILED") }
        }

        /** ব্যাকগ্রাউন্ড সুইচ অনুযায়ী দৈনিক কাজ চালু/বন্ধ */
        fun syncPeriodic(c: Context) {
            try {
                val wm = WorkManager.getInstance(c.applicationContext)
                if (AgentPrefs.on(c, AgentPrefs.background(c))) {
                    val req = PeriodicWorkRequest.Builder(AgentWorker::class.java, 12, TimeUnit.HOURS)
                        .setInputData(Data.Builder().putString("kind", "maint").build()).build()
                    wm.enqueueUniquePeriodicWork("ratna_maint", ExistingPeriodicWorkPolicy.KEEP, req)
                } else wm.cancelUniqueWork("ratna_maint")
            } catch (_: Throwable) { }
        }
    }
}
