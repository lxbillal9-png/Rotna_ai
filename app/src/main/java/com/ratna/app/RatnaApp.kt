package com.ratna.app

import android.app.Application

class RatnaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        try { Prefs.purgeRemovedFeatures(this) } catch (_: Exception) { }
    }
}
