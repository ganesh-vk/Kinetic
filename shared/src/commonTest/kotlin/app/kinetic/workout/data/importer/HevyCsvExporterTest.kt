package app.kinetic.workout.data.importer

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class HevyCsvExporterTest {
    private val exporter = HevyCsvExporter()
    private val parser = HevyCsvParser()
    private val utc = TimeZone.UTC

    @Test
    fun performed_bodyweight_and_components_round_trip_without_recalculating_legacy_rows() {
        val sets = listOf(
            RecordedSet(id = 1, reps = 8, weightKg = 100.0, bodyweightKg = 80.0),
            RecordedSet(id = 2, reps = 8, weightKg = 0.0, bodyweightKg = 0.0),
            RecordedSet(id = 3, reps = 8, weightKg = 20.0),
        )
        val session = WorkoutSession("body", name = "Body", status = SessionStatus.COMPLETED,
            startedAt = LocalDateTime(2026, 7, 13, 20, 0).toInstant(utc), endedAt = LocalDateTime(2026, 7, 13, 21, 0).toInstant(utc),
            exercises = listOf(ExerciseInSession(exercise = Exercise("body", "Body"), order = 0, sets = sets)))
        val csv = exporter.export(listOf(session), utc)
        assertTrue(csv.lineSequence().first().endsWith("\"bodyweight_kg\""))
        val parsed = parser.parse(csv, utc)
        assertEquals(sets, parsed.workouts.single().exercises.single().sets)
        assertEquals(0, parsed.skippedRows)
        val invalid = parser.parse(csv.replace("\"80.0\"", "\"101.0\""), utc)
        assertEquals(1, invalid.skippedRows)
        assertEquals(sets.drop(1).mapIndexed { index, set -> set.copy(id = index + 1) }, invalid.workouts.single().exercises.single().sets)
        val legacy = exporter.export(listOf(session.copy(exercises = session.exercises.map { it.copy(sets = listOf(sets.last())) })), utc)
        assertTrue(!legacy.contains("bodyweight_kg"))
    }

    @Test
    fun superset_id_column_is_kept_with_blank_values() {
        fun occurrence(name: String, order: Int) = ExerciseInSession(
            exercise = Exercise(name.lowercase(), name), order = order,
            sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 20.0)),
        )
        val session = WorkoutSession("upper", name = "Upper", status = SessionStatus.COMPLETED,
            startedAt = LocalDateTime(2026, 7, 13, 20, 0).toInstant(utc), endedAt = LocalDateTime(2026, 7, 13, 21, 0).toInstant(utc),
            exercises = listOf(occurrence("Bench", 0), occurrence("Row", 1)))
        val csv = exporter.export(listOf(session), utc)
        assertTrue(csv.lines()[0].contains("\"exercise_title\",\"superset_id\",\"exercise_notes\""))
        assertTrue(csv.lines()[1].contains("\"Bench\",\"\","))
        assertTrue(csv.lines()[2].contains("\"Row\",\"\","))
        assertEquals(listOf("Bench", "Row"), parser.parse(csv, utc).workouts.single().exercises.map { it.name })
    }

    @Test
    fun exports_legacy_bodyweight_assisted_and_zero_rep_values_without_normalizing() {
        val sets = listOf(
            RecordedSet(reps = 8, weightKg = null),
            RecordedSet(reps = 0, weightKg = 0.0),
            RecordedSet(reps = 8, weightKg = -20.0, rpe = 11.0, distanceMeters = -1.0),
        )
        val session = WorkoutSession(
            sessionId = "legacy", name = "Legacy", status = SessionStatus.COMPLETED,
            startedAt = LocalDateTime(2026, 7, 13, 20, 0).toInstant(utc),
            endedAt = LocalDateTime(2026, 7, 13, 21, 0).toInstant(utc),
            exercises = listOf(ExerciseInSession(exercise = Exercise("legacy", "Legacy"), order = 0, sets = sets)),
        )
        val csv = exporter.export(listOf(session), utc)
        assertTrue(csv.contains("\"-20.0\",\"8\",\"-0.001\",\"\",\"11.0\""))
        assertEquals(sets, session.exercises.single().sets)
        val overflow = session.copy(exercises = session.exercises.map { it.copy(sets = listOf(RecordedSet(reps = 2, weightKg = Double.MAX_VALUE))) })
        assertFailsWith<IllegalArgumentException> { exporter.export(listOf(overflow), utc) }
    }

    @Test
    fun exports_csv_that_round_trips_through_the_hevy_parser() {
        val session = WorkoutSession(
            sessionId = "session-1",
            name = "Upper, \"A\"",
            description = "Hard, \"day\"",
            exercises = listOf(
                ExerciseInSession(
                    exercise = Exercise(id = "bench", name = "Bench, Press"),
                    order = 0,
                    notes = "Felt \"great\"",
                    sets = listOf(
                        RecordedSet(
                            id = 1,
                            setType = SetType.PR,
                            reps = 5,
                            weightKg = 92.5,
                            rpe = 9.5,
                        ),
                    ),
                ),
            ),
            startedAt = LocalDateTime(2026, 7, 13, 20, 52).toInstant(utc),
            endedAt = LocalDateTime(2026, 7, 13, 21, 58).toInstant(utc),
            status = SessionStatus.COMPLETED,
        )

        val csv = exporter.export(listOf(session), utc)
        val parsed = parser.parse(csv, utc).workouts.single()
        val exercise = parsed.exercises.single()
        val set = exercise.sets.single()

        assertTrue(csv.startsWith("\"title\",\"start_time\",\"end_time\""))
        assertEquals(session.name, parsed.name)
        assertEquals(session.description, parsed.description)
        assertEquals(session.sessionId, parsed.sessionId)
        assertEquals("Bench, Press", exercise.name)
        assertEquals("Felt \"great\"", exercise.notes)
        assertIs<SetType.PR>(set.setType)
        assertEquals(92.5, set.weightKg)
        assertEquals(5, set.reps)
        assertEquals(9.5, set.rpe)
    }

    @Test
    fun rejects_empty_or_non_completed_exports() {
        assertFailsWith<IllegalArgumentException> { exporter.export(emptyList(), utc) }

        val inProgress = WorkoutSession(
            sessionId = "session-1",
            name = "Upper",
            startedAt = LocalDateTime(2026, 7, 13, 20, 52).toInstant(utc),
            status = SessionStatus.IN_PROGRESS,
        )
        assertFailsWith<IllegalArgumentException> { exporter.export(listOf(inProgress), utc) }
    }

    @Test
    fun preserves_adjacent_duplicate_exercise_blocks() {
        val exercise = Exercise(id = "curl", name = "Curl")
        val session = WorkoutSession(
            sessionId = "session-duplicate-exercises",
            name = "Arms",
            exercises = listOf(
                ExerciseInSession(exercise = exercise, order = 0, sets = listOf(RecordedSet(reps = 10, weightKg = 12.0))),
                ExerciseInSession(exercise = exercise, order = 1, sets = listOf(RecordedSet(reps = 8, weightKg = 14.0))),
            ),
            startedAt = LocalDateTime(2026, 7, 13, 20, 0).toInstant(utc),
            endedAt = LocalDateTime(2026, 7, 13, 21, 0).toInstant(utc),
            status = SessionStatus.COMPLETED,
        )

        val parsed = parser.parse(exporter.export(listOf(session), utc), utc).workouts.single()

        assertEquals(2, parsed.exercises.size)
        assertEquals(listOf(12.0, 14.0), parsed.exercises.map { it.sets.single().weightKg })
    }

    @Test
    fun exports_duration_sets_without_a_weight() {
        val exercise = Exercise(
            id = "treadmill",
            name = "Treadmill Run",
            trackingType = ExerciseTrackingType.DURATION,
        )
        val session = WorkoutSession(
            sessionId = "session-duration",
            name = "Cardio",
            exercises = listOf(
                ExerciseInSession(
                    exercise = exercise,
                    order = 0,
                    sets = listOf(RecordedSet(reps = 1, weightKg = null, duration = 45.seconds)),
                ),
            ),
            startedAt = LocalDateTime(2026, 7, 13, 20, 0).toInstant(utc),
            endedAt = LocalDateTime(2026, 7, 13, 21, 0).toInstant(utc),
            status = SessionStatus.COMPLETED,
        )

        val parsed = parser.parse(exporter.export(listOf(session), utc), utc)

        assertEquals(45.seconds, parsed.workouts.single().exercises.single().sets.single().duration)
        assertEquals(null, parsed.workouts.single().exercises.single().sets.single().weightKg)
    }
}
