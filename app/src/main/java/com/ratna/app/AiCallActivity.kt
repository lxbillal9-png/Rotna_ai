package com.ratna.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.sin

/** অ্যানিমেটেড ভয়েস-তরঙ্গ */
class CallWaveView(c: Context) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C77DFF"); style = Paint.Style.FILL }
    private val bars = 25
    private val smooth = FloatArray(bars)
    /** 0 = শান্ত; 1 = জোরালো */
    @Volatile var level = 0f
    /** true হলে মাইকের বদলে কৃত্রিম ঢেউ (রত্না বলছে / ভাবছে) */
    @Volatile var synthetic = false
    private var running = false

    override fun onAttachedToWindow() { super.onAttachedToWindow(); running = true; postInvalidateOnAnimation() }
    override fun onDetachedFromWindow() { running = false; super.onDetachedFromWindow() }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val t = SystemClock.uptimeMillis() / 160.0
        val slot = w / bars
        val bw = slot * 0.55f
        for (i in 0 until bars) {
            val target = if (synthetic) (0.25f + 0.65f * abs(sin(t + i * 0.55)).toFloat()) * (0.6f + 0.4f * abs(sin(t * 0.37 + i)).toFloat())
                         else (0.06f + level * (0.4f + 0.6f * abs(sin(t * 1.3 + i * 0.8)).toFloat()))
            smooth[i] += (target - smooth[i]) * 0.3f
            val bh = (h * smooth[i]).coerceIn(h * 0.06f, h)
            val x = i * slot + (slot - bw) / 2f
            cv.drawRoundRect(RectF(x, (h - bh) / 2f, x + bw, (h + bh) / 2f), bw / 2f, bw / 2f, paint)
        }
        if (running) postInvalidateOnAnimation()
    }
}

class AiCallActivity : AppCompatActivity(), AiCallEngine.Listener {
    private val main = Handler(Looper.getMainLooper())
    private var callId = 0L
    private var callTitle = ""
    private var engine: AiCallEngine? = null
    private var answered = false
    private var finished = false
    private var answeredAt = 0L
    private var muted = false
    private var speaker = true

    private lateinit var statusTv: TextView
    private lateinit var subTv: TextView
    private lateinit var captionTv: TextView
    private lateinit var modeTv: TextView
    private lateinit var wave: CallWaveView
    private lateinit var ringRow: LinearLayout
    private lateinit var activeBox: LinearLayout
    private lateinit var typedRow: LinearLayout
    private lateinit var input: EditText
    private lateinit var muteBtn: TextView
    private lateinit var spkBtn: TextView
    private lateinit var avatar: ImageView
    private val anims = ArrayList<ObjectAnimator>()

    private val micPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> beginCall(granted) }

    private val neon = Color.parseColor("#C77DFF")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false, g: Int = Gravity.CENTER) =
        TextView(this).apply { text = s; textSize = size; setTextColor(color); gravity = g; if (bold) setTypeface(typeface, Typeface.BOLD) }

    private fun circleBtn(icon: String, label: String, fill: Int, onClick: () -> Unit): Pair<LinearLayout, TextView> {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val b = tv(icon, 26f).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill) }
            isClickable = true
            setOnClickListener { onClick() }
        }
        col.addView(b, LinearLayout.LayoutParams(dp(68), dp(68)))
        col.addView(tv(label, 12f, Color.parseColor("#D9C2FF")).apply { setPadding(0, dp(6), 0, 0) })
        return col to b
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else { window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        callId = intent.getLongExtra("id", 0L)
        callTitle = intent.getStringExtra("title").orEmpty()
        buildUi()
        handleIntent(intent, first = true)
        main.postDelayed(ringWatch, 2000)
    }

    /** রিং শেষ (মিসড/কাটা) হয়ে গেলে স্ক্রিন বন্ধ */
    private val ringWatch = object : Runnable {
        override fun run() {
            if (finished || answered) return
            if (AiCallService.ringingId != callId) {
                statusTv.text = "কলটি আর চলছে না"; ringRow.visibility = View.GONE
                main.postDelayed({ finish() }, 1200)
                return
            }
            main.postDelayed(this, 1000)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent, first = false)
    }

    private fun handleIntent(i: Intent, first: Boolean) {
        if (i.getBooleanExtra("end", false)) { endCall("user"); return }
        if (i.getBooleanExtra("answer", false) && !answered && !finished) answerCall()
        else if (first && !answered && AiCallService.ringingId != callId && callId != 0L && AiCallService.activeId != callId) {
            // কল আর বাজছে না (ধরা/কাটা/মিসড হয়ে গেছে)
            statusTv.text = "কলটি আর চলছে না"; ringRow.visibility = View.GONE
            main.postDelayed({ finish() }, 1500)
        }
    }

    private fun buildUi() {
        val root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#07000F"), Color.parseColor("#2B0B52"), Color.parseColor("#0A0014")))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(20), dp(44), dp(20), dp(24)) }
        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        modeTv = tv("", 12f, Color.WHITE, true).apply {
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#33FFFFFF")) }
        }
        col.addView(modeTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        updateMode(Net.online(this) && !Prefs.offlineMode(this))

        statusTv = tv("রত্না তোমাকে কল করছে...", 17f, Color.parseColor("#E9D5FF")).apply { setPadding(0, dp(22), 0, dp(14)) }
        col.addView(statusTv)

        val avBox = FrameLayout(this)
        val ring = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(3), neon); setColor(Color.TRANSPARENT) }
        }
        avBox.addView(ring, FrameLayout.LayoutParams(dp(210), dp(210), Gravity.CENTER))
        avatar = ImageView(this).apply {
            setImageResource(R.drawable.ratna_face); scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setOval(0, 0, v.width, v.height) } }
            setOnClickListener { engine?.interrupt() }
        }
        avBox.addView(avatar, FrameLayout.LayoutParams(dp(180), dp(180), Gravity.CENTER))
        col.addView(avBox, LinearLayout.LayoutParams(dp(230), dp(230)))
        anims.add(ObjectAnimator.ofPropertyValuesHolder(ring,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.1f), PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.1f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.3f)).apply {
            duration = 1200; repeatCount = ObjectAnimator.INFINITE; repeatMode = ObjectAnimator.REVERSE; interpolator = LinearInterpolator(); start()
        })

        col.addView(tv("রত্না", 28f, Color.WHITE, true).apply { setPadding(0, dp(10), 0, 0) })
        subTv = tv(if (callTitle.isBlank()) "এআই ভয়েস কল" else callTitle, 14f, Color.parseColor("#BFA3E8")).apply { setPadding(0, dp(2), 0, dp(10)) }
        col.addView(subTv)

        wave = CallWaveView(this)
        col.addView(wave, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(72)))

        captionTv = tv("", 15f, Color.parseColor("#F1E6FF")).apply { setPadding(dp(8), dp(10), dp(8), dp(4)); maxLines = 5 }
        col.addView(captionTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // টাইপ করে কথা (অফলাইন বাংলা STT না থাকলে ভরসা)
        typedRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE }
        input = EditText(this).apply {
            hint = "টাইপ করে বলো..."; setHintTextColor(Color.parseColor("#88FFFFFF")); setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; maxLines = 2
            background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(Color.parseColor("#26FFFFFF")) }
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val send = tv("➤", 20f).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(neon) }
            setOnClickListener { val t = input.text.toString(); if (t.isNotBlank()) { input.setText(""); engine?.submitText(t) } }
        }
        typedRow.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        typedRow.addView(send, LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(8) })
        col.addView(typedRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // ইনকামিং: কাটো / ধরো
        ringRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val dec = circleBtn("✕", "কাটো", Color.parseColor("#E5383B")) { declineCall() }
        val ans = circleBtn("✆", "ধরো", Color.parseColor("#2DC653")) { answerCall() }
        ringRow.addView(dec.first, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        ringRow.addView(ans.first, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(ringRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // চলমান: মিউট / স্পিকার / কল শেষ
        activeBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; visibility = View.GONE }
        val m = circleBtn("🎤", "মিউট", Color.parseColor("#3A2A5E")) { toggleMute() }
        muteBtn = m.second
        val s = circleBtn("🔊", "স্পিকার", Color.parseColor("#6D28D9")) { toggleSpeaker() }
        spkBtn = s.second
        val e = circleBtn("✕", "কল শেষ", Color.parseColor("#E5383B")) { endCall("user") }
        for (p in listOf(m, s, e)) activeBox.addView(p.first, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(activeBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)
    }

    private fun updateMode(online: Boolean) {
        modeTv.text = if (online) "● অনলাইন" else "● অফলাইন"
        modeTv.setTextColor(if (online) Color.parseColor("#7CFFB2") else Color.parseColor("#FFC857"))
    }

    // ---------------- ধরা / কাটা ----------------
    private fun answerCall() {
        if (answered || finished) return
        answered = true
        ringRow.visibility = View.GONE; activeBox.visibility = View.VISIBLE
        statusTv.text = "সংযুক্ত হচ্ছে..."
        AiCallService.active(this, callId)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginCall(true)
        else micPerm.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun beginCall(micGranted: Boolean) {
        if (finished) return
        answeredAt = SystemClock.elapsedRealtime()
        subTv.text = "00:00"
        main.post(tick)
        engine = AiCallEngine(applicationContext, callId, callTitle, this).also { it.start(micGranted) }
    }

    private fun declineCall() {
        if (finished) return
        finished = true
        AiCallService.decline(this)
        finish()
    }

    private fun toggleMute() {
        muted = !muted
        engine?.setMuted(muted)
        muteBtn.text = if (muted) "🔇" else "🎤"
        muteBtn.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (muted) Color.parseColor("#E5383B") else Color.parseColor("#3A2A5E")) }
    }

    private fun toggleSpeaker() {
        speaker = !speaker
        engine?.setSpeaker(speaker)
        spkBtn.text = if (speaker) "🔊" else "📱"
    }

    private fun endCall(why: String) {
        if (finished) return
        val e = engine
        if (e != null) e.end(why) else { finished = true; AiCallService.end(this); finish() }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (finished || !answered) return
            val s = (SystemClock.elapsedRealtime() - answeredAt) / 1000
            subTv.text = String.format("%02d:%02d", s / 60, s % 60)
            main.postDelayed(this, 1000)
        }
    }

    // ---------------- AiCallEngine.Listener ----------------
    override fun onState(s: AiCallEngine.State) {
        runOnUiThread {
            when (s) {
                AiCallEngine.State.SPEAKING -> { statusTv.text = "রত্না বলছে (ছবিতে ট্যাপ করলে থামবে)"; wave.synthetic = true }
                AiCallEngine.State.LISTENING -> { statusTv.text = "শুনছি..."; wave.synthetic = false }
                AiCallEngine.State.THINKING -> { statusTv.text = "ভাবছি..."; wave.synthetic = true }
                AiCallEngine.State.MUTED -> { statusTv.text = "তুমি মিউট করেছ"; wave.synthetic = false; wave.level = 0f }
                AiCallEngine.State.TYPED_ONLY -> { statusTv.text = "টাইপ করে বলো"; wave.synthetic = false; wave.level = 0f }
                else -> { }
            }
            typedRow.visibility = if (answered && s != AiCallEngine.State.ENDED) View.VISIBLE else View.GONE
        }
    }

    override fun onLevel(v: Float) { wave.level = v }
    override fun onMode(online: Boolean) { runOnUiThread { updateMode(online) } }
    override fun onCaption(who: Int, text: String) {
        runOnUiThread {
            captionTv.text = when (who) { 0 -> "তুমি: $text"; 1 -> text; else -> "ℹ $text" }
            captionTv.setTextColor(if (who == 2) Color.parseColor("#FFC857") else if (who == 0) Color.parseColor("#BFA3E8") else Color.parseColor("#F1E6FF"))
        }
    }
    override fun onEnded(why: String) {
        runOnUiThread {
            if (finished) return@runOnUiThread
            finished = true
            statusTv.text = "কল শেষ"
            AiCallService.end(this)
            main.postDelayed({ finish() }, 800)
        }
    }

    override fun onDestroy() {
        for (a in anims) a.cancel()
        main.removeCallbacksAndMessages(null)
        if (!isChangingConfigurations) {
            engine?.end("closed")
            if (!finished) { finished = true; if (!answered) AiCallService.decline(this) else AiCallService.end(this) }
        }
        super.onDestroy()
    }
}
