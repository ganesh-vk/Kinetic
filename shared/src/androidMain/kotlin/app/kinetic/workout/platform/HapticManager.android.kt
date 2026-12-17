package app.kinetic.workout.platform

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

private var context: Context? = null

fun initHapticManager(ctx: Context) {
    context = ctx.applicationContext
}

actual object HapticManager {
    actual fun performHaptic(type: HapticType) {
        val ctx = context ?: return
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        val effect = when (type) {
            HapticType.LIGHT -> VibrationEffect.createOneShot(10, VibrationEffect.DEFAULT_AMPLITUDE)
            HapticType.MEDIUM -> VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE)
            HapticType.HEAVY -> VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)
            HapticType.SUCCESS -> VibrationEffect.createWaveform(longArrayOf(0, 20, 50, 20), -1)
            HapticType.ERROR -> VibrationEffect.createWaveform(longArrayOf(0, 40, 50, 40, 50, 40), -1)
        }
        vibrator.vibrate(effect)
    }
}
