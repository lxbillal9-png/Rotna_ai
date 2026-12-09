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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * রত্নার লাইভ অ্যানিমেটেড মেয়ে-চরিত্র।
 * - কথা বললে ঠোঁট কণ্ঠের সাথে নড়ে ও হাত নাড়ে
 * - আবেগ অনুযায়ী মুখ, চোখ, ভুরু, গাল, অশ্রু, হাতের ভঙ্গি বদলায়
 */
class AvatarView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    @Volatile var state = State.IDLE
    @Volatile var level = 0f
    @Volatile var emotion: Emotion = Emotion.NEUTRAL
        set(v) { field = v; emotionAt = System.nanoTime() }
    private var emotionAt = System.nanoTime()

    // মসৃণভাবে বদলানো মানগুলো
    private var mouth = 0f
    private var smile = 0.25f
    private var tilt = 0f          // ভুরু: ঋণাত্মক = দুঃখী, ধনাত্মক = রাগী
    private var raise = 0f
    private var happyE = 0f
    private var heartE = 0f
    private var wide = 0f
    private var blush = 0.2f
    private var tear = 0f
    private var openE = 1f
    private var roundM = 0f
    private var headTilt = 0f
    private var headDy = 0f
    private var gazeX = 0f
    private var gazeY = 0f
    // হাতের অবস্থান (r এর এককে, মুখের কেন্দ্র থেকে)
    private var lx = -0.62f; private var ly = 1.02f
    private var rx = 0.62f; private var ry = 1.02f
    private var elbow = 0.12f

    private var nextBlink = 2.5f
    private var blinkStart = -1f
    private var lastT = 0f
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
    private fun approach(cur: Float, target: Float, k: Float) = cur + (target - cur) * k

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = min(h * 0.46f, w * 0.40f)
        val cx = w / 2f
        val cy = h * 0.47f
        val t = (System.nanoTime() - t0) / 1e9f
        val dt = (t - lastT).coerceIn(0.001f, 0.1f)
        lastT = t
        val k = 1f - exp(-dt * 9f)
        val kFast = 1f - exp(-dt * 30f)
        val st = state

        var em = emotion
        if (st != State.SPEAKING && em != Emotion.NEUTRAL && (System.nanoTime() - emotionAt) / 1e9f > 7f) em = Emotion.NEUTRAL

        // ---- আবেগ অনুযায়ী লক্ষ্য মান ----
        var tSmile = 0.25f; var tTilt = 0f; var tRaise = 0f; var tHappy = 0f; var tHeart = 0f
        var tWide = 0f; var tBlush = 0.2f; var tTear = 0f; var tOpen = 1f; var tRound = 0f
        var tHeadTilt = 0f; var tHeadDy = 0f; var baseMouth = 0f
        var tGX = sin(t * 0.7f) * 0.012f; var tGY = 0f
        when (em) {
            Emotion.NEUTRAL -> {}
            Emotion.HAPPY -> { tSmile = 1f; tRaise = 0.3f; tHappy = 0.75f; tBlush = 0.6f; tHeadTilt = 2f }
            Emotion.LAUGH -> {
                tSmile = 1f; tRaise = 0.4f; tHappy = 1f; tBlush = 0.7f
                baseMouth = 0.35f + 0.3f * abs(sin(t * 11f)); tHeadTilt = sin(t * 9f) * 3f
            }
            Emotion.SAD -> { tSmile = -0.8f; tTilt = -1f; tRaise = -0.1f; tBlush = 0f; tOpen = 0.8f; tHeadTilt = 4f; tHeadDy = 0.03f; tGY = 0.035f }
            Emotion.CRY -> {
                tSmile = -1f; tTilt = -1.2f; tTear = 1f; tOpen = 0.6f; tBlush = 0.5f; tHeadTilt = 3f; tHeadDy = 0.04f
                tGY = 0.035f; baseMouth = 0.25f + 0.15f * abs(sin(t * 6f))
            }
            Emotion.ANGRY -> { tSmile = -0.6f; tTilt = 1f; tRaise = -0.2f; tBlush = 0.9f; tOpen = 0.85f; tHeadTilt = -2f }
            Emotion.SHY -> { tSmile = 0.55f; tTilt = -0.3f; tBlush = 1f; tHeadTilt = -5f; tGX = -0.035f; tGY = 0.03f }
            Emotion.LOVE -> { tSmile = 0.9f; tHeart = 1f; tBlush = 0.9f; tHeadTilt = 3f }
            Emotion.SURPRISED -> { tSmile = 0f; tRaise = 1f; tWide = 1f; tRound = 1f; tBlush = 0.2f; baseMouth = 0.4f }
            Emotion.WORRIED -> { tSmile = -0.3f; tTilt = -0.8f; tRaise = 0.2f; tBlush = 0.1f }
            Emotion.SLEEPY -> { tSmile = 0.1f; tOpen = 0.3f; tRaise = -0.2f; tHeadTilt = 5f; tHeadDy = 0.02f }
        }
        if (st == State.LISTENING) { tRaise += 0.25f; tSmile = max(tSmile, 0.4f); tHeadTilt += 3f }
        if (st == State.THINKING) { tGX = 0.03f; tGY = -0.035f; tRaise += 0.1f }

        smile = approach(smile, tSmile, k); tilt = approach(tilt, tTilt, k); raise = approach(raise, tRaise, k)
        happyE = approach(happyE, tHappy, k); heartE = approach(heartE, tHeart, k); wide = approach(wide, tWide, k)
        blush = approach(blush, tBlush, k); tear = approach(tear, tTear, k); openE = approach(openE, tOpen, k)
        roundM = approach(roundM, tRound, k); headTilt = approach(headTilt, tHeadTilt, k); headDy = approach(headDy, tHeadDy, k)
        gazeX = approach(gazeX, tGX, k); gazeY = approach(gazeY, tGY, k)

        // ---- মুখ খোলা ----
        val target = if (st == State.SPEAKING) {
            (level.coerceIn(0f, 1f) + if (em == Emotion.LAUGH) 0.15f * abs(sin(t * 12f)) else 0f).coerceIn(0f, 1f)
        } else baseMouth
        mouth = approach(mouth, target, kFast)

        // ---- হাতের লক্ষ্য ----
        var tLX = -0.62f + sin(t * 1.3f) * 0.01f; var tLY = 1.02f
        var tRX = 0.62f - sin(t * 1.3f) * 0.01f; var tRY = 1.02f
        var tElbow = 0.12f
        var fist = false
        val phase = ((t / 2.6f).toInt()) % 3
        when {
            st == State.THINKING -> { tRX = 0.1f; tRY = 0.46f + sin(t * 2f) * 0.01f; tElbow = -0.05f }
            em == Emotion.LAUGH -> { tRX = 0.1f + sin(t * 14f) * 0.015f; tRY = 0.3f; tElbow = -0.05f }
            em == Emotion.SAD -> { tRX = 0.2f + sin(t * 3f) * 0.03f; tRY = 0.06f + sin(t * 2f) * 0.01f; tElbow = -0.02f }
            em == Emotion.CRY -> {
                tLX = -0.2f + sin(t * 5f) * 0.02f; tLY = 0.07f; tRX = 0.2f - sin(t * 5f) * 0.02f; tRY = 0.07f; tElbow = -0.04f
            }
            em == Emotion.SHY -> {
                tLX = -0.34f; tLY = 0.22f + sin(t * 3f) * 0.015f; tRX = 0.34f; tRY = 0.22f + sin(t * 3f + 1f) * 0.015f; tElbow = 0.0f
            }
            em == Emotion.LOVE -> { tLX = -0.07f; tLY = 0.8f + sin(t * 2.4f) * 0.012f; tRX = 0.07f; tRY = tLY; tElbow = 0.0f }
            em == Emotion.WORRIED -> { tLX = -0.09f; tLY = 0.86f; tRX = 0.09f; tRY = 0.86f; tElbow = 0.02f }
            em == Emotion.SURPRISED -> { tLX = -0.5f; tLY = 0.32f + sin(t * 8f) * 0.01f; tRX = 0.5f; tRY = 0.32f + sin(t * 8f) * 0.01f; tElbow = 0.18f }
            em == Emotion.ANGRY -> {
                tLX = -0.78f; tLY = 0.92f; tRX = 0.78f; tRY = 0.92f; tElbow = 0.3f; fist = true
                tLX += sin(t * 16f) * 0.01f; tRX -= sin(t * 16f) * 0.01f
            }
            st == State.SPEAKING && em == Emotion.HAPPY && phase == 0 -> {
                tRX = 0.74f + sin(t * 7f) * 0.08f; tRY = 0.14f + sin(t * 3f) * 0.04f; tElbow = 0.2f
            }
            st == State.SPEAKING -> when (phase) {
                0 -> { tRX = 0.6f + sin(t * 3.3f) * 0.09f; tRY = 0.8f + sin(t * 4.7f) * 0.1f }
                1 -> {
                    tLX = -0.58f + sin(t * 3.1f + 1f) * 0.07f; tLY = 0.82f + sin(t * 4.1f) * 0.09f
                    tRX = 0.58f + sin(t * 3.3f) * 0.07f; tRY = 0.82f + sin(t * 4.7f + 1f) * 0.09f
                }
                else -> { tLX = -0.6f + sin(t * 3.7f) * 0.09f; tLY = 0.8f + sin(t * 4.3f) * 0.1f }
            }
        }
        val kh = 1f - exp(-dt * 7f)
        lx = approach(lx, tLX, kh); ly = approach(ly, tLY, kh)
        rx = approach(rx, tRX, kh); ry = approach(ry, tRY, kh)
        elbow = approach(elbow, tElbow, kh)

        if (blinkStart < 0f && t > nextBlink) blinkStart = t
        var close = 0f
        if (blinkStart >= 0f) {
            val x = (t - blinkStart) / 0.18f
            if (x >= 1f) { blinkStart = -1f; nextBlink = t + 2f + Random.nextFloat() * 3f }
            else close = sin(x * PI.toFloat())
        }

        val glow = when {
            st == State.LISTENING -> c("#64FFDA")
            st == State.THINKING -> c("#FFD54F")
            st == State.SPEAKING -> when (em) {
                Emotion.HAPPY, Emotion.LAUGH -> c("#FFB74D")
                Emotion.LOVE -> c("#FF4F8B")
                Emotion.SAD, Emotion.CRY, Emotion.WORRIED -> c("#5C7CFA")
                Emotion.ANGRY -> c("#FF5252")
                Emotion.SHY -> c("#FF8A9B")
                Emotion.SURPRISED -> c("#64FFDA")
                else -> c("#FF80AB")
            }
            else -> c("#B388FF")
        }

        // ---- আভা ----
        val pulse = if (st == State.SPEAKING) 0.12f * mouth else 0.02f * sin(t * 1.6f)
        for (i in 3 downTo 0) {
            fill(glow, 26)
            cv.drawCircle(cx, cy, r * (0.95f + i * 0.08f + pulse), p)
        }
        if (st == State.LISTENING) {
            for (kk in 0..2) {
                val ph = ((t * 0.8f) + kk / 3f) % 1f
                stroke(glow, r * 0.02f, ((1f - ph) * 130).toInt())
                cv.drawCircle(cx, cy, r * (0.95f + 0.55f * ph), p)
            }
        }
        if (st == State.THINKING) {
            for (kk in 0..2) {
                val a = t * 3f + kk * 2.094f
                fill(glow, 230)
                cv.drawCircle(cx + cos(a) * r * 1.0f, cy + sin(a) * r * 0.25f - r * 0.62f, r * 0.045f, p)
            }
        }

        // ---- শরীর দোলা ----
        val dy = sin(t * 1.6f) * r * 0.015f + headDy * r
        val sway = if (st == State.SPEAKING) sin(t * 2.2f) * 2.2f else sin(t * 0.8f) * 1.0f
        cv.save()
        cv.rotate(sway + headTilt, cx, cy + r * 0.6f)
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

        // গালের লালচে ভাব (রাগলে গাঢ় লাল)
        val blushCol = if (em == Emotion.ANGRY) c("#FF4A4A") else c("#FF8A9B")
        fill(blushCol, (blush * 170f).toInt().coerceIn(0, 200))
        cv.drawCircle(cx - 0.24f * r, cy + 0.14f * r, 0.07f * r + 0.015f * r * blush, p)
        cv.drawCircle(cx + 0.24f * r, cy + 0.14f * r, 0.07f * r + 0.015f * r * blush, p)

        // চোখ ও ভুরু
        val lookX = gazeX * r
        val lookY = gazeY * r
        for (side in intArrayOf(-1, 1)) {
            val ex = cx + side * 0.16f * r
            val ey = cy - 0.02f * r
            eye(cv, ex, ey, r, close, lookX, lookY, side.toFloat())

            // ভুরু
            val by = ey - 0.14f * r - raise * 0.04f * r
            val outerX = ex + side * 0.065f * r
            val innerX = ex - side * 0.065f * r
            val outerY = by - 0.02f * r * tilt
            val innerY = by + 0.045f * r * tilt
            val arch = 0.03f * r * (1f - min(1f, abs(tilt)) * 0.7f)
            stroke(c("#4A2C6E"), 0.016f * r)
            path.reset()
            path.moveTo(outerX, outerY)
            path.quadTo((outerX + innerX) / 2f, (outerY + innerY) / 2f - arch, innerX, innerY)
            cv.drawPath(path, p)
        }

        // অশ্রু
        if (tear > 0.05f) {
            for (side in intArrayOf(-1, 1)) {
                val ph = ((t * 0.9f) + if (side > 0) 0.45f else 0f) % 1f
                val tx = cx + side * 0.2f * r
                val ty = cy + 0.05f * r + ph * 0.3f * r
                fill(c("#7FD4FF"), ((1f - ph * 0.8f) * 230f * tear).toInt().coerceIn(0, 255))
                cv.drawCircle(tx, ty, 0.026f * r, p)
                path.reset()
                path.moveTo(tx - 0.022f * r, ty - 0.005f * r)
                path.lineTo(tx, ty - 0.06f * r)
                path.lineTo(tx + 0.022f * r, ty - 0.005f * r)
                path.close()
                cv.drawPath(path, p)
            }
        }

        // নাক
        stroke(c("#E9B8A0"), 0.012f * r)
        rect.set(cx - 0.015f * r, cy + 0.08f * r, cx + 0.015f * r, cy + 0.115f * r)
        cv.drawArc(rect, 0f, 180f, false, p)

        drawMouth(cv, cx, cy + 0.215f * r, r)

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

        // হাত (মুখের উপরে আঁকা হয়, তাই গাল/মুখ ঢাকতে পারে)
        arm(cv, cx, cy, r, -1f, lx, ly, fist)
        arm(cv, cx, cy, r, 1f, rx, ry, fist)

        drawExtras(cv, cx, cy, r, t, em)

        cv.restore()
    }

    private fun drawMouth(cv: Canvas, cx: Float, my: Float, r: Float) {
        val closedLike = mouth < 0.08f && roundM < 0.3f
        if (closedLike) {
            val half = 0.075f * r + 0.03f * r * max(smile, 0f)
            stroke(c("#D6456B"), 0.017f * r)
            path.reset()
            path.moveTo(cx - half, my - 0.02f * r * smile)
            path.quadTo(cx, my + 0.1f * r * smile, cx + half, my - 0.02f * r * smile)
            cv.drawPath(path, p)
            return
        }
        val halfW = (0.045f * r + 0.03f * r * mouth + 0.035f * r * max(smile, 0f)) * (1f - 0.35f * roundM)
        val hgt = 0.03f * r + 0.10f * r * mouth + 0.07f * r * roundM
        fill(c("#B02A4F"))
        rect.set(cx - halfW, my, cx + halfW, my + hgt)
        cv.drawOval(rect, p)
        if (smile > 0.5f && mouth > 0.15f) {
            fill(Color.WHITE, 235)
            rect.set(cx - halfW * 0.78f, my + hgt * 0.02f, cx + halfW * 0.78f, my + hgt * 0.34f)
            cv.drawRoundRect(rect, 0.015f * r, 0.015f * r, p)
        }
        if (mouth > 0.3f || roundM > 0.5f) {
            fill(c("#FF8FA3"))
            rect.set(cx - 0.03f * r, my + hgt - 0.05f * r * min(1f, max(mouth, roundM) * 1.5f), cx + 0.03f * r, my + hgt)
            cv.drawOval(rect, p)
        }
    }

    private fun eye(cv: Canvas, ex: Float, ey: Float, r: Float, close: Float, ox: Float, oy: Float, side: Float) {
        val ew = 0.068f * r
        if (heartE > 0.5f) {
            val beat = 1f + 0.12f * sin((System.nanoTime() - t0) / 1e9f * 6f)
            heart(cv, ex, ey, ew * 1.15f * beat, c("#FF3D7F"))
            return
        }
        if (happyE > 0.5f) {
            stroke(c("#2B1B3D"), 0.02f * r)
            rect.set(ex - 0.062f * r, ey - 0.035f * r, ex + 0.062f * r, ey + 0.045f * r)
            cv.drawArc(rect, 180f, 180f, false, p)
            return
        }
        if (close > 0.85f) {
            stroke(c("#2B1B3D"), 0.018f * r)
            rect.set(ex - 0.06f * r, ey - 0.03f * r, ex + 0.06f * r, ey + 0.03f * r)
            cv.drawArc(rect, 0f, 180f, false, p)
            return
        }
        val eh = 0.105f * r * openE * (1f + 0.35f * wide) * (1f - 0.9f * close)
        val ewi = ew * (1f + 0.15f * wide)
        fill(c("#2B1B3D"))
        rect.set(ex - ewi, ey - eh, ex + ewi, ey + eh)
        cv.drawOval(rect, p)
        fill(c("#8E6BD1"))
        rect.set(ex - ewi * 0.8f + ox, ey - eh * 0.15f + oy, ex + ewi * 0.8f + ox, ey + eh * 0.95f + oy)
        cv.drawOval(rect, p)
        fill(Color.WHITE)
        cv.drawCircle(ex - ewi * 0.3f + ox, ey - eh * 0.45f + oy, ewi * 0.32f, p)
        cv.drawCircle(ex + ewi * 0.35f + ox, ey + eh * 0.35f + oy, ewi * 0.16f, p)
        if (tear > 0.3f) { // ছলছলে চোখ
            fill(c("#BDE9FF"), (tear * 120f).toInt())
            rect.set(ex - ewi, ey + eh * 0.45f, ex + ewi, ey + eh * 1.05f)
            cv.drawOval(rect, p)
        }
        // পাপড়ি
        stroke(c("#2B1B3D"), 0.014f * r)
        cv.drawLine(ex + side * ewi * 0.9f, ey - eh * 0.7f, ex + side * ewi * 1.5f, ey - eh * 0.95f, p)
    }

    private fun heart(cv: Canvas, hx: Float, hy: Float, s: Float, col: Int, alpha: Int = 255) {
        fill(col, alpha)
        path.reset()
        path.moveTo(hx, hy + s)
        path.cubicTo(hx - 1.3f * s, hy - 0.1f * s, hx - 0.7f * s, hy - 1.0f * s, hx, hy - 0.35f * s)
        path.cubicTo(hx + 0.7f * s, hy - 1.0f * s, hx + 1.3f * s, hy - 0.1f * s, hx, hy + s)
        path.close()
        cv.drawPath(path, p)
    }

    /** কাঁধ → কনুই → কবজি, তারপর হাত */
    private fun arm(cv: Canvas, cx: Float, cy: Float, r: Float, side: Float, hxu: Float, hyu: Float, fist: Boolean) {
        val sx = cx + side * 0.52f * r
        val sy = cy + 0.74f * r
        val hx = cx + hxu * r
        val hy = cy + hyu * r
        val ex = (sx + hx) / 2f + side * elbow * r
        val ey = (sy + hy) / 2f + 0.1f * r
        stroke(c("#FF8FB8"), 0.15f * r)
        cv.drawLine(sx, sy, ex, ey, p)
        stroke(c("#FFE0CC"), 0.09f * r)
        cv.drawLine(ex, ey, hx, hy, p)
        // তালু
        fill(c("#FFE0CC"))
        rect.set(hx - 0.055f * r, hy - 0.045f * r, hx + 0.055f * r, hy + 0.07f * r)
        cv.drawOval(rect, p)
        if (fist) {
            stroke(c("#E9B8A0"), 0.012f * r)
            for (i in -1..1) cv.drawLine(hx + i * 0.028f * r, hy - 0.04f * r, hx + i * 0.028f * r, hy + 0.0f, p)
        } else {
            stroke(c("#FFE0CC"), 0.03f * r)
            for (i in -2..1) {
                val off = (i + 0.5f) * 0.028f * r
                val a = (i + 0.5f) * 0.3f
                cv.drawLine(hx + off, hy - 0.03f * r, hx + off + sin(a) * 0.07f * r, hy - 0.03f * r - cos(a) * 0.075f * r, p)
            }
            cv.drawLine(hx - side * 0.05f * r, hy + 0.0f, hx - side * 0.085f * r, hy - 0.05f * r, p)
        }
    }

    private fun drawExtras(cv: Canvas, cx: Float, cy: Float, r: Float, t: Float, em: Emotion) {
        when (em) {
            Emotion.LOVE -> for (kk in 0..2) {
                val ph = ((t * 0.5f) + kk / 3f) % 1f
                val hx = cx + (kk - 1) * 0.28f * r + sin(ph * 6.28f + kk) * 0.06f * r
                val hy = cy - 0.1f * r - ph * 0.9f * r
                heart(cv, hx, hy, 0.05f * r + 0.03f * r * ph, c("#FF4F8B"), ((1f - ph) * 220f).toInt())
            }
            Emotion.HAPPY, Emotion.LAUGH -> for (kk in 0..2) {
                val tw = (sin(t * 3f + kk * 2.1f) * 0.5f + 0.5f)
                val sx = cx + (kk - 1) * 0.62f * r
                val sy = cy - 0.35f * r - (if (kk == 1) 0.18f * r else 0f)
                stroke(c("#FFE082"), 0.014f * r, (tw * 230f).toInt())
                val s = 0.04f * r + 0.03f * r * tw
                cv.drawLine(sx - s, sy, sx + s, sy, p)
                cv.drawLine(sx, sy - s, sx, sy + s, p)
            }
            Emotion.ANGRY -> {
                val s = 0.05f * r * (1f + 0.15f * sin(t * 10f))
                val ax = cx + 0.3f * r
                val ay = cy - 0.4f * r
                stroke(c("#FF3B3B"), 0.018f * r)
                cv.drawLine(ax - s, ay - s * 0.3f, ax + s, ay - s * 0.3f, p)
                cv.drawLine(ax - s, ay + s * 0.3f, ax + s, ay + s * 0.3f, p)
                cv.drawLine(ax - s * 0.3f, ay - s, ax - s * 0.3f, ay + s, p)
                cv.drawLine(ax + s * 0.3f, ay - s, ax + s * 0.3f, ay + s, p)
            }
            Emotion.WORRIED -> {
                val bob = sin(t * 2f) * 0.01f * r
                fill(c("#7FD4FF"), 220)
                val dx = cx + 0.34f * r
                val dyy = cy - 0.28f * r + bob
                cv.drawCircle(dx, dyy + 0.03f * r, 0.026f * r, p)
                path.reset()
                path.moveTo(dx - 0.022f * r, dyy + 0.025f * r)
                path.lineTo(dx, dyy - 0.03f * r)
                path.lineTo(dx + 0.022f * r, dyy + 0.025f * r)
                path.close()
                cv.drawPath(path, p)
            }
            Emotion.SLEEPY -> for (kk in 0..1) {
                val ph = ((t * 0.35f) + kk * 0.5f) % 1f
                fill(Color.WHITE, ((1f - ph) * 220f).toInt())
                p.textSize = (0.09f + 0.07f * ph) * r
                cv.drawText("z", cx + 0.45f * r + ph * 0.15f * r, cy - 0.35f * r - ph * 0.4f * r, p)
            }
            else -> {}
        }
    }
}
