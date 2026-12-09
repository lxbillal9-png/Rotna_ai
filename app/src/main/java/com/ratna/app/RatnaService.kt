package com.ratna.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** রত্নার "হাত": স্ক্রিন দেখা, ট্যাপ, টাইপ, স্ক্রল। */
class RatnaService : AccessibilityService() {

    companion object {
        @Volatile var instance: RatnaService? = null
        @Volatile var lastChange = 0L
        @Volatile var lastPackage = ""
    }

    /** স্ক্রিনের একটি ট্যাপযোগ্য/দেখার মতো অংশ */
    class Item(val id: Int, val label: String, val kind: String, val bounds: Rect, val node: AccessibilityNodeInfo?)

    @Volatile private var items: List<Item> = emptyList()

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        lastChange = System.currentTimeMillis()
        event?.packageName?.toString()?.let { if (it.isNotBlank()) lastPackage = it }
    }
    override fun onInterrupt() {}
    override fun onDestroy() { instance = null; super.onDestroy() }

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun recents() = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun currentPackage(): String = rootInActiveWindow?.packageName?.toString() ?: lastPackage

    /** স্ক্রিনে কিছুক্ষণ পরিবর্তন না হলে "থিতু" ধরা হয়। */
    fun waitSettled(maxMs: Long = 6000, quietMs: Long = 700) {
        val end = System.currentTimeMillis() + maxMs
        while (System.currentTimeMillis() < end) {
            if (System.currentTimeMillis() - lastChange >= quietMs) return
            Thread.sleep(120)
        }
    }

    /** নির্দিষ্ট অ্যাপ সামনে আসা পর্যন্ত অপেক্ষা (প্যাকেজ নামের অংশ মিললেই চলবে)। */
    fun waitForPackageNot(pkg: String, maxMs: Long = 7000): Boolean {
        val end = System.currentTimeMillis() + maxMs
        while (System.currentTimeMillis() < end) {
            val cur = currentPackage()
            if (cur.isNotBlank() && cur != pkg) return true
            Thread.sleep(150)
        }
        return false
    }

    // ---------- স্ক্রিন পড়া (নম্বরসহ) ----------
    fun snapshot(): String {
        val root = rootInActiveWindow ?: return "(স্ক্রিন পড়া যায়নি)"
        val list = ArrayList<Item>()
        collectItems(root, list, 0)
        items = list
        val sb = StringBuilder()
        sb.append("অ্যাপ: ").append(root.packageName).append('\n')
        for (it in list) {
            if (sb.length > 2200) break
            sb.append(it.id).append(". [").append(it.kind).append("] ").append(it.label.take(90)).append('\n')
        }
        if (list.isEmpty()) sb.append("(কোনো ট্যাপযোগ্য বা লেখা অংশ পাইনি)")
        return sb.toString()
    }

    private fun collectItems(node: AccessibilityNodeInfo?, out: MutableList<Item>, depth: Int) {
        if (node == null || depth > 40 || out.size >= 60) return
        if (node.isVisibleToUser) {
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val label = listOf(text, desc).filter { it.isNotBlank() }.distinct().joinToString(" / ")
            val clickable = node.isClickable || node.isLongClickable
            val editable = node.isEditable
            if (editable || (clickable && label.isNotBlank()) || (label.isNotBlank() && node.childCount == 0)) {
                val b = Rect(); node.getBoundsInScreen(b)
                if (b.width() > 4 && b.height() > 4) {
                    val kind = when { editable -> "লেখার ঘর"; clickable -> "বোতাম"; else -> "লেখা" }
                    out.add(Item(out.size + 1, label.ifBlank { "(নামহীন)" }, kind, b, node))
                }
            }
        }
        for (i in 0 until node.childCount) collectItems(node.getChild(i), out, depth + 1)
    }

    /** snapshot() এর নম্বর ধরে ট্যাপ */
    fun tapIndex(id: Int): Boolean {
        val it = items.firstOrNull { x -> x.id == id } ?: return false
        return tapItem(it)
    }

    private fun tapItem(it: Item): Boolean {
        var x: AccessibilityNodeInfo? = it.node
        var hops = 0
        while (x != null && hops < 6) {
            if (x.isClickable && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            x = x.parent; hops++
        }
        return tapAt(it.bounds.exactCenterX(), it.bounds.exactCenterY())
    }

    /** স্ক্রিনের নির্দিষ্ট জায়গায় আঙুলের ট্যাপ */
    fun tapAt(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < 24) return false
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build()
        return dispatchGesture(g, null, null)
    }

    fun clickText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val nodes = root.findAccessibilityNodeInfosByText(text)
        for (n in nodes) {
            var x: AccessibilityNodeInfo? = n
            var hops = 0
            while (x != null && hops < 6) {
                if (x.isClickable && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                x = x.parent; hops++
            }
            val b = Rect(); n.getBoundsInScreen(b)
            if (b.width() > 4 && tapAt(b.exactCenterX(), b.exactCenterY())) return true
        }
        return clickByDesc(root, text)
    }

    private fun clickByDesc(node: AccessibilityNodeInfo?, text: String): Boolean {
        if (node == null) return false
        val d = node.contentDescription?.toString()
        if (d != null && d.contains(text, ignoreCase = true)) {
            var x: AccessibilityNodeInfo? = node
            var hops = 0
            while (x != null && hops < 6) {
                if (x.isClickable && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                x = x.parent; hops++
            }
            val b = Rect(); node.getBoundsInScreen(b)
            if (b.width() > 4 && tapAt(b.exactCenterX(), b.exactCenterY())) return true
        }
        for (i in 0 until node.childCount) {
            if (clickByDesc(node.getChild(i), text)) return true
        }
        return false
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditable(root) ?: return false
        // আগে ফোকাস দিই, না হলে কিছু অ্যাপে টাইপ বসে না
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** টাইপের পর সার্চ/এন্টার চাপা */
    fun submit(): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditable(root)
        if (target != null && Build.VERSION.SDK_INT >= 30) {
            if (target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) return true
        }
        for (name in listOf("Search", "সার্চ", "অনুসন্ধান", "Go", "Enter", "Send")) {
            if (clickText(name)) return true
        }
        return false
    }

    private fun findEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            findEditable(node.getChild(i))?.let { return it }
        }
        return null
    }

    fun scroll(forward: Boolean): Boolean {
        val node = findScrollable(rootInActiveWindow)
        if (node != null && node.performAction(
                if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return true
        // না পেলে আঙুলের সোয়াইপ
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val from = dm.heightPixels * (if (forward) 0.72f else 0.3f)
        val to = dm.heightPixels * (if (forward) 0.3f else 0.72f)
        if (Build.VERSION.SDK_INT < 24) return false
        val path = Path().apply { moveTo(x, from); lineTo(x, to) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300)).build()
        return dispatchGesture(g, null, null)
    }

    private fun findScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            findScrollable(node.getChild(i))?.let { return it }
        }
        return null
    }

    fun readScreen(): String = snapshot()

    /** ইউটিউব সার্চ রেজাল্টের প্রথম ভিডিও চালায় (আন্দাজভিত্তিক: "play video" লেখা বা বড় কার্ড)। */
    fun playFirstVideo(): Boolean {
        snapshot()
        val h = resources.displayMetrics.heightPixels
        val byDesc = items.firstOrNull {
            it.kind == "বোতাম" && it.bounds.top > h * 0.12f &&
                (it.label.contains("play video", true) || it.label.contains("ভিডিও চালান")) 
        }
        val tall = items.firstOrNull {
            it.kind == "বোতাম" && it.bounds.top > h * 0.12f && it.bounds.height() > h * 0.1f &&
                it.label.length > 25 && !it.label.contains("Shorts", true) && !it.label.contains("Sponsored", true)
        }
        val pick = byDesc ?: tall ?: return false
        return tapItem(pick)
    }
}
