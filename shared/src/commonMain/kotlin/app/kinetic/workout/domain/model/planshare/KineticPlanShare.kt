package app.kinetic.workout.domain.model.planshare

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * The deliberately small, plan-only interchange format.  It is not a backup:
 * sessions, profile data, preferences, and analytics are intentionally absent.
 */
const val KINETIC_PLAN_SHARE_FORMAT = "kinetic-plan"
const val KINETIC_PLAN_SHARE_VERSION = 3
/** Version 2 added periodic deloads; version 3 carried superset groups, which are now ignored on import and never exported. */
internal const val KINETIC_PLAN_SHARE_PERIODIC_VERSION = 2

@Serializable
data class KineticPlanShare(
    val format: String = KINETIC_PLAN_SHARE_FORMAT,
    val version: Int = KINETIC_PLAN_SHARE_VERSION,
    val plan: PlanSharePlan,
    /** Definitions are limited to exercises reachable from [plan]. */
    val exercises: List<PlanShareExercise> = emptyList(),
    /** Definitions are limited to templates reachable from [plan.days]. */
    val templates: List<PlanShareTemplate> = emptyList(),
)

@Serializable
data class PlanSharePlan(
    val id: String,
    val name: String,
    val description: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long = 0,
    val durationWeeks: Int? = null,
    val blockStartedOn: LocalDate? = null,
    val deloadWeeks: List<Int> = emptyList(),
    val periodicDeloadEveryWeeks: Int? = null,
    val archivedAt: Instant? = null,
    val days: List<PlanShareDay> = emptyList(),
)

@Serializable
data class PlanShareDay(
    val dayNumber: Int,
    val label: String? = null,
    val templateId: String? = null,
)

@Serializable
data class PlanShareTemplate(
    val id: String,
    val name: String,
    val description: String? = null,
    val estimatedDurationSeconds: Long? = null,
    val notes: String? = null,
    val exercises: List<PlanShareTemplateExercise> = emptyList(),
)

@Serializable
data class PlanShareTemplateExercise(
    /** Existing template exercise order is zero-based; preserving it keeps references stable. */
    val order: Int,
    val exerciseId: String,
    val targetSets: Int = 3,
    val targetReps: Int? = null,
    val targetWeightKg: Double? = null,
    val restBetweenSetsSeconds: Long = 0,
    val notes: String? = null,
    val setTargets: List<PlanShareSetTarget> = emptyList(),
    val progressionType: String = "NONE",
    val progressionMinReps: Int? = null,
    val progressionMaxReps: Int? = null,
    val progressionIncrementKg: Double? = null,
    val progressionPercentage: Double? = null,
    /** Legacy decode-only field so strict decoding accepts version 3 files; ignored and never exported. */
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val supersetGroup: Int? = null,
)

@Serializable
data class PlanShareSetTarget(
    val order: Int,
    val setType: String = "NORMAL",
    val targetReps: Int? = null,
)

/** Catalog fields needed to show and safely compare an imported exercise. */
@Serializable
data class PlanShareExercise(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val description: String? = null,
    val primaryMuscleGroup: String? = null,
    val secondaryMuscleGroups: List<String> = emptyList(),
    val equipment: List<String> = emptyList(),
    val mechanicsType: String? = null,
    val forceType: String? = null,
    val category: String = "STRENGTH",
    val defaultRestSeconds: Int = 90,
    val weightUnitOverride: String? = null,
    val trackingType: String = "WEIGHT_REPS",
)
