package com.ratna.app

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import androidx.core.graphics.PathParser
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * রত্নার জীবন্ত মুখ: কথার তালে ঠোঁট নড়ে, চোখ পিটপিট করে, মাথা হালকা দোলে,
 * আর আবেগ অনুযায়ী (হাসি, দুঃখ, কান্না, অবাক, রাগ, ভালোবাসা, দুশ্চিন্তা, ভাবনা) মুখের ভাব বদলায়।
 */
class AvatarFace {

    private class P(val path: Path, val s: AvatarArt.S)

    private fun build(l: List<AvatarArt.S>) = l.map { P(PathParser.createPathFromPathData(it.d), it) }

    private val hairBack = build(AvatarArt.hairBack)
    private val body = build(AvatarArt.body)
    private val face = build(AvatarArt.face)
    private val hairFront = build(AvatarArt.hairFront)
    private val gem = build(AvatarArt.gem)
    private val nose = build(AvatarArt.nose)
    private val earrings = build(AvatarArt.earrings)
    private val headset = build(AvatarArt.headset)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmp = Path()
    private val rect = RectF()

    // বর্তমান ভাব (লক্ষ্যের দিকে ধীরে এগোয়)
    private var smile = 0.3f
    private var browRaise = 0f
    private var browTilt = 0f
    private var eyeOpen = 1f
    private var happyEyes = 0f
    private var blush = 0.25f
    private var tear = 0f
    private var mouthW = 1f
    private var round = 0f
    private var openBase = 0f
    private var lookX = 0f
    private var lookY = 0f

    private var open = 0f
    private var blink = 1f
    private var blinkT = -1f
    private var nextBlink = 2.5f
    private var tt = 0f

    private fun effectiveEmotion(phase: RatnaState.Phase): Emotion {
        val age = SystemClock.elapsedRealtime() - RatnaState.emotionAt
        val live = phase == RatnaState.Phase.SPEAKING || phase == RatnaState.Phase.LISTENING || phase == RatnaState.Phase.THINKING
        if (live && age < 7000) return RatnaState.emotion
        return if (phase == RatnaState.Phase.THINKING) Emotion.THINK else Emotion.NEUTRAL
    }

    private fun ease(cur: Float, tgt: Float, k: Float) = cur + (tgt - cur) * k

    private fun updatePose(e: Emotion, phase: RatnaState.Phase, dt: Float) {
        // लक्ष्य: smile, browRaise, browTilt, eyeOpen, happyEyes, blush, tear, mouthW, round, openBase, lookX, lookY
        var tSmile = 0.3f; var tRaise = 0f; var tTilt = 0f; var tEye = 1f; var tHappy = 0f
        var tBlush = 0.25f; var tTear = 0f; var tW = 1f; var tRound = 0f; var tOpen = 0f
        var tLx = 0f; var tLy = 0f
        when (e) {
            Emotion.NEUTRAL -> { if (phase == RatnaState.Phase.LISTENING) { tSmile = 0.45f; tRaise = 0.15f } }
            Emotion.HAPPY -> { tSmile = 0.95f; tRaise = 0.25f; tBlush = 0.65f }
            Emotion.LAUGH -> { tSmile = 1f; tRaise = 0.4f; tHappy = 1f; tBlush = 0.85f; tW = 1.25f; tOpen = 0.4f }
            Emotion.SAD -> { tSmile = -0.85f; tTilt = 0.9f; tEye = 0.8f; tBlush = 0f; tW = 0.85f; tLy = 0.4f }
            Emotion.CRY -> { tSmile = -0.9f; tTilt = 1f; tEye = 0.7f; tBlush = 0.3f; tTear = 1f; tW = 0.9f; tOpen = 0.25f; tLy = 0.4f }
            Emotion.SURPRISED -> { tSmile = 0f; tRaise = 1f; tEye = 1.3f; tRound = 1f; tW = 0.7f; tBlush = 0.15f }
            Emotion.ANGRY -> { tSmile = -0.4f; tRaise = -0.2f; tTilt = -0.9f; tEye = 0.85f; tBlush = 0f; tW = 0.95f }
            Emotion.LOVE -> { tSmile = 0.85f; tRaise = 0.1f; tHappy = 0.55f; tBlush = 1f }
            Emotion.WORRY -> { tSmile = -0.3f; tRaise = 0.5f; tTilt = 0.7f; tEye = 1.08f; tBlush = 0.1f }
            Emotion.THINK -> { tSmile = 0.05f; tRaise = 0.45f; tEye = 0.95f; tLx = 0.7f; tLy = -0.8f }
        }
        val k = min(1f, dt * 6f)
        smile = ease(smile, tSmile, k); browRaise = ease(browRaise, tRaise, k); browTilt = ease(browTilt, tTilt, k)
        eyeOpen = ease(eyeOpen, tEye, k); happyEyes = ease(happyEyes, tHappy, k); blush = ease(blush, tBlush, k)
        tear = ease(tear, tTear, k); mouthW = ease(mouthW, tW, k); round = ease(round, tRound, k)
        openBase = ease(openBase, tOpen, k); lookX = ease(lookX, tLx, k); lookY = ease(lookY, tLy, k)
    }

    private fun fillList(c: Canvas, l: List<P>) {
        for (p in l) {
            paint.reset(); paint.isAntiAlias = true
            paint.color = p.s.color
            paint.alpha = (p.s.alpha * 255f).toInt().coerceIn(0, 255)
            if (p.s.stroke > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = p.s.stroke
                paint.strokeCap = Paint.Cap.ROUND
            } else paint.style = Paint.Style.FILL
            c.drawPath(p.path, paint)
        }
    }

    private fun fillStyle(color: Int, alpha: Float) {
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.FILL
        paint.color = color; paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
    }

    private fun strokeStyle(color: Int, w: Float, alpha: Float = 1f) {
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND; paint.strokeWidth = w
        paint.color = color; paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
    }

    /** (cx, cy) কেন্দ্রে ar ব্যাসার্ধের গোল ফ্রেমে মেয়েটিকে আঁকে। */
    fun draw(c: Canvas, cx: Float, cy: Float, ar: Float, dt: Float, level: Float, phase: RatnaState.Phase) {
        tt += dt
        val speaking = phase == RatnaState.Phase.SPEAKING
        updatePose(effectiveEmotion(phase), phase, dt)

        // ঠোঁট-নড়া: কণ্ঠের জোর + হালকা কাঁপুনি
        val tgtOpen = if (speaking) min(1f, level * 1.9f + 0.12f * abs(sin(tt * 13f))) else 0f
        open = ease(open, tgtOpen, min(1f, dt * 18f))

        // পিটপিট
        if (blinkT < 0f) {
            nextBlink -= dt
            if (nextBlink <= 0f) { blinkT = 0f; nextBlink = 2f + (abs(sin(tt * 3.7f)) * 3f) }
        } else {
            blinkT += dt
            val x = blinkT / 0.16f
            blink = if (x < 0.5f) 1f - x * 2f else min(1f, (x - 0.5f) * 2f)
            if (x >= 1f) { blinkT = -1f; blink = 1f }
        }
        if (blinkT < 0f) blink = 1f

        c.save()
        tmp.reset(); tmp.addCircle(cx, cy, ar, Path.Direction.CW)
        c.clipPath(tmp)
        paint.reset(); paint.isAntiAlias = true
        paint.shader = LinearGradient(cx - ar, cy - ar, cx + ar, cy + ar, 0xFF3B0F5C.toInt(), 0xFF0A0614.toInt(), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, ar, paint)
        paint.shader = null

        val sc = 2f * ar / 66f
        c.translate(cx, cy); c.scale(sc, sc); c.translate(-54f, -54f)

        val energy = if (speaking) open else 0f
        val sway = sin(tt * 0.9f) * 1.1f + sin(tt * 5.2f) * 1.5f * energy
        val bob = sin(tt * 1.6f) * 0.35f + sin(tt * 9f) * 0.5f * energy

        c.save(); c.translate(0f, bob); c.rotate(sway, 54f, 70f)
        fillList(c, hairBack)
        c.restore()

        fillList(c, body)

        c.save(); c.translate(0f, bob); c.rotate(sway, 54f, 70f)
        fillList(c, face)
        fillList(c, hairFront)
        fillList(c, gem)
        fillList(c, nose)
        fillList(c, earrings)
        features(c)
        fillList(c, headset)
        c.restore()

        c.restore()
    }

    private fun features(c: Canvas) {
        val ink = 0xFF2A1220.toInt()

        // গালে লালচে ভাব
        fillStyle(0xFFFF7FA6.toInt(), 0.10f + 0.45f * blush)
        rect.set(39.9f, 56.8f, 47.1f, 61.2f); c.drawOval(rect, paint)
        rect.set(60.9f, 56.8f, 68.1f, 61.2f); c.drawOval(rect, paint)

        // ভুরু
        val raise = browRaise * 2.4f
        val by = 47f - raise
        brow(c, 42.5f, 50.5f, by + browTilt * 1.0f, by - browTilt * 1.9f, ink)
        brow(c, 65.5f, 57.5f, by + browTilt * 1.0f, by - browTilt * 1.9f, ink)

        // চোখ
        eye(c, 46.5f)
        eye(c, 61.5f)

        // চোখের জল
        if (tear > 0.05f) {
            for (k in 0..1) {
                val ex = if (k == 0) 45.2f else 62.8f
                val ph = ((tt * 5f + k * 3.5f) % 9f)
                val ty = 55.5f + ph
                fillStyle(0xFF8FD3FF.toInt(), tear * (1f - ph / 9f) * 0.9f)
                rect.set(ex - 0.9f, ty - 1.4f, ex + 0.9f, ty + 1.4f); c.drawOval(rect, paint)
            }
        }

        mouth(c)
    }

    private fun brow(c: Canvas, ox: Float, ix: Float, oy: Float, iy: Float, color: Int) {
        tmp.reset()
        tmp.moveTo(ox, oy)
        tmp.quadTo((ox + ix) / 2f, min(oy, iy) - 1.2f, ix, iy)
        strokeStyle(color, 1.2f)
        c.drawPath(tmp, paint)
    }

    private fun eye(c: Canvas, ex: Float) {
        val ry = max(0.15f, 3.3f * eyeOpen * blink)
        val vis = 1f - happyEyes
        if (vis > 0.02f) {
            fillStyle(0xFFFFFFFF.toInt(), vis)
            rect.set(ex - 3f, 52f - ry, ex + 3f, 52f + ry); c.drawOval(rect, paint)
            val ix = ex + 0.3f + lookX * 0.9f
            val iy = 52.3f + lookY * 0.9f
            val iry = min(2.5f, ry * 0.8f)
            fillStyle(0xFF3B1A2E.toInt(), vis)
            rect.set(ix - 2.2f, iy - iry, ix + 2.2f, iy + iry); c.drawOval(rect, paint)
            fillStyle(0xFF120610.toInt(), vis)
            rect.set(ix - 1f, iy - min(1.1f, iry * 0.5f), ix + 1f, iy + min(1.1f, iry * 0.5f)); c.drawOval(rect, paint)
            if (blink > 0.6f) {
                fillStyle(0xFFFFFFFF.toInt(), vis)
                rect.set(ix + 0.1f, iy - 1.4f, ix + 1.5f, iy - 0.1f); c.drawOval(rect, paint)
            }
            // উপরের পাতা/কাজল
            tmp.reset()
            tmp.moveTo(ex - 3.9f, 51.5f)
            tmp.quadTo(ex, 52f - ry * 1.9f - 0.4f, ex + 3.9f, 51.5f)
            strokeStyle(0xFF120610.toInt(), 1.3f, vis)
            c.drawPath(tmp, paint)
        }
        if (happyEyes > 0.02f) {
            // হাসিখুশি "^" চোখ
            tmp.reset()
            tmp.moveTo(ex - 3.2f, 53f)
            tmp.quadTo(ex, 48.4f, ex + 3.2f, 53f)
            strokeStyle(0xFF120610.toInt(), 1.5f, happyEyes)
            c.drawPath(tmp, paint)
        }
    }

    private fun mouth(c: Canvas) {
        val y0 = 64.3f
        val mo = max(max(open, openBase), round * 0.55f).coerceIn(0f, 1f)
        val w = 4.9f * mouthW * (1f - round) + 2.5f * round
        val cornerY = y0 - smile * 2.0f * (1f - round)
        val topMid = y0 - 0.2f - mo * 0.4f
        val botMid = y0 + 0.9f + mo * 5.4f + max(0f, smile) * 1.0f * (1f - round) + round * 1.2f
        tmp.reset()
        tmp.moveTo(54f - w, cornerY)
        tmp.quadTo(54f, 2f * topMid - cornerY, 54f + w, cornerY)
        tmp.quadTo(54f, 2f * botMid - cornerY, 54f - w, cornerY)
        tmp.close()
        fillStyle(if (mo > 0.18f) 0xFF5A0A25.toInt() else 0xFFD40F58.toInt(), 1f)
        c.drawPath(tmp, paint)
        if (mo > 0.3f) {
            // দাঁত
            fillStyle(0xFFFFFFFF.toInt(), min(1f, (mo - 0.3f) * 3f))
            rect.set(54f - w * 0.55f, topMid + 0.25f, 54f + w * 0.55f, topMid + 0.25f + min(1.7f, mo * 2f))
            c.drawRoundRect(rect, 0.6f, 0.6f, paint)
        }
        strokeStyle(0xFFB80C4E.toInt(), 0.8f, 0.9f)
        c.drawPath(tmp, paint)
    }
}
