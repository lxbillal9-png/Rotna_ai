package com.ratna.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/*
 * হোম স্ক্রিনের নতুন "নিয়ন সায়ান + পার্পল" ডিজাইনের সব আঁকাআঁকি এখানে।
 * শুধু চেহারা — কোনো ফাংশন/লজিক এখানে নেই। অবস্থা (শুনছি/বলছি) পড়া হয় RatnaState থেকে, আগের মতোই।
 */

/** নিয়ন রং ও পটভূমি-প্যালেট (শুধু হোম স্ক্রিনের জন্য; থিম-সেটিংস অন্য পাতায় আগের মতোই কাজ করে) */
object Neon {
    val cyan = Color.parseColor("#22E8F0")
    val purple = Color.parseColor("#B66DFF")
    val pink = Color.parseColor("#FF3D81")
    val palette = RTheme.Palette(
        "নিয়ন সায়ান-পার্পল",
        Color.parseColor("#04030C"), Color.parseColor("#12062B"),
        purple, cyan, Color.parseColor("#FFC857")
    )

    /** এখন অ্যানিমেশন কত জোরালো হবে (০–১): কথা বলা/শোনায় কণ্ঠের জোর, নইলে শান্ত */
    fun level(): Float = when (RatnaState.phase) {
        RatnaState.Phase.SPEAKING, RatnaState.Phase.LISTENING -> RatnaState.level
        RatnaState.Phase.THINKING -> 0.25f
        else -> 0.05f
    }

    /** সংযোগ/শোনা/ভাবা/বলা — অ্যানিমেশন পুরো গতিতে চলবে; নইলে ধীর (ব্যাটারি বাঁচাতে) */
    fun active(): Boolean = when (RatnaState.phase) {
        RatnaState.Phase.OFF, RatnaState.Phase.MUTED, RatnaState.Phase.ERROR -> false
        else -> true
    }
}

/** কণ্ঠের জোরের মসৃণ মান */
class NeonEnergy {
    var e = 0f
    fun step(dt: Float): Float {
        e += (Neon.level() - e) * min(1f, dt * 8f)
        return e
    }
}

/** গ্রেডিয়েন্ট নিয়ন-রিং (গোল বা গোল-কোণা), আভাসহ। ভেতরে রঙ (fill) ঐচ্ছিক। */
class NeonRing(
    private val ctx: Context,
    private val oval: Boolean,
    private val radiusDp: Float = 0f,
    private val strokeDp: Float = 2f,
    private val fill: Int = 0,
    private val glow: Boolean = true,
    private val colors: IntArray = intArrayOf(Neon.cyan, Neon.purple),
    private val glowDp: Float = 5f
) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var shader: Shader? = null
    private var a = 255

    private fun d(v: Float) = Ui.dpf(ctx, v)

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        if (bounds.width() > 0 && bounds.height() > 0)
            shader = LinearGradient(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), colors, null, Shader.TileMode.CLAMP)
    }

    private fun shape(c: Canvas) {
        if (oval) c.drawCircle(r.centerX(), r.centerY(), min(r.width(), r.height()) / 2f, p)
        else c.drawRoundRect(r, d(radiusDp), d(radiusDp), p)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val inset = d(strokeDp) / 2f + (if (glow) d(glowDp) else 0f)
        r.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        if (fill != 0) {
            p.reset(); p.isAntiAlias = true
            p.style = Paint.Style.FILL
            p.color = fill
            p.alpha = (Color.alpha(fill) * a / 255)
            shape(canvas)
        }
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.STROKE
        p.shader = shader
        if (glow) {
            for (i in 3 downTo 1) {
                p.strokeWidth = d(strokeDp) + d(glowDp) * 2f * i / 3f
                p.alpha = (a * (0.05f + 0.04f * (3 - i))).toInt().coerceIn(0, 255)
                shape(canvas)
            }
        }
        p.strokeWidth = d(strokeDp)
        p.alpha = a
        shape(canvas)
    }

    override fun setAlpha(alpha: Int) { a = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { }
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** অবতারের দুই পাশে ছড়িয়ে পড়া ঢেউ (Wave Radiation) — কথা বলার সময় বড়, চুপ থাকলে শান্ত */
class WaveRadiationView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val en = NeonEnergy()
    private var t = 0f
    private var last = 0L
    private var shA: Shader? = null
    private var shB: Shader? = null
    private val strands = 6

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); postInvalidateOnAnimation() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w <= 0) return
        val c0 = RTheme.alpha(Neon.cyan, 0f)
        val p0 = RTheme.alpha(Neon.purple, 0f)
        val fw = w.toFloat()
        shA = LinearGradient(0f, 0f, fw, 0f, intArrayOf(c0, Neon.cyan, Neon.purple, Neon.purple, Neon.cyan, c0), floatArrayOf(0f, 0.16f, 0.44f, 0.56f, 0.84f, 1f), Shader.TileMode.CLAMP)
        shB = LinearGradient(0f, 0f, fw, 0f, intArrayOf(p0, Neon.purple, Neon.cyan, Neon.cyan, Neon.purple, p0), floatArrayOf(0f, 0.16f, 0.44f, 0.56f, 0.84f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        val e = en.step(dt)
        t += dt * (0.5f + 1.8f * e)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) { postInvalidateOnAnimation(); return }
        val dens = resources.displayMetrics.density
        val cx = w / 2f; val cy = h / 2f
        val ar = h / 2f * 0.96f * 0.78f                 // অবতারের গোল ফ্রেমের ব্যাসার্ধ (OrbView-র হিসাবের সঙ্গে মিল)
        val maxAmp = h * 0.17f
        val amp = maxAmp * (0.14f + 0.86f * min(1f, e * 1.6f))
        val steps = 90
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        for (k in 0 until strands) {
            val fq = (0.05f + 0.008f * k) / dens
            val spd = 2.2f + 0.5f * k
            val sc = 0.45f + 0.55f * (1f - k.toFloat() / strands)
            val sgn = if (k % 2 == 0) 1f else -1f
            path.reset()
            for (i in 0..steps) {
                val x = w * i / steps
                val dist = abs(x - cx)
                val ramp = ((dist - ar * 0.85f) / (ar * 0.9f)).coerceIn(0f, 1f)
                val fade = 1f - ((dist - ar) / (w / 2f - ar)).coerceIn(0f, 1f) * 0.55f
                val y = cy + sgn * amp * sc * ramp * fade * sin(dist * fq - t * spd + k * 0.9f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            p.shader = if (k % 2 == 0) shA else shB
            p.strokeWidth = Ui.dpf(context, 5f)
            p.alpha = 26
            c.drawPath(path, p)
            p.strokeWidth = Ui.dpf(context, 1.3f)
            p.alpha = (255 * (0.40f + 0.40f * e) * (0.55f + 0.45f * (1f - k.toFloat() / strands))).toInt().coerceIn(0, 255)
            c.drawPath(path, p)
        }
        p.shader = null
        if (Neon.active() || e > 0.08f) postInvalidateOnAnimation() else postInvalidateDelayed(40)
    }
}

/** চ্যাট-বক্সের চারদিকে ঘেরা অ্যানিমেটেড ঢেউ-বর্ডার (ছোঁয়া আটকায় না) */
class WaveBorderView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val m = 180
    private var bx = FloatArray(m)
    private var by = FloatArray(m)
    private var nx = FloatArray(m)
    private var ny = FloatArray(m)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val en = NeonEnergy()
    private var t = 0f
    private var last = 0L
    private var shA: Shader? = null
    private var shB: Shader? = null
    private val freqs = intArrayOf(9, 14, 21)
    private val speeds = floatArrayOf(1.6f, -2.3f, 3.1f)
    private val halfPi = (PI / 2.0).toFloat()
    private val pi = PI.toFloat()
    private val twoPi = (2.0 * PI).toFloat()

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); postInvalidateOnAnimation() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w <= 0 || h <= 0) return
        val fw = w.toFloat()
        shA = LinearGradient(0f, 0f, fw, 0f, intArrayOf(Neon.cyan, Neon.cyan, Neon.purple, Neon.purple), floatArrayOf(0f, 0.35f, 0.65f, 1f), Shader.TileMode.CLAMP)
        shB = LinearGradient(0f, 0f, fw, 0f, intArrayOf(Neon.purple, Neon.purple, Neon.cyan, Neon.cyan), floatArrayOf(0f, 0.35f, 0.65f, 1f), Shader.TileMode.CLAMP)
        build(w.toFloat(), h.toFloat())
    }

    private fun set(i: Int, x: Float, y: Float, ux: Float, uy: Float) { bx[i] = x; by[i] = y; nx[i] = ux; ny[i] = uy }

    private fun arcPt(i: Int, ccx: Float, ccy: Float, ang: Float, rr: Float) {
        val ca = cos(ang); val sa = sin(ang)
        set(i, ccx + rr * ca, ccy + rr * sa, ca, sa)
    }

    /** গোল-কোণা আয়তক্ষেত্রের পরিধি বরাবর সমান দূরত্বের ২০০টি বিন্দু ও বাইরের দিকের লম্ব বের করা */
    private fun build(w: Float, h: Float) {
        val inset = Ui.dpf(context, 10f)
        val l = inset; val tp = inset; val r = w - inset; val b = h - inset
        val rr = min(Ui.dpf(context, 24f), min(r - l, b - tp) / 2f)
        val wS = (r - l) - 2f * rr
        val hS = (b - tp) - 2f * rr
        val arc = halfPi * rr
        val total = 2f * wS + 2f * hS + 4f * arc
        for (i in 0 until m) {
            var s = total * i / m
            if (s < wS) { set(i, l + rr + s, tp, 0f, -1f); continue }
            s -= wS
            if (s < arc) { arcPt(i, r - rr, tp + rr, -halfPi + s / rr, rr); continue }
            s -= arc
            if (s < hS) { set(i, r, tp + rr + s, 1f, 0f); continue }
            s -= hS
            if (s < arc) { arcPt(i, r - rr, b - rr, s / rr, rr); continue }
            s -= arc
            if (s < wS) { set(i, r - rr - s, b, 0f, 1f); continue }
            s -= wS
            if (s < arc) { arcPt(i, l + rr, b - rr, halfPi + s / rr, rr); continue }
            s -= arc
            if (s < hS) { set(i, l, b - rr - s, -1f, 0f); continue }
            s -= hS
            arcPt(i, l + rr, tp + rr, pi + s / rr, rr)
        }
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        val e = en.step(dt)
        t += dt * (0.6f + 1.6f * e)
        if (width <= 0 || height <= 0) { postInvalidateOnAnimation(); return }
        val amp = Ui.dpf(context, 2.2f) + Ui.dpf(context, 4.8f) * min(1f, e * 1.6f)
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.ROUND
        for (k in freqs.indices) {
            val sc = 1f - 0.22f * k
            path.reset()
            for (i in 0 until m) {
                val u = i.toFloat() / m
                val off = amp * sc * sin(twoPi * freqs[k] * u + t * speeds[k] + k * 1.3f)
                val x = bx[i] + nx[i] * off
                val y = by[i] + ny[i] * off
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            p.shader = if (k == 1) shB else shA
            p.strokeWidth = Ui.dpf(context, 4.5f)
            p.alpha = 28
            c.drawPath(path, p)
            p.strokeWidth = Ui.dpf(context, if (k == 0) 1.8f else 1.2f)
            p.alpha = (255 * (0.55f + 0.35f * e) * (1f - 0.18f * k)).toInt().coerceIn(0, 255)
            c.drawPath(path, p)
        }
        p.shader = null
        if (Neon.active() || e > 0.08f) postInvalidateOnAnimation() else postInvalidateDelayed(40)
    }
}

/** হেডারে অবস্থা-লেখার পাশে ছোট অডিও-বার */
class MiniBarsView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val en = NeonEnergy()
    private var t = 0f
    private var last = 0L

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); postInvalidateOnAnimation() }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        t += dt
        val e = en.step(dt)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) { postInvalidateOnAnimation(); return }
        val n = 5
        val bw = w / (n * 2f - 1f)
        val on = Neon.active()
        p.style = Paint.Style.FILL
        for (i in 0 until n) {
            val a = if (on) 0.25f + 0.75f * abs(sin(t * (4f + i) + i)) * min(1f, 0.35f + e * 1.6f)
            else 0.28f + 0.08f * sin(t * 1.2f + i)
            val bh = h * a.coerceIn(0.15f, 1f)
            val x = i * bw * 2f
            p.color = RTheme.mix(Neon.cyan, Neon.purple, i / (n - 1f) * 0.6f)
            c.drawRoundRect(x, (h - bh) / 2f, x + bw, (h + bh) / 2f, bw / 2f, bw / 2f, p)
        }
        if (on) postInvalidateOnAnimation() else postInvalidateDelayed(50)
    }
}

/**
 * "লাইভ শুরু করো" বাটন: নিয়ন আভাসহ গ্রেডিয়েন্ট বর্ডার, দুই পাশে অডিও-ওয়েভ বার, লেখার বাঁয়ে রেডিও-আইকন।
 * লেখা/ক্লিক আগের মতোই (TextView) — শুধু চেহারা বদলেছে। live = true হলে গোলাপি-লাল।
 */
class NeonLiveButton @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : TextView(ctx, attrs) {
    var live = false
        set(v) { field = v; shIdle = null; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val en = NeonEnergy()
    private var t = 0f
    private var last = 0L
    private var shIdle: Shader? = null
    private var shLive: Shader? = null

    private fun d(v: Float) = Ui.dpf(context, v)

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); postInvalidateOnAnimation() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        shIdle = null
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        t += dt
        val e = en.step(dt)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) { postInvalidateOnAnimation(); return }
        if (shIdle == null) {
            shIdle = LinearGradient(0f, 0f, w, 0f, intArrayOf(Neon.cyan, Neon.purple), null, Shader.TileMode.CLAMP)
            shLive = LinearGradient(0f, 0f, w, 0f, intArrayOf(Neon.pink, Neon.purple), null, Shader.TileMode.CLAMP)
        }
        val sh = if (live) shLive else shIdle
        val glowD = d(6f); val sw = d(2.2f)
        val inset = glowD + sw / 2f
        rect.set(inset, inset, w - inset, h - inset)
        val rad = rect.height() / 2f
        // ভেতরের গাঢ় রং
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.FILL
        p.color = Color.parseColor("#B30A0616")
        canvas.drawRoundRect(rect, rad, rad, p)
        // আভা + মূল রেখা
        p.style = Paint.Style.STROKE
        p.shader = sh
        for (i in 3 downTo 1) {
            p.strokeWidth = sw + glowD * 2f * i / 3f
            p.alpha = (255 * (0.05f + 0.04f * (3 - i)) * (0.8f + 0.7f * e)).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(rect, rad, rad, p)
        }
        p.strokeWidth = sw
        p.alpha = 255
        canvas.drawRoundRect(rect, rad, rad, p)
        p.shader = null

        super.onDraw(canvas)          // লেখা
        decor(canvas, w, h, e)

        if (live || Neon.active() || e > 0.08f) postInvalidateOnAnimation() else postInvalidateDelayed(40)
    }

    private fun decor(c: Canvas, w: Float, h: Float, e: Float) {
        val txt = text?.toString() ?: ""
        val half = paint.measureText(txt) / 2f
        val mid = w / 2f
        val cy = h / 2f
        val c1 = if (live) Neon.pink else Neon.cyan
        val c2 = Neon.purple
        val act = if (live || Neon.active()) min(1f, 0.3f + e * 1.7f) else 0.18f + 0.06f * sin(t * 1.5f)
        val barW = d(3f); val gap = d(3.5f); val maxH = h * 0.40f
        val iconR = d(11f)
        val icx = mid - half - d(14f) - iconR
        val minX = h / 2f + d(2f)
        val maxX = w - h / 2f - d(2f)

        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.FILL

        fun bar(x: Float, j: Int, col: Int, phase: Float) {
            val env = (1f - 0.075f * j).coerceAtLeast(0.25f)
            val wob = abs(sin(t * (3.2f + act * 7f) + j * 1.1f + phase))
            val bh = (maxH * env * (0.18f + 0.82f * act * wob)).coerceAtLeast(d(3f))
            p.color = col
            c.drawRoundRect(x, cy - bh / 2f, x + barW, cy + bh / 2f, barW / 2f, barW / 2f, p)
        }

        // বাঁ পাশের বার (আইকনের বাঁয়ে)
        var x = icx - iconR - d(10f) - barW
        var j = 0
        while (x > minX && j < 12) { bar(x, j, RTheme.mix(c1, c2, j / 12f * 0.8f), 0f); x -= barW + gap; j++ }
        // ডান পাশের বার (লেখার ডানে)
        x = mid + half + d(14f)
        j = 0
        while (x + barW < maxX && j < 12) { bar(x, j, RTheme.mix(c2, c1, j / 12f * 0.8f), 1.7f); x += barW + gap; j++ }

        // রেডিও-আইকন ((•))
        if (icx - iconR > minX) {
            val pulse = 0.55f + 0.45f * sin(t * (2f + 6f * act))
            val col = RTheme.mix(c1, c2, 0.4f)
            p.style = Paint.Style.STROKE
            p.strokeWidth = d(1.8f)
            p.strokeCap = Paint.Cap.ROUND
            val radii = floatArrayOf(d(6.5f), d(11f))
            for (q in radii.indices) {
                val rr = radii[q]
                rect.set(icx - rr, cy - rr, icx + rr, cy + rr)
                p.color = RTheme.alpha(col, (0.45f + 0.55f * pulse) * (1f - 0.25f * q))
                c.drawArc(rect, -45f, 90f, false, p)
                c.drawArc(rect, 135f, 90f, false, p)
            }
            p.style = Paint.Style.FILL
            p.color = RTheme.alpha(col, 1f)
            c.drawCircle(icx, cy, d(3f), p)
        }
    }
}


/** মেনু কার্ড ↔ অবতার ফ্রেম সংযোগ-রেখা (শুধু সাজসজ্জা; ছোঁয়া আটকায় না) */
class MenuLinksView(
    ctx: Context,
    private val menuCol: View,
    private val cards: List<View>,
    private val colors: List<Int>,
    private val target: View
) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(c: Canvas) {
        if (target.width == 0 || menuCol.width == 0) return
        val d = resources.displayMetrics.density
        val xt = target.left.toFloat()
        val n = cards.size
        for (i in 0 until n) {
            val card = cards[i]
            if (card.height == 0) continue
            val col = colors.getOrElse(i) { Neon.cyan }
            val x0 = menuCol.left + card.right.toFloat()
            val y0 = menuCol.top + card.top + card.height / 2f
            val yt = target.top + target.height * (0.20f + 0.20f * i)
            val gap = (xt - x0).coerceAtLeast(1f)
            val mx = x0 + gap * (0.25f + 0.17f * i)
            path.reset()
            path.moveTo(x0, y0); path.lineTo(mx, y0); path.lineTo(mx, yt); path.lineTo(xt, yt)
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            p.color = col
            p.strokeWidth = 4f * d; p.alpha = 36
            c.drawPath(path, p)
            p.strokeWidth = 1.3f * d; p.alpha = 230
            c.drawPath(path, p)
            p.style = Paint.Style.FILL
            c.drawCircle(x0, y0, 2.6f * d, p)
            c.drawCircle(xt, yt, 2.6f * d, p)
        }
    }
}
