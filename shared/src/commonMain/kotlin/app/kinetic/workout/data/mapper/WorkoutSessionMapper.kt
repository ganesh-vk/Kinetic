package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.withNormalizedSupersets
import kotlin.time.Duration.Companion.seconds

fun WorkoutSessionEntity.toDomain(exercises: List<ExerciseInSession>): WorkoutSession =
    WorkoutSession(
        sessionId = sessionId,
        templateId = templateId,
        planId = planId,
        templateNameSnapshot = templateNameSnapshot,
        name = name,
        description = description,
        exercises = exercises.withNormalizedSupersets(),
        startedAt = startedAt,
        endedAt = endedAt,
        status = SessionStatus.valueOf(status),
        notes = notes,
        version = version,
        photoUris = photoUris.lines().filter { it.isNotBlank() },
    )

fun WorkoutSession.toEntity(): WorkoutSessionEntity =
    WorkoutSessionEntity(
        sessionId = sessionId,
        templateId = templateId,
        planId = planId,
        templateNameSnapshot = templateNameSnapshot,
        name = name,
        description = description,
        startedAt = startedAt,
        endedAt = endedAt,
        status = status.name,
        notes = notes,
        version = version,
        photoUris = photoUris.joinToString("\n"),
    )

fun SessionExerciseEntity.toDomain(
    exercise: Exercise,
    sets: List<RecordedSet>,
    plannedSetTargets: List<TemplateSetTarget> = emptyList(),
): ExerciseInSession =
    ExerciseInSession(
        sessionExerciseId = id,
        exercise = exercise,
        order = exerciseOrder,
        targetSets = targetSets,
        targetReps = targetReps,
        targetWeightKg = targetWeightKg,
        restBetweenSets = restBetweenSetsSeconds.seconds,
        notes = notes,
        sets = sets,
        plannedSetTargets = plannedSetTargets,
        supersetGroup = supersetGroup,
    )

fun ExerciseInSession.toEntity(sessionId: String): SessionExerciseEntity =
    SessionExerciseEntity(
        id = sessionExerciseId,
        sessionId = sessionId,
        exerciseId = exercise.id,
        exerciseOrder = order,
        targetSets = targetSets,
        targetReps = targetReps,
        targetWeightKg = targetWeightKg,
        restBetweenSetsSeconds = restBetweenSets.inWholeSeconds,
        notes = notes,
        supersetGroup = supersetGroup,
    )

fun SessionPlannedSetTargetEntity.toDomain(): TemplateSetTarget =
    TemplateSetTarget(
        order = setOrder,
        setType = setType.toSetType(),
        targetReps = targetReps,
    )

fun TemplateSetTarget.toSessionEntity(sessionExerciseId: Long): SessionPlannedSetTargetEntity =
    SessionPlannedSetTargetEntity(
        sessionExerciseId = sessionExerciseId,
        setOrder = order,
        setType = setType.toStorageName(),
        targetReps = targetReps,
    )

fun RecordedSetEntity.toDomain(): RecordedSet =
    RecordedSet(
        id = setOrder,
        setType =
            when (setType) {
                "NORMAL" -> SetType.Normal
                "WARMUP" -> SetType.Warmup
                "DROP" -> SetType.Drop
                "FAILURE" -> SetType.Failure
                "PR" -> SetType.PR
                else -> SetType.Normal
            },
        reps = reps,
        weightKg = weightKg,
        duration = durationSeconds?.seconds,
        rpe = rpe,
        restTaken = restTakenSeconds?.seconds,
        distanceMeters = distanceMeters,
        notes = notes,
        bodyweightKg = bodyweightKg,
    )

fun RecordedSet.toEntity(sessionExerciseId: Long, setOrder: Int): RecordedSetEntity =
    RecordedSetEntity(
        sessionExerciseId = sessionExerciseId,
        setOrder = setOrder,
        setType =
            when (setType) {
                SetType.Normal -> "NORMAL"
                SetType.Warmup -> "WARMUP"
                SetType.Drop -> "DROP"
                SetType.Failure -> "FAILURE"
                SetType.PR -> "PR"
            },
        reps = reps,
        weightKg = weightKg,
        durationSeconds = duration?.inWholeSeconds,
        rpe = rpe,
        restTakenSeconds = restTaken?.inWholeSeconds,
        distanceMeters = distanceMeters,
        notes = notes,
        bodyweightKg = bodyweightKg,
    )

private fun String.toSetType(): SetType =
    when (uppercase()) {
        "WARMUP" -> SetType.Warmup
        "DROP" -> SetType.Drop
        "FAILURE" -> SetType.Failure
        "PR" -> SetType.PR
        else -> SetType.Normal
    }

private fun SetType.toStorageName(): String =
    when (this) {
        SetType.Normal -> "NORMAL"
        SetType.Warmup -> "WARMUP"
        SetType.Drop -> "DROP"
        SetType.Failure -> "FAILURE"
        SetType.PR -> "PR"
    }
