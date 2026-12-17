package app.kinetic.workout.domain.model

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable
import app.kinetic.workout.domain.model.preferences.WeightUnit

/**
 * Catalog definition of a single exercise.
 */
data class Exercise(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val description: String? = null,
    val primaryMuscleGroup: MuscleGroup? = null,
    val secondaryMuscleGroups: Set<MuscleGroup> = emptySet(),
    val equipment: Set<Equipment> = emptySet(),
    val mechanicsType: MechanicsType? = null,
    val forceType: ForceType? = null,
    val category: ExerciseCategory = ExerciseCategory.STRENGTH,
    val defaultRestSeconds: Int = 90,
    /**
     * Unit used for this exercise's load entry and display. A null value inherits
     * the user's global weight-unit preference.
     */
    val weightUnitOverride: WeightUnit? = null,
    val createdAt: Instant = Clock.System.now(),
    val updatedAt: Instant = Clock.System.now(),
    val trackingType: ExerciseTrackingType = ExerciseTrackingType.WEIGHT_REPS,
)

@Serializable
enum class ExerciseTrackingType {
    WEIGHT_REPS,
    DURATION,
}

@Serializable
enum class MuscleGroup {
    CHEST,
    BACK,
    SHOULDERS,
    BICEPS,
    TRICEPS,
    FOREARMS,
    ABS,
    OBLIQUES,
    LOWER_BACK,
    GLUTES,
    QUADS,
    HAMSTRINGS,
    CALVES,
    TRAPS,
    FULL_BODY,
    ADDUCTORS,
    HIP_FLEXORS,
    TIBIALIS_ANTERIOR,
    LATS,
}

@Serializable
enum class Equipment {
    BARBELL,
    DUMBBELL,
    CABLE,
    MACHINE,
    KETTLEBELL,
    BODYWEIGHT,
    BANDS,
    MEDICINE_BALL,
    SMITH_MACHINE,
    EZ_BAR,
    TRX,
    NONE,
    WRIST_ROLLER,
    BATTLE_ROPES,
    BICYCLE,
    JUMP_ROPE,
    SLED,
}

@Serializable
enum class MechanicsType {
    COMPOUND,
    ISOLATION,
}

@Serializable
enum class ForceType {
    PUSH,
    PULL,
    STATIC,
}

@Serializable
enum class ExerciseCategory {
    STRENGTH,
    CARDIO,
    STRETCHING,
    PLYOMETRIC,
    STRONGMAN,
    POWERLIFTING,
    OLYMPIC_WEIGHTLIFTING,
}
