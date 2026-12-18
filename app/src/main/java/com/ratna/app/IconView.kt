package com.ratna.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** ফন্ট-নির্ভর ইমোজি এড়িয়ে নিজে-আঁকা আইকন। */
class IconView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    enum class Kind { GEAR, MIC, MIC_OFF, STOP, PLAY, BACK, SEND, MEMORY, SKILLS, CHARACTER }

    var kind = Kind.GEAR
        set(v) { field = v; invalidate() }
    var tint = 0xFFFFFFFF.toInt()
        set(v) { field = v; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2; val cy = h / 2
        val s = minOf(w, h) * 0.30f
        p.color = tint
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.22f
        when (kind) {
            Kind.GEAR -> {
                c.drawCircle(cx, cy, s * 0.5f, p)
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    c.drawLine(cx + cos(a).toFloat() * s * 0.8f, cy + sin(a).toFloat() * s * 0.8f,
                        cx + cos(a).toFloat() * s * 1.1f, cy + sin(a).toFloat() * s * 1.1f, p)
                }
                c.drawCircle(cx, cy, s * 0.8f, p)
            }
            Kind.MIC, Kind.MIC_OFF -> {
                r.set(cx - s * 0.38f, cy - s * 1.1f, cx + s * 0.38f, cy + s * 0.25f)
                c.drawRoundRect(r, s * 0.38f, s * 0.38f, p)
                r.set(cx - s * 0.72f, cy - s * 0.55f, cx + s * 0.72f, cy + s * 0.75f)
                c.drawArc(r, 0f, 180f, false, p)
                c.drawLine(cx, cy + s * 0.75f, cx, cy + s * 1.1f, p)
                if (kind == Kind.MIC_OFF) c.drawLine(cx - s * 1.0f, cy - s * 1.0f, cx + s * 1.0f, cy + s * 1.1f, p)
            }
            Kind.STOP -> {
                p.style = Paint.Style.FILL
                r.set(cx - s * 0.8f, cy - s * 0.8f, cx + s * 0.8f, cy + s * 0.8f)
                c.drawRoundRect(r, s * 0.25f, s * 0.25f, p)
            }
            Kind.PLAY -> {
                p.style = Paint.Style.FILL
                path.reset(); path.moveTo(cx - s * 0.5f, cy - s * 0.9f); path.lineTo(cx + s * 0.9f, cy); path.lineTo(cx - s * 0.5f, cy + s * 0.9f); path.close()
                c.drawPath(path, p)
            }
            Kind.SEND -> {
                p.style = Paint.Style.FILL
                path.reset(); path.moveTo(cx - s * 0.95f, cy - s * 0.85f); path.lineTo(cx + s * 1.0f, cy)
                path.lineTo(cx - s * 0.95f, cy + s * 0.85f); path.lineTo(cx - s * 0.45f, cy); path.close()
                c.drawPath(path, p)
            }
            Kind.MEMORY -> {
                // মস্তিষ্ক/নোড: গোল + ভেতরে সংযুক্ত বিন্দু
                c.drawCircle(cx, cy, s * 1.05f, p)
                c.drawLine(cx, cy - s * 0.55f, cx, cy + s * 0.55f, p)
                c.drawLine(cx - s * 0.55f, cy - s * 0.15f, cx, cy - s * 0.15f, p)
                c.drawLine(cx, cy + s * 0.15f, cx + s * 0.55f, cy + s * 0.15f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx - s * 0.55f, cy - s * 0.15f, s * 0.14f, p)
                c.drawCircle(cx + s * 0.55f, cy + s * 0.15f, s * 0.14f, p)
            }
            Kind.SKILLS -> {
                // খোলা বই
                path.reset()
                path.moveTo(cx, cy - s * 0.65f); path.lineTo(cx - s * 1.05f, cy - s * 0.85f)
                path.lineTo(cx - s * 1.05f, cy + s * 0.7f); path.lineTo(cx, cy + s * 0.9f)
                path.lineTo(cx + s * 1.05f, cy + s * 0.7f); path.lineTo(cx + s * 1.05f, cy - s * 0.85f)
                path.close()
                c.drawPath(path, p)
                c.drawLine(cx, cy - s * 0.65f, cx, cy + s * 0.9f, p)
            }
            Kind.CHARACTER -> {
                // মুখ + হাসি
                c.drawCircle(cx, cy, s * 1.05f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx - s * 0.38f, cy - s * 0.25f, s * 0.12f, p)
                c.drawCircle(cx + s * 0.38f, cy - s * 0.25f, s * 0.12f, p)
                p.style = Paint.Style.STROKE
                r.set(cx - s * 0.55f, cy - s * 0.2f, cx + s * 0.55f, cy + s * 0.55f)
                c.drawArc(r, 20f, 140f, false, p)
            }
            Kind.BACK -> {
                path.reset(); path.moveTo(cx + s * 0.4f, cy - s * 0.9f); path.lineTo(cx - s * 0.5f, cy); path.lineTo(cx + s * 0.4f, cy + s * 0.9f)
                c.drawPath(path, p)
            }
        }
    }
}
