package app.kinetic.workout.data.mapper

import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Instant

class WorkoutTemplateMapperTest {
    @Test
    fun template_entities_round_trip_nested_exercise_targets() {
        val exercise = Exercise(
            id = "exercise-1",
            name = "Bench Press",
            primaryMuscleGroup = MuscleGroup.CHEST,
            equipment = setOf(Equipment.BARBELL),
            createdAt = Instant.fromEpochMilliseconds(1),
            updatedAt = Instant.fromEpochMilliseconds(2),
        )
        val template = WorkoutTemplate(
            id = "template-1",
            name = "Push Day",
            description = "Chest focus",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = exercise,
                    order = 1,
                    targetSets = 2,
                    targetReps = 8,
                    targetWeightKg = 100.0,
                    restBetweenSets = 90.seconds,
                    notes = "Pause reps",
                    setTargets = listOf(
                        TemplateSetTarget(order = 1, setType = SetType.Warmup, targetReps = 10),
                        TemplateSetTarget(order = 2, setType = SetType.Normal, targetReps = 8),
                    ),
                    progressionType = ProgressionType.DOUBLE_PROGRESSION,
                    progressionMinReps = 8,
                    progressionMaxReps = 12,
                    progressionIncrementKg = 2.5,
                ),
            ),
            estimatedDuration = 45.minutes,
            notes = "Keep shoulders packed",
        )

        val templateEntity = template.toEntity()
        val exerciseEntity = template.exercises.first().toEntity(template.id)
        val targetEntities = template.exercises.first().setTargets.map { it.toEntity(template.id, 1) }
        val exerciseInTemplate = exerciseEntity.toDomain(
            exercise = exercise,
            setTargets = targetEntities.map { it.toDomain() },
        )
        val result = templateEntity.toDomain(listOf(exerciseInTemplate))

        assertEquals(template, result)
    }
}
