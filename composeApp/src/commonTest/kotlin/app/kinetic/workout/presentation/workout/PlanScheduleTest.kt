package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlanScheduleTest {
    @Test
    fun `configured weekday uses local calendar boundary`() {
        val plan = scheduledPlan(2)
        val preferences = WorkoutPreferences(
            planDayWeekdays = mapOf(plan.id to listOf(7, 1)),
        )

        val occurrence = scheduledWorkout(
            plan = plan,
            preferences = preferences,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            today = LocalDate(2026, 8, 9),
        )

        assertEquals(0, occurrence?.dayIndex)
        assertEquals(LocalDate(2026, 8, 9), occurrence?.date)
        assertEquals(LocalDate(2026, 8, 10), dateAfter(occurrence!!.date, 1))
    }

    @Test
    fun `default weekdays respect configured first day and spread plan days`() {
        val plan = scheduledPlan(3)
        val preferences = WorkoutPreferences()

        assertEquals(
            listOf(2, 4, 6),
            plan.days.indices.map {
                configuredWeekday(plan, it, preferences, FirstDayOfWeek.TUESDAY)
            },
        )
        assertEquals(listOf(7, 1, 2, 3, 4, 5, 6), orderedWeekdays(FirstDayOfWeek.SUNDAY))
    }

    @Test
    fun `completion progression chooses following attached routine and wraps`() {
        val plan = WorkoutPlan(
            id = "plan",
            name = "Plan",
            days = listOf(
                WorkoutPlanDay(1, template = WorkoutTemplate("a", "A")),
                WorkoutPlanDay(2),
                WorkoutPlanDay(3, template = WorkoutTemplate("c", "C")),
            ),
        )
        val afterFirst = WorkoutPreferences(
            lastCompletedPlanId = plan.id,
            lastCompletedPlanDayIndex = 0,
        )
        val afterLast = afterFirst.copy(lastCompletedPlanDayIndex = 2)

        assertEquals(2, scheduledWorkout(plan, afterFirst, FirstDayOfWeek.MONDAY, LocalDate(2026, 8, 12))?.dayIndex)
        assertEquals(0, scheduledWorkout(plan, afterLast, FirstDayOfWeek.MONDAY, LocalDate(2026, 8, 12))?.dayIndex)
    }

    @Test
    fun `valid cursor and date overrides survive recreation while stale cursor falls back`() {
        val plan = scheduledPlan(2)
        val preferences = WorkoutPreferences(
            upNextPlanDayIndices = mapOf(plan.id to 1),
            upNextDates = mapOf(plan.id to "2026-08-20"),
        )

        val restored = scheduledWorkout(plan, preferences, FirstDayOfWeek.MONDAY, LocalDate(2026, 8, 12))
        val stale = scheduledWorkout(
            plan,
            preferences.copy(upNextPlanDayIndices = mapOf(plan.id to 8)),
            FirstDayOfWeek.MONDAY,
            LocalDate(2026, 8, 12),
        )

        assertEquals(1, restored?.dayIndex)
        assertEquals(LocalDate(2026, 8, 20), restored?.date)
        assertEquals(0, stale?.dayIndex)
    }

    @Test
    fun `past persisted occurrence date falls back to the next local weekday`() {
        val plan = scheduledPlan(2)
        val preferences = WorkoutPreferences(
            upNextPlanDayIndices = mapOf(plan.id to 1),
            upNextDates = mapOf(plan.id to "2026-08-01"),
        )

        val occurrence = scheduledWorkout(plan, preferences, FirstDayOfWeek.MONDAY, LocalDate(2026, 8, 12))

        assertEquals(1, occurrence?.dayIndex)
        assertEquals(LocalDate(2026, 8, 13), occurrence?.date)
    }

    @Test
    fun `empty deleted and unattached plan states have no occurrence`() {
        val preferences = WorkoutPreferences()

        assertNull(scheduledWorkout(null, preferences, FirstDayOfWeek.MONDAY, LocalDate(2026, 8, 12)))
        assertNull(
            scheduledWorkout(
                WorkoutPlan("empty", "Empty"),
                preferences,
                FirstDayOfWeek.MONDAY,
                LocalDate(2026, 8, 12),
            ),
        )
        assertNull(
            scheduledWorkout(
                WorkoutPlan("unattached", "Unattached", days = listOf(WorkoutPlanDay(1))),
                preferences,
                FirstDayOfWeek.MONDAY,
                LocalDate(2026, 8, 12),
            ),
        )
    }
}

private fun scheduledPlan(dayCount: Int): WorkoutPlan = WorkoutPlan(
    id = "plan",
    name = "Plan",
    days = (1..dayCount).map { day ->
        WorkoutPlanDay(day, template = WorkoutTemplate("template-$day", "Day $day"))
    },
)
