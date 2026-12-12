package com.ratna.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * হোম স্ক্রিনের নতুন নিয়ন (সায়ান + পার্পল) ডিজাইনের রং ও অ্যানিমেশনের শক্তি।
 * শুধু দেখার (visual) অংশ — কোনো ফিচার/লজিক এখানে নেই।
 */
object Neon {
    val CYAN: Int = Color.parseColor("#22E5FF")
    val PURPLE: Int = Color.parseColor("#B66DFF")
    val VIOLET: Int = Color.parseColor("#8A5CFF")
    val PINK: Int = Color.parseColor("#FF2D75")
    val RED: Int = Color.parseColor("#FF5252")
    val BG1: Int = Color.parseColor("#03050D")
    val BG2: Int = Color.parseColor("#0B0618")
    val PANEL_A: Int = Color.parseColor("#E6070B16")
    val PANEL_B: Int = Color.parseColor("#E610081E")

    /**
     * অ্যানিমেশনের লক্ষ্য শক্তি (০..১): কথা বলার সময় জোরালো, শোনার সময় মাঝারি,
     * নিষ্ক্রিয় অবস্থায় খুব শান্ত।
     */
    fun rawEnergy(t: Float): Float = when (RatnaState.phase) {
        RatnaState.Phase.SPEAKING -> max(0.38f, (RatnaState.level * 1.7f)).coerceIn(0f, 1f)
        RatnaState.Phase.LISTENING -> (0.12f + RatnaState.level * 1.3f).coerceIn(0f, 0.75f)
        RatnaState.Phase.THINKING -> 0.22f + 0.08f * sin(t * 5f)
        RatnaState.Phase.CONNECTING -> 0.18f
        else -> 0.04f
    }
}

/** নিয়ন গ্রেডিয়েন্ট বর্ডার + হালকা আভা সহ স্থির ব্যাকগ্রাউন্ড (চিপ, বক্স, বাটন ইত্যাদির জন্য)। */
class NeonDrawable(
    ctx: Context,
    private val radiusDp: Float,
    private val fill: Int,
    private val strokeDp: Float = 1.4f,
    private val glow: Float = 1f,
    private val c1: Int = Neon.CYAN,
    private val c2: Int = Neon.PURPLE
) : Drawable() {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var shader: Shader? = null

    override fun onBoundsChange(b: android.graphics.Rect) {
        super.onBoundsChange(b)
        shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            c1, c2, Shader.TileMode.CLAMP)
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val gw = 3f * d
        rect.set(b.left + gw, b.top + gw, b.right - gw, b.bottom - gw)
        val r = min(radiusDp * d, min(rect.width(), rect.height()) / 2f)
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = fill
        c.drawRoundRect(rect, r, r, p)
        p.shader = shader
        p.style = Paint.Style.STROKE
        for (i in 3 downTo 1) {
            p.strokeWidth = strokeDp * d + i * 1.5f * d
            p.alpha = (34f * glow / i).toInt().coerceIn(0, 255)
            c.drawRoundRect(rect, r, r, p)
        }
        p.strokeWidth = strokeDp * d
        p.alpha = 255
        c.drawRoundRect(rect, r, r, p)
        p.shader = null
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * চ্যাট বক্সের চারদিকে ঘেরা অ্যানিমেটেড ঢেউ-বর্ডার (৩টি রেখা, নিয়ন সায়ান → পার্পল)।
 * ভেতরের ভিউ (ScrollView) নিজে থেকে একটু ভেতরে বসে; ঢেউ কথার জোরে বাড়ে, নিষ্ক্রিয় অবস্থায় শান্ত।
 */
class WaveBorderFrame(ctx: Context) : FrameLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    val inset = 14f * d
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val base = Path()
    private val path = Path()
    private val box = RectF()
    private val pm = PathMeasure()
    private val pos = FloatArray(2)
    private val tan = FloatArray(2)
    private var grad: Shader? = null
    private var fillShader: Shader? = null
    private var t = 0f
    private var last = 0L
    private var energy = 0f

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        last = System.nanoTime()
        postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        grad = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(Neon.CYAN, Neon.VIOLET, Neon.PURPLE, Neon.CYAN),
            floatArrayOf(0f, 0.45f, 0.75f, 1f), Shader.TileMode.CLAMP)
        fillShader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Neon.PANEL_A, Neon.PANEL_B, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        t += dt
        energy += (Neon.rawEnergy(t) - energy) * 0.15f

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) { postInvalidateOnAnimation(); return }

        val r = 26f * d
        box.set(inset, inset, w - inset, h - inset)
        base.reset()
        base.addRoundRect(box, r, r, Path.Direction.CW)

        // ভেতরের গাঢ় প্যানেল
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.FILL
        p.shader = fillShader
        c.drawPath(base, p)
        p.shader = null

        pm.setPath(base, true)
        val len = pm.length
        if (len <= 0f) { postInvalidateOnAnimation(); return }
        val n = (len / (5f * d)).toInt().coerceIn(48, 420)
        val amp = d * (1.4f + 8.5f * energy)           // শান্ত: ~১.৫dp, জোরে কথা: ~১০dp
        val twoPi = (2.0 * PI).toFloat()
        val flow = 1.1f + 2.6f * energy                // ঢেউ চলার গতি

        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.shader = grad
        for (s in 0 until 3) {
            // পুরো ঘেরে পূর্ণসংখ্যক ঢেউ — তাই জোড়ার জায়গায় ফাঁক/ভাঙা হয় না
            val cycles = (len / (d * (62f + 22f * s))).toInt().coerceAtLeast(4)
            path.reset()
            for (i in 0..n) {
                val dist = len * i / n
                pm.getPosTan(dist, pos, tan)
                val nx = tan[1]
                val ny = -tan[0]
                val side = 0.40f + 0.60f * abs(nx)      // দুই পাশে ঢেউ বেশি, ওপর-নিচে কম
                val ph = twoPi * cycles * i / n
                val dir = if (s == 1) -1f else 1f
                val off = amp * side * (1f - 0.22f * s) * sin(ph + dir * t * flow * (1f + 0.35f * s) + s * 2.1f)
                val x = pos[0] + nx * off
                val y = pos[1] + ny * off
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            if (s == 0) {
                p.strokeWidth = 6f * d
                p.alpha = (26 + 50 * energy).toInt()
                c.drawPath(path, p)
                p.strokeWidth = 3.2f * d
                p.alpha = (40 + 70 * energy).toInt()
                c.drawPath(path, p)
            }
            p.strokeWidth = (1.8f - 0.4f * s) * d
            p.alpha = if (s == 0) 255 else if (s == 1) 210 else 160
            c.drawPath(path, p)
        }
        p.shader = null
        postInvalidateOnAnimation()
    }
}

/** ছোট অ্যানিমেটেড অডিও-বার (হেডারে স্ট্যাটাসের পাশে)। */
class MiniWaveView(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
    private var t = 0f
    private var last = 0L
    private var energy = 0f

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); postInvalidateOnAnimation() }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now; t += dt
        energy += (Neon.rawEnergy(t) - energy) * 0.15f
        val w = width.toFloat(); val h = height.toFloat()
        val bars = 5
        val gap = w / bars
        p.strokeWidth = 2f * d
        for (i in 0 until bars) {
            val env = 1f - abs(i - (bars - 1) / 2f) / bars
            val wob = 0.5f + 0.5f * sin(t * (2f + 5f * energy) + i * 1.3f)
            val hh = (h * 0.22f + h * 0.7f * env * wob * (0.35f + energy)).coerceAtMost(h)
            p.color = RTheme.mix(Neon.CYAN, Neon.PURPLE, i / (bars - 1f))
            val x = gap * (i + 0.5f)
            c.drawLine(x, h / 2f - hh / 2f, x, h / 2f + hh / 2f, p)
        }
        postInvalidateOnAnimation()
    }
}

/**
 * "লাইভ শুরু করো" বাটন: নিয়ন আভা-যুক্ত বর্ডার, দুই পাশে অডিও-ওয়েভ বার, বাঁয়ে সিগন্যাল আইকন।
 * TextView-ই আছে, তাই text, ক্লিক ও অ্যাক্সেসিবিলিটি আগের মতোই কাজ করে।
 */
class NeonLiveButton(ctx: Context) : TextView(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var t = 0f
    private var last = 0L
    private var energy = 0f
    private var live = false
    private var strokeShader: Shader? = null
    private var fillShader: Shader? = null

    fun setLive(v: Boolean) { live = v; strokeShader = null; invalidate() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); postInvalidateOnAnimation() }

    private fun buildShaders(w: Float, h: Float) {
        strokeShader = if (live)
            LinearGradient(0f, 0f, w, 0f, intArrayOf(Neon.PINK, Neon.RED, Neon.PINK), null, Shader.TileMode.CLAMP)
        else
            LinearGradient(0f, 0f, w, 0f, intArrayOf(Neon.CYAN, Neon.VIOLET, Neon.PURPLE), null, Shader.TileMode.CLAMP)
        fillShader = LinearGradient(0f, 0f, w, 0f,
            if (live) Color.parseColor("#33140508") else Color.parseColor("#33061220"),
            if (live) Color.parseColor("#33200610") else Color.parseColor("#33140A26"),
            Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now; t += dt
        energy += (Neon.rawEnergy(t) - energy) * 0.15f
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) { postInvalidateOnAnimation(); return }
        if (strokeShader == null) buildShaders(w, h)

        val gw = 5f * d
        rect.set(gw, gw, w - gw, h - gw)
        val rr = rect.height() / 2f
        val pulse = 0.5f + 0.5f * sin(t * (1.4f + 2f * energy))

        // ভেতরের গাঢ় ভরাট
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.FILL
        p.shader = fillShader
        c.drawRoundRect(rect, rr, rr, p)

        // নিয়ন আভা (নিষ্ক্রিয়: মৃদু শ্বাস; কথার সময়: উজ্জ্বল)
        p.style = Paint.Style.STROKE
        p.shader = strokeShader
        for (i in 4 downTo 1) {
            p.strokeWidth = 1.8f * d + i * 1.3f * d
            p.alpha = ((14f + 22f * pulse + 40f * energy) / i * 1.6f).toInt().coerceIn(0, 255)
            c.drawRoundRect(rect, rr, rr, p)
        }
        p.strokeWidth = 2f * d
        p.alpha = 255
        c.drawRoundRect(rect, rr, rr, p)
        p.shader = null

        // লেখা ও আইকনের মাপ
        val tp = paint
        tp.color = currentTextColor
        tp.textAlign = Paint.Align.LEFT
        val txt = text.toString()
        val tw = tp.measureText(txt)
        val iconW = 30f * d
        val gap = 10f * d
        val group = iconW + gap + tw
        val gx = w / 2f - group / 2f
        val cy = h / 2f

        // আইকন: মাঝে বিন্দু + দুই পাশে বাঁকা সিগন্যাল চাপ
        val icx = gx + iconW / 2f
        val iconCol = if (live) Neon.PINK else Neon.PURPLE
        p.style = Paint.Style.FILL
        p.color = RTheme.alpha(iconCol, 0.9f)
        c.drawCircle(icx, cy, (3.2f + 1.2f * pulse * (0.4f + energy)) * d, p)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = 2f * d
        for (k in 1..2) {
            val rad = (5.5f * k + 1.5f) * d
            p.color = RTheme.alpha(iconCol, (0.95f - 0.25f * k) * (0.6f + 0.4f * pulse))
            rect.set(icx - rad, cy - rad, icx + rad, cy + rad)
            c.drawArc(rect, -45f, 90f, false, p)
            c.drawArc(rect, 135f, 90f, false, p)
        }

        // অডিও-ওয়েভ বার: বাঁয়ে সায়ান, ডানে পার্পল; লেখার কাছে লম্বা, কিনারায় ছোট
        val barW = 2.4f * d
        val step = 5.2f * d
        val leftEnd = gx - 12f * d
        val leftStart = 24f * d
        val rightStart = gx + group + 12f * d
        val rightEnd = w - 24f * d
        p.strokeWidth = barW
        val maxH = h * 0.62f
        val calm = 0.22f + 0.78f * energy              // নিষ্ক্রিয়: ছোট ও ধীর; কথা: লম্বা ও দ্রুত
        val sp = 1.6f + 7f * energy
        fun bars(from: Float, to: Float, nearIsRight: Boolean, colA: Int, colB: Int) {
            val cnt = ((to - from) / step).toInt()
            if (cnt <= 0) return
            for (i in 0..cnt) {
                val x = from + i * step
                val near = if (nearIsRight) i.toFloat() / cnt else 1f - i.toFloat() / cnt   // ১ = লেখার কাছে
                val env = 0.18f + 0.82f * near
                val wob = 0.5f + 0.5f * sin(t * sp + i * 0.85f + (if (nearIsRight) 0f else 1.7f))
                val hh = (3f * d + (maxH - 3f * d) * env * (0.25f + 0.75f * wob) * calm).coerceAtMost(maxH)
                p.color = RTheme.alpha(RTheme.mix(colA, colB, near), 0.45f + 0.5f * near)
                c.drawLine(x, cy - hh / 2f, x, cy + hh / 2f, p)
            }
        }
        if (live) {
            bars(leftStart, leftEnd, true, Neon.RED, Neon.PINK)
            bars(rightStart, rightEnd, false, Neon.RED, Neon.PINK)
        } else {
            bars(leftStart, leftEnd, true, Neon.VIOLET, Neon.CYAN)
            bars(rightStart, rightEnd, false, Neon.VIOLET, Neon.PURPLE)
        }

        // লেখা (হালকা আভা সহ)
        val fm = tp.fontMetrics
        tp.setShadowLayer(10f * d, 0f, 0f, RTheme.alpha(if (live) Neon.PINK else Neon.CYAN, 0.55f))
        c.drawText(txt, gx + iconW + gap, cy - (fm.ascent + fm.descent) / 2f, tp)
        tp.clearShadowLayer()

        postInvalidateOnAnimation()
    }
}
