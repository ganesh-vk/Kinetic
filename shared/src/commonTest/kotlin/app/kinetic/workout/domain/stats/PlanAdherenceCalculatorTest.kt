package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.PlanAdherenceEvent
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.model.preferences.sanitizedPlanAdherenceEvents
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
    fun `counts retries once and distinguishes completed skipped and manual workouts`() {
        val planned = PlanAdherenceEvent.plannedCompletion("session-1", "plan-a", 0, LocalDate(2026, 8, 2), 2)
        val skipped = PlanAdherenceEvent.skippedWorkout("plan-a", 1, LocalDate(2026, 8, 8), 3)
        val manual = PlanAdherenceEvent.manualCompletion("manual-1", LocalDate(2026, 8, 21), 5)

        val report = PlanAdherenceCalculator.calculate(
            events = listOf(planned, planned.copy(recordedAtEpochMillis = 9), skipped, manual),
            period = period,
        )

        assertEquals(1, report.plannedCompletions)
        assertEquals(1, report.skippedOccurrences)
        assertEquals(1, report.manualCompletions)
        assertEquals(2, report.plannedOccurrences)
        assertEquals(50, report.completionPercent)
    }

    @Test
    fun `same workout skipped twice and completed twice on one date stays four events`() {
        val date = LocalDate(2026, 8, 8)
        val events = listOf(
            PlanAdherenceEvent.skippedWorkout("plan-a", 0, date, 1),
            PlanAdherenceEvent.skippedWorkout("plan-a", 0, date, 1),
            PlanAdherenceEvent.plannedCompletion("session-1", "plan-a", 0, date, 1),
            PlanAdherenceEvent.plannedCompletion("session-2", "plan-a", 0, date, 1),
        )
        val stored = events.fold(WorkoutPreferences()) { preferences, event -> preferences.withPlanAdherenceEvent(event) }

        val report = PlanAdherenceCalculator.calculate(stored.planAdherenceEvents, period)

        assertEquals(2, report.skippedOccurrences)
        assertEquals(2, report.plannedCompletions)
        assertEquals(4, report.plannedOccurrences)
    }

    @Test
    fun `period boundaries are inclusive`() {
        val events = listOf(period.startDate, period.endDateInclusive, LocalDate(2026, 9, 1))
            .map { PlanAdherenceEvent.skippedWorkout("plan", 0, it, 1) }

        assertEquals(2, PlanAdherenceCalculator.calculate(events, period).skippedOccurrences)
    }

    @Test
    fun `legacy dated events decode keep their slot and count only when completed or skipped`() {
        // Moved into September and completed, moved and never done, and skipped.
        val legacy = """
            {"workout":{"planDayWeekdays":{"plan-a":[1,3,5]},"upNextPlanDayIndices":{"plan-a":2},
            "upNextDates":{"plan-a":"2026-09-04"},"planAdherenceEvents":[
            {"id":"reschedule:plan-a:0:2026-08-31","type":"RESCHEDULED_OCCURRENCE","date":"2026-09-02",
             "recordedAtEpochMillis":1,"planId":"plan-a","planDayIndex":0,"occurrenceId":"plan-a:0:2026-08-31",
             "occurrenceDate":"2026-08-31","targetDate":"2026-09-02"},
            {"id":"completion:s1","type":"PLANNED_COMPLETION","date":"2026-09-02","recordedAtEpochMillis":2,
             "planId":"plan-a","planDayIndex":0,"sessionId":"s1","occurrenceId":"plan-a:0:2026-08-31",
             "occurrenceDate":"2026-08-31"},
            {"id":"reschedule:plan-a:2:2026-08-30","type":"RESCHEDULED_OCCURRENCE","date":"2026-09-04",
             "recordedAtEpochMillis":3,"planId":"plan-a","planDayIndex":2,"occurrenceId":"plan-a:2:2026-08-30",
             "occurrenceDate":"2026-08-30","targetDate":"2026-09-04"},
            {"id":"skip:plan-a:1:2026-08-26","type":"SKIPPED_OCCURRENCE","date":"2026-08-26",
             "recordedAtEpochMillis":4,"planId":"plan-a","planDayIndex":1,"occurrenceId":"plan-a:1:2026-08-26",
             "occurrenceDate":"2026-08-26"}]}}
        """.trimIndent()
        val json = Json { ignoreUnknownKeys = true }

        val decoded = json.decodeFromString<KineticPreferences>(legacy)
        val workout = json.decodeFromString<KineticPreferences>(json.encodeToString(decoded)).workout

        assertEquals(mapOf("plan-a" to 2), workout.upNextPlanDayIndices)
        assertEquals(4, workout.planAdherenceEvents.sanitizedPlanAdherenceEvents().size)
        val report = PlanAdherenceCalculator.calculate(workout.planAdherenceEvents, period)
        assertEquals(1, report.plannedCompletions)
        assertEquals(1, report.skippedOccurrences)
        assertEquals(2, report.plannedOccurrences)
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
        val kept = PlanAdherenceEvent.plannedCompletion("kept", "plan", 0, LocalDate(2026, 8, 3), 1)
        val deleted = PlanAdherenceEvent.plannedCompletion("deleted", "plan", 1, LocalDate(2026, 8, 4), 2)
        val deletedManual = PlanAdherenceEvent.manualCompletion("deleted-manual", LocalDate(2026, 8, 5), 3)
        val skipped = PlanAdherenceEvent.skippedWorkout("plan", 2, LocalDate(2026, 8, 6), 4)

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
