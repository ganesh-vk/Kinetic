package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.validationError

enum class RadarMuscle(val label: String) {
    BACK("Back"),
    CHEST("Chest"),
    CORE("Core"),
    SHOULDERS("Shoulders"),
    ARMS("Arms"),
    LEGS("Legs"),
}

private const val SECONDARY_MUSCLE_WEIGHT = 0.5

/** Working sets per muscle; secondary muscles get half credit. */
fun calculateMuscleSets(sessions: List<WorkoutSession>): Map<MuscleGroup, Double> {
    val setsByMuscle = mutableMapOf<MuscleGroup, Double>()
    sessions.forEach { session ->
        session.exercises.forEach { exercise ->
            val validCount = exercise.sets.count { set -> set.isValidWorkingSet(exercise.exercise.trackingType) }
            if (validCount > 0) {
                val primary = exercise.exercise.primaryMuscleGroup
                if (primary != null) {
                    setsByMuscle[primary] = (setsByMuscle[primary] ?: 0.0) + (validCount * 1.0)
                }
                exercise.exercise.secondaryMuscleGroups.filterNot { it == primary }.forEach { secondary ->
                    setsByMuscle[secondary] =
                        (setsByMuscle[secondary] ?: 0.0) + (validCount * SECONDARY_MUSCLE_WEIGHT)
                }
            }
        }
    }
    return setsByMuscle
}

private fun RecordedSet.isValidWorkingSet(trackingType: ExerciseTrackingType): Boolean {
    if (setType == SetType.Warmup || validationError(trackingType, requireCompleteValues = false) != null) return false
    return when (trackingType) {
        ExerciseTrackingType.WEIGHT_REPS -> reps > 0 && weightKg?.let { it >= 0.0 } != false
        ExerciseTrackingType.DURATION -> true
    }
}

fun calculateRadarDistribution(muscleSets: Map<MuscleGroup, Double>): Map<RadarMuscle, Double> {
    val radarMap = mutableMapOf<RadarMuscle, Double>()
    muscleSets.forEach { (muscle, sets) ->
        val radar = when (muscle) {
            MuscleGroup.CHEST -> RadarMuscle.CHEST
            MuscleGroup.BACK, MuscleGroup.LATS, MuscleGroup.LOWER_BACK, MuscleGroup.TRAPS -> RadarMuscle.BACK
            MuscleGroup.SHOULDERS -> RadarMuscle.SHOULDERS
            MuscleGroup.BICEPS, MuscleGroup.TRICEPS, MuscleGroup.FOREARMS -> RadarMuscle.ARMS
            MuscleGroup.ABS, MuscleGroup.OBLIQUES -> RadarMuscle.CORE
            MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.CALVES,
            MuscleGroup.ADDUCTORS, MuscleGroup.HIP_FLEXORS, MuscleGroup.TIBIALIS_ANTERIOR -> RadarMuscle.LEGS
            MuscleGroup.FULL_BODY -> null
        }
        if (radar != null) {
            radarMap[radar] = (radarMap[radar] ?: 0.0) + sets
        } else {
            val fraction = sets / RadarMuscle.entries.size
            RadarMuscle.entries.forEach { r ->
                radarMap[r] = (radarMap[r] ?: 0.0) + fraction
            }
        }
    }
    return radarMap
}
