package app.kinetic.workout.data.planshare

import app.kinetic.workout.domain.model.planshare.KINETIC_PLAN_SHARE_FORMAT

import app.kinetic.workout.domain.model.planshare.KINETIC_PLAN_SHARE_VERSION
import app.kinetic.workout.domain.model.planshare.KINETIC_PLAN_SHARE_PERIODIC_VERSION

import app.kinetic.workout.domain.model.planshare.PlanShareTemplateExercise

import app.kinetic.workout.domain.model.planshare.KineticPlanShare

import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.MuscleGroup

/** Structural and semantic errors are returned instead of throwing at the file boundary. */
data class PlanShareValidationError(
    val path: String,
    val code: String,
    val message: String,
)

@Suppress("LongMethod", "CyclomaticComplexMethod")
object KineticPlanShareValidator {
    internal const val MAX_ID_LENGTH = 256
    internal const val MAX_NAME_LENGTH = 200
    private const val MAX_TEXT_LENGTH = 4_000
    private const val MAX_DAYS = 7
    private const val MAX_TEMPLATES = 64
    private const val MAX_EXERCISES = 512

    fun isValid(share: KineticPlanShare): Boolean = validate(share).isEmpty()

    fun validate(share: KineticPlanShare): List<PlanShareValidationError> {
        val errors = mutableListOf<PlanShareValidationError>()
        fun requireAt(path: String, condition: Boolean, code: String, message: String) {
            if (!condition) errors += PlanShareValidationError(path, code, message)
        }

        requireAt("format", share.format == KINETIC_PLAN_SHARE_FORMAT, "format", "Unsupported plan file format")
        requireAt("version", share.version in 1..KINETIC_PLAN_SHARE_VERSION, "version", "Unsupported plan file version")
        requireAt("templates", share.templates.size <= MAX_TEMPLATES, "limit", "Too many templates")
        requireAt("exercises", share.exercises.size <= MAX_EXERCISES, "limit", "Too many exercises")

        val plan = share.plan
        validateId("plan.id", plan.id, ::requireAt)
        validateName("plan.name", plan.name, ::requireAt)
        validateOptionalText("plan.description", plan.description, ::requireAt)
        requireAt("plan.version", plan.version >= 0, "content", "Plan version must not be negative")
        requireAt(
            "plan.durationWeeks",
            plan.durationWeeks == null || plan.durationWeeks > 0,
            "content",
            "Duration must be positive or indefinite",
        )
        requireAt("plan.days", plan.days.size <= MAX_DAYS, "limit", "A plan can have at most seven days")
        requireAt(
            "plan.days",
            plan.days.map { it.dayNumber } == plan.days.indices.map { it + 1 },
            "relationship",
            "Plan days must be ordered and contiguous",
        )
        plan.days.forEachIndexed { index, day ->
            validateOptionalText("plan.days[$index].label", day.label, ::requireAt)
        }
        requireAt(
            "plan.deloadWeeks",
            plan.deloadWeeks == plan.deloadWeeks.distinct() &&
                plan.deloadWeeks.all { week -> week > 0 && (plan.durationWeeks == null || week <= plan.durationWeeks) } &&
                (plan.periodicDeloadEveryWeeks == null || plan.deloadWeeks.isEmpty()),
            "content",
            "Deload weeks must be unique, positive, and fit the duration",
        )
        requireAt(
            "plan.periodicDeloadEveryWeeks",
            plan.periodicDeloadEveryWeeks == null ||
                (share.version >= KINETIC_PLAN_SHARE_PERIODIC_VERSION && plan.periodicDeloadEveryWeeks > 0),
            "content",
            "Periodic deload interval must be positive and requires version 2",
        )

        val templateIds = share.templates.map { it.id }
        val exerciseIds = share.exercises.map { it.id }
        requireAt("templates", templateIds.distinct().size == templateIds.size, "duplicate", "Template IDs must be unique")
        requireAt("exercises", exerciseIds.distinct().size == exerciseIds.size, "duplicate", "Exercise IDs must be unique")

        share.templates.forEachIndexed { index, template ->
            val path = "templates[$index]"
            validateId("$path.id", template.id, ::requireAt)
            validateName("$path.name", template.name, ::requireAt)
            validateOptionalText("$path.description", template.description, ::requireAt)
            validateOptionalText("$path.notes", template.notes, ::requireAt)
            requireAt(
                "$path.estimatedDurationSeconds",
                template.estimatedDurationSeconds == null || template.estimatedDurationSeconds >= 0,
                "content",
                "Estimated duration cannot be negative",
            )
            val orders = template.exercises.map { it.order }
            requireAt(
                "$path.exercises",
                orders == template.exercises.indices.toList(),
                "relationship",
                "Template exercises must be ordered and contiguous",
            )
            template.exercises.forEachIndexed { exerciseIndex, exercise ->
                val exercisePath = "$path.exercises[$exerciseIndex]"
                requireAt(
                    "$exercisePath.exerciseId",
                    exercise.exerciseId in exerciseIds,
                    "relationship",
                    "Template exercise must reference an included exercise",
                )
                requireAt("$exercisePath.targetSets", exercise.targetSets > 0, "content", "Target sets must be positive")
                requireAt(
                    "$exercisePath.targetReps",
                    exercise.targetReps == null || exercise.targetReps > 0,
                    "content",
                    "Target reps must be positive",
                )
                requireAt(
                    "$exercisePath.targetWeightKg",
                    exercise.targetWeightKg == null || exercise.targetWeightKg.isFinite() && exercise.targetWeightKg >= 0.0,
                    "content",
                    "Target weight must be finite and non-negative",
                )
                requireAt(
                    "$exercisePath.restBetweenSetsSeconds",
                    exercise.restBetweenSetsSeconds >= 0,
                    "content",
                    "Rest cannot be negative",
                )
                val targetOrders = exercise.setTargets.map { it.order }
                requireAt(
                    "$exercisePath.setTargets",
                    exercise.setTargets.size == exercise.targetSets &&
                        targetOrders == exercise.setTargets.indices.map { it + 1 },
                    "relationship",
                    "Set targets must match target sets and use one-based order",
                )
                exercise.setTargets.forEachIndexed { targetIndex, target ->
                    requireAt(
                        "$exercisePath.setTargets[$targetIndex].setType",
                        target.setType.uppercase() in SET_TYPES,
                        "content",
                        "Unknown set type",
                    )
                    requireAt(
                        "$exercisePath.setTargets[$targetIndex].targetReps",
                        target.targetReps == null || target.targetReps > 0,
                        "content",
                        "Target reps must be positive",
                    )
                }
                validateProgression(exercisePath, exercise, ::requireAt)
                requireAt(
                    "$exercisePath.supersetGroup",
                    exercise.supersetGroup == null || (share.version >= KINETIC_PLAN_SHARE_VERSION && exercise.supersetGroup > 0),
                    "content",
                    "Superset group must be positive and requires version 3",
                )
            }
        }

        share.exercises.forEachIndexed { index, exercise ->
            val path = "exercises[$index]"
            validateId("$path.id", exercise.id, ::requireAt)
            validateName("$path.name", exercise.name, ::requireAt)
            validateOptionalText("$path.description", exercise.description, ::requireAt)
            requireAt(
                "$path.aliases",
                exercise.aliases.size <= MAX_ALIASES && exercise.aliases.all { it.isNotBlank() && it.length <= MAX_NAME_LENGTH },
                "content",
                "Aliases must be non-empty and reasonably sized",
            )
            requireAt("$path.defaultRestSeconds", exercise.defaultRestSeconds >= 0, "content", "Rest cannot be negative")
            requireAt("$path.primaryMuscleGroup", exercise.primaryMuscleGroup == null || exercise.primaryMuscleGroup.uppercase() in MUSCLE_GROUPS, "content", "Unknown muscle group")
            requireAt("$path.secondaryMuscleGroups", exercise.secondaryMuscleGroups.all { it.uppercase() in MUSCLE_GROUPS }, "content", "Unknown muscle group")
            requireAt("$path.equipment", exercise.equipment.all { it.uppercase() in EQUIPMENT }, "content", "Unknown equipment")
            requireAt("$path.mechanicsType", exercise.mechanicsType == null || exercise.mechanicsType.uppercase() in MECHANICS, "content", "Unknown mechanics type")
            requireAt("$path.forceType", exercise.forceType == null || exercise.forceType.uppercase() in FORCE_TYPES, "content", "Unknown force type")
            requireAt("$path.category", exercise.category.uppercase() in CATEGORIES, "content", "Unknown exercise category")
            requireAt("$path.weightUnitOverride", exercise.weightUnitOverride == null || exercise.weightUnitOverride.uppercase() in WEIGHT_UNITS, "content", "Unknown weight unit")
            requireAt(
                "$path.trackingType",
                exercise.trackingType.trim().uppercase() in TRACKING_TYPES,
                "content",
                "Unknown exercise tracking type",
            )
        }

        val referencedTemplateIds = plan.days.mapNotNull { day ->
            val templateId = day.templateId
            if (templateId != null) {
                requireAt(
                    "plan.days[${day.dayNumber}].templateId",
                    templateId in templateIds,
                    "relationship",
                    "Plan day must reference an included template",
                )
            }
            templateId
        }.toSet()
        requireAt(
            "templates",
            templateIds.toSet() == referencedTemplateIds,
            "relationship",
            "The file must not contain unreferenced templates",
        )
        val referencedExerciseIds = share.templates.flatMap { template -> template.exercises.map { it.exerciseId } }.toSet()
        requireAt(
            "exercises",
            exerciseIds.toSet() == referencedExerciseIds,
            "relationship",
            "The file must not contain unreferenced exercises",
        )

        return errors
    }

    private fun validateProgression(
        path: String,
        exercise: PlanShareTemplateExercise,
        requireAt: (String, Boolean, String, String) -> Unit,
    ) {
        val type = exercise.progressionType.uppercase()
        requireAt("$path.progressionType", type in PROGRESSION_TYPES, "content", "Unknown progression type")
        val increment = exercise.progressionIncrementKg
        requireAt("$path.progressionIncrementKg", increment == null || increment.isFinite() && increment > 0.0, "content", "Progression increment must be positive and finite")
        requireAt(
            "$path.progressionPercentage",
            exercise.progressionPercentage == null ||
                exercise.progressionPercentage.isFinite() && exercise.progressionPercentage > 0.0,
            "content",
            "Progression percentage must be positive and finite",
        )
        when (type) {
            "NONE" -> requireAt(
                "$path.progression",
                exercise.progressionMinReps == null && exercise.progressionMaxReps == null && increment == null && exercise.progressionPercentage == null,
                "content",
                "NONE progression cannot carry rule values",
            )
            "DOUBLE_PROGRESSION" -> {
                requireAt("$path.progressionMinReps", exercise.progressionMinReps != null && exercise.progressionMinReps > 0, "content", "Minimum reps must be positive")
                requireAt(
                    "$path.progressionMaxReps",
                    exercise.progressionMaxReps != null &&
                        exercise.progressionMaxReps >= (exercise.progressionMinReps ?: Int.MAX_VALUE),
                    "content",
                    "Maximum reps must not be below minimum",
                )
                requireAt("$path.progressionIncrementKg", increment != null && increment > 0.0, "content", "Double progression needs an increment")
                requireAt("$path.progressionPercentage", exercise.progressionPercentage == null, "content", "Double progression cannot carry a percentage")
            }
            "PERCENTAGE" -> {
                requireAt("$path.progressionPercentage", exercise.progressionPercentage != null && exercise.progressionPercentage > 0.0, "content", "Percentage progression needs a percentage")
                requireAt("$path.progressionIncrementKg", increment != null && increment > 0.0, "content", "Percentage progression needs an increment")
                requireAt("$path.progressionMinReps", exercise.progressionMinReps == null && exercise.progressionMaxReps == null, "content", "Percentage progression cannot carry rep bounds")
            }
        }
    }

    private fun validateId(path: String, value: String, requireAt: (String, Boolean, String, String) -> Unit) {
        requireAt(path, value.isNotBlank() && value.length <= MAX_ID_LENGTH, "content", "ID must be non-empty and reasonably sized")
    }

    private fun validateName(path: String, value: String, requireAt: (String, Boolean, String, String) -> Unit) {
        requireAt(path, value.isNotBlank() && value.length <= MAX_NAME_LENGTH, "content", "Name must be non-empty and reasonably sized")
    }

    private fun validateOptionalText(path: String, value: String?, requireAt: (String, Boolean, String, String) -> Unit) {
        requireAt(path, value == null || value.length <= MAX_TEXT_LENGTH, "content", "Text field is too large")
    }

    private const val MAX_ALIASES = 32
    private val SET_TYPES = setOf("NORMAL", "WARMUP", "DROP", "FAILURE", "PR")
    private val PROGRESSION_TYPES = setOf("NONE", "DOUBLE_PROGRESSION", "PERCENTAGE")
    private val WEIGHT_UNITS = setOf("KG", "LBS")
    private val TRACKING_TYPES = ExerciseTrackingType.entries.mapTo(mutableSetOf()) { it.name }
    private val MECHANICS = setOf("COMPOUND", "ISOLATION")
    private val FORCE_TYPES = setOf("PUSH", "PULL", "STATIC")
    private val CATEGORIES = setOf("STRENGTH", "CARDIO", "STRETCHING", "PLYOMETRIC", "STRONGMAN", "POWERLIFTING", "OLYMPIC_WEIGHTLIFTING")
    private val MUSCLE_GROUPS = MuscleGroup.entries.mapTo(mutableSetOf()) { it.name }
    private val EQUIPMENT = Equipment.entries.mapTo(mutableSetOf()) { it.name }
}
