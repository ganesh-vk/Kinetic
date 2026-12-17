package app.kinetic.workout.presentation.widget

import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.repository.ActiveSessionHeader
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeWidgetSummaryTest {
    private val timeZone = TimeZone.UTC

    // Wednesday
    private val today = LocalDate(2026, 10, 14)

    @Test
    fun `no plan shows no plan and default goal`() {
        val summary = summary(plans = emptyList(), preferences = null)

        assertEquals("Up next", summary.heading)
        assertEquals("No plan", summary.title)
        assertNull(summary.dateLabel)
        assertEquals("0 / 3 this week", summary.progressLabel)
        assertEquals(0f, summary.progress)
    }

    @Test
    fun `selected plan's next scheduled day uses current template name`() {
        val preferences = KineticPreferences(
            workout = WorkoutPreferences(
                selectedPlanId = "b",
                lastCompletedPlanId = "b",
                lastCompletedPlanDayIndex = 0,
                planDayWeekdays = mapOf("b" to listOf(1, 4)),
            ),
        )

        val summary = summary(
            plans = listOf(plan("a"), plan("b")),
            templates = listOf(WorkoutTemplate("b-2", "Pull renamed")),
            preferences = preferences,
        )

        assertEquals("Pull renamed", summary.title)
        assertEquals("Tomorrow", summary.dateLabel)
    }

    @Test
    fun `archived selected plan falls back to first active plan`() {
        val archived = plan("a").copy(archivedAt = LocalDateTime(2026, 1, 1, 0, 0).toInstant(timeZone))
        val preferences = KineticPreferences(
            workout = WorkoutPreferences(selectedPlanId = "a", planDayWeekdays = mapOf("b" to listOf(3, 5))),
        )

        val summary = summary(plans = listOf(archived, plan("b")), preferences = preferences)

        assertEquals("b-1", summary.title)
        assertEquals("Today", summary.dateLabel)
    }

    @Test
    fun `plan without routines reports nothing scheduled`() {
        val empty = WorkoutPlan(id = "a", name = "A", days = listOf(WorkoutPlanDay(1)))

        assertEquals("No workout scheduled", summary(plans = listOf(empty)).title)
    }

    @Test
    fun `active session takes precedence`() {
        val active = session("live", today, SessionStatus.IN_PROGRESS).copy(name = "Legs")

        val summary = summary(plans = listOf(plan("a")), activeSession = active)

        assertEquals("In progress", summary.heading)
        assertEquals("Legs", summary.title)
        assertNull(summary.dateLabel)
    }

    @Test
    fun `counts completed workouts this week against the goal`() {
        val preferences = KineticPreferences(workout = WorkoutPreferences(expectedTrainingDaysPerWeek = 2))
        val sessions = listOf(
            session("mon", LocalDate(2026, 10, 12)),
            session("tue", LocalDate(2026, 10, 13)),
            session("wed", today),
            session("last-week", LocalDate(2026, 10, 9)),
            session("draft", today, SessionStatus.IN_PROGRESS),
        )

        val summary = summary(preferences = preferences, sessions = sessions)

        assertEquals("3 / 2 this week", summary.progressLabel)
        assertEquals(1f, summary.progress)
    }

    @Test
    fun `short date labels`() {
        assertEquals("Today", shortDateLabel(today, today))
        assertEquals("Tomorrow", shortDateLabel(LocalDate(2026, 10, 15), today))
        assertEquals("Sat", shortDateLabel(LocalDate(2026, 10, 17), today))
    }

    @Suppress("LongParameterList")
    private fun summary(
        plans: List<WorkoutPlan> = emptyList(),
        templates: List<WorkoutTemplate>? = null,
        preferences: KineticPreferences? = KineticPreferences(),
        sessions: List<WorkoutSession> = emptyList(),
        activeSession: WorkoutSession? = null,
    ) = homeWidgetSummary(
        plans = plans,
        templates = templates ?: plans.flatMap { plan -> plan.days.mapNotNull { it.template } },
        preferences = preferences,
        sessions = sessions,
        activeSession = activeSession?.let { ActiveSessionHeader(it.sessionId, it.name, it.startedAt) },
        today = today,
        timeZone = timeZone,
    )

    private fun plan(id: String) = WorkoutPlan(
        id = id,
        name = id.uppercase(),
        days = (1..2).map { WorkoutPlanDay(it, template = WorkoutTemplate("$id-$it", "$id-$it")) },
    )

    private fun session(id: String, date: LocalDate, status: SessionStatus = SessionStatus.COMPLETED) =
        WorkoutSession(
            sessionId = id,
            name = id,
            startedAt = LocalDateTime(date.year, date.month, date.dayOfMonth, 10, 0).toInstant(timeZone),
            status = status,
        )
}
