package app.kinetic.workout.domain.model

import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class RecordedSetValidationTest {
    private val weighted = RecordedSet(reps = 8, weightKg = 60.0)
    private val timed = RecordedSet(reps = 1, weightKg = null, duration = 30.seconds)

    @Test
    fun `new weighted loads accept zero and positive but reject missing negative and nonfinite`() {
        for (load in listOf(0.0, -0.0, 0.1, 60.0)) {
            assertNull(weighted.copy(weightKg = load).validationError(ExerciseTrackingType.WEIGHT_REPS))
            assertNull(weighted.copy(weightKg = load).toEntity(1, 1).toDomain().validationError(ExerciseTrackingType.WEIGHT_REPS))
        }
        for (load in listOf(null, -0.1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertNotNull(weighted.copy(weightKg = load).validationError(ExerciseTrackingType.WEIGHT_REPS))
        }
    }

    @Test
    fun `both tracking modes reject unsafe optional numbers`() {
        for ((set, type) in listOf(weighted to ExerciseTrackingType.WEIGHT_REPS, timed to ExerciseTrackingType.DURATION)) {
            for (invalid in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
                for (candidate in listOf(set.copy(rpe = invalid), set.copy(distanceMeters = invalid))) {
                    assertNotNull(candidate.validationError(type))
                    assertNotNull(candidate.validationError(type, requireCompleteValues = false))
                }
            }
            for (candidate in listOf(set.copy(rpe = -0.1), set.copy(rpe = 10.1), set.copy(distanceMeters = -0.1))) {
                assertNotNull(candidate.validationError(type))
                assertNull(candidate.validationError(type, requireCompleteValues = false))
            }
            for (candidate in listOf(set.copy(rpe = 0.0, distanceMeters = 0.0), set.copy(rpe = 10.0))) {
                assertNull(candidate.validationError(type))
                assertNull(candidate.toEntity(1, 1).toDomain().validationError(type))
            }
        }
    }

    @Test
    fun `volume overflow is rejected but legacy bodyweight assisted and zero rep history is preserved`() {
        assertNotNull(weighted.copy(weightKg = Double.MAX_VALUE).validationError(ExerciseTrackingType.WEIGHT_REPS))
        assertNotNull(weighted.copy(weightKg = Double.MAX_VALUE).validationError(ExerciseTrackingType.WEIGHT_REPS, false))
        for (load in listOf(null, 0.0, -20.0)) {
            val legacy = weighted.copy(weightKg = load, reps = 0, rpe = 11.0, distanceMeters = -1.0)
            assertNull(legacy.validationError(ExerciseTrackingType.WEIGHT_REPS, false))
            assertNotNull(legacy.validationError(ExerciseTrackingType.WEIGHT_REPS))
        }
    }

    @Test
    fun `duration logs survive whole second persistence and infinite optional times are rejected`() {
        for (invalid in listOf(Duration.ZERO, 999.milliseconds, Duration.INFINITE, (-1).seconds)) {
            assertNotNull(timed.copy(duration = invalid).validationError(ExerciseTrackingType.DURATION))
        }
        assertNull(timed.copy(duration = 1.seconds).toEntity(1, 1).toDomain().validationError(ExerciseTrackingType.DURATION))
        for (set in listOf(weighted, timed)) {
            val type = if (set.weightKg == null) ExerciseTrackingType.DURATION else ExerciseTrackingType.WEIGHT_REPS
            assertNotNull(set.copy(restTaken = Duration.INFINITE).validationError(type))
            assertNotNull(set.copy(restTaken = (-1).seconds).validationError(type))
            assertNull(set.copy(restTaken = Duration.ZERO).validationError(type))
        }
        assertNotNull(weighted.copy(duration = Duration.INFINITE).validationError(ExerciseTrackingType.WEIGHT_REPS))
    }
}
