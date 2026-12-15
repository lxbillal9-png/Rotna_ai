package com.ratna.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** ইন্টারনেট আছে কিনা — সহজ যাচাই */
object Net {
    fun online(ctx: Context): Boolean = try {
        val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Throwable) { false }
}
