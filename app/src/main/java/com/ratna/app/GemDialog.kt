package com.ratna.app

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.ViewGroup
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
        box.addView(sv, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(ctx, 8) })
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
}
