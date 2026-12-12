package com.ratna.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** অ্যাপ ক্র্যাশ হলে শেষ কয়েকটির সংক্ষিপ্ত রেকর্ড ফাইলে রাখে (Self-Analysis-এ "Runtime Errors"-এর বাস্তব উৎস)। কিছু বাইরে পাঠায় না। */
object CrashLog {
    private const val MAX_BYTES = 24_000

    private fun file(c: Context) = File(c.filesDir, "ratna_crash.log")

    fun install(app: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val st = e.stackTrace.take(8).joinToString("\n  at ") { it.toString() }
                val entry = "[$ts] thread=${t.name} ${e.javaClass.name}: ${(e.message ?: "").take(200)}\n  at $st\n\n"
                val f = file(app)
                val old = if (f.exists()) f.readText() else ""
                f.writeText((entry + old).take(MAX_BYTES))
            } catch (_: Throwable) { }
            prev?.uncaughtException(t, e)
        }
    }

    /** সাম্প্রতিক ক্র্যাশের তালিকা (সর্বশেষ আগে) */
    fun recent(c: Context, max: Int = 3): List<String> = try {
        val f = file(c)
        if (!f.exists()) emptyList() else f.readText().split("\n\n").filter { it.isNotBlank() }.take(max)
    } catch (_: Exception) { emptyList() }

    fun clear(c: Context) { try { file(c).delete() } catch (_: Exception) { } }
}
