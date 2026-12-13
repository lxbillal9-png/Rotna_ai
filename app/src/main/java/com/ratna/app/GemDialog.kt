package com.ratna.app

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.text.InputType
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** কীবোর্ডহীন নিজস্ব ডায়ালগ (তালিকা থেকে বাছা বা হ্যাঁ/না)। */
object GemDialog {

    private fun shell(ctx: Context, title: String): Pair<Dialog, LinearLayout> {
        val pal = RTheme.current(ctx)
        val d = Dialog(ctx)
        d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(ctx, RTheme.mix(pal.bg2, Color.BLACK, 0.25f), 26, RTheme.alpha(pal.accent, 0.55f), 1)
            setPadding(Ui.dp(ctx, 20), Ui.dp(ctx, 18), Ui.dp(ctx, 20), Ui.dp(ctx, 12))
        }
        box.addView(Ui.text(ctx, title, 18f, Color.WHITE, true))
        d.setContentView(box)
        d.window?.setLayout((ctx.resources.displayMetrics.widthPixels * 0.88f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        return d to box
    }

    fun choose(ctx: Context, title: String, items: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val pal = RTheme.current(ctx)
        val (d, box) = shell(ctx, title)
        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        items.forEachIndexed { i, s ->
            val on = i == selected
            val tv = Ui.text(ctx, (if (on) "◆  " else "◇  ") + s, 15f, if (on) pal.accent else Color.WHITE)
            tv.setPadding(Ui.dp(ctx, 6), Ui.dp(ctx, 13), Ui.dp(ctx, 6), Ui.dp(ctx, 13))
            tv.setOnClickListener { d.dismiss(); onPick(i) }
            list.addView(tv)
        }
        val sv = ScrollView(ctx).apply { addView(list) }
        val tall = items.size > 7
        val svH = if (tall) (ctx.resources.displayMetrics.heightPixels * 0.5f).toInt() else Ui.WRAP
        box.addView(sv, LinearLayout.LayoutParams(Ui.MATCH, svH).apply { topMargin = Ui.dp(ctx, 8) })
        if (tall && selected >= 0) sv.post { sv.scrollTo(0, maxOf(0, selected - 2) * Ui.dp(ctx, 46)) }
        val close = Ui.text(ctx, "বন্ধ", 14f, RTheme.alpha(Color.WHITE, 0.6f), false, Gravity.END)
        close.setPadding(0, Ui.dp(ctx, 12), 0, Ui.dp(ctx, 6))
        close.setOnClickListener { d.dismiss() }
        box.addView(close)
        d.show()
    }

    fun confirm(ctx: Context, title: String, msg: String, ok: String, onOk: () -> Unit) {
        val pal = RTheme.current(ctx)
        val (d, box) = shell(ctx, title)
        box.addView(Ui.text(ctx, msg, 14f, RTheme.alpha(Color.WHITE, 0.8f)).apply { setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 6)) })
        val row = LinearLayout(ctx).apply { gravity = Gravity.END }
        val no = Ui.text(ctx, "না", 15f, RTheme.alpha(Color.WHITE, 0.7f)).apply { setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 12), Ui.dp(ctx, 16), Ui.dp(ctx, 12)) }
        val yes = Ui.text(ctx, ok, 15f, pal.accent, true).apply { setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 12), Ui.dp(ctx, 8), Ui.dp(ctx, 12)) }
        no.setOnClickListener { d.dismiss() }
        yes.setOnClickListener { d.dismiss(); onOk() }
        row.addView(no); row.addView(yes)
        box.addView(row)
        d.show()
    }

    /**
     * API Key লেখার/পেস্ট করার বক্স + "যাচাই করো" বোতাম।
     * verify(কাঁচা-লেখা) { বার্তা, সফল-কিনা } — report মূল থ্রেড থেকে ডাকতে হবে।
     */
    fun keyEntry(ctx: Context, initial: String, onDismiss: () -> Unit,
                 title: String = "Gemini API Key", goLabel: String = "যাচাই করো",
                 help: String = "Key এখানে পেস্ট করুন (বক্সে চেপে ধরে) অথবা কীবোর্ড দিয়ে টাইপ করুন। তারপর \"যাচাই করো\" চাপুন।",
                 hint: String = "এখানে Key বসান",
                 verify: (String, (String, Boolean) -> Unit) -> Unit) {
        val pal = RTheme.current(ctx)
        val (d, box) = shell(ctx, title)
        box.addView(Ui.text(ctx, help,
            13f, RTheme.alpha(Color.WHITE, 0.7f)).apply { setPadding(0, Ui.dp(ctx, 8), 0, Ui.dp(ctx, 10)) })

        val et = EditText(ctx).apply {
            setText(initial)
            this.hint = hint
            setHintTextColor(RTheme.alpha(Color.WHITE, 0.35f))
            setTextColor(Color.WHITE)
            textSize = 15f
            minLines = 2; maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            background = Ui.rounded(ctx, RTheme.alpha(Color.WHITE, 0.08f), 14, RTheme.alpha(pal.accent2, 0.6f))
            setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 12), Ui.dp(ctx, 10))
        }
        box.addView(et, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val status = Ui.text(ctx, "", 13.5f, Color.WHITE).apply { setPadding(0, Ui.dp(ctx, 10), 0, 0); visibility = android.view.View.GONE }
        box.addView(status)

        val row = LinearLayout(ctx).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        val close = Ui.text(ctx, "বন্ধ", 15f, RTheme.alpha(Color.WHITE, 0.7f)).apply { setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 14), Ui.dp(ctx, 16), Ui.dp(ctx, 12)) }
        val go = Ui.text(ctx, goLabel, 15f, Color.WHITE, true, Gravity.CENTER).apply {
            setPadding(Ui.dp(ctx, 20), Ui.dp(ctx, 10), Ui.dp(ctx, 20), Ui.dp(ctx, 10))
            background = Ui.rounded(ctx, pal.accent, 20)
        }
        close.setOnClickListener { d.dismiss() }
        var done = false
        go.setOnClickListener {
            if (done) { d.dismiss(); return@setOnClickListener }
            if (!go.isEnabled) return@setOnClickListener
            go.isEnabled = false; go.alpha = 0.5f
            status.visibility = android.view.View.VISIBLE
            status.setTextColor(RTheme.alpha(Color.WHITE, 0.8f)); status.text = "যাচাই হচ্ছে…"
            verify(et.text.toString()) { msg, ok ->
                status.text = msg
                status.setTextColor(if (ok) Color.parseColor("#69F0AE") else Color.parseColor("#FF8A80"))
                go.isEnabled = true; go.alpha = 1f
                if (ok) { done = true; go.text = "সম্পন্ন" }
            }
        }
        row.addView(close); row.addView(go)
        box.addView(row, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(ctx, 10) })

        d.setOnDismissListener { onDismiss() }
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        d.show()
        et.requestFocus()
    }
}
