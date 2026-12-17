package app.kinetic.workout.timer

import kotlinx.serialization.Serializable

/** A platform-clock deadline, never a UI ticker's estimate. Each reschedule gets a new token. */
@Serializable
data class PersistedTimer(
    val token: String,
    val deadlineMillis: Long,
    val remainingMillis: Long,
    val totalMillis: Long,
    val paused: Boolean = false,
    val clockEpoch: String = "",
    val instanceId: String = token,
) {
    fun remaining(now: Long): Long = if (paused) remainingMillis else (deadlineMillis - now).coerceAtLeast(0L)

    fun pause(now: Long, token: String): PersistedTimer = copy(
        token = token,
        deadlineMillis = 0L,
        remainingMillis = remaining(now),
        paused = true,
    )

    fun resume(now: Long, token: String): PersistedTimer = copy(
        token = token,
        deadlineMillis = now + remainingMillis,
        paused = false,
    )

    fun canExpire(token: String?, now: Long): Boolean =
        this.token == token && !paused && remaining(now) == 0L
}
