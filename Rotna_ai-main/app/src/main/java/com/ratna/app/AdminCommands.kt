package com.ratna.app

import android.content.Context

/** চ্যাট/অফলাইনে ও লাইভ ট্রান্সক্রিপ্টে অ্যাডমিন-কমান্ড স্থানীয়ভাবে চেনা — ইন্টারনেট বা এআই প্রোভাইডার ছাড়াই। */
object AdminCommands {

    /** কমান্ড চিনলে ফল-বার্তা (কাজ করে ফেলা হয়); না চিনলে null */
    fun handle(c: Context, text: String): String? {
        val t = text.trim()
        if (t.isEmpty() || t.length > 160) return null
        return when {
            AdminPin.isModeOffCommand(t) -> AdminSession.deactivate(c)
            AdminPin.isUserModeCommand(t) -> AdminSession.switchMode(c, AdminSession.Mode.USER)
            AdminPin.isVerifyCommand(t) ->
                if (AdminSession.isAdminMode()) "অ্যাডমিন মোড আগে থেকেই চালু আছে।"
                else if (AdminSession.isVerified()) AdminSession.switchMode(c, AdminSession.Mode.ADMIN)
                else PinVerifier.begin(c)
            else -> null
        }
    }

    /** লাইভ ট্রান্সক্রিপ্ট থেকে: মডেল টুল না ডাকলেও PIN-যাচাই শুরু হয়। ফল পর্দায়/চ্যাটে আসে। */
    fun onLiveUserText(c: Context, text: String) {
        if (System.currentTimeMillis() - PinVerifier.lastTouchAt < 12_000) return
        if (PinVerifier.isActive()) return
        if (AdminPin.isVerifyCommand(text) && !AdminSession.isAdminMode()) {
            if (AdminSession.isVerified()) AdminSession.switchMode(c, AdminSession.Mode.ADMIN) else PinVerifier.begin(c)
        }
    }
}
