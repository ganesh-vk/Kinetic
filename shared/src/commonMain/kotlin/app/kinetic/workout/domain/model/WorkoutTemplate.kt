package app.kinetic.workout.domain.model

import kotlinx.datetime.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO

/**
 * An exercise as it appears within a workout template,
 * combining the exercise definition with target parameters.
 */
data class ExerciseInTemplate(
    val exercise: Exercise,
    val order: Int,
    val targetSets: Int = 3,
    val targetReps: Int? = null,
    val targetWeightKg: Double? = null,
    val restBetweenSets: Duration = ZERO,
    val notes: String? = null,
    val setTargets: List<TemplateSetTarget> = defaultSetTargets(targetSets, targetReps),
    /** Recommendation-only progression for this template occurrence. */
    val progressionType: ProgressionType = ProgressionType.NONE,
    val progressionMinReps: Int? = null,
    val progressionMaxReps: Int? = null,
    /** Canonical kilograms, never display-unit pounds. */
    val progressionIncrementKg: Double? = null,
    val progressionPercentage: Double? = null,
    /** Consecutive exercises sharing a value form a superset; null is ungrouped. */
    val supersetGroup: Int? = null,
)

/** The configured rule in one place for the progression engine and editor. */
val ExerciseInTemplate.progressionRule: ProgressionRule
    get() = ProgressionRule(
        type = progressionType,
        minReps = progressionMinReps,
        maxReps = progressionMaxReps,
        incrementKg = progressionIncrementKg,
        percentage = progressionPercentage,
    )

/** Short aliases keep call sites that treat this as a rule readable. */
val ExerciseInTemplate.progression: ProgressionType
    get() = progressionType
val ExerciseInTemplate.minReps: Int?
    get() = progressionMinReps
val ExerciseInTemplate.maxReps: Int?
    get() = progressionMaxReps
val ExerciseInTemplate.incrementKg: Double?
    get() = progressionIncrementKg
val ExerciseInTemplate.percentage: Double?
    get() = progressionPercentage
val ExerciseInTemplate.progressionPercent: Double?
    get() = progressionPercentage

data class TemplateSetTarget(
    val order: Int,
    val setType: SetType = SetType.Normal,
    val targetReps: Int? = null,
)

fun defaultSetTargets(targetSets: Int, targetReps: Int?): List<TemplateSetTarget> =
    List(targetSets.coerceAtLeast(1)) { index -> TemplateSetTarget(order = index + 1, targetReps = targetReps) }

/**
 * A reusable workout template: an ordered collection of exercises
 * with target parameters. Referenced by plans and used to start sessions.
 */
data class WorkoutTemplate(
    val id: String,
    val name: String,
    val description: String? = null,
    val exercises: List<ExerciseInTemplate> = emptyList(),
    val estimatedDuration: Duration? = null,
    val notes: String? = null,
)

fun WorkoutSession.toWorkoutTemplate(
    name: String = this.name,
    id: String = "template-${Clock.System.now().toEpochMilliseconds()}",
): WorkoutTemplate =
    WorkoutTemplate(
        id = id,
        name = name,
        description = description,
        exercises = exercises.mapIndexed { index, exerciseInSession ->
            val workingSet = exerciseInSession.sets.firstOrNull { it.setType != SetType.Warmup }
                ?: exerciseInSession.sets.firstOrNull()
            ExerciseInTemplate(
                exercise = exerciseInSession.exercise,
                order = index,
                targetSets = exerciseInSession.sets.size.coerceAtLeast(1),
                targetReps = workingSet?.reps ?: exerciseInSession.targetReps,
                targetWeightKg = workingSet?.entryWeightKg(exerciseInSession.exercise) ?: exerciseInSession.targetWeightKg,
                restBetweenSets = exerciseInSession.restBetweenSets,
                notes = exerciseInSession.notes,
                supersetGroup = exerciseInSession.supersetGroup,
                setTargets = exerciseInSession.sets
                    .mapIndexed { setIndex, set ->
                        TemplateSetTarget(
                            order = setIndex + 1,
                            setType = set.setType,
                            targetReps = set.reps,
                        )
                    }
                    .ifEmpty {
                        defaultSetTargets(
                            targetSets = exerciseInSession.targetSets.coerceAtLeast(1),
                            targetReps = exerciseInSession.targetReps,
                        )
                    },
            )
        }.withNormalizedSupersets(),
        estimatedDuration = actualDuration,
        notes = notes,
    )
