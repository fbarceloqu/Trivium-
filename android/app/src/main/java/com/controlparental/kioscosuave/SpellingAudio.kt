package com.controlparental.kioscosuave

import android.content.Context
import android.media.MediaPlayer
import java.util.Locale

/** One offline recording per letter, independent of the tablet's installed voices. */
internal object SpellingAudio {
    private var player: MediaPlayer? = null

    fun stop() {
        player?.release()
        player = null
    }

    fun play(context: Context, letter: Char) {
        playClip(context, "spell_${letter.toString().lowercase(Locale.ROOT)}", SpellingLetters.letterName(letter))
    }

    fun playWord(context: Context, word: String) {
        val name = word.trim().lowercase(Locale.ROOT).replace(' ', '_')
        playClip(context, "word_$name", word)
    }

    private fun playClip(context: Context, name: String, fallback: String) {
        stop()
        TtsManager.stop()
        val resource = context.resources.getIdentifier(
            name, "raw", context.packageName
        )
        val clip = if (resource == 0) null else MediaPlayer.create(context, resource)
        if (clip == null) {
            TtsManager.speak(context, fallback, english = true, requireLanguage = true)
            return
        }
        player = clip
        clip.setOnCompletionListener { if (player === it) stop() }
        clip.setOnErrorListener { failed, _, _ ->
            if (player === failed) stop()
            true
        }
        clip.start()
    }
}
