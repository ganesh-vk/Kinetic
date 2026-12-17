package app.kinetic.workout.domain.stats

import app.kinetic.workout.data.importer.HevyCsvExporter
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTimedValue

/** Java-host-only pure-work timing, not a UI, startup, allocation, or device benchmark. */
class LargeHistoryMeasurementTest {
    @Test
    fun measures_large_history_calculators_and_export_without_timing_assertions() {
        for (count in listOf(1_000, 10_000)) {
            val sessions = history(count)
            measure("records", count) {
                PersonalRecordCalculator.achievements(sessions, OneRepMaxFormula.EPLEY).also {
                    assertTrue(it.isNotEmpty())
                }.size
            }
            measure("streak", count) {
                StreakCalculator.calculate(sessions, LocalDate(2050, 1, 1), TimeZone.UTC).also {
                    assertEquals(count, it.bestStreak)
                }.bestStreak
            }
            measure("csv", count) {
                HevyCsvExporter().export(sessions, TimeZone.UTC).also {
                    assertEquals(count * 24 + 1, it.count { char -> char == '\n' })
                }.length
            }
        }
    }

    private fun measure(operation: String, count: Int, block: () -> Int) {
        repeat(3) { block() }
        val samples = List(7) { measureTimedValue(block) }
        val times = samples.map { it.duration.inWholeMicroseconds / 1000.0 }.sorted()
        println("large-history operation=$operation sessions=$count sets=${count * 24} warmups=3 samples_ms=$times result=${samples.last().value}")
    }

    private fun history(count: Int): List<WorkoutSession> = List(count) { index ->
        WorkoutSession(
            sessionId = "session-$index", name = "Workout $index", status = SessionStatus.COMPLETED,
            startedAt = Instant.fromEpochSeconds(1_577_836_800L + index * 86_400L),
            endedAt = Instant.fromEpochSeconds(1_577_840_400L + index * 86_400L),
            exercises = List(6) { exercise ->
                ExerciseInSession(
                    exercise = Exercise("exercise-$exercise", "Exercise $exercise"), order = exercise,
                    sets = List(4) { set -> RecordedSet(id = set + 1, reps = 8, weightKg = 40.0 + index % 100) },
                )
            },
        )
    }
}
