package app.kinetic.workout.ui.components

import kotlinx.serialization.Serializable

private const val MILLIS_PER_SECOND = 1_000L

/** Draft-only stopwatch; never schedules a rest notification or writes a recorded set. */
@Serializable
data class SetDurationTimer(
    val accumulatedMillis: Long = 0,
    val startedAtMillis: Long? = null,
) {
    val running: Boolean get() = startedAtMillis != null

    fun elapsedMillis(nowMillis: Long): Long {
        val base = accumulatedMillis.coerceAtLeast(0)
        val elapsed = startedAtMillis?.let { (nowMillis - it).coerceAtLeast(0) } ?: 0
        return base + elapsed.coerceAtMost(Long.MAX_VALUE - base)
    }

    fun seconds(nowMillis: Long): String = (elapsedMillis(nowMillis) / MILLIS_PER_SECOND).toString()

    fun start(value: String, nowMillis: Long): SetDurationTimer {
        if (running) return this
        val enteredSeconds = value.toLongOrNull()?.takeIf { it >= 0 }?.coerceAtMost(Long.MAX_VALUE / MILLIS_PER_SECOND)
        val base = if (enteredSeconds != null && enteredSeconds == accumulatedMillis / MILLIS_PER_SECOND) {
            accumulatedMillis
        } else {
            (enteredSeconds ?: 0) * MILLIS_PER_SECOND
        }
        return SetDurationTimer(base, nowMillis)
    }

    fun stop(nowMillis: Long): SetDurationTimer = SetDurationTimer(elapsedMillis(nowMillis))
}
