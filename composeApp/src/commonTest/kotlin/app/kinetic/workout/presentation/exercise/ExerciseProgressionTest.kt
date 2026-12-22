package app.kinetic.workout.presentation.exercise

import app.kinetic.workout.domain.stats.ExerciseProgressionMetric
import app.kinetic.workout.domain.stats.ExerciseProgressionPoint
import app.kinetic.workout.domain.stats.cutoffInstant
import app.kinetic.workout.domain.stats.defaultProgressionMetric
import app.kinetic.workout.domain.stats.exerciseProgressionPoints
import app.kinetic.workout.domain.stats.progressionInterpretation
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.time.Duration.Companion.seconds

class ExerciseProgressionTest {
    private val exercise = Exercise("exercise", "Press", equipment = setOf(Equipment.BARBELL))

    @Test
    fun `each metric uses eligible set definitions`() {
        val session = session(
            "one",
            "2026-01-01T10:00:00Z",
            listOf(
                RecordedSet(reps = 1, weightKg = 200.0, setType = SetType.Warmup),
                RecordedSet(reps = 5, weightKg = 100.0),
                RecordedSet(reps = 10, weightKg = 80.0),
            ),
        )

        fun value(metric: ExerciseProgressionMetric) = exerciseProgressionPoints(
            listOf(session), exercise.id, metric, OneRepMaxFormula.EPLEY, TimeZone.UTC,
        ).single().valueKg

        assertEquals(100.0, value(ExerciseProgressionMetric.TOP_SET))
        assertEquals(800.0, value(ExerciseProgressionMetric.BEST_SET_VOLUME))
        assertEquals(1_500.0, value(ExerciseProgressionMetric.TOTAL_VOLUME))
        assertEquals(15.0, value(ExerciseProgressionMetric.TOTAL_REPS))
        assertEquals(116.666, value(ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX), 0.001)
    }

    @Test
    fun `default is heaviest weight only for externally weighted strength`() {
        assertEquals(ExerciseProgressionMetric.TOP_SET, defaultProgressionMetric(exercise))
        assertEquals(
            ExerciseProgressionMetric.TOTAL_VOLUME,
            defaultProgressionMetric(exercise.copy(equipment = setOf(Equipment.BODYWEIGHT))),
        )
        assertEquals(
            ExerciseProgressionMetric.TOTAL_VOLUME,
            defaultProgressionMetric(exercise.copy(category = ExerciseCategory.CARDIO)),
        )
        assertEquals(
            ExerciseProgressionMetric.TOTAL_VOLUME,
            defaultProgressionMetric(exercise.copy(equipment = emptySet())),
        )
    }

    @Test
    fun `time range filter filters out sessions before cutoff`() {
        val s1 = session("s1", "2026-01-01T10:00:00Z", listOf(RecordedSet(reps = 5, weightKg = 50.0)))
        val s2 = session("s2", "2026-06-01T10:00:00Z", listOf(RecordedSet(reps = 5, weightKg = 60.0)))

        val cutoff = Instant.parse("2026-05-01T00:00:00Z")
        val points = exerciseProgressionPoints(
            sessions = listOf(s1, s2),
            exerciseId = exercise.id,
            metric = ExerciseProgressionMetric.TOP_SET,
            formula = OneRepMaxFormula.EPLEY,
            timeZone = TimeZone.UTC,
            cutoffInstant = cutoff,
        )

        assertEquals(1, points.size)
        assertEquals("s2", points.first().sessionId)
    }

    @Test
    fun `duration exercises progress by total duration`() {
        val durationExercise = exercise.copy(
            trackingType = ExerciseTrackingType.DURATION,
            category = ExerciseCategory.CARDIO,
        )
        val session = WorkoutSession(
            sessionId = "duration",
            name = "duration",
            exercises = listOf(
                ExerciseInSession(
                    exercise = durationExercise,
                    order = 0,
                    sets = listOf(
                        RecordedSet(reps = 1, weightKg = null, duration = 90.seconds),
                        RecordedSet(reps = 1, weightKg = null, duration = 30.seconds),
                    ),
                ),
            ),
            startedAt = Instant.parse("2026-01-01T10:00:00Z"),
            endedAt = Instant.parse("2026-01-01T10:10:00Z"),
            status = SessionStatus.COMPLETED,
        )

        val points = exerciseProgressionPoints(
            sessions = listOf(session),
            exerciseId = durationExercise.id,
            metric = ExerciseProgressionMetric.DURATION,
            formula = OneRepMaxFormula.EPLEY,
            timeZone = TimeZone.UTC,
        )

        assertEquals(ExerciseProgressionMetric.DURATION, defaultProgressionMetric(durationExercise))
        assertEquals(120.0, points.single().valueKg)
    }

    @Test
    fun `points retain same-day sessions and use local calendar labels`() {
        val points = exerciseProgressionPoints(
            sessions = listOf(
                session("later", "2026-01-02T00:45:00Z", listOf(RecordedSet(reps = 5, weightKg = 60.0))),
                session("earlier", "2026-01-02T00:15:00Z", listOf(RecordedSet(reps = 5, weightKg = 50.0))),
            ),
            exerciseId = exercise.id,
            metric = ExerciseProgressionMetric.TOP_SET,
            formula = OneRepMaxFormula.EPLEY,
            timeZone = TimeZone.of("America/Los_Angeles"),
        )

        assertEquals(listOf("earlier", "later"), points.map { it.sessionId })
        assertEquals(listOf("1/1", "1/1"), points.map { it.dateLabel })
    }

    @Test
    fun `interpretation covers percentage stable gap and zero baseline`() {
        val dates = listOf("01-01", "01-08", "01-15", "01-22", "01-29", "02-05", "02-12", "02-19", "02-26")
        val weekly = dates.mapIndexed { index, date ->
            point(index.toString(), "2026-${date}T10:00:00Z", 100.0 + index * 0.525)
        }
        assertEquals(
            "One Rep Max up 4.2% over 8 weeks.",
            progressionInterpretation(ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX, weekly, TimeZone.UTC),
        )
        val stable = (1..5).map { point("s$it", "2026-02-0${it}T10:00:00Z", 100.0 + it % 2) }
        assertEquals(
            "Stable across the last 5 sessions.",
            progressionInterpretation(ExerciseProgressionMetric.TOP_SET, stable, TimeZone.UTC),
        )
        assertEquals(
            "First session in 31 days.",
            progressionInterpretation(
                ExerciseProgressionMetric.TOTAL_VOLUME,
                listOf(point("a", "2026-01-01T10:00:00Z", 100.0), point("b", "2026-02-01T10:00:00Z", 120.0)),
                TimeZone.UTC,
            ),
        )
        assertTrue(
            progressionInterpretation(
                ExerciseProgressionMetric.TOTAL_VOLUME,
                listOf(point("a", "2026-03-01T10:00:00Z", 0.0), point("b", "2026-03-02T10:00:00Z", 20.0)),
                TimeZone.UTC,
            ).startsWith("Increased from zero"),
        )
        assertTrue(
            progressionInterpretation(
                ExerciseProgressionMetric.TOTAL_VOLUME,
                listOf(point("a", "2026-03-01T10:00:00Z", 0.0), point("b", "2026-03-02T10:00:00Z", 0.001)),
                TimeZone.UTC,
            ).startsWith("Increased from zero"),
        )
    }

    @Test
    fun `non finite metric results do not reach chart points`() {
        val session = session(
            "overflow",
            "2026-01-01T10:00:00Z",
            listOf(RecordedSet(reps = Int.MAX_VALUE, weightKg = Double.MAX_VALUE)),
        )

        ExerciseProgressionMetric.entries.forEach { metric ->
            assertTrue(
                exerciseProgressionPoints(
                    listOf(session), exercise.id, metric, OneRepMaxFormula.EPLEY, TimeZone.UTC,
                ).isEmpty(),
            )
        }
    }

    private fun session(id: String, instant: String, sets: List<RecordedSet>) = WorkoutSession(
        sessionId = id,
        name = id,
        exercises = listOf(ExerciseInSession(exercise = exercise, order = 0, sets = sets)),
        startedAt = Instant.parse(instant),
        endedAt = Instant.parse(instant),
        status = SessionStatus.COMPLETED,
    )

    private fun point(id: String, instant: String, value: Double) = ExerciseProgressionPoint(
        sessionId = id,
        performedAt = Instant.parse(instant),
        valueKg = value,
        dateLabel = "",
    )
}
