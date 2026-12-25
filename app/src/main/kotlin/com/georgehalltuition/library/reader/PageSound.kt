package com.georgehalltuition.library.reader

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.georgehalltuition.library.R

/** The recorded page turn, decoded once. Quick turns overlap. Any trouble just means silence. */
class PageSound(context: Context) {
    private var pool: SoundPool? = null
    private var sound = 0
    private var loaded = false

    init {
        attempt {
            val made = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            ).build()
            made.setOnLoadCompleteListener { _, _, status -> loaded = status == 0 }
            sound = made.load(context, R.raw.page_turn_v2, 1)
            pool = made
        }
    }

    fun play() = attempt { if (loaded) pool?.play(sound, GAIN, GAIN, 1, 0, 1f) }

    fun release() = attempt {
        pool?.release()
        pool = null
    }

    private inline fun attempt(block: () -> Unit) {
        try {
            block()
        } catch (_: RuntimeException) {
        }
    }

    private companion object {
        const val GAIN = .9f
    }
}
