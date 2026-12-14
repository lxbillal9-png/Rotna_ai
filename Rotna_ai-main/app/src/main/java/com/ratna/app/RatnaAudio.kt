package com.ratna.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper

/** আপনার ৯টি বাংলা MP3 ঘোষণা চালায় (assets/ratna_audio/loud_01..09.mp3)। */
object RatnaAudio {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null

    fun play(context: Context, number: Int) {
        if (number !in 1..9) return
        val app = context.applicationContext
        main.post {
            release()
            try {
                val afd = app.assets.openFd("ratna_audio/loud_%02d.mp3".format(number))
                val mp = MediaPlayer()
                player = mp
                mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                mp.setOnCompletionListener { if (player === it) release() }
                mp.setOnErrorListener { _, _, _ -> release(); true }
                mp.prepare()
                mp.start()
            } catch (_: Exception) { release() }
        }
    }

    fun stop() { main.post { release() } }

    private fun release() {
        try { player?.stop() } catch (_: Exception) { }
        try { player?.release() } catch (_: Exception) { }
        player = null
    }
}
