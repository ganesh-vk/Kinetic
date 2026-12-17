package app.kinetic.workout.domain.model

import app.kinetic.workout.core.result.DomainError
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO
import kotlinx.serialization.Serializable

private const val MAX_RPE = 10.0

/**
 * Type of a recorded set.
 */
@Serializable
sealed interface SetType {
    @Serializable
    data object Normal : SetType

    @Serializable
    data object Warmup : SetType

    @Serializable
    data object Drop : SetType

    @Serializable
    data object Failure : SetType

    @Serializable
    data object PR : SetType
}

/**
 * A single recorded set within a workout.
 */
data class RecordedSet(
    val id: Int = 0,
    val setType: SetType = SetType.Normal,
    val reps: Int,
    val weightKg: Double?,
    val duration: Duration? = null,
    val rpe: Double? = null,
    val restTaken: Duration? = null,
    val distanceMeters: Double? = null,
    val notes: String? = null,
    /** Component of performed weightKg, captured when logged; null preserves legacy load semantics. */
    val bodyweightKg: Double? = null,
)

/**
 * Validates the values represented by a recorded set for its exercise's tracking mode.
 * New logs require bounded effort, nonnegative distance/rest and complete tracking values.
 * All modes require finite numbers, finite per-set volume and persistable duration logs.
 * Legacy history explicitly permits zero reps, missing/zero/negative loads (bodyweight or
 * assisted exercises), and finite out-of-range optional values. Never normalize stored data.
 * Callers creating a new log must use the default strict mode.
 */
fun RecordedSet.validationError(
    trackingType: ExerciseTrackingType,
    requireCompleteValues: Boolean = true,
): DomainError.SessionError? {
    numericSafetyError()?.let { return it }
    if (requireCompleteValues) newOptionalValueError()?.let { return it }
    return when (trackingType) {
        ExerciseTrackingType.WEIGHT_REPS -> weightedValidationError(requireCompleteValues)
        ExerciseTrackingType.DURATION -> durationValidationError()
    }
}

private fun RecordedSet.numericSafetyError(): DomainError.SessionError? {
    if (bodyweightKg?.let { !it.isFinite() || it < 0.0 || weightKg == null || weightKg < it } == true) {
        return DomainError.SessionError.InvalidWeight
    }
    if (rpe?.isFinite() == false || distanceMeters?.isFinite() == false ||
        weightKg?.isFinite() == false || !((weightKg ?: 0.0) * reps).isFinite()
    ) return DomainError.SessionError.InvalidWeight
    if (duration?.isFinite() == false || restTaken?.isFinite() == false) {
        return DomainError.SessionError.InvalidDuration
    }
    return null
}

private fun RecordedSet.newOptionalValueError(): DomainError.SessionError? {
    if (rpe?.let { it !in 0.0..MAX_RPE } == true || distanceMeters?.let { it < 0.0 } == true) {
        return DomainError.SessionError.InvalidWeight
    }
    if (duration?.let { it < ZERO } == true || restTaken?.let { it < ZERO } == true) {
        return DomainError.SessionError.InvalidDuration
    }
    return null
}

private fun RecordedSet.weightedValidationError(requireCompleteValues: Boolean): DomainError.SessionError? =
    if (requireCompleteValues) {
        when {
            reps <= 0 -> DomainError.SessionError.InvalidReps
            weightKg == null || !weightKg.isFinite() || weightKg < 0.0 -> DomainError.SessionError.InvalidWeight
            else -> null
        }
    } else {
        when {
            reps < 0 -> DomainError.SessionError.InvalidReps
            else -> null
        }
    }

private fun RecordedSet.durationValidationError(): DomainError.SessionError? {
    val hasValidDuration = duration?.let { it.isFinite() && it.inWholeSeconds > 0 } == true
    return if (hasValidDuration && weightKg == null && reps == 1) {
        null
    } else {
        DomainError.SessionError.InvalidDuration
    }
}
