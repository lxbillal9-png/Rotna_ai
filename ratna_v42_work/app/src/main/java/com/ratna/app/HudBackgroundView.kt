package com.ratna.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin

/** হালকা HUD পটভূমি: গ্রেডিয়েন্ট, গ্রিড, ভাসমান ধুলো-কণা ও স্ক্যান-লাইন। */
class HudBackgroundView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    private var pal = RTheme.current(ctx)

    /** হোম স্ক্রিনের নিয়ন প্যালেট বসানোর জন্য (অন্য ব্যবহারে অপরিবর্তিত) */
    fun usePalette(p: RTheme.Palette) { pal = p; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val px = FloatArray(32) { Math.random().toFloat() }
    private val py = FloatArray(32) { Math.random().toFloat() }
    private val ps = FloatArray(32) { 0.02f + Math.random().toFloat() * 0.05f }
    private var t = 0f
    private var last = 0L

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); postInvalidateOnAnimation() }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now; t += dt
        val w = width.toFloat(); val h = height.toFloat()
        p.shader = LinearGradient(0f, 0f, 0f, h, pal.bg1, pal.bg2, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.strokeWidth = 1f
        p.color = RTheme.alpha(pal.accent2, 0.05f)
        val step = Ui.dpf(context, 40f)
        var x = 0f
        while (x < w) { c.drawLine(x, 0f, x, h, p); x += step }
        var y = 0f
        while (y < h) { c.drawLine(0f, y, w, y, p); y += step }
        val sy = ((t * 0.12f) % 1f) * h
        p.color = RTheme.alpha(pal.accent2, 0.07f)
        p.strokeWidth = Ui.dpf(context, 2f)
        c.drawLine(0f, sy, w, sy, p)
        for (i in px.indices) {
            py[i] -= ps[i] * dt
            if (py[i] < 0f) { py[i] = 1f; px[i] = Math.random().toFloat() }
            val a = 0.15f + 0.25f * (0.5f + 0.5f * sin(t + i))
            p.color = RTheme.alpha(if (i % 3 == 0) pal.accent else pal.accent2, a)
            c.drawCircle(px[i] * w, py[i] * h, Ui.dpf(context, 1.6f), p)
        }
        postInvalidateOnAnimation()
    }
}
