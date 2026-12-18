package com.ratna.app

import android.content.Context
import android.graphics.Color

/** রত্নার রঙের থিম। accent = প্রধান রত্ন-রং, accent2 = শোনার রং। */
object RTheme {
    class Palette(
        val name: String,
        val bg1: Int, val bg2: Int,
        val accent: Int, val accent2: Int, val gold: Int
    )

    val all = listOf(
        Palette("রুবি ভল্ট", c("#07040F"), c("#1A0716"), c("#FF2D75"), c("#00E5FF"), c("#FFC857")),
        Palette("আর্ক রিঅ্যাক্টর", c("#020912"), c("#05263A"), c("#00D8FF"), c("#7CFFCB"), c("#FFFFFF")),
        Palette("এমারেল্ড", c("#020F0B"), c("#06281D"), c("#1DE9A0"), c("#B2FF59"), c("#F4E285")),
        Palette("অ্যামেথিস্ট", c("#0A0416"), c("#220A3F"), c("#B66DFF"), c("#4DD0FF"), c("#FFD1F5")),
        Palette("সোনালি", c("#0F0A02"), c("#2A1B05"), c("#FFB300"), c("#FF7043"), c("#FFF3C4"))
    )

    private fun c(s: String) = Color.parseColor(s)

    fun current(ctx: Context): Palette = all[Prefs.theme(ctx).coerceIn(all.indices)]

    fun alpha(color: Int, a: Float): Int =
        Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))

    fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        )
    }
}
