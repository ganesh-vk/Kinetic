package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpNextWorkoutTest {
    @Test
    fun `new routine starts with its first workout`() {
        assertEquals(0, upNextWorkout(routine(3), WorkoutPreferences())?.dayIndex)
    }

    @Test
    fun `completion progression chooses following attached workout and wraps`() {
        val plan = WorkoutPlan(
            id = "plan",
            name = "Plan",
            days = listOf(
                WorkoutPlanDay(1, template = WorkoutTemplate("a", "A")),
                WorkoutPlanDay(2),
                WorkoutPlanDay(3, template = WorkoutTemplate("c", "C")),
            ),
        )
        val afterFirst = WorkoutPreferences(lastCompletedPlanId = plan.id, lastCompletedPlanDayIndex = 0)

        assertEquals(2, upNextWorkout(plan, afterFirst)?.dayIndex)
        assertEquals(0, upNextWorkout(plan, afterFirst.copy(lastCompletedPlanDayIndex = 2))?.dayIndex)
        assertEquals(0, upNextWorkout(plan, afterFirst.copy(lastCompletedPlanId = "other"))?.dayIndex)
    }

    @Test
    fun `stored pointer wins over last completed while a stale one falls back`() {
        val plan = routine(3)
        val preferences = WorkoutPreferences(
            lastCompletedPlanId = plan.id,
            lastCompletedPlanDayIndex = 0,
            upNextPlanDayIndices = mapOf(plan.id to 2),
        )

        assertEquals(2, upNextWorkout(plan, preferences)?.dayIndex)
        assertEquals(1, upNextWorkout(plan, preferences.copy(upNextPlanDayIndices = mapOf(plan.id to 8)))?.dayIndex)
    }

    @Test
    fun `missing empty and unattached routines have nothing up next`() {
        val preferences = WorkoutPreferences()

        assertNull(upNextWorkout(null, preferences))
        assertNull(upNextWorkout(routine(0), preferences))
        assertNull(upNextWorkout(WorkoutPlan("plan", "Plan", days = listOf(WorkoutPlanDay(1))), preferences))
    }
}

private fun routine(count: Int): WorkoutPlan = WorkoutPlan(
    id = "plan",
    name = "Plan",
    days = (1..count).map { WorkoutPlanDay(it, template = WorkoutTemplate("template-$it", "Workout $it")) },
)
