package com.ratna.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.io.ByteArrayOutputStream
import kotlin.math.max
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** ফোন কন্ট্রোলের মূল: ট্যাপ, স্ক্রল, টাইপ, স্ক্রিন পড়া, স্ক্রিনশট, কীবোর্ড-লুকানো ও ভাসমান অর্ব। */
class RatnaAccess : AccessibilityService() {

    class El(val node: AccessibilityNodeInfo, val cx: Int, val cy: Int, val rect: Rect = Rect())

    companion object {
        @Volatile var instance: RatnaAccess? = null
        @Volatile var lastPackage: String = ""
        /** ব্যবহারকারী নিজে লিখছে (চ্যাট বক্স/Key বক্স) — তখন কীবোর্ড লুকানো চলবে না */
        @Volatile var userTyping = false
    }

    private val main = Handler(Looper.getMainLooper())
    /** স্ক্রিনশট callback-এর একটাই executor — আগে প্রতি স্ক্রিনশটে নতুন thread তৈরি হয়ে
     *  কখনো বন্ধ হতো না (thread leak); এখন পুরো সার্ভিস-জীবনে একটাই, onDestroy-তে বন্ধ। */
    private val shotExec = Executors.newSingleThreadExecutor()
    @Volatile private var els: List<El> = emptyList()
    private var wm: WindowManager? = null
    private var orb: OrbView? = null
    private var orbLp: WindowManager.LayoutParams? = null

    private val listener = object : RatnaState.Listener {
        override fun onPhase(phase: RatnaState.Phase, text: String) {
            if (phase == RatnaState.Phase.OFF || phase == RatnaState.Phase.ERROR) hideOrb() else showOrb()
            applyKeyboardPolicy()
        }
        override fun onStream(who: Int, text: String) {}
        override fun onCommit(who: Int) {}
    }

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        RatnaState.add(listener)
        if (RatnaState.phase != RatnaState.Phase.OFF && RatnaState.phase != RatnaState.Phase.ERROR) showOrb()
        applyKeyboardPolicy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val p = event.packageName?.toString()
            if (!p.isNullOrEmpty() && p != packageName && !isKeyboardPkg(p)) lastPackage = p
            if (isLive()) applyKeyboardPolicy()
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        try { shotExec.shutdownNow() } catch (_: Exception) { }
        RatnaState.remove(listener)
        hideOrb()
        instance = null
        super.onDestroy()
    }

    // ---------------- কীবোর্ড (Gboard পপআপ বন্ধ) ----------------
    fun setKeyboardHidden(hidden: Boolean) {
        try {
            softKeyboardController.setShowMode(if (hidden) SHOW_MODE_HIDDEN else SHOW_MODE_AUTO)
        } catch (_: Exception) { }
    }

    private fun isLive() = RatnaState.phase != RatnaState.Phase.OFF && RatnaState.phase != RatnaState.Phase.ERROR

    private fun isKeyboardPkg(p: String): Boolean {
        val l = p.lowercase()
        return l.contains("inputmethod") || l.contains("keyboard") || l.contains("honeyboard") || l.contains("swiftkey") || l.contains("gboard")
    }

    /** লাইভ চলাকালে (এবং সেটিং চালু থাকলে) Gboard/যেকোনো কীবোর্ড লুকানো; লাইভ শেষে আগের মতো। */
    fun applyKeyboardPolicy() {
        setKeyboardHidden(isLive() && Prefs.hideKeyboard(this) && !userTyping)
    }

    private fun imeShown(): Boolean = try {
        windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    } catch (_: Exception) { false }

    /** লেখার পরেও কীবোর্ড উঠে থাকলে নিশ্চিতভাবে নামিয়ে দেয় (শেষ ভরসা: একবার Back)। */
    private fun dismissKeyboardIfShown() {
        if (!Prefs.hideKeyboard(this) || !isLive() || userTyping) return
        if (!imeShown()) return
        setKeyboardHidden(true)
        Thread.sleep(250)
        if (imeShown()) performGlobalAction(GLOBAL_ACTION_BACK)
    }

    // ---------------- ভাসমান অর্ব ----------------
    private fun showOrb() {
        main.post {
            if (orb != null || !Prefs.overlay(this)) return@post
            try {
                val size = Ui.dp(this, 64)
                val v = OrbView(this).apply { mini = true }
                val dm = resources.displayMetrics
                val lp = WindowManager.LayoutParams(
                    size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = dm.widthPixels - size - Ui.dp(this@RatnaAccess, 6)
                    y = Ui.dp(this@RatnaAccess, 160)
                }
                var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
                v.setOnTouchListener { _, e ->
                    when (e.action) {
                        MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = (e.rawX - sx).toInt(); val dy = (e.rawY - sy).toInt()
                            if (Math.abs(dx) > 12 || Math.abs(dy) > 12) moved = true
                            if (moved) { lp.x = ox + dx; lp.y = oy + dy; try { wm?.updateViewLayout(v, lp) } catch (_: Exception) { } }
                        }
                        MotionEvent.ACTION_UP -> if (!moved) onOrbTap()
                    }
                    true
                }
                wm?.addView(v, lp)
                orb = v; orbLp = lp
            } catch (_: Exception) { orb = null }
        }
    }

    private fun onOrbTap() {
        val s = RatnaLiveService.instance
        if (s == null) {
            launch(Intent(this, MainActivity::class.java))
        } else if (RatnaState.phase == RatnaState.Phase.SPEAKING) s.interrupt() else s.toggleMute()
    }

    private fun hideOrb() {
        main.post {
            orb?.let { try { wm?.removeView(it) } catch (_: Exception) { } }
            orb = null
        }
    }

    // ---------------- অ্যাপ চালু ----------------
    fun launch(i: Intent): Boolean = try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i); true
    } catch (_: Exception) { false }

    fun currentPackage(): String = rootInActiveWindow?.packageName?.toString() ?: ""

    fun waitForPackage(prefix: String, timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (currentPackage().startsWith(prefix)) return true
            Thread.sleep(120)
        }
        return false
    }

    // ---------------- গ্লোবাল বোতাম ----------------
    fun press(button: String): Boolean = when (button.lowercase()) {
        "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
        "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
        "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        "quick_settings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        "power_menu" -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
        "lock_screen" -> if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) else false
        "screenshot" -> if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) else false
        else -> false
    }

    // ---------------- জেসচার ----------------
    private fun dispatchSync(g: GestureDescription): Boolean {
        val latch = CountDownLatch(1)
        val ok = java.util.concurrent.atomic.AtomicBoolean(false)
        val sent = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok.set(true); latch.countDown() }
            override fun onCancelled(d: GestureDescription?) { latch.countDown() }
        }, null)
        if (!sent) return false
        latch.await(4, TimeUnit.SECONDS)
        return ok.get()
    }

    fun tapXY(x: Float, y: Float, long: Boolean = false): Boolean {
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, if (long) 700 else 60)).build()
        return dispatchSync(g)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, dur: Long = 350): Boolean {
        val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, dur)).build()
        return dispatchSync(g)
    }

    /** স্ক্রলযোগ্য node খুঁজে ACTION_SCROLL চালায় — জেসচারের চেয়ে নির্ভরযোগ্য
     *  (ভিডিও/মানচিত্রে মাঝখানের swipe অন্য কাজ করে ফেলতে পারে)। */
    private fun scrollNode(direction: String): Boolean {
        val root = rootNow(600) ?: return false
        val action = when (direction.lowercase()) {
            "down", "right" -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            "up", "left" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> return false
        }
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0L
        fun v(n: AccessibilityNodeInfo?, d: Int) {
            if (n == null || d > 32) return
            if (n.isVisibleToUser && n.isScrollable) {
                val r = Rect(); n.getBoundsInScreen(r)
                val area = r.width().toLong() * r.height()
                if (area > bestArea) { bestArea = area; best = n }
            }
            for (i in 0 until n.childCount) v(n.getChild(i), d + 1)
        }
        v(root, 0)
        val b = best ?: return false
        return try { b.performAction(action) } catch (_: Exception) { false }
    }

    fun scroll(direction: String, times: Int): Boolean {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
        var ok = false
        val n = times.coerceIn(1, 8)
        repeat(n) { idx ->
            // আগে স্ক্রলযোগ্য node, না হলে জেসচার; জেসচার ব্যর্থ হলে একবার আবার
            ok = scrollNode(direction) || when (direction.lowercase()) {
                "down" -> swipe(w / 2, h * 0.72f, w / 2, h * 0.28f) || swipe(w / 2, h * 0.72f, w / 2, h * 0.28f)
                "up" -> swipe(w / 2, h * 0.28f, w / 2, h * 0.72f) || swipe(w / 2, h * 0.28f, w / 2, h * 0.72f)
                "left" -> swipe(w * 0.8f, h / 2, w * 0.2f, h / 2)
                "right" -> swipe(w * 0.2f, h / 2, w * 0.8f, h / 2)
                else -> false
            }
            if (idx < n - 1) Thread.sleep(250)
        }
        return ok
    }

    // ---------------- স্ক্রিন পড়া ও দেখা ----------------
    @Volatile private var lastShotScale = 0f

    private class Cand(val node: AccessibilityNodeInfo, val rect: Rect, val label: String, val actionable: Boolean, val flags: String)

    private fun labelOf(n: AccessibilityNodeInfo, depth: Int = 0): String {
        val t = n.text?.toString()?.trim().orEmpty()
        if (t.isNotEmpty()) return t
        val d = n.contentDescription?.toString()?.trim().orEmpty()
        if (d.isNotEmpty()) return d
        if (depth >= 3) return ""
        val parts = ArrayList<String>()
        for (i in 0 until n.childCount) {
            val ch = n.getChild(i) ?: continue
            val l = labelOf(ch, depth + 1)
            if (l.isNotEmpty()) parts.add(l)
            if (parts.size >= 3) break
        }
        return parts.joinToString(" · ")
    }

    /** স্ক্রিনের সব দৃশ্যমান কাজের উপাদান: বোতাম, লিংক, লেখার ঘর, লেখা — আইকন-বোতামসহ */
    private fun collect(root: AccessibilityNodeInfo): List<Cand> {
        val out = ArrayList<Cand>()
        val dm = resources.displayMetrics
        fun visit(n: AccessibilityNodeInfo?, depth: Int, insideAction: Boolean) {
            if (n == null || out.size >= 160 || depth > 32) return
            var inside = insideAction
            if (n.isVisibleToUser) {
                val r = Rect(); n.getBoundsInScreen(r)
                val actionable = n.isClickable || n.isLongClickable || n.isEditable || n.isCheckable
                val text = n.text?.toString()?.trim().orEmpty()
                val desc = n.contentDescription?.toString()?.trim().orEmpty()
                val vid = n.viewIdResourceName?.substringAfter(":id/").orEmpty()
                val huge = r.width() > dm.widthPixels * 0.97f && r.height() > dm.heightPixels * 0.85f
                val sized = !r.isEmpty && r.width() > 8 && r.height() > 8
                if (sized && !huge && (actionable || ((text.isNotEmpty() || desc.isNotEmpty()) && !insideAction))) {
                    var lab = if (text.isNotEmpty()) text else if (desc.isNotEmpty()) desc else labelOf(n)
                    if (lab.isEmpty() && vid.isNotEmpty()) lab = "id=$vid"
                    val fl = ArrayList<String>()
                    if (n.isEditable) fl.add("লেখার-ঘর")
                    else if (n.isClickable || n.isLongClickable) fl.add("ট্যাপযোগ্য")
                    if (n.isCheckable) fl.add(if (n.isChecked) "চালু" else "বন্ধ")
                    if (n.isScrollable) fl.add("স্ক্রলযোগ্য")
                    out.add(Cand(n, r, lab.take(90), actionable, fl.joinToString(",")))
                    if (actionable) inside = true
                }
            }
            for (i in 0 until n.childCount) visit(n.getChild(i), depth + 1, inside)
        }
        visit(root, 0, false)
        out.sortWith(compareBy<Cand>({ it.rect.top / 60 }, { it.rect.left }))
        return if (out.size > 120) out.subList(0, 120) else out
    }

    private fun fillEls(list: List<Cand>) {
        els = list.map { El(it.node, it.rect.centerX(), it.rect.centerY(), it.rect) }
    }

    private fun legend(root: AccessibilityNodeInfo, list: List<Cand>): String {
        val dm = resources.displayMetrics
        val sb = StringBuilder("অ্যাপ: ${root.packageName} | স্ক্রিন ${dm.widthPixels}x${dm.heightPixels} পিক্সেল\n")
        list.forEachIndexed { i, c ->
            sb.append('[').append(i).append("] ")
            if (c.label.isNotEmpty()) sb.append('"').append(c.label).append('"') else sb.append("(নামহীন বোতাম)")
            if (c.flags.isNotEmpty()) sb.append(" {").append(c.flags).append('}')
            sb.append(" @").append(c.rect.centerX()).append(',').append(c.rect.centerY()).append('\n')
        }
        return sb.toString().take(7000)
    }

    /** সক্রিয় উইন্ডোর রুট। অ্যাপ বদলের মুহূর্তে null আসতে পারে — তাই ছোট পোলিং, তারপর অ্যাপ-উইন্ডোর রুট। */
    fun rootNow(timeoutMs: Long = 1500): AccessibilityNodeInfo? {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            val r = try { rootInActiveWindow } catch (_: Exception) { null }
            if (r != null) return r
            try {
                var best: AccessibilityNodeInfo? = null
                for (w in windows) {
                    if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                    val rt = w.root ?: continue
                    if (w.isActive) { best = rt; break }
                    if (best == null) best = rt
                }
                if (best != null) return best
            } catch (_: Exception) { }
            if (System.currentTimeMillis() >= end) return null
            Thread.sleep(120)
        }
    }

    /** স্ক্রিনের লেখার ছোট ছাপ — আগে/পরে মিলিয়ে দেখা যায় স্ক্রিন সত্যিই বদলেছে কিনা */
    fun screenSig(): String {
        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return "none"
        val sb = StringBuilder(root.packageName?.toString().orEmpty()).append('|')
        var n = 0
        fun v(x: AccessibilityNodeInfo?, d: Int) {
            if (x == null || n >= 60 || d > 22) return
            if (x.isVisibleToUser) {
                val t = x.text?.toString().orEmpty().ifEmpty { x.contentDescription?.toString().orEmpty() }
                if (t.isNotEmpty()) { sb.append(t.take(24)).append(';'); n++ }
            }
            for (i in 0 until x.childCount) v(x.getChild(i), d + 1)
        }
        v(root, 0)
        return sb.toString()
    }

    fun waitScreenChange(before: String, maxMs: Long): Boolean {
        val end = System.currentTimeMillis() + maxMs
        while (System.currentTimeMillis() < end) {
            Thread.sleep(150)
            if (screenSig() != before) return true
        }
        return false
    }

    /** ট্যাপ চালিয়ে স্ক্রিন বদলেছে কিনা যাচাই করে ফল-বার্তা দেয়। null = ট্যাপ নিজেই ব্যর্থ। */
    fun tapChecked(action: () -> Boolean): String? {
        val before = screenSig()
        if (!action()) return null
        val changed = waitScreenChange(before, 1600)
        if (changed) Thread.sleep(150)
        return (if (changed) "ট্যাপ করা হয়েছে, স্ক্রিন বদলেছে। "
        else "ট্যাপ করা হয়েছে কিন্তু স্ক্রিন বদলায়নি — কাজ হয়েছে কিনা নিশ্চিত নই, ফল যাচাই করো। ") + screenBrief()
    }

    fun scrollChecked(direction: String, times: Int): String {
        val before = screenSig()
        if (!scroll(direction, times)) return "স্ক্রল ব্যর্থ — জেসচার চলেনি"
        return if (waitScreenChange(before, 900)) "স্ক্রল হয়েছে, স্ক্রিনের লেখা বদলেছে"
        else "স্ক্রল চলেছে কিন্তু স্ক্রিন বদলায়নি — শেষ প্রান্তে বা স্ক্রলযোগ্য কিছু নেই; হয়েছে বলে নিশ্চিত নই"
    }

    fun pressChecked(button: String): String {
        val before = screenSig()
        if (!press(button)) return "বোতাম কাজ করেনি ($button) — ব্যর্থ"
        return if (waitScreenChange(before, 1200)) "$button চাপা হয়েছে, স্ক্রিন বদলেছে"
        else "$button চাপা হয়েছে কিন্তু স্ক্রিন বদলায়নি — আগে থেকেই ওই স্ক্রিনে থাকতে পারে; কাজ হয়েছে নিশ্চিত নই"
    }

    private fun setTextOn(t: AccessibilityNodeInfo, s: String): Boolean {
        val b = Bundle()
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, s)
        return t.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }

    /** লিখে ঘরে লেখাটা সত্যিই বসেছে কিনা মিলিয়ে দেখে বার্তা দেয় */
    fun typeChecked(text: String, submit: Boolean, append: Boolean): String {
        val root = rootNow(1200) ?: return "লেখা যায়নি — স্ক্রিন পড়া যাচ্ছে না"
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditable(root)
            ?: return "লেখার ঘর পাইনি — আগে ঘরটিতে ট্যাপ করো"
        try { target.performAction(AccessibilityNodeInfo.ACTION_FOCUS) } catch (_: Exception) { }
        val want = (if (append) (target.text?.toString() ?: "") else "") + text
        var ok = setTextOn(target, want)
        if (!ok) {
            // বিকল্প: ক্লিপবোর্ড-পেস্ট
            try {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("ratna", text))
                if (!append) editText("select_all")
                ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            } catch (_: Exception) { ok = false }
        }
        if (!ok) return "লেখা যায়নি — ঘরটি লেখা নিচ্ছে না"
        Thread.sleep(150)
        try { target.refresh() } catch (_: Exception) { }
        val now = target.text?.toString().orEmpty()
        val verified = now == want || now.endsWith(text)
        var note = if (verified) "লেখা হয়েছে (ঘরে যাচাই করা)" else "লেখা পাঠানো হয়েছে কিন্তু ঘরে মিলল না — যাচাই হয়নি"
        if (submit) {
            Thread.sleep(250)
            val sent = Build.VERSION.SDK_INT >= 30 &&
                target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            note += if (sent) "। Enter চাপা হয়েছে (ফল যাচাই হয়নি)" else "। Enter চাপা যায়নি"
        }
        dismissKeyboardIfShown()
        return note
    }

    fun readScreen(): String {
        var last = "স্ক্রিন পড়া যায়নি — অ্যাক্সেসিবিলিটি স্ক্রিনের তথ্য দিচ্ছে না (নিরাপদ স্ক্রিন বা লোড হয়নি)। look_at_screen চেষ্টা করো; স্ক্রিন পড়েছি বলবে না।"
        repeat(4) { attempt ->
            val root = rootNow(if (attempt == 0) 1500 else 600)
            if (root != null) {
                val list = collect(root)
                if (list.isNotEmpty()) {
                    fillEls(list)
                    val withText = list.count { it.label.isNotEmpty() && !it.label.startsWith("id=") }
                    val body = legend(root, list)
                    return if (withText > 0) body
                    else "[সতর্কতা: কোনো লেখা পাওয়া যায়নি, শুধু নামহীন বোতাম — look_at_screen দিয়ে নিশ্চিত হও]\n$body"
                }
                last = "স্ক্রিন পড়া যায়নি: অ্যাপ ${root.packageName} — পাঠযোগ্য কোনো উপাদান পাওয়া যায়নি (খালি বা লোড হচ্ছে)। look_at_screen চেষ্টা করো; স্ক্রিনের তথ্য পেয়েছি বলবে না।"
            }
            Thread.sleep(400)
        }
        return last
    }

    /** ট্যাপের পর স্ক্রিনে এখন কী দেখা যাচ্ছে — কাজ হলো কিনা যাচাইয়ের জন্য */
    fun screenBrief(): String {
        val root = rootInActiveWindow ?: return "(স্ক্রিন পড়া যাচ্ছে না)"
        val texts = ArrayList<String>()
        fun v(n: AccessibilityNodeInfo?, d: Int) {
            if (n == null || texts.size >= 10 || d > 25) return
            if (n.isVisibleToUser) {
                val t = n.text?.toString()?.trim().orEmpty().ifEmpty { n.contentDescription?.toString()?.trim().orEmpty() }
                if (t.isNotEmpty() && t.length < 60 && t !in texts) texts.add(t)
            }
            for (i in 0 until n.childCount) v(n.getChild(i), d + 1)
        }
        v(root, 0)
        return "অ্যাপ ${root.packageName}; এখন দেখা যাচ্ছে: " + texts.joinToString(" | ")
    }

    fun afterTap(): String {
        Thread.sleep(800)
        return screenBrief()
    }

    private fun screenshotBitmap(): Bitmap? {
        if (Build.VERSION.SDK_INT < 30) return null
        val latch = CountDownLatch(1)
        var out: Bitmap? = null
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, shotExec, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    try {
                        val hw = result.hardwareBuffer
                        val bmp = Bitmap.wrapHardwareBuffer(hw, result.colorSpace)
                        if (bmp != null) out = bmp.copy(Bitmap.Config.ARGB_8888, true)
                        hw.close()
                    } catch (_: Exception) { }
                    latch.countDown()
                }
                override fun onFailure(errorCode: Int) { latch.countDown() }
            })
            latch.await(5, TimeUnit.SECONDS)
        } catch (_: Exception) { }
        return out
    }

    /**
     * স্ক্রিনের ছবি তোলে এবং প্রতিটি বোতাম/ঘরের উপর রঙিন বাক্সে নম্বর বসায়।
     * একই নম্বরে tap(element_id) চলে — আন্দাজে স্থানাঙ্ক ধরার দরকার থাকে না।
     * ফেরত: (JPEG, নম্বর-তালিকার লেখা)
     */
    fun lookMarked(): Pair<ByteArray, String>? {
        val root = rootInActiveWindow
        val list = if (root != null) collect(root) else emptyList()
        fillEls(list)
        val bmp = screenshotBitmap() ?: return null
        try {
            val cv = Canvas(bmp)
            val stroke = max(3f, bmp.width / 280f)
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = max(26f, bmp.width / 36f); typeface = Typeface.DEFAULT_BOLD }
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke }
            val fp = Paint(Paint.ANTI_ALIAS_FLAG)
            val palette = intArrayOf(0xFFE53935.toInt(), 0xFF1E88E5.toInt(), 0xFF43A047.toInt(), 0xFFF4511E.toInt(), 0xFF8E24AA.toInt(), 0xFF00897B.toInt())
            list.forEachIndexed { i, c ->
                if (!c.actionable) return@forEachIndexed
                val color = palette[i % palette.size]
                bp.color = color
                cv.drawRect(RectF(c.rect), bp)
                val tag = i.toString()
                val tw = tp.measureText(tag) + 14f
                val th = tp.textSize + 8f
                val l = c.rect.left.toFloat().coerceIn(0f, max(0f, bmp.width - tw))
                val t = c.rect.top.toFloat().coerceIn(0f, max(0f, bmp.height - th))
                fp.color = color
                cv.drawRect(l, t, l + tw, t + th, fp)
                tp.color = Color.WHITE
                cv.drawText(tag, l + 7f, t + th - 9f, tp)
            }
            val scale = 1024f / max(bmp.width, bmp.height).toFloat()
            val small = Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
            lastShotScale = scale
            val bos = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 74, bos)
            val dm = resources.displayMetrics
            val head = "স্ক্রিনের ছবি পাঠানো হয়েছে (ছবি ${small.width}x${small.height}, আসল স্ক্রিন ${dm.widthPixels}x${dm.heightPixels})। ছবিতে ট্যাপযোগ্য প্রতিটি জায়গায় রঙিন বাক্সে নম্বর আছে — সেই নম্বর দিয়ে tap(element_id=N) করো, আন্দাজে ট্যাপ করবে না।\n"
            val body = if (root != null) legend(root, list) else "(উপাদানের তালিকা পাওয়া যায়নি — ছবি দেখে কাজ করো)"
            return Pair(bos.toByteArray(), head + body)
        } catch (_: Exception) {
            return null
        }
    }

    /** আন্দাজি স্থানাঙ্কেও যেন ঠিক বোতামে পড়ে: ছবির স্থানাঙ্ককে আসল পিক্সেলে নিয়ে কাছের ট্যাপযোগ্য উপাদানে বসায় */
    fun tapSmart(x0: Float, y0: Float, long: Boolean, imageSpace: Boolean): Boolean {
        val sc = if (imageSpace && lastShotScale > 0f) lastShotScale else 1f
        val x = x0 / sc
        val y = y0 / sc
        if (!long) {
            val root = rootInActiveWindow
            if (root != null) {
                val dm = resources.displayMetrics
                val maxArea = dm.widthPixels.toLong() * dm.heightPixels * 0.8
                var best: AccessibilityNodeInfo? = null
                var bestArea = Long.MAX_VALUE
                fun v(n: AccessibilityNodeInfo?, d: Int) {
                    if (n == null || d > 32) return
                    if (n.isVisibleToUser && n.isClickable) {
                        val r = Rect(); n.getBoundsInScreen(r)
                        val area = r.width().toLong() * r.height()
                        if (area in 1..bestArea && area < maxArea && r.contains(x.toInt(), y.toInt())) { best = n; bestArea = area }
                    }
                    for (i in 0 until n.childCount) v(n.getChild(i), d + 1)
                }
                v(root, 0)
                val b = best
                if (b != null && b.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
        }
        return tapXY(x, y, long)
    }

    private fun clickNode(n: AccessibilityNodeInfo): Boolean {
        var x: AccessibilityNodeInfo? = n
        var depth = 0
        while (x != null && depth < 8) {
            if (x.isClickable && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            x = x.parent; depth++
        }
        return false
    }

    fun tapElement(id: Int): Boolean {
        val e = els.getOrNull(id) ?: return false
        try { e.node.refresh() } catch (_: Exception) { }
        if (e.node.isEditable) {
            e.node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (e.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        if (clickNode(e.node)) return true
        return tapXY(e.cx.toFloat(), e.cy.toFloat())
    }

    fun tapText(text: String, index: Int): Boolean {
        if (tapTextOnce(text, index)) return true
        // না পেলে: ছোট-বড় হাতের তফাত/বাড়তি শব্দ বাদ দিয়ে প্রথম শব্দ দিয়ে চেষ্টা
        val first = text.trim().split(Regex("\\s+")).firstOrNull { it.length >= 3 }
        return first != null && first != text && tapTextOnce(first, index)
    }

    private fun tapTextOnce(text: String, index: Int): Boolean {
        // অ্যাপ বদলের মুহূর্তে root null আসতে পারে — ছোট অপেক্ষা করে আবার দেখা
        val root = rootNow(900) ?: return false
        val found = ArrayList<AccessibilityNodeInfo>()
        try { found.addAll(root.findAccessibilityNodeInfosByText(text)) } catch (_: Exception) { }
        collectDesc(root, text, found)
        val want = text.trim()
        val uniq = found.distinct().filter { it.isVisibleToUser }.sortedBy { n ->
            val t = (n.text ?: n.contentDescription)?.toString()?.trim().orEmpty()
            if (t.equals(want, ignoreCase = true)) 0 else if (n.isClickable) 1 else 2
        }
        val n = uniq.getOrNull(index) ?: return false
        if (clickNode(n)) return true
        val r = Rect(); n.getBoundsInScreen(r)
        return tapXY(r.centerX().toFloat(), r.centerY().toFloat())
    }

    private fun collectDesc(n: AccessibilityNodeInfo?, text: String, out: MutableList<AccessibilityNodeInfo>, depth: Int = 0) {
        if (n == null || depth > 32 || out.size >= 40) return
        val d = n.contentDescription?.toString()
        if (d != null && d.contains(text, ignoreCase = true)) out.add(n)
        for (i in 0 until n.childCount) collectDesc(n.getChild(i), text, out, depth + 1)
    }

    fun typeText(text: String, submit: Boolean, append: Boolean = false): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditable(root) ?: return false
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
            (if (append) (target.text?.toString() ?: "") else "") + text)
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok && submit) {
            Thread.sleep(300)
            if (Build.VERSION.SDK_INT >= 30) {
                target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }
        }
        if (ok) { Thread.sleep(200); dismissKeyboardIfShown() }
        return ok
    }

    // ---------------- বাড়তি জেসচার ও সম্পাদনা ----------------
    /** স্ক্রিনে এই লেখা (বা বিবরণ) এখন আছে কিনা */
    fun hasText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        try { if (root.findAccessibilityNodeInfosByText(text).isNotEmpty()) return true } catch (_: Exception) { }
        val l = ArrayList<AccessibilityNodeInfo>()
        collectDesc(root, text, l)
        return l.isNotEmpty()
    }

    fun doubleTap(x: Float, y: Float): Boolean {
        val a = tapXY(x, y)
        Thread.sleep(90)
        val b = tapXY(x, y)
        return a && b
    }

    /** দুই আঙুলে জুম: zoomIn=true হলে আঙুল দুটো দূরে সরে (ম্যাপ/ছবি বড় হয়) */
    fun pinch(zoomIn: Boolean): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val cy = dm.heightPixels / 2f
        val near = dm.widthPixels * 0.06f
        val far = dm.widthPixels * 0.30f
        fun stroke(sx: Float, ex: Float): GestureDescription.StrokeDescription {
            val p = Path().apply { moveTo(cx + sx, cy); lineTo(cx + ex, cy) }
            return GestureDescription.StrokeDescription(p, 0, 450)
        }
        val g = GestureDescription.Builder()
        if (zoomIn) { g.addStroke(stroke(-near, -far)); g.addStroke(stroke(near, far)) }
        else { g.addStroke(stroke(-far, -near)); g.addStroke(stroke(far, near)) }
        return dispatchSync(g.build())
    }

    /** ফোকাসের লেখার ঘরে: paste, copy, cut, select_all, clear */
    fun editText(action: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val t = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditable(root) ?: return false
        fun selectAll(): Boolean {
            val b = Bundle()
            b.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            b.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, t.text?.length ?: 0)
            return t.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, b)
        }
        return when (action.lowercase()) {
            "paste" -> t.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            "select_all" -> selectAll()
            "copy" -> { selectAll(); t.performAction(AccessibilityNodeInfo.ACTION_COPY) }
            "cut" -> { selectAll(); t.performAction(AccessibilityNodeInfo.ACTION_CUT) }
            "clear" -> {
                val b = Bundle()
                b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                t.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
            }
            else -> false
        }
    }

    private fun findEditable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isEditable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) findEditable(n.getChild(i))?.let { return it }
        return null
    }

    /** হোয়াটসঅ্যাপ খুলে মেসেজ লেখা থাকলে 'Send' বোতাম চাপে। */
    fun clickSendInWhatsApp(timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val root = rootInActiveWindow
            if (root != null && (root.packageName?.toString()?.startsWith("com.whatsapp") == true)) {
                for (id in listOf("com.whatsapp:id/send", "com.whatsapp.w4b:id/send")) {
                    val l = try { root.findAccessibilityNodeInfosByViewId(id) } catch (_: Exception) { emptyList<AccessibilityNodeInfo>() }
                    for (n in l) if (clickNode(n)) return true
                }
                val names = listOf("send", "পাঠান", "পাঠাও")
                val all = ArrayList<AccessibilityNodeInfo>()
                for (nm in names) collectDesc(root, nm, all)
                for (n in all) if (n.isVisibleToUser && clickNode(n)) return true
            }
            Thread.sleep(400)
        }
        return false
    }

    // ---------------- স্ক্রিনশট (দেখার জন্য) ----------------
    fun screenshotJpeg(): ByteArray? {
        if (Build.VERSION.SDK_INT < 30) return null
        val latch = CountDownLatch(1)
        var out: ByteArray? = null
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, shotExec, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    try {
                        val hw = result.hardwareBuffer
                        val bmp = Bitmap.wrapHardwareBuffer(hw, result.colorSpace)
                        if (bmp != null) {
                            val soft = bmp.copy(Bitmap.Config.ARGB_8888, false)
                            val scale = 768f / maxOf(soft.width, soft.height)
                            val small = Bitmap.createScaledBitmap(soft, (soft.width * scale).toInt(), (soft.height * scale).toInt(), true)
                            val bos = ByteArrayOutputStream()
                            small.compress(Bitmap.CompressFormat.JPEG, 70, bos)
                            out = bos.toByteArray()
                        }
                        hw.close()
                    } catch (_: Exception) { }
                    latch.countDown()
                }
                override fun onFailure(errorCode: Int) { latch.countDown() }
            })
            latch.await(5, TimeUnit.SECONDS)
        } catch (_: Exception) { }
        return out
    }
}
