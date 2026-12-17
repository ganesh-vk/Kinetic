package app.kinetic.workout.timer

/**
 * Returns the whole seconds that should be shown for a countdown.
 * Rounding up keeps the initial duration visible until the first full second elapses.
 */
fun timerRemainingSeconds(remainingMilliseconds: Long): Int {
    val remaining = remainingMilliseconds.coerceAtLeast(0L)
    return (remaining / 1000L + if (remaining % 1000L == 0L) 0L else 1L)
        .coerceAtMost(Int.MAX_VALUE.toLong())
        .toInt()
}

fun timerRemainingSeconds(durationSeconds: Int, elapsedMilliseconds: Long): Int {
    val duration = durationSeconds.coerceAtLeast(0).toLong() * 1000L
    return timerRemainingSeconds((duration - elapsedMilliseconds).coerceIn(0L, duration))
}
