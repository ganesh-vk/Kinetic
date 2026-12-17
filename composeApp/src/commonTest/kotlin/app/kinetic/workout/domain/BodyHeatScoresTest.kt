package app.kinetic.workout.domain

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class BodyHeatScoresTest {
    @Test
    fun `bench gets fractional secondary credit without duplicate primary or warmups`() {
        val session = WorkoutSession(
            sessionId = "bench", name = "Bench", startedAt = Instant.fromEpochMilliseconds(0),
            exercises = listOf(ExerciseInSession(
                exercise = Exercise("bench", "Bench", primaryMuscleGroup = MuscleGroup.CHEST,
                    secondaryMuscleGroups = setOf(MuscleGroup.CHEST, MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS)),
                order = 0,
                sets = List(3) { RecordedSet(id = it + 1, reps = 8, weightKg = 60.0) } +
                    RecordedSet(id = 4, reps = 8, weightKg = 20.0, setType = SetType.Warmup),
            )),
        )
        assertEquals(mapOf(MuscleGroup.CHEST to 3.0, MuscleGroup.TRICEPS to 1.5, MuscleGroup.SHOULDERS to 1.5), calculateBodyHeatScores(listOf(session)))
        val fourSets = session.copy(exercises = session.exercises.map {
            it.copy(sets = it.sets + RecordedSet(id = 5, reps = 8, weightKg = 60.0))
        })
        assertEquals(mapOf(MuscleGroup.CHEST to 4.0, MuscleGroup.TRICEPS to 2.0, MuscleGroup.SHOULDERS to 2.0), calculateBodyHeatScores(listOf(fourSets)))
        val fullBody = session.copy(exercises = session.exercises.map {
            it.copy(exercise = it.exercise.copy(primaryMuscleGroup = MuscleGroup.FULL_BODY))
        })
        assertEquals(3.0, calculateBodyHeatScores(listOf(fullBody))[MuscleGroup.CHEST])
        assertEquals(3.0, calculateBodyHeatScores(listOf(fullBody))[MuscleGroup.SHOULDERS])
    }
    @Test
    fun `primary muscle set counts exclude secondary muscles and unlogged rows`() {
        val session = WorkoutSession(
            sessionId = "session-1",
            name = "Workout",
            startedAt = Instant.fromEpochMilliseconds(0),
            exercises = listOf(
                ExerciseInSession(
                    exercise = Exercise(
                        id = "bench",
                        name = "Bench Press",
                        primaryMuscleGroup = MuscleGroup.CHEST,
                        secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS),
                    ),
                    order = 1,
                    sets = listOf(
                        RecordedSet(id = 1, reps = 8, weightKg = 60.0),
                        RecordedSet(id = 2, reps = 8, weightKg = 60.0),
                        RecordedSet(id = 4, setType = SetType.Warmup, reps = 12, weightKg = 20.0),
                    ),
                ),
                ExerciseInSession(
                    exercise = Exercise(
                        id = "fly",
                        name = "Chest Fly",
                        primaryMuscleGroup = MuscleGroup.CHEST,
                    ),
                    order = 2,
                    sets = listOf(RecordedSet(id = 3, reps = 10, weightKg = 20.0)),
                ),
                ExerciseInSession(
                    exercise = Exercise(
                        id = "row",
                        name = "Row",
                        primaryMuscleGroup = MuscleGroup.BACK,
                    ),
                    order = 3,
                ),
            ),
        )

        assertEquals(mapOf(MuscleGroup.CHEST to 3), calculatePrimaryMuscleSetCounts(session))
        assertEquals(3.0, calculateBodyHeatScores(listOf(session))[MuscleGroup.CHEST])
        assertEquals(1.0, calculateBodyHeatScores(listOf(session))[MuscleGroup.TRICEPS])
    }
}
