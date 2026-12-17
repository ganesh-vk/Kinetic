package app.kinetic.workout.domain.model

import app.kinetic.workout.core.result.DomainError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class ExerciseTrackingTypeTest {
    @Test
    fun duration_sets_require_positive_finite_duration_without_weight() {
        assertNull(
            RecordedSet(reps = 1, weightKg = null, duration = 30.seconds)
                .validationError(ExerciseTrackingType.DURATION),
        )
        assertEquals(
            DomainError.SessionError.InvalidDuration,
            RecordedSet(reps = 1, weightKg = null).validationError(ExerciseTrackingType.DURATION),
        )
        assertEquals(
            DomainError.SessionError.InvalidDuration,
            RecordedSet(reps = 1, weightKg = null, duration = 0.seconds)
                .validationError(ExerciseTrackingType.DURATION),
        )
        assertEquals(
            DomainError.SessionError.InvalidDuration,
            RecordedSet(reps = 1, weightKg = null, duration = Duration.INFINITE)
                .validationError(ExerciseTrackingType.DURATION),
        )
        assertEquals(
            DomainError.SessionError.InvalidDuration,
            RecordedSet(reps = 1, weightKg = 1.0, duration = 30.seconds)
                .validationError(ExerciseTrackingType.DURATION),
        )
        assertEquals(
            DomainError.SessionError.InvalidDuration,
            RecordedSet(reps = 2, weightKg = null, duration = 30.seconds)
                .validationError(ExerciseTrackingType.DURATION),
        )
    }

    @Test
    fun weighted_validation_keeps_new_entry_and_stored_history_rules() {
        assertEquals(
            DomainError.SessionError.InvalidWeight,
            RecordedSet(reps = 5, weightKg = null).validationError(ExerciseTrackingType.WEIGHT_REPS),
        )
        assertNull(
            RecordedSet(reps = 5, weightKg = null).validationError(
                ExerciseTrackingType.WEIGHT_REPS,
                requireCompleteValues = false,
            ),
        )
        assertEquals(
            DomainError.SessionError.InvalidReps,
            RecordedSet(reps = 0, weightKg = 20.0).validationError(ExerciseTrackingType.WEIGHT_REPS),
        )
    }
}
