package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.PlanAdherenceEvent
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.model.preferences.sanitizedPlanAdherenceEvents
import app.kinetic.workout.domain.model.preferences.originalOccurrenceDate
import app.kinetic.workout.domain.model.preferences.withPlanAdherenceEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class PlanAdherenceCalculatorTest {
    private val period = PlanAdherencePeriod(
        startDate = LocalDate(2026, 8, 1),
        endDateInclusive = LocalDate(2026, 8, 31),
    )

    @Test
    fun `counts each planned occurrence once and distinguishes all event types`() {
        val planned = PlanAdherenceEvent.plannedCompletion(
            sessionId = "session-1",
            planId = "plan-a",
            planDayIndex = 0,
            date = LocalDate(2026, 8, 2),
            occurrenceDate = LocalDate(2026, 8, 1),
            recordedAtEpochMillis = 2,
        )
        val duplicateOccurrence = planned.copy(id = "completion:retry", sessionId = "retry")
        val skipped = PlanAdherenceEvent.skippedOccurrence(
            planId = "plan-a",
            planDayIndex = 1,
            occurrenceDate = LocalDate(2026, 8, 8),
            recordedAtEpochMillis = 3,
        )
        val rescheduled = PlanAdherenceEvent.rescheduledOccurrence(
            planId = "plan-a",
            planDayIndex = 2,
            occurrenceDate = LocalDate(2026, 8, 15),
            targetDate = LocalDate(2026, 8, 20),
            recordedAtEpochMillis = 4,
        )
        val manual = PlanAdherenceEvent.manualCompletion(
            sessionId = "manual-1",
            date = LocalDate(2026, 8, 21),
            recordedAtEpochMillis = 5,
        )

        val report = PlanAdherenceCalculator.calculate(
            events = listOf(planned, duplicateOccurrence, skipped, rescheduled, manual),
            period = period,
        )

        assertEquals(1, report.plannedCompletions)
        assertEquals(1, report.skippedOccurrences)
        assertEquals(1, report.rescheduledOccurrences)
        assertEquals(1, report.manualCompletions)
        assertEquals(3, report.plannedOccurrences)
        assertEquals(33, report.completionPercent)
    }

    @Test
    fun `period boundaries are inclusive and use original occurrence date`() {
        val first = PlanAdherenceEvent.skippedOccurrence(
            planId = "plan",
            planDayIndex = 0,
            occurrenceDate = period.startDate,
            recordedAtEpochMillis = 1,
        )
        val last = PlanAdherenceEvent.rescheduledOccurrence(
            planId = "plan",
            planDayIndex = 1,
            occurrenceDate = period.endDateInclusive,
            targetDate = LocalDate(2026, 9, 2),
            recordedAtEpochMillis = 2,
        )
        val outside = PlanAdherenceEvent.skippedOccurrence(
            planId = "plan",
            planDayIndex = 2,
            occurrenceDate = LocalDate(2026, 9, 1),
            recordedAtEpochMillis = 3,
        )

        val report = PlanAdherenceCalculator.calculate(listOf(first, last, outside), period)

        assertEquals(1, report.skippedOccurrences)
        assertEquals(1, report.rescheduledOccurrences)
        assertEquals(2, report.plannedOccurrences)
    }

    @Test
    fun `rescheduled completion retains one original occurrence after recreation`() {
        val originalDate = LocalDate(2026, 8, 15)
        val targetDate = LocalDate(2026, 8, 20)
        val rescheduled = PlanAdherenceEvent.rescheduledOccurrence(
            planId = "plan-a",
            planDayIndex = 2,
            occurrenceDate = originalDate,
            targetDate = targetDate,
            recordedAtEpochMillis = 1,
        )
        val preferences = WorkoutPreferences(planAdherenceEvents = listOf(rescheduled))
        val completion = PlanAdherenceEvent.plannedCompletion(
            sessionId = "session-1",
            planId = "plan-a",
            planDayIndex = 2,
            date = targetDate,
            occurrenceDate = preferences.originalOccurrenceDate("plan-a", 2, targetDate),
            recordedAtEpochMillis = 2,
        )

        val report = PlanAdherenceCalculator.calculate(listOf(rescheduled, completion), period)

        assertEquals(1, report.plannedCompletions)
        assertEquals(1, report.rescheduledOccurrences)
        assertEquals(1, report.plannedOccurrences)
        assertEquals(100, report.completionPercent)
    }

    @Test
    fun `multiple moves continue to resolve to the first occurrence date`() {
        val firstDate = LocalDate(2026, 8, 15)
        val secondDate = LocalDate(2026, 8, 20)
        val thirdDate = LocalDate(2026, 8, 22)
        val firstMove = PlanAdherenceEvent.rescheduledOccurrence(
            planId = "plan-a",
            planDayIndex = 2,
            occurrenceDate = firstDate,
            targetDate = secondDate,
            recordedAtEpochMillis = 1,
        )
        val preferences = WorkoutPreferences(planAdherenceEvents = listOf(firstMove))

        assertEquals(firstDate, preferences.originalOccurrenceDate("plan-a", 2, secondDate))
        assertEquals(thirdDate, preferences.originalOccurrenceDate("plan-a", 2, thirdDate))
    }

    @Test
    fun `persisted planned occurrence ids are canonicalized before deduplication`() {
        val date = LocalDate(2026, 8, 15)
        val rescheduled = PlanAdherenceEvent.rescheduledOccurrence(
            planId = "plan-a",
            planDayIndex = 2,
            occurrenceDate = date,
            targetDate = LocalDate(2026, 8, 20),
            recordedAtEpochMillis = 1,
        ).copy(occurrenceId = "tampered-reschedule")
        val completion = PlanAdherenceEvent.plannedCompletion(
            sessionId = "session-1",
            planId = "plan-a",
            planDayIndex = 2,
            date = LocalDate(2026, 8, 20),
            occurrenceDate = date,
            recordedAtEpochMillis = 2,
        ).copy(occurrenceId = "tampered-completion")

        val report = PlanAdherenceCalculator.calculate(listOf(rescheduled, completion), period)

        assertEquals(1, report.plannedOccurrences)
        assertEquals(100, report.completionPercent)
    }

    @Test
    fun `timezone determines legacy session local date`() {
        val session = app.kinetic.workout.domain.model.WorkoutSession(
            sessionId = "legacy-manual",
            name = "Manual",
            startedAt = Instant.parse("2026-08-01T23:30:00Z"),
            status = app.kinetic.workout.domain.model.SessionStatus.COMPLETED,
        )
        val localDate = session.startedAt.toLocalDateTime(TimeZone.of("Pacific/Kiritimati")).date

        val report = PlanAdherenceCalculator.calculate(
            events = emptyList(),
            completedSessions = listOf(session),
            period = PlanAdherencePeriod(localDate, localDate),
            timeZone = TimeZone.of("Pacific/Kiritimati"),
        )

        assertEquals(1, report.manualCompletions)
    }

    @Test
    fun `completion events of deleted workouts are ignored when sessions are supplied`() {
        fun session(id: String) = app.kinetic.workout.domain.model.WorkoutSession(
            sessionId = id,
            name = id,
            startedAt = Instant.parse("2026-08-03T10:00:00Z"),
            status = app.kinetic.workout.domain.model.SessionStatus.COMPLETED,
            planId = "plan",
        )
        val kept = PlanAdherenceEvent.plannedCompletion("kept", "plan", 0, LocalDate(2026, 8, 3), LocalDate(2026, 8, 3), 1)
        val deleted = PlanAdherenceEvent.plannedCompletion("deleted", "plan", 1, LocalDate(2026, 8, 4), LocalDate(2026, 8, 4), 2)
        val deletedManual = PlanAdherenceEvent.manualCompletion("deleted-manual", LocalDate(2026, 8, 5), 3)
        val skipped = PlanAdherenceEvent.skippedOccurrence("plan", 2, LocalDate(2026, 8, 6), 4)

        val report = PlanAdherenceCalculator.calculate(
            events = listOf(kept, deleted, deletedManual, skipped),
            completedSessions = listOf(session("kept")),
            period = period,
        )

        assertEquals(1, report.plannedCompletions)
        assertEquals(0, report.manualCompletions)
        assertEquals(1, report.skippedOccurrences)
        assertEquals(2, report.plannedOccurrences)
    }

    @Test
    fun `event persistence is bounded sanitized and idempotent`() {
        val valid = PlanAdherenceEvent.manualCompletion(
            sessionId = "stable",
            date = LocalDate(2026, 8, 1),
            recordedAtEpochMillis = 1,
        )
        val invalid = valid.copy(id = " ", date = "not-a-date")
        val malformedPlanned = valid.copy(
            id = "bad-planned",
            type = app.kinetic.workout.domain.model.preferences.PlanAdherenceEventType.PLANNED_COMPLETION,
            recordedAtEpochMillis = -1,
        )
        val events = List(600) { index -> valid.copy(id = "event-$index", recordedAtEpochMillis = index.toLong()) } +
            invalid + malformedPlanned
        val sanitized = events.sanitizedPlanAdherenceEvents()
        assertEquals(512, sanitized.size)
        assertTrue(sanitized.none { it.id.isBlank() || it.date == "not-a-date" })
        assertTrue(sanitized.none { it.id == "bad-planned" })

        val preferences = WorkoutPreferences()
            .withPlanAdherenceEvent(valid)
            .withPlanAdherenceEvent(valid.copy(recordedAtEpochMillis = 2))
        assertEquals(1, preferences.planAdherenceEvents.size)
        assertEquals(2, preferences.planAdherenceEvents.single().recordedAtEpochMillis)
    }

    @Test
    fun `legacy preference json without adherence field remains compatible`() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = """
            {"version":1,"ui":{},"workout":{},"timer":{},"notifications":{},"backup":{},"developer":{},"user":{}}
        """.trimIndent()

        val decoded = json.decodeFromString<KineticPreferences>(legacy)
        val roundTrip = json.decodeFromString<KineticPreferences>(json.encodeToString(decoded))

        assertEquals(emptyList(), roundTrip.workout.planAdherenceEvents)
    }
}
