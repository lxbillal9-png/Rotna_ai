package com.ratna.app

import android.app.Application

class RatnaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        try { Prefs.purgeRemovedFeatures(this) } catch (_: Exception) { }
        // AI Agent: ডাটাবেস স্থানান্তর, পুরোনো লাইভ-কথা পরিষ্কার, রিমাইন্ডার ও ব্যাকগ্রাউন্ড কাজ প্রস্তুত
        AgentDb.io.execute {
            try {
                MemoryStore.migrateLegacy(this)
                ChatArchive.migrateLegacy(this)
                if (AgentPrefs.clearLive(this)) ChatStore.clearLive(this)   // অ্যাপ বন্ধ থাকার সময় রয়ে যাওয়া লাইভ কথা
                AgentLog.markInterrupted(this)
                Notifier.ensureChannels(this)
                Reminders.rescheduleAll(this)
                AiCallService.ensureChannel(this)
                AiCalls.rescheduleAll(this)
                AgentWorker.syncPeriodic(this)
                IslamicDb.ensureBundled(this) // V40: কুরআন bundle DB তৈরি (ব্যাকগ্রাউন্ডে)
            } catch (_: Throwable) { }
        }
    }
}
