package com.ratna.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * লাইভ ক্যামেরায় ফেস নিবন্ধন (প্রথমবার) ও ফেস যাচাই। ছবি ফোনে সংরক্ষণ হয় না; শুধু সার্ভারে পাঠানো হয়,
 * সার্ভার এম্বেডিং (সংখ্যার ভেক্টর) এনক্রিপ্ট করে রাখে — আসল ছবি নয়।
 */
class FaceVerifyActivity : AppCompatActivity() {

    private data class Spec(val name: String, val ms: Long, val fps: Int, val text: String)

    private val main = Handler(Looper.getMainLooper())
    private val net = Executors.newSingleThreadExecutor()
    private val cam = Executors.newSingleThreadExecutor()

    private lateinit var preview: PreviewView
    private lateinit var titleTv: TextView
    private lateinit var prompt: TextView
    private lateinit var form: LinearLayout
    private lateinit var retry: Button
    private lateinit var cancel: Button
    private var provider: ProcessCameraProvider? = null

    private val frames = ArrayList<JSONObject>()
    @Volatile private var capturing = false
    @Volatile private var curIdx = 0
    @Volatile private var intervalMs = 250L
    @Volatile private var lastCap = 0L
    @Volatile private var seqStart = 0L
    @Volatile private var busy = false
    private var enrollMode = false
    private var finished = false

    private val PURPLE = Color.parseColor("#B14CFF")
    private val PINK = Color.parseColor("#FF3D9A")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildUi()
        if (!FaceConfig.isRegistered(this)) showSetupForm() else begin()
    }

    // ---------------- UI ----------------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#07040F")); setPadding(dp(20), dp(36), dp(20), dp(20))
        }
        titleTv = TextView(this).apply { textSize = 20f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; text = "ফেস যাচাই" }
        root.addView(titleTv, LinearLayout.LayoutParams(-1, -2))

        val ring = FrameLayout(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT); setStroke(dp(4), PURPLE) }
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        preview = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) { outline.setOval(0, 0, view.width, view.height) }
            }
            clipToOutline = true
        }
        ring.addView(preview, FrameLayout.LayoutParams(dp(280), dp(280)))
        root.addView(ring, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(20) })

        prompt = TextView(this).apply { textSize = 17f; setTextColor(Color.parseColor("#E8DCFF")); gravity = Gravity.CENTER; text = "" }
        root.addView(prompt, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })

        form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        root.addView(form, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        retry = styledButton("আবার চেষ্টা করুন", PINK).apply { visibility = View.GONE; setOnClickListener { visibility = View.GONE; begin() } }
        cancel = styledButton("বাতিল", Color.parseColor("#3A2A5A")).apply { setOnClickListener { finish() } }
        root.addView(retry, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(16) })
        root.addView(cancel, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        setContentView(root)
    }

    private fun styledButton(t: String, c: Int) = Button(this).apply {
        text = t; setTextColor(Color.WHITE); isAllCaps = false
        background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(c) }
    }

    private fun field(hint: String, secret: Boolean): EditText = EditText(this).apply {
        this.hint = hint; setHintTextColor(Color.parseColor("#8A7BAA")); setTextColor(Color.WHITE)
        inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setStroke(dp(1), PURPLE); setColor(Color.parseColor("#120A24")) }
        setPadding(dp(14), dp(10), dp(14), dp(10))
    }

    private fun showSetupForm() {
        titleTv.text = "প্রথমবার সেটআপ"
        prompt.text = "আপনার ব্যাকএন্ডের https ঠিকানা ও গোপন সেটআপ কোড দিন (কোডটি ফোনে সংরক্ষণ হয় না)"
        form.removeAllViews(); form.visibility = View.VISIBLE
        val url = field("https://your-space.hf.space", false)
        val code = field("সেটআপ কোড", true)
        form.addView(url, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        form.addView(code, LinearLayout.LayoutParams(-1, -2))
        val go = styledButton("নিবন্ধন করুন", PINK)
        form.addView(go, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        go.setOnClickListener {
            val u = url.text.toString().trim(); val c = code.text.toString()
            if (!FaceApi.validUrl(u)) { Toast.makeText(this, "ঠিকানা https:// দিয়ে শুরু হতে হবে", Toast.LENGTH_LONG).show(); return@setOnClickListener }
            if (c.length < 10) { Toast.makeText(this, "কোড কমপক্ষে ১০ অক্ষর", Toast.LENGTH_LONG).show(); return@setOnClickListener }
            go.isEnabled = false; prompt.text = "সংযোগ হচ্ছে..."
            net.execute {
                val r = FaceApi.register(applicationContext, u, c)
                runOnUiThread {
                    go.isEnabled = true
                    if (r.ok) { form.visibility = View.GONE; begin() } else prompt.text = r.error
                }
            }
        }
    }

    private fun setPrompt(t: String) = runOnUiThread { prompt.text = t }

    // ---------------- প্রবাহ ----------------
    private fun begin() {
        if (busy || finished) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 71); return
        }
        if (!AdminSession.online(this)) { fail("ইন্টারনেট নেই — অ্যাডমিন যাচাই অনলাইনে ছাড়া হয় না"); return }
        busy = true
        prompt.text = "প্রস্তুত হচ্ছে..."
        net.execute {
            val st = FaceApi.status(applicationContext)
            if (!st.ok) { busy = false; runOnUiThread { fail(st.error) }; return@execute }
            val enrolled = st.json?.optBoolean("enrolled", false) == true
            FaceConfig.setEnrolled(applicationContext, enrolled)
            enrollMode = !enrolled
            val ch = FaceApi.challenge(applicationContext, if (enrollMode) "enroll" else "verify")
            if (!ch.ok) { busy = false; runOnUiThread { fail(ch.error) }; return@execute }
            val id = ch.json!!.getString("challenge_id")
            val arr = ch.json.getJSONArray("actions")
            val specs = (0 until arr.length()).map {
                val o = arr.getJSONObject(it); Spec(o.getString("name"), o.getLong("ms"), o.getInt("fps"), o.optString("text_bn"))
            }
            runOnUiThread { startCamera { runSequence(id, specs) } }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 71) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) begin()
            else fail("ক্যামেরার অনুমতি ছাড়া ফেস যাচাই সম্ভব নয়। সেটিংস থেকে অনুমতি দিন।")
        }
    }

    private fun startCamera(onReady: () -> Unit) {
        titleTv.text = if (enrollMode) "অ্যাডমিন ফেস নিবন্ধন" else "ফেস যাচাই"
        val f = ProcessCameraProvider.getInstance(this)
        f.addListener({
            try {
                val p = f.get(); provider = p
                val pv = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                @Suppress("DEPRECATION")
                val an = ImageAnalysis.Builder().setTargetResolution(Size(640, 480))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                an.setAnalyzer(cam) { img -> try { onFrame(img) } catch (_: Throwable) { } finally { img.close() } }
                p.unbindAll()
                p.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, pv, an)
                onReady()
            } catch (e: Exception) {
                busy = false; fail("ক্যামেরা চালু করা যায়নি")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun onFrame(image: ImageProxy) {
        if (!capturing) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastCap < intervalMs) return
        lastCap = now
        val bmp = image.toBitmap()
        val m = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
        val rot = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        val sc = 480f / max(rot.width, rot.height)
        val small = Bitmap.createScaledBitmap(rot, (rot.width * sc).toInt().coerceAtLeast(1), (rot.height * sc).toInt().coerceAtLeast(1), true)
        val bos = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 80, bos)
        if (rot !== bmp) bmp.recycle()
        if (small !== rot) rot.recycle()
        small.recycle()
        val o = JSONObject().put("action_idx", curIdx).put("t_ms", now - seqStart).put("jpeg_b64", FaceApi.b64(bos.toByteArray()))
        synchronized(frames) { frames.add(o) }
    }

    private fun runSequence(challengeId: String, specs: List<Spec>) {
        synchronized(frames) { frames.clear() }
        setPrompt("প্রস্তুত হোন — মুখ গোলের ভেতরে রাখুন, ভালো আলোতে থাকুন")
        var t = 1800L
        main.postDelayed({ seqStart = SystemClock.elapsedRealtime() }, t)
        specs.forEachIndexed { i, s ->
            main.postDelayed({
                curIdx = i; intervalMs = (1000L / s.fps.coerceAtLeast(1)); lastCap = 0L
                setPrompt(s.text.ifEmpty { s.name }); capturing = true
            }, t)
            t += s.ms
        }
        main.postDelayed({ capturing = false; submit(challengeId) }, t + 200)
    }

    private fun submit(challengeId: String) {
        setPrompt("যাচাই হচ্ছে... একটু অপেক্ষা করুন")
        val arr = JSONArray()
        synchronized(frames) { frames.forEach { arr.put(it) }; frames.clear() }
        net.execute {
            val r = FaceApi.submit(applicationContext, enrollMode, challengeId, arr)
            busy = false
            runOnUiThread {
                if (!r.ok) { fail(r.error); return@runOnUiThread }
                val j = r.json
                if (j?.optBoolean("ok", false) != true) { fail(j?.optString("reason").orEmpty().ifEmpty { "যাচাই ব্যর্থ" }); return@runOnUiThread }
                if (enrollMode) {
                    FaceConfig.setEnrolled(applicationContext, true)
                    setPrompt("ফেস নিবন্ধিত হয়েছে। এখন যাচাই করছি...")
                    main.postDelayed({ begin() }, 900)
                } else {
                    val tok = j!!.optString("session_token")
                    if (tok.isEmpty()) { fail("সার্ভারের উত্তর ভুল"); return@runOnUiThread }
                    AdminSession.activate(applicationContext, tok, j.optLong("expires_in", 3600))
                    finished = true
                    setPrompt("সফল! অ্যাডমিন মোড চালু হয়েছে ✔")
                    main.postDelayed({ finish() }, 1300)
                }
            }
        }
    }

    private fun fail(msg: String) {
        capturing = false; busy = false
        prompt.text = msg
        retry.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        capturing = false
        main.removeCallbacksAndMessages(null)
        try { provider?.unbindAll() } catch (_: Throwable) { }
        net.shutdown(); cam.shutdown()
        super.onDestroy()
    }
}
