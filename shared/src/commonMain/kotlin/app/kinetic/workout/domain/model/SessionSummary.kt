package app.kinetic.workout.domain.model

import kotlinx.datetime.Instant

data class SessionSummary(
    val sessionId: String,
    val totalSets: Int,
    val completedSets: Int,
    val totalVolumeKg: Double,
    val duration: kotlin.time.Duration?,
    /** Legacy persisted count; automatic records are derived from completed session history. */
    val personalRecordsHit: Int,
    val startedAt: Instant,
    val completedAt: Instant,
)
