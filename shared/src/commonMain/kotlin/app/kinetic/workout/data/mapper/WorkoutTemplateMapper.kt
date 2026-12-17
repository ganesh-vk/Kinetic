package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.defaultSetTargets
import app.kinetic.workout.domain.model.withNormalizedSupersets
import kotlin.time.Duration.Companion.seconds

fun WorkoutTemplateEntity.toDomain(exercises: List<ExerciseInTemplate>): WorkoutTemplate =
    WorkoutTemplate(
        id = id,
        name = name,
        description = description,
        exercises = exercises.withNormalizedSupersets(),
        estimatedDuration = estimatedDurationSeconds?.seconds,
        notes = notes,
    )

fun WorkoutTemplate.toEntity(): WorkoutTemplateEntity =
    WorkoutTemplateEntity(
        id = id,
        name = name,
        description = description,
        estimatedDurationSeconds = estimatedDuration?.inWholeSeconds,
        notes = notes,
    )

fun TemplateExerciseEntity.toDomain(
    exercise: Exercise,
    setTargets: List<TemplateSetTarget> = defaultSetTargets(targetSets, targetReps),
): ExerciseInTemplate =
    ExerciseInTemplate(
        exercise = exercise,
        order = exerciseOrder,
        targetSets = setTargets.size,
        targetReps = targetReps,
        targetWeightKg = targetWeightKg,
        restBetweenSets = restBetweenSetsSeconds.seconds,
        notes = notes,
        setTargets = setTargets,
        progressionType = progressionType.toProgressionType(),
        progressionMinReps = progressionMinReps,
        progressionMaxReps = progressionMaxReps,
        progressionIncrementKg = progressionIncrementKg,
        progressionPercentage = progressionPercentage,
        supersetGroup = supersetGroup,
    )

fun ExerciseInTemplate.toEntity(templateId: String): TemplateExerciseEntity =
    TemplateExerciseEntity(
        templateId = templateId,
        exerciseId = exercise.id,
        exerciseOrder = order,
        targetSets = targetSets,
        targetReps = targetReps,
        targetWeightKg = targetWeightKg,
        restBetweenSetsSeconds = restBetweenSets.inWholeSeconds,
        notes = notes,
        progressionType = progressionType.name,
        progressionMinReps = progressionMinReps,
        progressionMaxReps = progressionMaxReps,
        progressionIncrementKg = progressionIncrementKg,
        progressionPercentage = progressionPercentage,
        supersetGroup = supersetGroup,
    )

fun TemplateSetTargetEntity.toDomain(): TemplateSetTarget =
    TemplateSetTarget(
        order = setOrder,
        setType = setType.toSetType(),
        targetReps = targetReps,
    )

fun TemplateSetTarget.toEntity(templateId: String, exerciseOrder: Int): TemplateSetTargetEntity =
    TemplateSetTargetEntity(
        templateId = templateId,
        exerciseOrder = exerciseOrder,
        setOrder = order,
        setType = setType.toStorageName(),
        targetReps = targetReps,
    )

private fun String.toSetType(): SetType =
    when (uppercase()) {
        "WARMUP" -> SetType.Warmup
        "DROP" -> SetType.Drop
        "FAILURE" -> SetType.Failure
        "PR" -> SetType.PR
        else -> SetType.Normal
    }

private fun String.toProgressionType(): ProgressionType =
    runCatching { ProgressionType.valueOf(uppercase()) }.getOrDefault(ProgressionType.NONE)

private fun SetType.toStorageName(): String =
    when (this) {
        SetType.Normal -> "NORMAL"
        SetType.Warmup -> "WARMUP"
        SetType.Drop -> "DROP"
        SetType.Failure -> "FAILURE"
        SetType.PR -> "PR"
    }
