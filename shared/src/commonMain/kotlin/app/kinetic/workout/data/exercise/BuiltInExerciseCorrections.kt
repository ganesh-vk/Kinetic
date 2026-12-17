@file:Suppress("CyclomaticComplexMethod", "MaxLineLength")

package app.kinetic.workout.data.exercise

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ForceType
import app.kinetic.workout.domain.model.MuscleGroup

/**
 * Corrections applied after [BuiltInExerciseMetadata.complete], which stays frozen as the
 * c914afd refresh baseline. Taxonomy: LATS = latissimus dorsi and teres major (vertical pulls,
 * pullovers, straight-arm pulldowns); BACK = rhomboids, middle/lower trapezius, infraspinatus and
 * teres minor (rows are BACK with LATS assisting); TRAPS = upper trapezius only (shrugs, carries,
 * upright rows, overhead support, pull lockout); LOWER_BACK = erectors.
 * Cross-checks: https://exrx.net/WeightExercises/LatissimusDorsi/CBFrontPulldown,
 * BackGeneral/BBBentOverRow, DeltoidPosterior/DBRearLateralRaise, DeltoidAnterior/DBFrontRaise,
 * PectoralSternal/LVPecDeckFly.
 */
internal object BuiltInExerciseCorrections {
    fun apply(exercise: Exercise): Exercise = when (exercise.id.removePrefix("builtin-")) {
        "chin-ups", "pull-ups", "lat-pulldown", "close-grip-lat-pulldown",
        "neutral-grip-lat-pulldown", "single-arm-lat-pulldown", "assisted-pull-up", "weighted-pull-up" -> exercise.copy(
            primaryMuscleGroup = MuscleGroup.LATS,
            secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.BACK),
        )
        "straight-arm-pulldown", "lat-stretch" -> exercise.copy(primaryMuscleGroup = MuscleGroup.LATS)
        "barbell-row", "pendlay-row", "t-bar-row", "meadows-row" -> exercise.copy(
            secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.LATS, MuscleGroup.LOWER_BACK),
        )
        "dumbbell-row", "seated-cable-row", "single-arm-cable-row", "wide-grip-cable-row",
        "chest-supported-dumbbell-row", "chest-supported-machine-row", "seal-row" -> exercise.copy(
            secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.LATS),
        )
        "inverted-row" -> exercise.copy(
            secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.LATS, MuscleGroup.ABS),
        )
        "rowing-machine" -> exercise.copy(
            secondaryMuscleGroups = setOf(MuscleGroup.QUADS, MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.LATS, MuscleGroup.BICEPS),
        )
        "dumbbell-pullover" -> exercise.copy(secondaryMuscleGroups = setOf(MuscleGroup.LATS, MuscleGroup.TRICEPS))
        "ab-rollout" -> exercise.copy(secondaryMuscleGroups = setOf(MuscleGroup.OBLIQUES, MuscleGroup.LATS, MuscleGroup.SHOULDERS))
        "ski-erg" -> exercise.copy(secondaryMuscleGroups = setOf(MuscleGroup.LATS, MuscleGroup.TRICEPS, MuscleGroup.ABS))
        // Rear-delt and Y raises recruit the middle/lower trapezius, not the upper trapezius.
        "reverse-fly", "face-pull", "dumbbell-y-raise", "cable-y-raise" -> exercise.copy(
            secondaryMuscleGroups = setOf(MuscleGroup.BACK),
        )
        "reverse-pec-deck", "reverse-cable-fly" -> exercise.copy(
            secondaryMuscleGroups = setOf(MuscleGroup.BACK),
            forceType = ForceType.PULL,
        )
        // The upper back, not the upper trapezius, keeps the torso upright under a front rack.
        "front-squat" -> exercise.copy(
            secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.ABS, MuscleGroup.LOWER_BACK, MuscleGroup.BACK, MuscleGroup.ADDUCTORS),
        )
        "front-raise", "cable-front-raise" -> exercise.copy(secondaryMuscleGroups = setOf(MuscleGroup.CHEST, MuscleGroup.TRAPS))
        "pec-deck-machine" -> exercise.copy(secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS))
        "elliptical", "assault-bike" -> exercise.copy(
            secondaryMuscleGroups = setOf(MuscleGroup.QUADS, MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS),
        )
        "swimming" -> exercise.copy(secondaryMuscleGroups = setOf(MuscleGroup.LATS, MuscleGroup.SHOULDERS, MuscleGroup.CHEST))
        "battle-ropes" -> exercise.copy(secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.ABS))
        "childs-pose" -> exercise.copy(
            primaryMuscleGroup = MuscleGroup.LOWER_BACK,
            secondaryMuscleGroups = setOf(MuscleGroup.LATS),
        )
        "hamstring-stretch" -> exercise.copy(description = "Reach toward the toes with straight knees to lengthen the hamstrings.")
        else -> exercise
    }
}
