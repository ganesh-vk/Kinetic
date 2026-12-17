package app.kinetic.workout.presentation.exercise

/** Displays a positive duration as zero-padded minutes and seconds (MM:SS). */
internal fun formatExerciseDuration(seconds: Long): String {
    val safeSeconds = seconds.coerceAtLeast(0L)
    val minutes = safeSeconds / SECONDS_PER_MINUTE
    val remainingSeconds = safeSeconds % SECONDS_PER_MINUTE
    return "${minutes.toString().padStart(2, '0')}:${remainingSeconds.toString().padStart(2, '0')}"
}

private const val SECONDS_PER_MINUTE = 60L
