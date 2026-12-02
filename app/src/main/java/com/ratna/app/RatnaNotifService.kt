package com.ratna.app

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class RatnaNotifService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!Prefs.readNotif(this)) return
        if (sbn.packageName == packageName) return
        val ex = sbn.notification.extras
        val title = ex.getCharSequence("android.title")?.toString() ?: ""
        val text = ex.getCharSequence("android.text")?.toString() ?: ""
        if (title.isBlank() && text.isBlank()) return
        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) { sbn.packageName }
        Speaker.speak(applicationContext, "$app থেকে নোটিফিকেশন। $title। $text")
    }
}
