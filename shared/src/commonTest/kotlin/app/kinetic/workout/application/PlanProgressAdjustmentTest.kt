package app.kinetic.workout.application

import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlanProgressAdjustmentTest {
    private fun preferences(lastCompleted: Int? = null, upNext: Int? = null) = WorkoutPreferences(
        lastCompletedPlanId = "plan",
        lastCompletedPlanDayIndex = lastCompleted,
        upNextPlanDayIndices = listOfNotNull(upNext?.let { "plan" to it }).toMap(),
    )

    @Test
    fun `indices follow workouts through a reorder and additions`() {
        val moved = preferences(lastCompleted = 0, upNext = 1).withMovedPlanDays("plan", listOf(1, null, 2, 0))

        assertEquals(3, moved.lastCompletedPlanDayIndex)
        assertEquals(mapOf("plan" to 0), moved.upNextPlanDayIndices)
    }

    @Test
    fun `removing the workout up next moves on to the one after it and wraps`() {
        assertEquals(1, preferences(upNext = 1).withMovedPlanDays("plan", listOf(0, 2)).upNextPlanDayIndices["plan"])
        assertEquals(0, preferences(upNext = 2).withMovedPlanDays("plan", listOf(0, 1)).upNextPlanDayIndices["plan"])
    }

    @Test
    fun `removing the last completed workout falls back to the one before it`() {
        assertEquals(0, preferences(lastCompleted = 1).withMovedPlanDays("plan", listOf(0, 2)).lastCompletedPlanDayIndex)
        assertNull(preferences(lastCompleted = 0).withMovedPlanDays("plan", listOf(1, 2)).lastCompletedPlanDayIndex)
    }

    @Test
    fun `other plans are untouched`() {
        val before = preferences(lastCompleted = 1, upNext = 1).copy(pendingPlanId = "plan", pendingPlanDayIndex = 1, pendingSessionId = "s")

        assertEquals(before, before.withMovedPlanDays("other", listOf(2, 0)))
    }
}
