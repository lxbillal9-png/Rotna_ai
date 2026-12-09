package com.ratna.app

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.CopyOnWriteArrayList

class RatnaNotifService : NotificationListenerService() {

    class N(val app: String, val title: String, val text: String)

    companion object {
        private val recent = CopyOnWriteArrayList<N>()
        @Volatile var instance: RatnaNotifService? = null
        fun clearAll(): Boolean = try { instance?.cancelAllNotifications(); recent.clear(); instance != null } catch (_: Exception) { false }
        fun summary(limit: Int): String {
            if (recent.isEmpty()) return "কোনো সাম্প্রতিক নোটিফিকেশন নেই (বা নোটিফিকেশন অ্যাক্সেস বন্ধ)"
            return recent.takeLast(limit.coerceIn(1, 15)).reversed().joinToString("\n") { "${it.app}: ${it.title} — ${it.text}" }
        }
    }

    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { instance = null }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val ex = sbn.notification.extras
        val title = ex.getCharSequence("android.title")?.toString().orEmpty()
        val text = ex.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) { sbn.packageName }
        recent.add(N(app, title.take(80), text.take(160)))
        while (recent.size > 30) recent.removeAt(0)
        if (Prefs.readNotif(this)) RatnaLiveService.instance?.notifyIncoming("$app — $title: ${text.take(100)}")
    }
}
