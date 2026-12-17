package app.kinetic.workout.presentation.workout

internal const val WORKOUT_SECONDS_PER_MINUTE = 60L
internal const val WORKOUT_SECONDS_PER_HOUR = 3600L
internal const val MAX_WORKOUT_HOURS = 168L

/** Display whole minutes without changing the stored duration. */
internal fun formatWorkoutDuration(seconds: Long): String {
    val minutes = seconds.coerceAtLeast(0) / WORKOUT_SECONDS_PER_MINUTE
    val hours = seconds.coerceAtLeast(0) / WORKOUT_SECONDS_PER_HOUR
    return if (hours > 0) "${hours}h ${minutes % WORKOUT_SECONDS_PER_MINUTE}m" else "$minutes min"
}

internal fun workoutDurationSeconds(hours: String, minutes: String): Long? {
    val hour = hours.toLongOrNull()?.takeIf { it in 0..MAX_WORKOUT_HOURS } ?: return null
    val minute = minutes.toLongOrNull()?.takeIf { it in 0 until WORKOUT_SECONDS_PER_MINUTE } ?: return null
    return (hour * WORKOUT_SECONDS_PER_HOUR + minute * WORKOUT_SECONDS_PER_MINUTE).takeIf { it in 1..MAX_REVIEW_DURATION_SECONDS }
}
