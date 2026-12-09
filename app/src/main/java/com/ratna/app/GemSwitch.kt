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

/** রত্ন-আকৃতির টগল সুইচ (সেটিংসের নিজস্ব থিম)। */
class GemSwitch @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var onChange: ((Boolean) -> Unit)? = null
    private var pos = 0f
    private val pal = RTheme.current(ctx)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val path = Path()

    var checked = false
        set(v) { field = v; pos = if (v) 1f else 0f; invalidate() }

    init {
        setOnClickListener {
            checked = !checked
            val from = if (checked) 0f else 1f
            val to = if (checked) 1f else 0f
            pos = from
            ValueAnimator.ofFloat(from, to).apply {
                duration = 160
                addUpdateListener { pos = it.animatedValue as Float; invalidate() }
                start()
            }
            onChange?.invoke(checked)
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(Ui.dp(context, 56), Ui.dp(context, 32))
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.style = Paint.Style.FILL
        p.color = RTheme.mix(Color.parseColor("#2A2640"), RTheme.alpha(pal.accent, 1f), pos * 0.75f)
        r.set(0f, h * 0.15f, w, h * 0.85f)
        c.drawRoundRect(r, h, h, p)
        val cx = h * 0.5f + (w - h) * pos
        val cy = h / 2f
        val k = h * 0.42f
        path.reset()
        path.moveTo(cx, cy - k); path.lineTo(cx + k, cy); path.lineTo(cx, cy + k); path.lineTo(cx - k, cy); path.close()
        p.color = if (pos > 0.5f) Color.WHITE else Color.parseColor("#9C98B5")
        c.drawPath(path, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = RTheme.alpha(pal.accent2, 0.6f * pos)
        c.drawPath(path, p)
    }
}
