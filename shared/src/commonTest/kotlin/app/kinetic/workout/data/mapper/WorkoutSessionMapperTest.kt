package app.kinetic.workout.data.mapper

import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ForceType
import app.kinetic.workout.domain.model.MechanicsType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Instant

class WorkoutSessionMapperTest {
    private val now = Instant.fromEpochMilliseconds(1_000)
    private val sessionId = "test-session-1"

    private fun createExercise() =
        Exercise(
            id = "exercise-1",
            name = "Squat",
            primaryMuscleGroup = MuscleGroup.QUADS,
            equipment = setOf(Equipment.BARBELL),
            mechanicsType = MechanicsType.COMPOUND,
            forceType = ForceType.PUSH,
            category = ExerciseCategory.STRENGTH,
        )

    @Test
    fun session_round_trips_through_entity() {
        val session =
            WorkoutSession(
                sessionId = sessionId,
                templateId = "template-1",
                templateNameSnapshot = "Push Day",
                name = "Morning Workout",
                description = "Heavy push day",
                startedAt = now,
                endedAt = now + 45.minutes,
                status = SessionStatus.COMPLETED,
                notes = "Felt strong",
                version = 2,
            )

        val result = session.toEntity().toDomain(emptyList())

        assertEquals(session, result)
    }

    @Test
    fun session_round_trip_preserves_null_template_fields() {
        val session =
            WorkoutSession(
                sessionId = sessionId,
                name = "Freestyle Workout",
                startedAt = now,
            )

        val restored = session.toEntity().toDomain(emptyList())

        assertNull(restored.templateId)
        assertNull(restored.templateNameSnapshot)
        assertNull(restored.description)
        assertNull(restored.endedAt)
        assertNull(restored.notes)
        assertEquals(SessionStatus.IN_PROGRESS, restored.status)
        assertEquals(0L, restored.version)
    }

    @Test
    fun exercise_in_session_round_trips_through_entity() {
        val exercise = createExercise()
        val sets =
            listOf(
                RecordedSet(reps = 10, weightKg = 100.0, setType = SetType.Warmup),
                RecordedSet(reps = 8, weightKg = 120.0, setType = SetType.Normal),
                RecordedSet(reps = 6, weightKg = 140.0, setType = SetType.PR),
            )
        val exerciseInSession =
            ExerciseInSession(
                exercise = exercise,
                order = 1,
                targetSets = 3,
                targetReps = 10,
                targetWeightKg = 100.0,
                restBetweenSets = 2.minutes,
                sets = sets,
            )

        val entity = exerciseInSession.toEntity(sessionId)
        val setEntities = sets.mapIndexed { index, set -> set.toEntity(entity.id, index + 1) }
        val restored = entity.toDomain(exercise, setEntities.map { it.toDomain() })

        assertEquals(exercise.id, restored.exercise.id)
        assertEquals(exerciseInSession.order, restored.order)
        assertEquals(exerciseInSession.targetSets, restored.targetSets)
        assertEquals(exerciseInSession.targetReps, restored.targetReps)
        assertEquals(exerciseInSession.targetWeightKg, restored.targetWeightKg)
        assertEquals(exerciseInSession.restBetweenSets, restored.restBetweenSets)
        assertEquals(exerciseInSession.sets.size, restored.sets.size)
    }

    @Test
    fun recorded_set_round_trips_through_entity() {
        val set =
            RecordedSet(
                reps = 10,
                weightKg = 100.0,
                setType = SetType.Normal,
                duration = 30.seconds,
                rpe = 8.0,
                restTaken = 90.seconds,
                notes = "Easy",
            )

        val restored = set.toEntity(sessionExerciseId = 1, setOrder = 2).toDomain()

        assertEquals(2, restored.id)
        assertEquals(set.reps, restored.reps)
        assertEquals(set.weightKg, restored.weightKg)
        assertEquals(set.setType, restored.setType)
        assertEquals(set.duration, restored.duration)
        assertEquals(set.rpe, restored.rpe)
        assertEquals(set.restTaken, restored.restTaken)
        assertEquals(set.notes, restored.notes)
    }

    @Test
    fun all_set_types_round_trip() {
        val types = listOf(SetType.Normal, SetType.Warmup, SetType.Drop, SetType.Failure, SetType.PR)

        types.forEach { setType ->
            val restored = RecordedSet(reps = 5, weightKg = 50.0, setType = setType).toEntity(1, 1).toDomain()
            assertEquals(setType, restored.setType)
        }
    }
}
