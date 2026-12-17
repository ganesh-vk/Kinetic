package app.kinetic.workout.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.PowerManager
import android.util.Log
import app.kinetic.workout.shared.R

object RestTimerSoundPlayer {
    private var activePlayer: MediaPlayer? = null

    fun playSound(context: Context) {
        var player: MediaPlayer? = null
        try {
            activePlayer?.let(::releasePlayer)
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val mediaPlayer = MediaPlayer.create(
                context.applicationContext,
                R.raw.timer_chime,
                audioAttributes,
                0,
            ) ?: run {
                Log.w("RestTimerSoundPlayer", "Could not create timer chime player")
                return
            }
            player = mediaPlayer
            activePlayer = mediaPlayer
            mediaPlayer.setWakeMode(context.applicationContext, PowerManager.PARTIAL_WAKE_LOCK)

            mediaPlayer.setOnCompletionListener { mp ->
                releasePlayer(mp)
            }
            mediaPlayer.setOnErrorListener { mp, what, extra ->
                Log.w("RestTimerSoundPlayer", "Chime playback failed: $what/$extra")
                releasePlayer(mp)
                true
            }
            mediaPlayer.start()
        } catch (error: IllegalStateException) {
            player?.let(::releasePlayer)
            Log.w("RestTimerSoundPlayer", "Could not play timer chime", error)
        }
    }

    private fun releasePlayer(player: MediaPlayer) {
        if (activePlayer === player) activePlayer = null
        try {
            player.release()
        } catch (error: IllegalStateException) {
            Log.w("RestTimerSoundPlayer", "Could not release timer chime", error)
        }
    }
}
