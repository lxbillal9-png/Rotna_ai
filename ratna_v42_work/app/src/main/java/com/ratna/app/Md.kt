package com.ratna.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** ছোট মার্কডাউন-রেন্ডার: কোড-ব্লক (মনোস্পেস, চেপে ধরলে কপি), **বোল্ড**, `কোড`, তালিকা। */
object Md {

    fun render(ctx: Context, text: String, color: Int): View {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val parts = text.split("```")
        parts.forEachIndexed { i, seg ->
            if (i % 2 == 1) {
                var code = seg
                val nl = code.indexOf('\n')
                if (nl in 0..20 && !code.substring(0, nl).contains(' ')) code = code.substring(nl + 1)
                code = code.trim('\n')
                val tv = TextView(ctx).apply {
                    this.text = code
                    typeface = Typeface.MONOSPACE
                    textSize = 12.5f
                    setTextColor(Color.parseColor("#E8F5E9"))
                    setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 8), Ui.dp(ctx, 10), Ui.dp(ctx, 8))
                    setOnLongClickListener {
                        copy(ctx, code)
                        Toast.makeText(ctx, "কোড কপি হয়েছে", Toast.LENGTH_SHORT).show()
                        true
                    }
                }
                val hs = HorizontalScrollView(ctx).apply {
                    isHorizontalScrollBarEnabled = false
                    background = Ui.rounded(ctx, 0xCC000000.toInt(), 10, 0x5500E5FF, 1)
                    addView(tv)
                }
                box.addView(hs, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply {
                    topMargin = Ui.dp(ctx, 4); bottomMargin = Ui.dp(ctx, 4)
                })
            } else if (seg.isNotBlank()) {
                val tv = Ui.text(ctx, "", 15f, color)
                tv.text = styled(seg)
                box.addView(tv, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            }
        }
        return box
    }

    fun copy(ctx: Context, s: String) {
        try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("রত্না", s))
        } catch (_: Exception) { }
    }

    private val bullet = Regex("^\\s*[-*]\\s+")
    private val inline = Regex("\\*\\*(.+?)\\*\\*|`([^`\\n]+)`")

    private fun styled(s: String): CharSequence {
        val t = s.trim('\n').lines().joinToString("\n") { ln ->
            var l = ln
            if (bullet.containsMatchIn(l)) l = l.replaceFirst(bullet, "• ")
            if (l.startsWith("#")) l = "**" + l.trimStart('#').trim() + "**"
            l
        }
        val sb = SpannableStringBuilder()
        var last = 0
        for (m in inline.findAll(t)) {
            sb.append(t.substring(last, m.range.first))
            val start = sb.length
            val bold = m.groups[1]
            if (bold != null) {
                sb.append(bold.value)
                sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                sb.append(m.groups[2]?.value.orEmpty())
                sb.setSpan(TypefaceSpan("monospace"), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            last = m.range.last + 1
        }
        sb.append(t.substring(last))
        return sb
    }
}
