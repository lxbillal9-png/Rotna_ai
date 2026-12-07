package com.ratna.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class JarvisHudView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    enum class Mode { STANDBY, LISTENING, PROCESSING, SPEAKING }

    @Volatile var mode = Mode.STANDBY
    @Volatile var audioLevel = 0f

    private var angle = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()

    private val ticker = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6000L
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            angle = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); ticker.start() }
    override fun onDetachedFromWindow() { ticker.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val maxR = minOf(cx, cy) * 0.88f

        val primaryColor = when (mode) {
            Mode.STANDBY -> Color.parseColor("#00E5FF")
            Mode.LISTENING -> Color.parseColor("#00FFA3")
            Mode.PROCESSING -> Color.parseColor("#FFB300")
            Mode.SPEAKING -> Color.parseColor("#FF2E93")
        }

        paint.style = Paint.Style.FILL
        paint.color = primaryColor
        paint.alpha = 26
        canvas.drawCircle(cx, cy, maxR * (0.92f + audioLevel * 0.08f), paint)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = primaryColor
        paint.alpha = 210
        paint.strokeWidth = maxR * 0.045f
        val r1 = maxR * 0.78f
        oval.set(cx - r1, cy - r1, cx + r1, cy + r1)
        for (i in 0 until 4) {
            canvas.drawArc(oval, angle + i * 90f, 52f, false, paint)
        }

        paint.strokeWidth = maxR * 0.025f
        paint.alpha = 150
        val r2 = maxR * 0.62f
        oval.set(cx - r2, cy - r2, cx + r2, cy + r2)
        for (i in 0 until 6) {
            canvas.drawArc(oval, -angle * 1.4f + i * 60f, 32f, false, paint)
        }

        val r3 = maxR * 0.44f
        val bars = 24
        paint.strokeWidth = maxR * 0.02f
        paint.alpha = 230
        for (i in 0 until bars) {
            val rad = (i * (360f / bars)) * (PI / 180.0)
            val wave = if (mode == Mode.SPEAKING || mode == Mode.LISTENING) {
                (sin(angle * 0.12 + i) * 0.5 + 0.5).toFloat() * audioLevel * maxR * 0.16f
            } else {
                maxR * 0.02f
            }
            val x1 = cx + cos(rad).toFloat() * r3
            val y1 = cy + sin(rad).toFloat() * r3
            val x2 = cx + cos(rad).toFloat() * (r3 + wave + maxR * 0.03f)
            val y2 = cy + sin(rad).toFloat() * (r3 + wave + maxR * 0.03f)
            canvas.drawLine(x1, y1, x2, y2, paint)
        }

        paint.style = Paint.Style.FILL
        paint.color = primaryColor
        paint.alpha = 240
        canvas.drawCircle(cx, cy, maxR * 0.24f, paint)
        paint.color = Color.parseColor("#050B18")
        canvas.drawCircle(cx, cy, maxR * 0.14f, paint)
    }
}
