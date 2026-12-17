package app.kinetic.workout.presentation.workout

object AdvancedTrackingConversion {
    fun rirToRpe(rir: Int): Double = 9.5 - rir.coerceAtLeast(0)
    fun rpeToRir(rpe: Double): Int = (9.5 - rpe).toInt().coerceAtLeast(0)
}
