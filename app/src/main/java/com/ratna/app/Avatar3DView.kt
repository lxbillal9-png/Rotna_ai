package com.ratna.app

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.Matrix
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.SurfaceView
import android.widget.FrameLayout
import com.google.android.filament.IndirectLight
import com.google.android.filament.Renderer
import com.google.android.filament.View as FView
import com.google.android.filament.utils.Float3
import com.google.android.filament.utils.Manipulator
import com.google.android.filament.utils.Utils
import com.google.android.filament.utils.ModelViewer
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * রত্নার আসল 3D অ্যাভাটার (Google Filament + glTF/GLB)।
 *
 * - মডেল: assets/models/ratna.glb  (না থাকলে বা লোড না হলে onFail ডাকে; অ্যাপ আগের 2D অর্ব দেখায়)
 * - মুখ: GLB-তে ARKit-নামের Morph Target (eyeBlinkLeft, jawOpen, mouthSmileLeft ...) থাকলে চলে।
 * - ঠোঁট/চোয়াল: RatnaService-এর আসল অডিও-লেভেল (RatnaState.level) থেকে — Phoneme নয়, Amplitude ভিত্তিক।
 * - হাত/শরীরের Animation: GLB-তে Animation ক্লিপ থাকলে নামের ভিত্তিতে (idle / talk / listen) চালায়।
 */
class Avatar3DView(ctx: Context) : FrameLayout(ctx) {

    var onReady: (() -> Unit)? = null
    var onFail: ((String) -> Unit)? = null
    /** লগ/ডিবাগ: মডেলে কী কী পাওয়া গেল */
    var report: String = ""
        private set

    private val surface = SurfaceView(ctx)
    private var mv: ModelViewer? = null
    private var running = false
    private var loaded = false
    private var failed = false
    private var startNs = 0L
    private var lastFrameMs = 0L

    // morph লক্ষ্য: (renderable instance, নাম→index)
    private class MorphTarget(val inst: Int, val index: Map<String, Int>, val weights: FloatArray)
    private val morphs = ArrayList<MorphTarget>()

    // মাথা নাড়ার জন্য
    private var headInst = 0
    private val headBase = FloatArray(16)
    private val headTmp = FloatArray(16)
    private val rot = FloatArray(16)
    private val rot2 = FloatArray(16)
    private var haveHead = false

    // স্ট্যাটিক মডেল (হাড়/Morph নেই) হলে পুরো মডেলের হালকা নড়াচড়া: root transform
    private var rootInst = 0
    private val rootBase = FloatArray(16)
    private var haveRoot = false

    // Animation ক্লিপ
    private var idleClip = -1
    private var talkClip = -1
    private var listenClip = -1
    private var animCount = 0

    // মুখের অবস্থা
    private var jaw = 0f
    private var smile = 0f
    private var blinkT = -1f
    private var nextBlink = 2.5f
    private var lastT = 0f
    private val cur = HashMap<String, Float>()

    init {
        surface.setZOrderMediaOverlay(true)
        surface.holder.setFormat(PixelFormat.TRANSLUCENT)
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (mv == null && !failed) setup()
        start()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    fun destroy() {
        stop()
        try { mv?.destroyModel(); mv?.engine?.destroy() } catch (_: Throwable) {}
        mv = null
    }

    fun start() {
        if (running || mv == null) return
        running = true
        Choreographer.getInstance().postFrameCallback(frame)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frame)
    }

    private fun fail(msg: String) {
        Log.e("Avatar3D", msg)
        failed = true
        stop()
        report = msg
        post { onFail?.invoke(msg) }
    }

    private fun setup() {
        try {
            val buf = try {
                context.assets.open("models/ratna.glb").use { it.readBytes() }
            } catch (e: Exception) {
                fail("assets/models/ratna.glb পাওয়া যায়নি"); return
            }
            // native লাইব্রেরি সবার আগে লোড (Manipulator.Builder-ও native ব্যবহার করে; আগে না দিলে UnsatisfiedLinkError)
            Utils.init()
            val manip = Manipulator.Builder()
                .targetPosition(0f, CAM_TARGET_Y, 0f)
                .orbitHomePosition(0f, CAM_EYE_Y, CAM_DIST)
                .viewport(1, 1)
                .build(Manipulator.Mode.ORBIT)
            val viewer = ModelViewer(surface, manipulator = manip)
            mv = viewer

            // স্বচ্ছ ব্যাকগ্রাউন্ড (নিচের নিয়ন HUD দেখা যাবে)
            viewer.view.blendMode = FView.BlendMode.TRANSLUCENT
            viewer.renderer.clearOptions = Renderer.ClearOptions().apply {
                clear = true
                clearColor = floatArrayOf(0f, 0f, 0f, 0f)
            }
            // আলো: হালকা বেগুনি-সাদা সমান পরিবেশ-আলো (IBL ফাইল ছাড়াই)
            viewer.scene.indirectLight = IndirectLight.Builder()
                .irradiance(1, floatArrayOf(1f, 0.92f, 1f))
                .intensity(AMBIENT)
                .build(viewer.engine)

            // gltfio native কোড শুধু Direct ByteBuffer নেয় (wrap() দিলে ক্র্যাশ করত)
            val direct = ByteBuffer.allocateDirect(buf.size).order(java.nio.ByteOrder.nativeOrder())
            direct.put(buf); direct.rewind()
            viewer.loadModelGlb(direct)
            viewer.transformToUnitCube(Float3(0f, 0f, 0f))
            viewer.asset?.let { a ->
                val tm = viewer.engine.transformManager
                rootInst = tm.getInstance(a.root)
                tm.getTransform(rootInst, rootBase)
                haveRoot = true
            }
            inspect(viewer)
            loaded = true
            startNs = System.nanoTime()
            post { onReady?.invoke() }
        } catch (t: Throwable) {
            fail("3D লোড ব্যর্থ: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /** মডেলে Morph Target, হাড়, Animation কী আছে খুঁজে বের করে। */
    private fun inspect(viewer: ModelViewer) {
        val asset = viewer.asset ?: return fail("GLB-তে কিছু নেই")
        val rm = viewer.engine.renderableManager
        val sb = StringBuilder()
        var total = 0
        for (e in asset.entities) {
            if (!rm.hasComponent(e)) continue
            val inst = rm.getInstance(e)
            val n = try { rm.getMorphTargetCount(inst) } catch (_: Throwable) { 0 }
            if (n <= 0) continue
            val names: Array<String>? = try {
                @Suppress("UNCHECKED_CAST")
                asset.javaClass.getMethod("getMorphTargetNames", Int::class.javaPrimitiveType)
                    .invoke(asset, e) as? Array<String>
            } catch (_: Throwable) { null }
            if (names == null || names.isEmpty()) continue
            val map = HashMap<String, Int>()
            names.forEachIndexed { i, nm -> map[nm] = i }
            morphs.add(MorphTarget(inst, map, FloatArray(n)))
            total += n
        }
        sb.append("Morph Target: ").append(if (morphs.isEmpty()) "নেই (মুখের ভাব/ঠোঁট নড়বে না)" else "${morphs.size} মেশ, মোট $total")
        // মাথার হাড়
        val head = asset.getFirstEntityByName("Head")
        if (head != 0) {
            val tm = viewer.engine.transformManager
            headInst = tm.getInstance(head)
            tm.getTransform(headInst, headBase)
            haveHead = true
        }
        sb.append("; Head হাড: ").append(if (haveHead) "আছে" else "নেই")
        // Animation ক্লিপ
        val an = viewer.animator
        animCount = an?.animationCount ?: 0
        for (i in 0 until animCount) {
            val nm = an!!.getAnimationName(i).lowercase()
            when {
                idleClip < 0 && nm.contains("idle") -> idleClip = i
                talkClip < 0 && (nm.contains("talk") || nm.contains("speak") || nm.contains("gestur")) -> talkClip = i
                listenClip < 0 && nm.contains("listen") -> listenClip = i
            }
        }
        if (idleClip < 0 && animCount > 0) idleClip = 0
        sb.append("; Animation ক্লিপ: ").append(animCount)
        report = sb.toString()
        Log.i("Avatar3D", report)
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            Choreographer.getInstance().postFrameCallback(this)
            val now = SystemClock.uptimeMillis()
            val busy = RatnaState.phase.let { it == RatnaState.Phase.SPEAKING || it == RatnaState.Phase.LISTENING || it == RatnaState.Phase.THINKING }
            // কথা/শোনার সময় ~30fps, অলস অবস্থায় ~20fps: ব্যাটারি/তাপ বাঁচাতে
            if (now - lastFrameMs < (if (busy) 30 else 40)) return
            lastFrameMs = now
            val v = mv ?: return
            if (!loaded) return
            try {
                val t = (System.nanoTime() - startNs) / 1e9f
                val dt = (t - lastT).coerceIn(0.001f, 0.1f)
                lastT = t
                update(v, t, dt)
                v.render(frameTimeNanos)
            } catch (e: Throwable) {
                fail("রেন্ডার ত্রুটি: ${e.message}")
            }
        }
    }

    private fun ease(c: Float, tgt: Float, k: Float) = c + (tgt - c) * k

    private fun update(v: ModelViewer, t: Float, dt: Float) {
        val ph = RatnaState.phase
        val speaking = ph == RatnaState.Phase.SPEAKING
        val listening = ph == RatnaState.Phase.LISTENING
        val thinking = ph == RatnaState.Phase.THINKING

        // ---- হাড়ের Animation ----
        val an = v.animator
        var clipActive = false
        if (an != null && animCount > 0) {
            val clip = when {
                speaking && talkClip >= 0 -> talkClip
                listening && listenClip >= 0 -> listenClip
                else -> idleClip
            }
            if (clip >= 0) {
                val d = an.getAnimationDuration(clip).coerceAtLeast(0.1f)
                an.applyAnimation(clip, t % d)
                an.updateBoneMatrices()
                clipActive = true
            }
        }

        // ---- আবেগ ----
        val age = SystemClock.elapsedRealtime() - RatnaState.emotionAt
        val live = speaking || listening || thinking
        val emo = if (live && age < 7000) RatnaState.emotion else if (thinking) Emotion.THINK else Emotion.NEUTRAL

        var tSmile = 0.25f; var tBrowUp = 0f; var tBrowDown = 0f; var tWide = 0f; var tFrown = 0f; var tSquint = 0f
        when (emo) {
            Emotion.HAPPY, Emotion.LOVE -> { tSmile = 0.8f; tBrowUp = 0.2f; tSquint = 0.2f }
            Emotion.LAUGH -> { tSmile = 1f; tBrowUp = 0.3f; tSquint = 0.6f }
            Emotion.SAD, Emotion.CRY -> { tSmile = 0f; tFrown = 0.8f; tBrowUp = 0.7f }
            Emotion.SURPRISED -> { tSmile = 0.1f; tBrowUp = 1f; tWide = 0.8f }
            Emotion.ANGRY -> { tSmile = 0f; tFrown = 0.4f; tBrowDown = 0.9f }
            Emotion.WORRY -> { tSmile = 0f; tFrown = 0.3f; tBrowUp = 0.8f }
            Emotion.THINK -> { tSmile = 0.1f; tBrowUp = 0.3f }
            else -> if (listening) { tSmile = 0.4f; tBrowUp = 0.15f }
        }
        smile = ease(smile, tSmile, 0.12f)

        // ---- পলক ----
        nextBlink -= dt
        if (blinkT < 0f && nextBlink <= 0f) { blinkT = 0f; nextBlink = 2.2f + Random.nextFloat() * 3.5f }
        var blink = 0f
        if (blinkT >= 0f) {
            blinkT += dt
            val p = blinkT / 0.16f
            blink = if (p < 0.5f) p * 2f else (2f - p * 2f)
            if (p >= 1f) { blinkT = -1f; blink = 0f }
        }

        // ---- ঠোঁট/চোয়াল: আসল অডিও লেভেল থেকে ----
        val lvl = if (speaking) RatnaState.level else 0f
        jaw = ease(jaw, (lvl * 1.4f).coerceIn(0f, 0.85f), if (lvl > jaw) 0.6f else 0.35f)

        val w = HashMap<String, Float>(24)
        w["eyeBlinkLeft"] = (blink * (1f - tWide * 0.5f)).coerceIn(0f, 1f)
        w["eyeBlinkRight"] = w["eyeBlinkLeft"]!!
        w["jawOpen"] = jaw
        w["mouthOpen"] = jaw * 0.5f
        w["viseme_aa"] = jaw * 0.6f
        w["mouthFunnel"] = (jaw * 0.15f)
        val sm = (smile - tFrown * 0.6f).coerceIn(0f, 1f)
        w["mouthSmileLeft"] = sm; w["mouthSmileRight"] = sm
        w["mouthFrownLeft"] = tFrown; w["mouthFrownRight"] = tFrown
        w["browInnerUp"] = tBrowUp
        w["browDownLeft"] = tBrowDown; w["browDownRight"] = tBrowDown
        w["browOuterUpLeft"] = tBrowUp * 0.5f; w["browOuterUpRight"] = tBrowUp * 0.5f
        w["eyeWideLeft"] = tWide; w["eyeWideRight"] = tWide
        w["eyeSquintLeft"] = tSquint; w["eyeSquintRight"] = tSquint
        w["cheekSquintLeft"] = tSquint * 0.6f; w["cheekSquintRight"] = tSquint * 0.6f

        // মসৃণ করে প্রয়োগ
        for ((k, tg) in w) cur[k] = ease(cur[k] ?: 0f, tg, if (k.startsWith("eyeBlink")) 0.7f else 0.25f)
        val rm = v.engine.renderableManager
        for (m in morphs) {
            java.util.Arrays.fill(m.weights, 0f)
            for ((k, x) in cur) { val i = m.index[k]; if (i != null) m.weights[i] = x }
            rm.setMorphWeights(m.inst, m.weights, 0)
        }

        // ---- মাথা: হালকা দোলা, কথা বলার সময় একটু বেশি ----
        if (haveHead && !clipActive) {
            val amp = if (speaking) 1f else if (listening) 0.6f else 0.3f
            val ry = sin(t * 0.9f) * 4f * amp + (if (speaking) sin(t * 2.3f) * 2f * lvl else 0f)
            val rx = sin(t * 0.6f + 1f) * 2.5f * amp + (if (thinking) -4f else 0f) + (if (speaking) -jaw * 3f else 0f)
            Matrix.setRotateM(rot, 0, ry, 0f, 1f, 0f)
            Matrix.setRotateM(rot2, 0, rx, 1f, 0f, 0f)
            Matrix.multiplyMM(headTmp, 0, headBase, 0, rot, 0)
            Matrix.multiplyMM(headTmp, 0, headTmp, 0, rot2, 0)
            v.engine.transformManager.setTransform(headInst, headTmp)
        }

        // ---- স্ট্যাটিক মডেল (Head হাড/Animation নেই): পুরো শরীরের শ্বাস, দোলা, কথার সময় মাথা নোয়ানো ----
        if (!haveHead && !clipActive && haveRoot) {
            val amp = if (speaking) 1f else if (listening) 0.7f else 0.35f
            val emoTilt = when (emo) {
                Emotion.HAPPY, Emotion.LOVE, Emotion.LAUGH -> 2.0f
                Emotion.SAD, Emotion.CRY -> -1.5f
                else -> 0f
            }
            val emoNod = when (emo) {
                Emotion.SAD, Emotion.CRY, Emotion.WORRY -> 2.5f
                Emotion.SURPRISED -> -2f
                else -> 0f
            }
            val ry = sin(t * 0.7f) * 3.0f * amp + (if (speaking) sin(t * 2.1f) * 1.5f * lvl else 0f)
            val rx = sin(t * 0.5f + 1f) * 1.2f * amp + (if (thinking) -2.5f else 0f) + (if (speaking) -jaw * 2.5f else 0f) + emoNod
            val rz = sin(t * 0.8f + 2f) * 1.2f * amp + emoTilt + (if (listening) 2.0f else 0f)
            val lift = sin(t * 1.6f) * 0.004f + (if (speaking) lvl * 0.012f else 0f)
            Matrix.setIdentityM(rot, 0)
            Matrix.rotateM(rot, 0, ry, 0f, 1f, 0f)
            Matrix.rotateM(rot, 0, rx, 1f, 0f, 0f)
            Matrix.rotateM(rot, 0, rz, 0f, 0f, 1f)
            rot[13] += lift
            Matrix.multiplyMM(headTmp, 0, rot, 0, rootBase, 0)
            v.engine.transformManager.setTransform(rootInst, headTmp)
        }
    }

    companion object {
        // মডেল পেলে ফ্রেমিং এখানে টিউন করুন (ইউনিট-কিউবে মডেলের উচ্চতা ≈ -1..+1)
        const val CAM_TARGET_Y = 0.55f
        const val CAM_EYE_Y = 0.60f
        const val CAM_DIST = 1.9f
        const val AMBIENT = 30000f
    }
}
