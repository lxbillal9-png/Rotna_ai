package com.ratna.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** ফোন কন্ট্রোলের মূল: ট্যাপ, স্ক্রল, টাইপ, স্ক্রিন পড়া, স্ক্রিনশট, কীবোর্ড-লুকানো ও ভাসমান অর্ব। */
class RatnaAccess : AccessibilityService() {

    class El(val node: AccessibilityNodeInfo, val cx: Int, val cy: Int)

    companion object {
        @Volatile var instance: RatnaAccess? = null
        @Volatile var lastPackage: String = ""
        /** ব্যবহারকারী নিজে লিখছে (চ্যাট বক্স/Key বক্স) — তখন কীবোর্ড লুকানো চলবে না */
        @Volatile var userTyping = false
    }

    private val main = Handler(Looper.getMainLooper())
    private val els = ArrayList<El>()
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
            Thread.sleep(250)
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
        var ok = false
        val sent = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(d: GestureDescription?) { latch.countDown() }
        }, null)
        if (!sent) return false
        latch.await(4, TimeUnit.SECONDS)
        return ok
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

    fun scroll(direction: String, times: Int): Boolean {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
        var ok = false
        repeat(times.coerceIn(1, 8)) {
            ok = when (direction.lowercase()) {
                "down" -> swipe(w / 2, h * 0.72f, w / 2, h * 0.28f)
                "up" -> swipe(w / 2, h * 0.28f, w / 2, h * 0.72f)
                "left" -> swipe(w * 0.8f, h / 2, w * 0.2f, h / 2)
                "right" -> swipe(w * 0.2f, h / 2, w * 0.8f, h / 2)
                else -> false
            }
            Thread.sleep(250)
        }
        return ok
    }

    // ---------------- স্ক্রিন পড়া ----------------
    fun readScreen(): String {
        val root = rootInActiveWindow ?: return "স্ক্রিন পড়া যাচ্ছে না (নিরাপদ স্ক্রিন হতে পারে)। look_at_screen চেষ্টা করো।"
        els.clear()
        val sb = StringBuilder("অ্যাপ: ${root.packageName}\n")
        walk(root, sb)
        if (els.isEmpty()) sb.append("(কোনো পাঠযোগ্য উপাদান নেই — look_at_screen চেষ্টা করো)")
        return sb.toString().take(7000)
    }

    private fun walk(n: AccessibilityNodeInfo?, sb: StringBuilder) {
        if (n == null || els.size >= 130 || sb.length > 6500) return
        if (n.isVisibleToUser) {
            val text = n.text?.toString()?.trim().orEmpty()
            val desc = n.contentDescription?.toString()?.trim().orEmpty()
            val vid = n.viewIdResourceName?.substringAfter(":id/").orEmpty()
            val interesting = text.isNotEmpty() || desc.isNotEmpty() || n.isEditable ||
                (n.isClickable && vid.isNotEmpty())
            if (interesting) {
                val r = Rect(); n.getBoundsInScreen(r)
                val id = els.size
                els.add(El(n, r.centerX(), r.centerY()))
                sb.append('[').append(id).append("] ")
                if (text.isNotEmpty()) sb.append('"').append(text.take(90)).append('"')
                if (desc.isNotEmpty() && desc != text) sb.append(" (").append(desc.take(70)).append(')')
                if (vid.isNotEmpty() && text.isEmpty() && desc.isEmpty()) sb.append("id=").append(vid)
                val flags = ArrayList<String>()
                if (n.isEditable) flags.add("লেখার-ঘর")
                if (n.isClickable) flags.add("ট্যাপযোগ্য")
                if (n.isScrollable) flags.add("স্ক্রলযোগ্য")
                if (n.isChecked) flags.add("চালু")
                if (flags.isNotEmpty()) sb.append(" {").append(flags.joinToString(",")).append('}')
                sb.append(" @").append(r.centerX()).append(',').append(r.centerY()).append('\n')
            }
        }
        for (i in 0 until n.childCount) walk(n.getChild(i), sb)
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
        val root = rootInActiveWindow ?: return false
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

    private fun collectDesc(n: AccessibilityNodeInfo?, text: String, out: MutableList<AccessibilityNodeInfo>) {
        if (n == null) return
        val d = n.contentDescription?.toString()
        if (d != null && d.contains(text, ignoreCase = true)) out.add(n)
        for (i in 0 until n.childCount) collectDesc(n.getChild(i), text, out)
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
            takeScreenshot(Display.DEFAULT_DISPLAY, Executors.newSingleThreadExecutor(), object : TakeScreenshotCallback {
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
