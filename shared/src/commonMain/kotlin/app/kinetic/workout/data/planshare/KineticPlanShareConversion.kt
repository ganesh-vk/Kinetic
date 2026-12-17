package app.kinetic.workout.data.planshare

import app.kinetic.workout.domain.model.planshare.PlanShareExercise

import app.kinetic.workout.domain.model.planshare.PlanShareSetTarget

import app.kinetic.workout.domain.model.planshare.PlanShareTemplateExercise

import app.kinetic.workout.domain.model.planshare.PlanShareTemplate

import app.kinetic.workout.domain.model.planshare.PlanShareDay

import app.kinetic.workout.domain.model.planshare.PlanSharePlan

import app.kinetic.workout.domain.model.planshare.KineticPlanShare
import app.kinetic.workout.domain.model.planshare.KINETIC_PLAN_SHARE_VERSION
import app.kinetic.workout.domain.model.planshare.KINETIC_PLAN_SHARE_PERIODIC_VERSION

import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ForceType
import app.kinetic.workout.domain.model.MechanicsType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Clock

/** Converts the existing domain graph into a plan-only transfer graph. */
fun WorkoutPlan.toKineticPlanShare(): KineticPlanShare {
    val templates = linkedMapOf<String, WorkoutTemplate>()
    days.forEach { day ->
        day.template?.let { template ->
            if (template.id !in templates) templates[template.id] = template
        }
    }
    val exercises = linkedMapOf<String, Exercise>()
    templates.values.forEach { template ->
        template.exercises.forEach { item ->
            if (item.exercise.id !in exercises) exercises[item.exercise.id] = item.exercise
        }
    }
    val shareTemplates = templates.values.map { it.toPlanShareTemplate() }
    return KineticPlanShare(
        version = when {
            shareTemplates.any { template -> template.exercises.any { it.supersetGroup != null } } -> KINETIC_PLAN_SHARE_VERSION
            periodicDeloadEveryWeeks != null -> KINETIC_PLAN_SHARE_PERIODIC_VERSION
            else -> 1
        },
        plan = PlanSharePlan(
            id = id,
            name = name,
            description = description,
            createdAt = createdAt,
            updatedAt = updatedAt,
            version = version,
            durationWeeks = durationWeeks,
            blockStartedOn = blockStartedOn,
            deloadWeeks = deloadWeeks.sorted(),
            periodicDeloadEveryWeeks = periodicDeloadEveryWeeks,
            archivedAt = archivedAt,
            days = days.map { day ->
                PlanShareDay(day.dayNumber, day.label, day.template?.id)
            },
        ),
        exercises = exercises.values.map { it.toPlanShareExercise() },
        templates = shareTemplates,
    )
}

fun Exercise.toPlanShareExercise(): PlanShareExercise = PlanShareExercise(
    id = id,
    name = name,
    aliases = aliases,
    description = description,
    primaryMuscleGroup = primaryMuscleGroup?.name,
    secondaryMuscleGroups = secondaryMuscleGroups.map { it.name }.sorted(),
    equipment = equipment.map { it.name }.sorted(),
    mechanicsType = mechanicsType?.name,
    forceType = forceType?.name,
    category = category.name,
    defaultRestSeconds = defaultRestSeconds,
    weightUnitOverride = weightUnitOverride?.name,
    trackingType = trackingType.name,
)

fun WorkoutTemplate.toPlanShareTemplate(): PlanShareTemplate = PlanShareTemplate(
    id = id,
    name = name,
    description = description,
    estimatedDurationSeconds = estimatedDuration?.inWholeSeconds,
    notes = notes,
    // The template editor stores one-based orders; the share format requires zero-based contiguous ones.
    exercises = exercises.sortedBy { it.order }.withNormalizedSupersets()
        .mapIndexed { index, item -> item.toPlanShareTemplateExercise(index) },
)

private fun ExerciseInTemplate.toPlanShareTemplateExercise(order: Int): PlanShareTemplateExercise = PlanShareTemplateExercise(
    order = order,
    exerciseId = exercise.id,
    targetSets = targetSets,
    targetReps = targetReps,
    targetWeightKg = targetWeightKg,
    restBetweenSetsSeconds = restBetweenSets.inWholeSeconds,
    notes = notes,
    setTargets = setTargets.sortedBy { it.order }.mapIndexed { index, target ->
        PlanShareSetTarget(index + 1, target.setType.toTransferName(), target.targetReps)
    },
    progressionType = progressionType.name,
    progressionMinReps = progressionMinReps,
    progressionMaxReps = progressionMaxReps,
    progressionIncrementKg = progressionIncrementKg,
    progressionPercentage = progressionPercentage,
    supersetGroup = supersetGroup,
)

private fun SetType.toTransferName(): String = when (this) {
    SetType.Normal -> "NORMAL"
    SetType.Warmup -> "WARMUP"
    SetType.Drop -> "DROP"
    SetType.Failure -> "FAILURE"
    SetType.PR -> "PR"
}

fun PlanShareExercise.toDomain(
    idOverride: String = id,
    now: kotlinx.datetime.Instant = Clock.System.now(),
): Exercise = Exercise(
    id = idOverride,
    name = name,
    aliases = aliases,
    description = description,
    primaryMuscleGroup = primaryMuscleGroup?.toEnum<MuscleGroup>(),
    secondaryMuscleGroups = secondaryMuscleGroups.map { it.toEnum<MuscleGroup>() }.toSet(),
    equipment = equipment.map { it.toEnum<Equipment>() }.toSet(),
    mechanicsType = mechanicsType?.toEnum<MechanicsType>(),
    forceType = forceType?.toEnum<ForceType>(),
    category = category.toEnum<ExerciseCategory>(),
    defaultRestSeconds = defaultRestSeconds,
    weightUnitOverride = weightUnitOverride?.toEnum<WeightUnit>(),
    // The validator accepts surrounding whitespace here, so conversion must too.
    trackingType = trackingType.trim().toEnum<ExerciseTrackingType>(),
    createdAt = now,
    updatedAt = now,
)

fun PlanShareTemplate.toDomain(
    exercisesById: Map<String, Exercise>,
    idOverride: String = id,
): WorkoutTemplate = WorkoutTemplate(
    id = idOverride,
    name = name,
    description = description,
    exercises = exercises.sortedBy { it.order }.map { item ->
        ExerciseInTemplate(
            exercise = requireNotNull(exercisesById[item.exerciseId]) { "Missing exercise ${item.exerciseId}" },
            order = item.order,
            targetSets = item.targetSets,
            targetReps = item.targetReps,
            targetWeightKg = item.targetWeightKg,
            restBetweenSets = item.restBetweenSetsSeconds.seconds,
            notes = item.notes,
            setTargets = item.setTargets.sortedBy { it.order }.map { target ->
                TemplateSetTarget(target.order, target.setType.toSetType(), target.targetReps)
            },
            progressionType = item.progressionType.toEnum<ProgressionType>(),
            progressionMinReps = item.progressionMinReps,
            progressionMaxReps = item.progressionMaxReps,
            progressionIncrementKg = item.progressionIncrementKg,
            progressionPercentage = item.progressionPercentage,
            supersetGroup = item.supersetGroup,
        )
    }.withNormalizedSupersets(),
    estimatedDuration = estimatedDurationSeconds?.seconds,
    notes = notes,
)

fun PlanSharePlan.toDomain(
    templatesById: Map<String, WorkoutTemplate>,
    idOverride: String = id,
): WorkoutPlan = WorkoutPlan(
    id = idOverride,
    name = name,
    description = description,
    days = days.map { day ->
        WorkoutPlanDay(
            dayNumber = day.dayNumber,
            label = day.label,
            template = day.templateId?.let { templateId -> requireNotNull(templatesById[templateId]) },
        )
    },
    createdAt = createdAt,
    updatedAt = updatedAt,
    version = version,
    durationWeeks = durationWeeks,
    blockStartedOn = blockStartedOn,
    deloadWeeks = deloadWeeks.toSet(),
    periodicDeloadEveryWeeks = periodicDeloadEveryWeeks,
    archivedAt = archivedAt,
)

private fun String.toSetType(): SetType = when (uppercase()) {
    "WARMUP" -> SetType.Warmup
    "DROP" -> SetType.Drop
    "FAILURE" -> SetType.Failure
    "PR" -> SetType.PR
    else -> SetType.Normal
}

private inline fun <reified T : Enum<T>> String.toEnum(): T = enumValueOf(uppercase())
