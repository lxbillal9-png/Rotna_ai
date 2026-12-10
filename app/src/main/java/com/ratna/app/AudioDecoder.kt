package com.ratna.app

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

/** যেকোনো অডিও ফাইল (m4a, mp3, wav, ogg…) → ১৬ kHz মনো PCM16। শুধু অ্যাডমিন-নমুনা তৈরির সময় লাগে। */
object AudioDecoder {
    const val TARGET_RATE = 16000

    fun decode(ctx: Context, uri: Uri, maxSeconds: Int = 120): ShortArray {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) { track = i; fmt = f; break }
            }
            if (track < 0 || fmt == null) throw IllegalArgumentException("ফাইলে অডিও পাওয়া যায়নি")
            ex.selectTrack(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: throw IllegalArgumentException("অডিও ধরন অজানা")
            var rate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()

            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var mono = ShortArray(rate * 20)
            var n = 0
            var idle = 0
            val maxSamples = rate * maxSeconds
            while (!outDone && idle < 2000) {
                if (!inDone) {
                    val ii = c.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val ib = c.getInputBuffer(ii)
                        val sz = if (ib != null) ex.readSampleData(ib, 0) else -1
                        if (sz < 0) {
                            c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            c.queueInputBuffer(ii, 0, sz, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = c.dequeueOutputBuffer(info, 10_000)
                if (oi >= 0) {
                    idle = 0
                    val ob = c.getOutputBuffer(oi)
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        val sb = ob.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val frames = sb.remaining() / ch
                        if (n + frames > mono.size) mono = mono.copyOf(maxOf(mono.size * 2, n + frames))
                        for (f in 0 until frames) {
                            var s = 0
                            for (k in 0 until ch) s += sb.get().toInt()
                            mono[n++] = (s / ch).toShort()
                        }
                    }
                    c.releaseOutputBuffer(oi, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    if (n >= maxSamples) outDone = true
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = c.outputFormat
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else {
                    idle++
                }
            }
            if (n == 0) throw IllegalArgumentException("অডিও ডিকোড করা যায়নি")
            return resample(mono, n, rate)
        } finally {
            try { codec?.stop() } catch (_: Throwable) { }
            try { codec?.release() } catch (_: Throwable) { }
            try { ex.release() } catch (_: Throwable) { }
        }
    }

    /** গড়-নেওয়া ডাউনস্যাম্পলিং (সরল লো-পাস) বা রৈখিক ইন্টারপোলেশন */
    private fun resample(src: ShortArray, n: Int, rate: Int): ShortArray {
        if (rate == TARGET_RATE) return src.copyOf(n)
        val outLen = (n.toLong() * TARGET_RATE / rate).toInt()
        val out = ShortArray(outLen)
        val ratio = rate.toDouble() / TARGET_RATE
        for (i in 0 until outLen) {
            val a = i * ratio
            val b = (i + 1) * ratio
            if (ratio > 1.0) {
                val s = a.toInt()
                val e = minOf(n, maxOf(s + 1, b.toInt()))
                var sum = 0L
                for (k in s until e) sum += src[k]
                out[i] = (sum / (e - s)).toInt().toShort()
            } else {
                val i0 = a.toInt()
                val i1 = minOf(n - 1, i0 + 1)
                val fr = a - i0
                out[i] = (src[i0] * (1.0 - fr) + src[i1] * fr).toInt().toShort()
            }
        }
        return out
    }
}
