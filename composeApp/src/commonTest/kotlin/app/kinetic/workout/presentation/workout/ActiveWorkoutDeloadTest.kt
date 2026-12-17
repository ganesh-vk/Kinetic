package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutPlanPhase
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class ActiveWorkoutDeloadTest {
    private val press = Exercise("press", "Press")
    private val plan = WorkoutPlan(
        id = "plan",
        name = "Block",
        days = listOf(WorkoutPlanDay(1, template = WorkoutTemplate("upper", "Upper"))),
        durationWeeks = 4,
        blockStartedOn = LocalDate(2026, 1, 1),
        deloadWeeks = setOf(2),
        createdAt = Instant.parse("2025-12-01T00:00:00Z"),
    )

    @Test
    fun `after a deload week previous sets come from the last training week`() {
        val training = session("training", day = 0, weightKg = 100.0)
        val deload = session("deload", day = 7, weightKg = 60.0)
        val history = listOf(deload, training)
        val current = session("current", day = 14, weightKg = null, status = SessionStatus.IN_PROGRESS)

        assertEquals(WorkoutPlanPhase.DELOAD, sessionPlanPhase(plan, history, deload, TimeZone.UTC))
        assertEquals(WorkoutPlanPhase.TRAINING, sessionPlanPhase(plan, history, current, TimeZone.UTC))
        val previous = resolveActiveSetHistory(current, history.withoutDeloadSessions(plan, TimeZone.UTC)).previousSets
        assertEquals(100.0, previous[0]?.single()?.weightKg)
    }

    @Test
    fun `deload suggestions lighten external loads only`() {
        val pullUp = Exercise("pull-up", "Pull-up", equipment = setOf(Equipment.BODYWEIGHT))
        val current = session("current", day = 7, weightKg = null, status = SessionStatus.IN_PROGRESS).let {
            it.copy(exercises = it.exercises + ExerciseInSession(exercise = pullUp, order = 1))
        }
        val weighted = current.exercises.first()
        assertEquals(60.0, weighted.deloadWeight(100.0, WeightUnit.KG))
        assertEquals(null, current.exercises.last().deloadWeight(80.0, WeightUnit.KG))
        // 60 kg is 132.3 lb, which rounds to the nearest 5 lb (130 lb).
        assertEquals(130.0, weighted.deloadWeight(100.0, WeightUnit.LBS)?.div(0.45359237)?.let { kotlin.math.round(it) })
    }

    private fun session(id: String, day: Int, weightKg: Double?, status: SessionStatus = SessionStatus.COMPLETED) = WorkoutSession(
        sessionId = id,
        templateId = "upper",
        planId = plan.id,
        name = "Upper",
        startedAt = Instant.parse("2026-01-01T12:00:00Z") + day.days,
        status = status,
        exercises = listOf(
            ExerciseInSession(
                exercise = press,
                order = 0,
                sets = weightKg?.let { listOf(RecordedSet(1, reps = 8, weightKg = it)) }.orEmpty(),
            ),
        ),
    )
}
