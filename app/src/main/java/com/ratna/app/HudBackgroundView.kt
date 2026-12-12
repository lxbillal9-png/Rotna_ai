package com.ratna.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin

/** নিয়ন HUD পটভূমি: গাঢ় নীল-কালো গ্রেডিয়েন্ট, সায়ান/পার্পল আভা, গ্রিড, ভাসমান কণা ও ধীর স্ক্যান-লাইন। */
class HudBackgroundView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val px = FloatArray(36) { Math.random().toFloat() }
    private val py = FloatArray(36) { Math.random().toFloat() }
    private val ps = FloatArray(36) { 0.02f + Math.random().toFloat() * 0.05f }
    private var t = 0f
    private var last = 0L
    private var bg: Shader? = null
    private var glowA: Shader? = null
    private var glowB: Shader? = null

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); postInvalidateOnAnimation() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val fw = w.toFloat(); val fh = h.toFloat()
        bg = LinearGradient(0f, 0f, 0f, fh, Neon.BG1, Neon.BG2, Shader.TileMode.CLAMP)
        val gr = maxOf(fw, fh) * 0.55f
        glowA = RadialGradient(fw * 0.12f, fh * 0.22f, gr, RTheme.alpha(Neon.CYAN, 0.10f), android.graphics.Color.TRANSPARENT, Shader.TileMode.CLAMP)
        glowB = RadialGradient(fw * 0.90f, fh * 0.80f, gr, RTheme.alpha(Neon.PURPLE, 0.12f), android.graphics.Color.TRANSPARENT, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now; t += dt
        val w = width.toFloat(); val h = height.toFloat()
        p.style = Paint.Style.FILL
        p.shader = bg
        c.drawRect(0f, 0f, w, h, p)
        p.shader = glowA
        c.drawRect(0f, 0f, w, h, p)
        p.shader = glowB
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.strokeWidth = 1f
        p.color = RTheme.alpha(Neon.CYAN, 0.045f)
        val step = Ui.dpf(context, 40f)
        var x = 0f
        while (x < w) { c.drawLine(x, 0f, x, h, p); x += step }
        var y = 0f
        while (y < h) { c.drawLine(0f, y, w, y, p); y += step }
        val sy = ((t * 0.10f) % 1f) * h
        p.color = RTheme.alpha(Neon.PURPLE, 0.06f)
        p.strokeWidth = Ui.dpf(context, 2f)
        c.drawLine(0f, sy, w, sy, p)
        for (i in px.indices) {
            py[i] -= ps[i] * dt
            if (py[i] < 0f) { py[i] = 1f; px[i] = Math.random().toFloat() }
            val a = 0.18f + 0.40f * (0.5f + 0.5f * sin(t + i))
            p.color = RTheme.alpha(if (i % 2 == 0) Neon.CYAN else Neon.PURPLE, a)
            c.drawCircle(px[i] * w, py[i] * h, Ui.dpf(context, if (i % 5 == 0) 2.2f else 1.5f), p)
        }
        postInvalidateOnAnimation()
    }
}
