package app.kinetic.workout.ui.screens.exercise

import app.kinetic.workout.presentation.exercise.progressionMetricsFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.exercise.ExerciseProgressionMetric

class ExerciseStatsScreenTest {
    @Test
    fun `progression bounds expose changes without clipping`() {
        assertEquals(99.0 to 111.0, progressionChartBounds(listOf(100.0, 110.0)))
        val singleValueBounds = progressionChartBounds(listOf(100.0))
        assertEquals(0.0, singleValueBounds.first)
        assertTrue(singleValueBounds.second in 109.99..110.01)
        assertEquals(0.0 to 1.0, progressionChartBounds(emptyList()))
        val nonFiniteBounds = progressionChartBounds(listOf(Double.NaN, Double.POSITIVE_INFINITY, 50.0))
        assertEquals(0.0, nonFiniteBounds.first)
        assertTrue(nonFiniteBounds.second in 54.99..55.01)
    }

    @Test
    fun `progression chart converts canonical kilograms for display`() {
        assertEquals(100.0, progressionDisplayValue(100.0, WeightUnit.KG))
        assertEquals(220.462, progressionDisplayValue(100.0, WeightUnit.LBS), 0.0001)
    }

    @Test
    fun `find nearest fraction index selects closest fraction`() {
        val fractions = listOf(0.0f, 0.25f, 0.5f, 0.75f, 1.0f)
        assertEquals(0, findNearestFractionIndex(0.05f, fractions))
        assertEquals(1, findNearestFractionIndex(0.22f, fractions))
        assertEquals(2, findNearestFractionIndex(0.48f, fractions))
        assertEquals(4, findNearestFractionIndex(0.95f, fractions))
    }

    @Test
    fun `format short date outputs month and day`() {
        val instant = kotlinx.datetime.Instant.parse("2026-08-10T14:30:00Z")
        val formatted = formatShortDate(instant, kotlinx.datetime.TimeZone.UTC)
        assertEquals("Aug 10", formatted)
    }

    @Test
    fun `duration exercises expose only their selectable metric`() {
        assertEquals(
            listOf(ExerciseProgressionMetric.DURATION),
            progressionMetricsFor(ExerciseTrackingType.DURATION),
        )
        assertEquals(5, progressionMetricsFor(ExerciseTrackingType.WEIGHT_REPS).size)
    }

    @Test
    fun `history includes duplicate exercise occurrences in occurrence order`() {
        val exercise = Exercise(id = "press", name = "Press")
        val firstSet = RecordedSet(reps = 5, weightKg = 50.0)
        val secondSet = RecordedSet(reps = 3, weightKg = 60.0)
        val session = WorkoutSession(
            sessionId = "session",
            name = "Session",
            startedAt = kotlinx.datetime.Instant.parse("2026-08-10T14:30:00Z"),
            exercises = listOf(
                ExerciseInSession(exercise = exercise, order = 2, sets = listOf(secondSet)),
                ExerciseInSession(exercise = exercise, order = 0, sets = listOf(firstSet)),
            ),
        )

        assertEquals(listOf(firstSet, secondSet), exerciseSets(session, exercise.id))
    }
}
