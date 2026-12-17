package app.kinetic.workout.domain.model

import kotlinx.datetime.Instant

/**
 * A single bodyweight measurement recorded at a point in time.
 */
data class BodyweightEntry(
    val id: String,
    val recordedAt: Instant,
    val weightKg: Double,
    val notes: String? = null,
    val isEmptyStomach: Boolean? = null,
)
