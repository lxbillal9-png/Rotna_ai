package com.ratna.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.ratna.app.voice.SpeakerEngine
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * অ্যাডমিনের Voice Profile (কণ্ঠের গাণিতিক বৈশিষ্ট্য — আসল রেকর্ডিং নয়) ফোনের ব্যক্তিগত স্টোরেজে রাখে।
 * ফাইলটি Android Keystore-এর AES-GCM কী দিয়ে এনক্রিপ্ট করা; Keystore না চললে অ্যাপের ব্যক্তিগত ফোল্ডারেই (অন্য অ্যাপ পড়তে পারে না) রাখা হয়।
 * প্রথমবার অ্যাপের ভেতরের assets/admin_voice_profile.bin থেকে ডিফল্ট প্রোফাইল তোলা হয়।
 */
object VoiceProfileStore {
    private const val FILE = "admin_voice.profile"
    private const val CUSTOM_FLAG = "admin_voice.custom"
    private const val ASSET = "admin_voice_profile.bin"
    private const val ALIAS = "ratna_admin_voice_key"
    private const val TAG_PLAIN: Int = 0
    private const val TAG_AES: Int = 1

    private val lock = Any()
    @Volatile private var cached: SpeakerEngine.Model? = null

    /** বর্তমান প্রোফাইল; না থাকলে ডিফল্ট (bundled) থেকে তুলে আনে; কিছুই না পেলে null */
    fun model(ctx: Context): SpeakerEngine.Model? {
        cached?.let { return it }
        synchronized(lock) {
            cached?.let { return it }
            val app = ctx.applicationContext
            var m: SpeakerEngine.Model? = null
            val f = File(app.filesDir, FILE)
            if (f.exists()) {
                m = try { SpeakerEngine.Model.fromBytes(unwrap(f.readBytes())) } catch (_: Throwable) { null }
            }
            if (m == null) m = loadBundled(app)?.also { saveBytes(app, it.toBytes(), false) }
            cached = m
            return m
        }
    }

    fun save(ctx: Context, m: SpeakerEngine.Model) {
        synchronized(lock) {
            saveBytes(ctx.applicationContext, m.toBytes(), true)
            cached = m
        }
    }

    /** নিজের তৈরি করা নমুনা বাদ দিয়ে অ্যাপের মূল (bundled) অ্যাডমিন প্রোফাইলে ফেরে */
    fun resetToBundled(ctx: Context): Boolean {
        synchronized(lock) {
            val app = ctx.applicationContext
            val m = loadBundled(app) ?: return false
            saveBytes(app, m.toBytes(), false)
            cached = m
            return true
        }
    }

    fun isCustom(ctx: Context): Boolean = File(ctx.applicationContext.filesDir, CUSTOM_FLAG).exists()

    private fun loadBundled(app: Context): SpeakerEngine.Model? = try {
        app.assets.open(ASSET).use { SpeakerEngine.Model.fromBytes(it.readBytes()) }
    } catch (_: Throwable) { null }

    private fun saveBytes(app: Context, plain: ByteArray, custom: Boolean) {
        val data = wrap(plain)
        val f = File(app.filesDir, FILE)
        val tmp = File(app.filesDir, "$FILE.tmp")
        tmp.writeBytes(data)
        if (!tmp.renameTo(f)) { f.writeBytes(data); tmp.delete() }
        val flag = File(app.filesDir, CUSTOM_FLAG)
        if (custom) { if (!flag.exists()) flag.writeBytes(ByteArray(1)) } else flag.delete()
    }

    // ---------- এনক্রিপশন ----------
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    private fun wrap(plain: ByteArray): ByteArray {
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key())
            val iv = c.iv
            val ct = c.doFinal(plain)
            val out = ByteArray(2 + iv.size + ct.size)
            out[0] = TAG_AES.toByte()
            out[1] = iv.size.toByte()
            System.arraycopy(iv, 0, out, 2, iv.size)
            System.arraycopy(ct, 0, out, 2 + iv.size, ct.size)
            return out
        } catch (_: Throwable) {
            val out = ByteArray(1 + plain.size)
            out[0] = TAG_PLAIN.toByte()
            System.arraycopy(plain, 0, out, 1, plain.size)
            return out
        }
    }

    private fun unwrap(data: ByteArray): ByteArray {
        if (data.isEmpty()) throw IllegalStateException("empty")
        if (data[0].toInt() == TAG_PLAIN) return data.copyOfRange(1, data.size)
        val ivLen = data[1].toInt() and 0xff
        val iv = data.copyOfRange(2, 2 + ivLen)
        val ct = data.copyOfRange(2 + ivLen, data.size)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return c.doFinal(ct)
    }
}
