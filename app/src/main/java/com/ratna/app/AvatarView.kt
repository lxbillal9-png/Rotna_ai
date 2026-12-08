package com.ratna.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** রত্নার অ্যানিমেটেড মেয়ে-চরিত্র: পলক, নিঃশ্বাস, ঠোঁট নড়া, রঙিন আভা। */
class AvatarView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    @Volatile var state = State.IDLE
    @Volatile var level = 0f

    private var mouth = 0f
    private var nextBlink = 2.5f
    private var blinkStart = -1f
    private val t0 = System.nanoTime()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    private fun c(h: String) = Color.parseColor(h)
    private fun fill(col: Int, a: Int = 255) { p.style = Paint.Style.FILL; p.color = col; p.alpha = a }
    private fun stroke(col: Int, w: Float, a: Int = 255) {
        p.style = Paint.Style.STROKE; p.color = col; p.strokeWidth = w
        p.strokeCap = Paint.Cap.ROUND; p.alpha = a
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h * 0.46f
        val cx = w / 2f
        val cy = h * 0.47f
        val t = (System.nanoTime() - t0) / 1e9f
        val st = state

        // ---- অবস্থা অনুযায়ী হিসাব ----
        val target = if (st == State.SPEAKING) level.coerceIn(0f, 1f) else 0f
        mouth += (target - mouth) * 0.45f

        if (blinkStart < 0f && t > nextBlink) blinkStart = t
        var close = 0f
        if (blinkStart >= 0f) {
            val x = (t - blinkStart) / 0.18f
            if (x >= 1f) { blinkStart = -1f; nextBlink = t + 2f + Random.nextFloat() * 3f }
            else close = sin(x * PI.toFloat())
        }

        val glow = when (st) {
            State.IDLE -> c("#B388FF")
            State.LISTENING -> c("#64FFDA")
            State.THINKING -> c("#FFD54F")
            State.SPEAKING -> c("#FF80AB")
        }

        // ---- আভা ----
        val pulse = if (st == State.SPEAKING) 0.12f * mouth else 0.02f * sin(t * 1.6f)
        for (i in 3 downTo 0) {
            fill(glow, 26)
            cv.drawCircle(cx, cy, r * (0.95f + i * 0.08f + pulse), p)
        }
        if (st == State.LISTENING) {
            for (k in 0..2) {
                val ph = ((t * 0.8f) + k / 3f) % 1f
                stroke(glow, r * 0.02f, ((1f - ph) * 130).toInt())
                cv.drawCircle(cx, cy, r * (0.95f + 0.55f * ph), p)
            }
        }
        if (st == State.THINKING) {
            for (k in 0..2) {
                val a = t * 3f + k * 2.094f
                fill(glow, 230)
                cv.drawCircle(cx + cos(a) * r * 1.0f, cy + sin(a) * r * 0.25f - r * 0.62f, r * 0.045f, p)
            }
        }

        // ---- শরীর দোলা ----
        val dy = sin(t * 1.6f) * r * 0.015f
        val tilt = if (st == State.SPEAKING) sin(t * 2.2f) * 2.2f else sin(t * 0.8f) * 1.0f
        cv.save()
        cv.rotate(tilt, cx, cy + r * 0.6f)
        cv.translate(0f, dy)

        // পেছনের চুল
        fill(c("#3B2358"))
        rect.set(cx - 0.53f * r, cy - 0.52f * r, cx + 0.53f * r, cy + 0.85f * r)
        cv.drawRoundRect(rect, 0.4f * r, 0.4f * r, p)

        // গলা
        fill(c("#F5CDB4"))
        rect.set(cx - 0.1f * r, cy + 0.3f * r, cx + 0.1f * r, cy + 0.7f * r)
        cv.drawRoundRect(rect, 0.05f * r, 0.05f * r, p)

        // পোশাক
        fill(c("#FF8FB8"))
        rect.set(cx - 0.78f * r, cy + 0.58f * r, cx + 0.78f * r, cy + 1.7f * r)
        cv.drawOval(rect, p)
        fill(c("#F5CDB4"))
        rect.set(cx - 0.17f * r, cy + 0.54f * r, cx + 0.17f * r, cy + 0.82f * r)
        cv.drawOval(rect, p)

        // মুখমণ্ডল
        fill(c("#FFE0CC"))
        rect.set(cx - 0.38f * r, cy - 0.42f * r, cx + 0.38f * r, cy + 0.42f * r)
        cv.drawOval(rect, p)

        // গালের লালচে ভাব
        fill(c("#FF8A9B"), (90 + 80 * mouth).toInt().coerceAtMost(180))
        cv.drawCircle(cx - 0.24f * r, cy + 0.14f * r, 0.07f * r, p)
        cv.drawCircle(cx + 0.24f * r, cy + 0.14f * r, 0.07f * r, p)

        // চোখ ও ভুরু
        val lookX = if (st == State.THINKING) 0.02f * r else 0f
        val lookY = if (st == State.THINKING) -0.025f * r else 0f
        val raise = if (st == State.LISTENING) 0.035f * r else 0.01f * r * mouth
        for (side in intArrayOf(-1, 1)) {
            val ex = cx + side * 0.16f * r
            val ey = cy - 0.02f * r
            eye(cv, ex, ey, r, close, lookX, lookY, side.toFloat())
            val by = ey - 0.14f * r - raise
            stroke(c("#4A2C6E"), 0.016f * r)
            path.reset()
            path.moveTo(ex - 0.065f * r, by + 0.012f * r)
            path.quadTo(ex, by - 0.03f * r, ex + 0.065f * r, by + 0.012f * r)
            cv.drawPath(path, p)
        }

        // নাক
        stroke(c("#E9B8A0"), 0.012f * r)
        rect.set(cx - 0.015f * r, cy + 0.08f * r, cx + 0.015f * r, cy + 0.115f * r)
        cv.drawArc(rect, 0f, 180f, false, p)

        // মুখ
        val my = cy + 0.215f * r
        if (mouth < 0.08f) {
            stroke(c("#D6456B"), 0.017f * r)
            rect.set(cx - 0.075f * r, my - 0.03f * r, cx + 0.075f * r, my + 0.05f * r)
            cv.drawArc(rect, 20f, 140f, false, p)
        } else {
            val halfW = 0.045f * r + 0.035f * r * mouth
            val hgt = 0.02f * r + 0.10f * r * mouth
            fill(c("#B02A4F"))
            rect.set(cx - halfW, my, cx + halfW, my + hgt)
            cv.drawOval(rect, p)
            if (mouth > 0.3f) {
                fill(c("#FF8FA3"))
                rect.set(cx - 0.03f * r, my + hgt - 0.05f * r * min(1f, mouth * 1.5f), cx + 0.03f * r, my + hgt)
                cv.drawOval(rect, p)
            }
        }

        // সামনের চুল ও ববি
        fill(c("#4A2C6E"))
        path.reset()
        path.moveTo(cx - 0.41f * r, cy - 0.02f * r)
        path.quadTo(cx - 0.47f * r, cy - 0.56f * r, cx, cy - 0.56f * r)
        path.quadTo(cx + 0.47f * r, cy - 0.56f * r, cx + 0.41f * r, cy - 0.02f * r)
        path.quadTo(cx + 0.36f * r, cy - 0.27f * r, cx + 0.2f * r, cy - 0.17f * r)
        path.quadTo(cx + 0.08f * r, cy - 0.3f * r, cx - 0.06f * r, cy - 0.17f * r)
        path.quadTo(cx - 0.16f * r, cy - 0.3f * r, cx - 0.24f * r, cy - 0.14f * r)
        path.quadTo(cx - 0.36f * r, cy - 0.27f * r, cx - 0.41f * r, cy - 0.02f * r)
        path.close()
        cv.drawPath(path, p)
        stroke(c("#7E5AA8"), 0.012f * r, 160)
        path.reset()
        path.moveTo(cx - 0.25f * r, cy - 0.44f * r)
        path.quadTo(cx - 0.05f * r, cy - 0.5f * r, cx + 0.12f * r, cy - 0.46f * r)
        cv.drawPath(path, p)

        // পাশের চুলের গোছা
        fill(c("#4A2C6E"))
        rect.set(cx - 0.45f * r, cy - 0.12f * r, cx - 0.34f * r, cy + 0.6f * r)
        cv.drawRoundRect(rect, 0.06f * r, 0.06f * r, p)
        rect.set(cx + 0.34f * r, cy - 0.12f * r, cx + 0.45f * r, cy + 0.6f * r)
        cv.drawRoundRect(rect, 0.06f * r, 0.06f * r, p)

        // ফিতা
        fill(c("#FF6FA5"))
        rect.set(cx + 0.17f * r, cy - 0.55f * r, cx + 0.31f * r, cy - 0.43f * r)
        cv.drawOval(rect, p)
        rect.set(cx + 0.31f * r, cy - 0.58f * r, cx + 0.45f * r, cy - 0.46f * r)
        cv.drawOval(rect, p)
        fill(c("#FFD1E3"))
        cv.drawCircle(cx + 0.31f * r, cy - 0.505f * r, 0.03f * r, p)

        cv.restore()
    }

    private fun eye(cv: Canvas, ex: Float, ey: Float, r: Float, close: Float, ox: Float, oy: Float, side: Float) {
        if (close > 0.85f) {
            stroke(c("#2B1B3D"), 0.018f * r)
            rect.set(ex - 0.06f * r, ey - 0.03f * r, ex + 0.06f * r, ey + 0.03f * r)
            cv.drawArc(rect, 0f, 180f, false, p)
            return
        }
        val ew = 0.068f * r
        val eh = 0.105f * r * (1f - 0.9f * close)
        fill(c("#2B1B3D"))
        rect.set(ex - ew, ey - eh, ex + ew, ey + eh)
        cv.drawOval(rect, p)
        fill(c("#8E6BD1"))
        rect.set(ex - ew * 0.8f + ox, ey - eh * 0.15f + oy, ex + ew * 0.8f + ox, ey + eh * 0.95f + oy)
        cv.drawOval(rect, p)
        fill(c("#FFFFFF"))
        cv.drawCircle(ex - ew * 0.3f + ox, ey - eh * 0.45f + oy, ew * 0.32f, p)
        cv.drawCircle(ex + ew * 0.35f + ox, ey + eh * 0.35f + oy, ew * 0.16f, p)
        // পাপড়ি
        stroke(c("#2B1B3D"), 0.014f * r)
        cv.drawLine(ex + side * ew * 0.9f, ey - eh * 0.7f, ex + side * ew * 1.5f, ey - eh * 0.95f, p)
    }
}
