package com.ratna.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * রত্নার "আর্ক-রিঅ্যাক্টর রত্ন": কাটা রত্ন + ঘূর্ণায়মান রিং + কণ্ঠের তরঙ্গ।
 * অবস্থা অনুযায়ী রং ও গতি বদলায়।
 */
class OrbView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    var mini = false
    private var pal = RTheme.current(ctx)
    private var t = 0f
    private var energy = 0f
    private var spin = 0f
    private var last = 0L
    private var color = pal.accent

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    // রত্নার ছবি (গোল ফ্রেমে) — শুধু চোখের পলক: খোলা / আধা / বন্ধ
    private fun load(id: Int): Bitmap? = try { BitmapFactory.decodeResource(resources, id) } catch (_: Throwable) { null }
    private val bmpOpen by lazy { load(R.drawable.ratna_face) }
    private val bmpHalf by lazy { load(R.drawable.ratna_face_half) }
    private val bmpClosed by lazy { load(R.drawable.ratna_face_closed) }
    // মুখ খোলার ৪ ধাপ (৭৬৮×৭৬৮ ছবির ওপর ছোট প্যাচ; ছবি টানা/বিকৃত হয় না)
    private val bmpMouth by lazy {
        arrayOf(R.drawable.ratna_mouth1, R.drawable.ratna_mouth2, R.drawable.ratna_mouth3, R.drawable.ratna_mouth4).map { load(it) }
    }
    private val mouthX = 328f
    private val mouthY = 246f
    private var mouth = 0f
    private var head = 0f   // মাথার স্বাভাবিক নড়াচড়ার মাত্রা (কথা বলার সময় ১, নইলে ধীরে ০)
    private val src = android.graphics.Rect()
    private val dst = RectF()
    private val clip = Path()
    private var blinkT = -1f
    private var nextBlink = 1.2f
    private var again = false
    private val wave = Path()
    private val sideWave = Path()
    private var ringShader: Shader? = null
    private var ringW = 0f
    private var ringH = 0f
    private val ray = Path()
    private val spark = Path()

    /**
     * অবতারের দুই পাশে অ্যানিমেটেড ঢেউ-বিকিরণ: ৭টি রেখা, রিং থেকে স্ক্রিনের কিনারা পর্যন্ত।
     * কথা বলার সময় ঢেউ বড় ও দ্রুত; নিষ্ক্রিয় অবস্থায় ছোট ও শান্ত। বাঁয়ে সায়ান, ডানে পার্পলের দিকে ঝোঁক।
     */
    private fun drawSideWaves(canvas: Canvas, cx: Float, cy: Float, R: Float, ar: Float, e: Float) {
        val d = resources.displayMetrics.density
        val twoPi = (2.0 * PI).toFloat()
        val strands = 7
        val steps = 56
        val amp = R * (0.10f + 0.40f * e)
        val spd = 0.9f + 3.2f * e
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        for (side in intArrayOf(-1, 1)) {
            val x0 = cx + side * ar * 1.10f
            val x1 = if (side < 0) -6f * d else width + 6f * d
            val span = abs(x1 - x0)
            if (span < 8f * d) continue
            for (s in 0 until strands) {
                sideWave.reset()
                val fr = 1.1f + 0.28f * s
                val off = (s - (strands - 1) / 2f) / ((strands - 1) / 2f)       // -১..১
                for (i in 0..steps) {
                    val u = i.toFloat() / steps
                    val env = sin(min(1f, u * 1.35f) * (PI.toFloat() / 2f)) * (1f - 0.18f * u)
                    val ph = u * twoPi * fr * 1.5f - t * spd * side + s * 0.9f
                    val y = cy + env * amp * (sin(ph) + 0.35f * sin(ph * 2.1f + s)) * (0.55f + 0.45f * (1f - abs(off) * 0.6f)) + off * env * R * 0.10f
                    val x = x0 + side * u * span
                    if (i == 0) sideWave.moveTo(x, y) else sideWave.lineTo(x, y)
                }
                val mixK = (if (side < 0) 0f else 0.45f) + 0.55f * s / (strands - 1f)
                val col = RTheme.mix(Neon.CYAN, Neon.PURPLE, mixK)
                val a = (0.38f + 0.45f * e) * (1f - 0.35f * abs(off))
                if (s == 3) {
                    p.strokeWidth = 5f * d
                    p.color = RTheme.alpha(col, 0.10f + 0.12f * e)
                    canvas.drawPath(sideWave, p)
                }
                p.strokeWidth = (1.1f + 0.5f * (1f - abs(off))) * d
                p.color = RTheme.alpha(col, a)
                canvas.drawPath(sideWave, p)
            }
        }
    }

    // হীরা-আকৃতির রশ্মি-ফলক: কেন্দ্র থেকে r0 দূরে শুরু, rm-এ সবচেয়ে চওড়া, rt-এ ডগা
    private fun drawBlade(canvas: Canvas, cx: Float, cy: Float, a: Float, r0: Float, rm: Float, rt: Float, w: Float) {
        ray.reset()
        ray.moveTo(cx + cos(a) * r0, cy + sin(a) * r0)
        ray.lineTo(cx + cos(a - w) * rm, cy + sin(a - w) * rm)
        ray.lineTo(cx + cos(a) * rt, cy + sin(a) * rt)
        ray.lineTo(cx + cos(a + w) * rm, cy + sin(a + w) * rm)
        ray.close()
        canvas.drawPath(ray, p)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        pal = RTheme.current(context)
        last = System.nanoTime()
        // রশ্মি ভিউয়ের সীমার একটু বাইরে যেতে পারে — তাই ওপরের লেআউটগুলো ছাঁটা বন্ধ
        var v = parent
        while (v is android.view.ViewGroup) { v.clipChildren = false; v.clipToPadding = false; v = v.parent }
        postInvalidateOnAnimation()
    }

    private fun target(): Int = when (RatnaState.phase) {
        RatnaState.Phase.OFF -> RTheme.mix(Neon.VIOLET, Color.parseColor("#1A1830"), 0.45f)
        RatnaState.Phase.CONNECTING -> pal.gold
        RatnaState.Phase.LISTENING -> Neon.CYAN
        RatnaState.Phase.THINKING -> Neon.PURPLE
        RatnaState.Phase.SPEAKING -> RTheme.mix(Neon.PURPLE, Neon.CYAN, 0.25f)
        RatnaState.Phase.MUTED -> Color.parseColor("#6B6F80")
        RatnaState.Phase.ERROR -> Color.parseColor("#FF4D4D")
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        t += dt

        val ph = RatnaState.phase
        val speed = when (ph) {
            RatnaState.Phase.THINKING -> 3.2f
            RatnaState.Phase.CONNECTING -> 2.2f
            RatnaState.Phase.SPEAKING -> 1.6f
            RatnaState.Phase.LISTENING -> 1.0f
            else -> 0.4f
        }
        spin += dt * speed * 40f
        val lvl = when (ph) {
            RatnaState.Phase.SPEAKING, RatnaState.Phase.LISTENING -> RatnaState.level
            RatnaState.Phase.THINKING -> 0.25f + 0.1f * sin(t * 6f)
            else -> 0.05f
        }
        energy += (lvl - energy) * 0.25f
        color = RTheme.mix(color, target(), 0.12f)

        val cx = width / 2f
        val cy = height / 2f
        val R = min(width, height) / 2f * 0.96f
        val Rout = min(width, height) / 2f * 1.09f      // কথা বলার সময় রশ্মি/রিং এই সীমা পর্যন্ত যায় (ভিউয়ের একটু বাইরেও আঁকা হয়)
        if (R <= 0f) { postInvalidateOnAnimation(); return }

        // আভা
        p.reset(); p.isAntiAlias = true
        p.shader = RadialGradient(cx, cy, R, intArrayOf(RTheme.alpha(color, 0.35f + 0.4f * energy), RTheme.alpha(color, 0.08f), Color.TRANSPARENT),
            floatArrayOf(0.15f, 0.6f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, R, p)
        p.shader = null

        if (!mini) {
            val ar = R * 0.78f                       // ছবির গোল ফ্রেম (আরও বড়)
            val e = energy.coerceIn(0f, 1f)
            val eb = (e * 1.7f).coerceIn(0f, 1f)           // স্বাভাবিক কথার জোরেই রশ্মি পুরো পথ ছোঁয়ার জন্য বাড়ানো
            val talking = ph == RatnaState.Phase.SPEAKING
            val live = talking || e > 0.1f
            val tint = RTheme.mix(color, Color.WHITE, 0.3f)
            val twoPi = (2.0 * PI).toFloat()

            // ০) অবতারের দুই পাশে ঢেউ-বিকিরণ (সবার পেছনে)
            drawSideWaves(canvas, cx, cy, R, ar, e)

            // ১) বাইরের দিকে ছড়ানো ভারী দাব-দাব ঢেউ-রিং (কথা বলার সময়) — ৩টি, শুরুতে মোটা, দূরে গিয়ে সরু ও ফিকে
            if (live) {
                p.style = Paint.Style.STROKE
                for (k in 0 until 3) {
                    val f = ((t * 0.8f + k / 3f) % 1f)
                    val rr = ar * 1.04f + (Rout * 0.99f - ar * 1.04f) * f
                    p.strokeWidth = R * (0.030f - 0.018f * f)
                    p.color = RTheme.alpha(color, (1f - f) * (0.22f + 0.65f * eb))
                    canvas.drawCircle(cx, cy, rr, p)
                }
            }

            // ২) নতুন ভারী রশ্মি: ২৪টি ফলক (বড়-ছোট পর্যায়ক্রমে), প্রতিটি তিন স্তরে — আভা + মোটা শরীর + উজ্জ্বল কেন্দ্র; ডগায় জ্বলজ্বলে বিন্দু
            p.style = Paint.Style.FILL
            val rot = Math.toRadians((spin * 0.25f).toDouble()).toFloat()
            val rays = 24
            val r1 = ar * 1.03f
            val room = Rout - r1
            val core = RTheme.mix(color, Color.WHITE, 0.75f)
            for (i in 0 until rays) {
                val a = rot + i * (twoPi / rays)
                val big = i % 2 == 0
                val pulse = 0.5f + 0.5f * sin(t * 3.4f + i * 1.7f)
                val idleLn = R * (if (big) 0.15f else 0.09f)
                val maxLn = if (big) room else room * 0.75f
                val ln = idleLn + (maxLn - idleLn).coerceAtLeast(0f) * eb * (0.55f + 0.45f * pulse)
                val rm = r1 + ln * 0.30f
                val rt = r1 + ln
                val w = if (big) 0.085f else 0.052f
                val vis = 0.50f + 0.50f * e
                // রশ্মির রং: ওপর-বাম সায়ান → নিচে-ডান পার্পল (ধাপে ধাপে), সঙ্গে অবস্থার রঙের হালকা ছোঁয়া
                val gk = 0.5f + 0.5f * sin(a - 0.8f)
                val bc = RTheme.mix(RTheme.mix(Neon.CYAN, Neon.PURPLE, gk), color, 0.18f)
                val bt = RTheme.mix(bc, Color.WHITE, 0.32f)
                val bcore = RTheme.mix(bc, Color.WHITE, 0.78f)
                p.color = RTheme.alpha(bc, 0.26f * vis)
                drawBlade(canvas, cx, cy, a, r1, rm, rt + R * 0.02f, w * 1.9f)
                p.color = RTheme.alpha(if (big) bt else bc, (0.55f + 0.4f * e) * (if (big) 1f else 0.85f))
                drawBlade(canvas, cx, cy, a, r1, rm, rt, w)
                p.color = RTheme.alpha(bcore, 0.45f + 0.5f * e)
                drawBlade(canvas, cx, cy, a, r1, r1 + ln * 0.22f, r1 + ln * 0.82f, w * 0.38f)
                if (big && eb > 0.12f) {
                    val bd = rt + R * (0.03f + 0.02f * pulse)
                    p.color = RTheme.alpha(Color.WHITE, 0.25f + 0.65f * eb * pulse)
                    canvas.drawCircle(cx + cos(a) * bd, cy + sin(a) * bd, R * (0.009f + 0.012f * pulse), p)
                }
            }

            // ৩) তরল কণ্ঠ-রিং: দুই স্তরের ঢেউ — কণ্ঠের জোরে কাঁপে, উল্টো দিকে ঘোরে
            p.style = Paint.Style.STROKE
            for (layer in 0 until 4) {
                val base = ar * (1.05f + 0.026f * layer)
                val amp = R * (0.008f + 0.05f * e) * (1f + layer * 0.30f)
                val dir = if (layer % 2 == 0) 1f else -1f
                wave.reset()
                val steps = 96
                for (st in 0..steps) {
                    val th = st * (twoPi / steps)
                    val w1 = sin(th * 5f + t * 2.6f * dir + layer)
                    val w2 = sin(th * 9f - t * 3.9f * dir)
                    val w3 = sin(th * 3f + t * 1.3f)
                    val rr = base + amp * (0.55f * w1 + 0.3f * w2 + 0.35f * w3)
                    val x = cx + cos(th) * rr
                    val y = cy + sin(th) * rr
                    if (st == 0) wave.moveTo(x, y) else wave.lineTo(x, y)
                }
                wave.close()
                p.strokeWidth = R * (0.014f - 0.002f * layer)
                val lc = RTheme.mix(Neon.CYAN, Neon.PURPLE, layer / 3f)
                p.color = RTheme.alpha(lc, (0.40f + 0.55f * e) * (if (live) 1f else 0.60f) * (1f - 0.12f * layer))
                canvas.drawPath(wave, p)
            }

            // ৪) ঘূর্ণায়মান চাপ-ফালি: বাইরেরটি এক দিকে, ভেতরেরটি উল্টো দিকে
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = R * 0.022f
            val ao = ar * 1.14f
            rect.set(cx - ao, cy - ao, cx + ao, cy + ao)
            p.color = RTheme.alpha(color, 0.18f + 0.5f * e)
            for (k in 0 until 3) canvas.drawArc(rect, spin * 0.9f + k * 120f, 38f + 30f * e, false, p)
            val ao2 = ar * 1.20f
            rect.set(cx - ao2, cy - ao2, cx + ao2, cy + ao2)
            p.color = RTheme.alpha(tint, 0.12f + 0.4f * e)
            for (k in 0 until 2) canvas.drawArc(rect, -spin * 0.6f + k * 180f + 40f, 22f + 20f * e, false, p)

            // ৫) ঝিলিমিলি রত্ন-কণা: দুই কক্ষপথে ১৪টি ছোট হীরা, মিটমিট করে জ্বলে
            p.style = Paint.Style.FILL
            for (i in 0 until 14) {
                val inner = i % 2 == 0
                val orbitR = ar * (if (inner) 1.10f else 1.21f)
                val dirS = if (inner) 1f else -1f
                val a = dirS * (t * (if (inner) 0.5f else 0.33f)) + i * 0.9f
                val tw = 0.5f + 0.5f * sin(t * 4.2f + i * 2.3f)
                val sz = R * (0.012f + 0.022f * tw * (0.35f + e))
                val px = cx + cos(a) * orbitR
                val py = cy + sin(a) * orbitR
                spark.reset()
                spark.moveTo(px, py - sz * 1.6f)
                spark.lineTo(px + sz, py)
                spark.lineTo(px, py + sz * 1.6f)
                spark.lineTo(px - sz, py)
                spark.close()
                p.color = RTheme.alpha(Color.WHITE, 0.15f + 0.7f * tw * (if (live) 0.7f else 0.3f))
                canvas.drawPath(spark, p)
            }

            // চোখের পলক: আগের চেয়ে দ্রুত (০.১৫ সেকেন্ড), ঘন ঘন, মাঝে মাঝে দুইবার
            nextBlink -= dt
            if (blinkT < 0f && nextBlink <= 0f) { blinkT = 0f; nextBlink = 1.6f + kotlin.random.Random.nextFloat() * 2.6f; again = kotlin.random.Random.nextFloat() < 0.3f }
            var close = 0f
            if (blinkT >= 0f) {
                blinkT += dt
                val pr = blinkT / 0.15f
                close = if (pr < 0.5f) pr * 2f else 2f - pr * 2f
                if (pr >= 1f) { blinkT = -1f; close = 0f; if (again) { again = false; nextBlink = 0.08f } }
            }
            val bmp = (if (close > 0.7f) bmpClosed else if (close > 0.3f) bmpHalf else bmpOpen) ?: bmpOpen
            val arp = ar * (1f + 0.025f * e)   // দাব-দাব: কথার জোরে ছবির ফ্রেম সামান্য ফোলে
            if (bmp != null) {
                // ছবি গোলের ভেতরে "cover" করে বসে (লম্বা/চওড়া ছবিতেও বিকৃত হয় না); লম্বা ছবিতে ওপরের দিক ধরে রাখে
                val bw = bmp.width
                val bh = bmp.height
                val side = min(bw, bh)
                val sx = (bw - side) / 2
                val sy = ((bh - side) * 0.12f).toInt()
                src.set(sx, sy, sx + side, sy + side)
                dst.set(cx - arp, cy - arp, cx + arp, cy + arp)
                clip.reset(); clip.addCircle(cx, cy, arp, Path.Direction.CW)
                canvas.save(); canvas.clipPath(clip)
                // কথা বলার সময় মাথা/কাঁধ সামান্য দোলে ও মৃদু নড করে; কথা শেষ হলে ধীরে স্বাভাবিক অবস্থায় ফেরে (ক্লিপ অপরিবর্তিত, তাই ফ্রেমের বাইরে যায় না)
                head += ((if (ph == RatnaState.Phase.SPEAKING) 1f else 0f) - head) * min(1f, dt * 4f)
                if (head > 0.01f) {
                    val sway = (sin(t * 0.9f) * 1.1f + sin(t * 1.9f + 1f) * 0.5f) * head
                    val nod = sin(t * 2.3f) * 0.006f * arp * head * (0.4f + e)
                    val dxh = sin(t * 0.7f + 0.5f) * 0.006f * arp * head
                    canvas.translate(dxh, nod)
                    canvas.rotate(sway, cx, cy + arp * 0.9f)
                    val zs = 1f + 0.04f * head
                    canvas.scale(zs, zs, cx, cy + arp * 0.5f)
                }
                p.reset(); p.isAntiAlias = true; p.isFilterBitmap = true
                canvas.drawBitmap(bmp, src, dst, p)
                // শুধু কথা বলার সময়, কণ্ঠের জোর অনুযায়ী ঠোঁট/মুখ খোলে-বন্ধ হয়
                val mt = if (ph == RatnaState.Phase.SPEAKING && RatnaState.level > 0.035f)
                    (RatnaState.level * 8f).coerceIn(0f, 4f) else 0f
                mouth += (mt - mouth) * min(1f, dt * 22f)
                if (mouth > 0.05f) {
                    val k = (2f * arp) / side
                    val i0 = mouth.toInt().coerceIn(0, 3)
                    val fr = mouth - i0
                    fun patch(idx: Int, a: Float) {
                        val b = bmpMouth.getOrNull(idx - 1) ?: return
                        val l = cx - arp + mouthX * k
                        val tp = cy - arp + mouthY * k
                        dst.set(l, tp, l + b.width * k, tp + b.height * k)
                        p.alpha = (255 * a).toInt().coerceIn(0, 255)
                        canvas.drawBitmap(b, null, dst, p)
                    }
                    if (i0 >= 1) patch(i0, 1f)
                    if (i0 + 1 <= 4) patch(i0 + 1, if (i0 >= 1) fr else fr.coerceAtMost(1f))
                    p.alpha = 255
                }
                canvas.restore()
            }
            if (ringShader == null || ringW != width.toFloat() || ringH != height.toFloat()) {
                ringW = width.toFloat(); ringH = height.toFloat()
                ringShader = android.graphics.LinearGradient(cx - ar, cy - ar, cx + ar, cy + ar,
                    intArrayOf(Neon.CYAN, Neon.VIOLET, Neon.PURPLE), null, Shader.TileMode.CLAMP)
            }
            p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE
            p.shader = ringShader
            for (gi in 3 downTo 1) {
                p.strokeWidth = R * (0.022f + 0.016f * e) + gi * R * 0.024f
                p.alpha = (26 + 40 * e).toInt() / gi + 8
                canvas.drawCircle(cx, cy, arp, p)
            }
            p.strokeWidth = R * (0.024f + 0.016f * e)
            p.alpha = 255
            canvas.drawCircle(cx, cy, arp, p)
            p.shader = null
        } else {
            p.style = Paint.Style.STROKE
            p.strokeWidth = R * 0.07f
            p.color = RTheme.alpha(color, 0.9f)
            rect.set(cx - R * 0.9f, cy - R * 0.9f, cx + R * 0.9f, cy + R * 0.9f)
            canvas.drawArc(rect, spin * 2f, 90f + 120f * energy, false, p)
            canvas.drawArc(rect, spin * 2f + 180f, 60f, false, p)
        }

        if (mini) drawGem(canvas, cx, cy, R * 0.55f * (1f + 0.06f * energy))
        postInvalidateOnAnimation()
    }

    /** আট-পাশের কাটা রত্ন: বাইরের ফ্যাসেট, ভেতরের টেবিল, আলোর ঝলক। */
    private fun drawGem(c: Canvas, cx: Float, cy: Float, r: Float) {
        val n = 8
        val rot = Math.toRadians((spin * 0.35f).toDouble())
        val ox = FloatArray(n); val oy = FloatArray(n); val ix = FloatArray(n); val iy = FloatArray(n)
        for (i in 0 until n) {
            val a = rot + i * 2 * PI / n
            ox[i] = cx + cos(a).toFloat() * r; oy[i] = cy + sin(a).toFloat() * r
            ix[i] = cx + cos(a + PI / n).toFloat() * r * 0.55f; iy[i] = cy + sin(a + PI / n).toFloat() * r * 0.55f
        }
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        val dark = RTheme.mix(color, Color.BLACK, 0.55f)
        val light = RTheme.mix(color, Color.WHITE, 0.55f)
        for (i in 0 until n) {
            val j = (i + 1) % n
            val shine = 0.5f + 0.5f * sin(t * 1.6f + i * 0.85f)
            // বাইরের কোণা-ত্রিভুজ
            path.reset(); path.moveTo(ox[i], oy[i]); path.lineTo(ox[j], oy[j]); path.lineTo(ix[i], iy[i]); path.close()
            p.color = RTheme.mix(dark, light, shine * 0.8f)
            c.drawPath(path, p)
            // পাশের ত্রিভুজ
            path.reset(); path.moveTo(ox[j], oy[j]); path.lineTo(ix[j], iy[j]); path.lineTo(ix[i], iy[i]); path.close()
            p.color = RTheme.mix(dark, color, 0.35f + 0.5f * (1f - shine))
            c.drawPath(path, p)
        }
        // টেবিল
        path.reset()
        for (i in 0 until n) { if (i == 0) path.moveTo(ix[i], iy[i]) else path.lineTo(ix[i], iy[i]) }
        path.close()
        p.shader = RadialGradient(cx, cy, r * 0.55f, RTheme.mix(color, Color.WHITE, 0.8f), color, Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        p.shader = null
        // ফ্যাসেটের ধার
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(1f, r * 0.02f)
        p.color = RTheme.alpha(Color.WHITE, 0.45f)
        c.drawPath(path, p)
        // ঝলক
        val g = abs(sin(t * 0.9f))
        p.style = Paint.Style.FILL
        p.color = RTheme.alpha(Color.WHITE, 0.25f + 0.5f * g * (0.4f + energy))
        c.drawCircle(cx - r * 0.18f, cy - r * 0.2f, r * 0.08f, p)
    }
}
