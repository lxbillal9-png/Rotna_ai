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
    private val src = android.graphics.Rect()
    private val dst = RectF()
    private val clip = Path()
    private var blinkT = -1f
    private var nextBlink = 2.2f
    private var again = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        pal = RTheme.current(context)
        last = System.nanoTime()
        postInvalidateOnAnimation()
    }

    private fun target(): Int = when (RatnaState.phase) {
        RatnaState.Phase.OFF -> RTheme.mix(pal.accent, Color.parseColor("#3A3350"), 0.6f)
        RatnaState.Phase.CONNECTING -> pal.gold
        RatnaState.Phase.LISTENING -> pal.accent2
        RatnaState.Phase.THINKING -> Color.parseColor("#B388FF")
        RatnaState.Phase.SPEAKING -> pal.accent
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
        if (R <= 0f) { postInvalidateOnAnimation(); return }

        // আভা
        p.reset(); p.isAntiAlias = true
        p.shader = RadialGradient(cx, cy, R, intArrayOf(RTheme.alpha(color, 0.35f + 0.4f * energy), RTheme.alpha(color, 0.08f), Color.TRANSPARENT),
            floatArrayOf(0.15f, 0.6f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, R, p)
        p.shader = null

        if (!mini) {
            val ar = R * 0.55f
            val e = energy.coerceIn(0f, 1f)
            val talking = ph == RatnaState.Phase.SPEAKING
            // কথা বলার সময় বাইরের দিকে ছড়ানো রেডিয়েশন-রিং (দাব-দাব)
            if (talking || e > 0.12f) {
                p.style = Paint.Style.STROKE
                for (k in 0 until 3) {
                    val f = ((t * 0.9f + k / 3f) % 1f)
                    val rr = ar * 1.12f + (R * 0.98f - ar * 1.12f) * f
                    p.strokeWidth = R * 0.012f
                    p.color = RTheme.alpha(color, (1f - f) * (0.15f + 0.6f * e))
                    canvas.drawCircle(cx, cy, rr, p)
                }
            }
            // চারদিকে ছড়ানো দাব-দাব বার (কণ্ঠের জোর অনুযায়ী)
            val bars = 72
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = R * 0.016f
            for (i in 0 until bars) {
                val a2 = Math.toRadians(i * 360.0 / bars - 90.0)
                val wob = 0.5f + 0.5f * sin(t * 9f + i * 1.3f) * cos(t * 4.3f + i * 0.41f)
                val len = R * (0.012f + 0.30f * e * (0.25f + wob))
                val r1 = ar * 1.10f
                p.color = RTheme.alpha(RTheme.mix(color, Color.WHITE, 0.25f), 0.2f + 0.7f * e)
                canvas.drawLine(cx + cos(a2).toFloat() * r1, cy + sin(a2).toFloat() * r1, cx + cos(a2).toFloat() * (r1 + len), cy + sin(a2).toFloat() * (r1 + len), p)
            }

            // চোখের পলক
            nextBlink -= dt
            if (blinkT < 0f && nextBlink <= 0f) { blinkT = 0f; nextBlink = 2.4f + kotlin.random.Random.nextFloat() * 3.2f; again = kotlin.random.Random.nextFloat() < 0.2f }
            var close = 0f
            if (blinkT >= 0f) {
                blinkT += dt
                val pr = blinkT / 0.22f
                close = if (pr < 0.5f) pr * 2f else 2f - pr * 2f
                if (pr >= 1f) { blinkT = -1f; close = 0f; if (again) { again = false; nextBlink = 0.12f } }
            }
            val bmp = (if (close > 0.8f) bmpClosed else if (close > 0.3f) bmpHalf else bmpOpen) ?: bmpOpen
            val arp = ar * (1f + 0.025f * e)   // দাব-দাব: কথার জোরে ছবির ফ্রেম সামান্য ফোলে
            if (bmp != null) {
                src.set(0, 0, bmp.width, bmp.height)
                dst.set(cx - arp, cy - arp, cx + arp, cy + arp)
                clip.reset(); clip.addCircle(cx, cy, arp, Path.Direction.CW)
                canvas.save(); canvas.clipPath(clip)
                p.reset(); p.isAntiAlias = true; p.isFilterBitmap = true
                canvas.drawBitmap(bmp, src, dst, p)
                canvas.restore()
            }
            p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE
            p.strokeWidth = R * (0.018f + 0.016f * e)
            p.color = RTheme.alpha(color, 0.95f)
            canvas.drawCircle(cx, cy, arp, p)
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
