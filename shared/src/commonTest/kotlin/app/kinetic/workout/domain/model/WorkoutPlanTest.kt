package app.kinetic.workout.domain.model

import kotlin.test.Test
import kotlin.time.Duration.Companion.days
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

class WorkoutPlanTest {
    @Test
    fun `rejects duplicate day numbers`() {
        assertFailsWith<IllegalArgumentException> {
            WorkoutPlan(
                id = "plan-1",
                name = "Invalid plan",
                days = listOf(
                    WorkoutPlanDay(dayNumber = 1),
                    WorkoutPlanDay(dayNumber = 1),
                ),
            )
        }
    }

    @Test
    fun `rejects noncontiguous day numbers`() {
        assertFailsWith<IllegalArgumentException> {
            WorkoutPlan(
                id = "plan-1",
                name = "Invalid plan",
                days = listOf(
                    WorkoutPlanDay(dayNumber = 1),
                    WorkoutPlanDay(dayNumber = 3),
                ),
            )
        }
    }

    @Test
    fun `duration defaults to a finite block and rejects non-positive weeks`() {
        assertEquals(DEFAULT_PLAN_DURATION_WEEKS, WorkoutPlan("plan-1", "Plan").durationWeeks)
        assertFailsWith<IllegalArgumentException> {
            WorkoutPlan("plan-1", "Invalid", durationWeeks = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            WorkoutPlan("plan-1", "Invalid", durationWeeks = -1)
        }
        assertEquals(null, WorkoutPlan("plan-1", "Indefinite", durationWeeks = null).durationWeeks)
    }

    @Test
    fun `progress counts only completed matching sessions in the plan block`() {
        val created = Instant.parse("2026-01-01T00:00:00Z")
        val now = Instant.parse("2026-02-28T00:00:00Z")
        val plan = WorkoutPlan(
            id = "plan-1",
            name = "Plan",
            days = listOf(
                WorkoutPlanDay(1, template = WorkoutTemplate("template-a", "A")),
                WorkoutPlanDay(2, template = WorkoutTemplate("template-b", "B")),
            ),
            createdAt = created,
            updatedAt = created,
            durationWeeks = 2,
        )
        val sessions = listOf(
            WorkoutSession("before", "template-a", name = "Before", startedAt = Instant.parse("2025-12-31T00:00:00Z"), status = SessionStatus.COMPLETED),
            WorkoutSession("old-planned", "template-a", planId = "plan-1", name = "Old planned", startedAt = Instant.parse("2025-12-31T00:00:00Z"), status = SessionStatus.COMPLETED),
            WorkoutSession("a", "template-a", planId = "plan-1", name = "A", startedAt = created, status = SessionStatus.COMPLETED),
            WorkoutSession("a", "template-a", planId = "plan-1", name = "A duplicate", startedAt = created, status = SessionStatus.COMPLETED),
            WorkoutSession("b", "template-b", planId = "plan-1", name = "B", startedAt = created, status = SessionStatus.COMPLETED),
            WorkoutSession("shared", "template-a", planId = "plan-2", name = "Other plan", startedAt = created, status = SessionStatus.COMPLETED),
            WorkoutSession("manual", "template-a", name = "Manual", startedAt = created, status = SessionStatus.COMPLETED),
            WorkoutSession("other", "other", name = "Other", startedAt = created, status = SessionStatus.COMPLETED),
            WorkoutSession("active", "template-a", name = "Active", startedAt = created, status = SessionStatus.IN_PROGRESS),
        )

        val progress = calculateWorkoutPlanProgress(plan, sessions, now)

        assertEquals(2, progress.completedSessions)
        assertEquals(4L, progress.expectedSessions)
        assertEquals(50, progress.completionPercent)
        assertFalse(progress.isComplete)
    }

    @Test
    fun `indefinite progress never completes`() {
        val created = Instant.parse("2026-01-01T00:00:00Z")
        val plan = WorkoutPlan(
            id = "plan-1",
            name = "Plan",
            days = listOf(WorkoutPlanDay(1, template = WorkoutTemplate("template-a", "A"))),
            createdAt = created,
            durationWeeks = null,
        )

        val progress = calculateWorkoutPlanProgress(
            plan = plan,
            completedSessions = listOf(
                WorkoutSession("a", "template-a", planId = "plan-1", name = "A", startedAt = created, status = SessionStatus.COMPLETED),
            ),
            now = Instant.parse("2026-02-01T00:00:00Z"),
        )

        assertTrue(progress.isIndefinite)
        assertEquals(1, progress.completedSessions)
        assertEquals(null, progress.expectedSessions)
        assertEquals(null, progress.completionPercent)
        assertFalse(progress.isComplete)
    }

    @Test
    fun `finite plan without attached workouts has no completion target`() {
        val created = Instant.parse("2026-01-01T00:00:00Z")
        val plan = WorkoutPlan(
            id = "plan-1",
            name = "Empty plan",
            days = listOf(WorkoutPlanDay(1, label = "Unattached")),
            createdAt = created,
            durationWeeks = 8,
        )

        val progress = calculateWorkoutPlanProgress(
            plan = plan,
            completedSessions = emptyList(),
            now = Instant.parse("2026-02-01T00:00:00Z"),
        )

        assertEquals(0, progress.attachedDayCount)
        assertEquals(null, progress.expectedSessions)
        assertEquals(null, progress.completionPercent)
        assertFalse(progress.isComplete)
        assertFalse(progress.isIndefinite)
    }

    @Test
    fun `timeline advances a week only after every attached day is completed`() {
        val plan = WorkoutPlan(
            id = "plan-1",
            name = "Block",
            days = listOf(
                WorkoutPlanDay(1, template = WorkoutTemplate("template-a", "A")),
                WorkoutPlanDay(2, template = WorkoutTemplate("template-b", "B")),
            ),
            durationWeeks = 4,
            blockStartedOn = LocalDate(2026, 1, 1),
            deloadWeeks = setOf(2),
            createdAt = Instant.parse("2025-12-01T00:00:00Z"),
        )
        fun timeline(completed: Int, today: LocalDate) = calculateWorkoutPlanTimeline(
            plan = plan,
            plannedSessions = plannedSessions(plan.id, completed),
            today = today,
        )

        // Calendar time alone never moves the block forward.
        val late = timeline(completed = 1, today = LocalDate(2026, 1, 20))
        assertEquals(1, late.currentWeek)
        assertEquals(WorkoutPlanPhase.TRAINING, late.phase)
        val deload = timeline(completed = 2, today = LocalDate(2026, 1, 8))
        assertEquals(2, deload.currentWeek)
        assertEquals(4, deload.totalWeeks)
        assertEquals(WorkoutPlanPhase.DELOAD, deload.phase)
        assertFalse(deload.isPastEnd)
        assertTrue(timeline(completed = 8, today = LocalDate(2026, 1, 30)).isPastEnd)
    }

    @Test
    fun `timeline before a session gives the week that session belongs to`() {
        val plan = WorkoutPlan(
            id = "plan-1",
            name = "Block",
            days = listOf(WorkoutPlanDay(1, template = WorkoutTemplate("template-a", "A"))),
            durationWeeks = 4,
            blockStartedOn = LocalDate(2026, 1, 1),
            deloadWeeks = setOf(2),
            createdAt = Instant.parse("2025-12-01T00:00:00Z"),
        )
        val sessions = plannedSessions(plan.id, 3)

        val phases = sessions.map { session ->
            calculateWorkoutPlanTimeline(plan, sessions, LocalDate(2026, 2, 1), before = session.startedAt).phase
        }

        assertEquals(listOf(WorkoutPlanPhase.TRAINING, WorkoutPlanPhase.DELOAD, WorkoutPlanPhase.TRAINING), phases)
    }

    @Test
    fun `legacy timeline only falls back to explicitly planned sessions`() {
        val created = Instant.parse("2026-01-01T00:00:00Z")
        val plan = WorkoutPlan(
            id = "plan-1",
            name = "Block",
            days = listOf(WorkoutPlanDay(1, template = WorkoutTemplate("template", "Routine"))),
            durationWeeks = 4,
            createdAt = created,
        )

        val timeline = calculateWorkoutPlanTimeline(
            plan = plan,
            plannedSessions = listOf(
                WorkoutSession(
                    sessionId = "manual",
                    templateId = "template",
                    name = "Manual",
                    startedAt = Instant.parse("2025-12-01T00:00:00Z"),
                    status = SessionStatus.COMPLETED,
                ),
                WorkoutSession(
                    sessionId = "planned",
                    templateId = "template",
                    planId = plan.id,
                    name = "Planned",
                    startedAt = created,
                    status = SessionStatus.COMPLETED,
                ),
            ),
            today = LocalDate(2026, 1, 8),
        )

        assertEquals(LocalDate(2026, 1, 1), timeline.blockStartedOn)
        assertEquals(2, timeline.currentWeek)
    }

    @Test
    fun `indefinite plan remains active without a completion week`() {
        val plan = WorkoutPlan(
            id = "plan-1",
            name = "Open",
            durationWeeks = null,
            blockStartedOn = LocalDate(2026, 1, 1),
        )

        val timeline = calculateWorkoutPlanTimeline(plan, today = LocalDate(2026, 8, 1))
        val progress = calculateWorkoutPlanProgress(
            plan,
            listOf(
                WorkoutSession(
                    sessionId = "planned",
                    name = "Planned",
                    planId = plan.id,
                    startedAt = Instant.parse("2026-01-02T00:00:00Z"),
                    status = SessionStatus.COMPLETED,
                ),
            ),
            Instant.parse("2026-08-01T00:00:00Z"),
        )

        assertEquals(null, timeline.currentWeek)
        assertFalse(progress.isComplete)
        assertFalse(progress.isArchived)
    }

    @Test
    fun `periodic deload repeats from block start across finite and indefinite boundaries`() {
        val start = LocalDate(2026, 1, 1)
        val finite = WorkoutPlan(
            id = "finite", name = "Finite", durationWeeks = 9,
            days = listOf(WorkoutPlanDay(1, template = WorkoutTemplate("template-a", "A"))),
            blockStartedOn = start, periodicDeloadEveryWeeks = 4,
            createdAt = Instant.parse("2025-12-01T00:00:00Z"),
        )
        val open = finite.copy(id = "open", durationWeeks = null)
        fun phase(plan: WorkoutPlan, completed: Int) =
            calculateWorkoutPlanTimeline(plan, plannedSessions(plan.id, completed), today = LocalDate(2026, 6, 1)).phase
        assertEquals(WorkoutPlanPhase.TRAINING, phase(finite, 2))
        assertEquals(WorkoutPlanPhase.DELOAD, phase(finite, 3))
        assertEquals(WorkoutPlanPhase.TRAINING, phase(finite, 4))
        assertEquals(WorkoutPlanPhase.DELOAD, phase(finite, 7))
        val openWeekEight = calculateWorkoutPlanTimeline(open, plannedSessions(open.id, 7), today = LocalDate(2026, 6, 1))
        assertEquals(8, openWeekEight.currentWeek)
        assertEquals(WorkoutPlanPhase.DELOAD, openWeekEight.phase)
        assertEquals(null, openWeekEight.totalWeeks)
        assertFalse(openWeekEight.isPastEnd)
        assertEquals(null, calculateWorkoutPlanTimeline(open.copy(blockStartedOn = null), today = start).phase)
    }

    private fun plannedSessions(planId: String, count: Int) = List(count) { index ->
        WorkoutSession(
            sessionId = "planned-$index",
            templateId = "template-a",
            planId = planId,
            name = "Planned $index",
            startedAt = Instant.parse("2026-01-01T12:00:00Z") + index.days,
            status = SessionStatus.COMPLETED,
        )
    }
}
