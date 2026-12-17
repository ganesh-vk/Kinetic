package app.kinetic.workout.domain

import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession

fun calculateBodyHeatScores(sessions: List<WorkoutSession>): Map<MuscleGroup, Double> {
    val scores = mutableMapOf<MuscleGroup, Double>()

    sessions.forEach { session ->
        session.exercises.forEach { exerciseInSession ->
            val setCount = exerciseInSession.sets.count { it.setType != SetType.Warmup }.toDouble()
            if (setCount > 0.0) {
                val exercise = exerciseInSession.exercise
                val weights = muscleWeights(exercise.primaryMuscleGroup, exercise.secondaryMuscleGroups)
                weights.forEach { (group, weight) ->
                    scores[group] = (scores[group] ?: 0.0) + setCount * weight
                }
            }
        }
    }

    return scores
}

fun calculatePrimaryMuscleSetCounts(session: WorkoutSession): Map<MuscleGroup, Int> =
    session.exercises
        .mapNotNull { exercise ->
            val setCount = exercise.sets.count { it.setType != SetType.Warmup }
            exercise.exercise.primaryMuscleGroup?.let { it to setCount }
        }
        .filter { (_, setCount) -> setCount > 0 }
        .groupingBy { it.first }
        .fold(0) { total, (_, setCount) -> total + setCount }

internal fun muscleWeights(primary: MuscleGroup?, secondary: Set<MuscleGroup>): Map<MuscleGroup, Double> = buildMap {
    secondary.flatMap { it.creditedMuscles() }.forEach { put(it, 0.5) }
    primary?.creditedMuscles()?.forEach { put(it, 1.0) }
}

private fun MuscleGroup.creditedMuscles(): List<MuscleGroup> =
    if (this != MuscleGroup.FULL_BODY) listOf(this) else listOf(
        MuscleGroup.CHEST,
        MuscleGroup.BACK,
        MuscleGroup.LATS,
        MuscleGroup.SHOULDERS,
        MuscleGroup.ABS,
        MuscleGroup.GLUTES,
        MuscleGroup.QUADS,
        MuscleGroup.HAMSTRINGS,
        MuscleGroup.CALVES,
    )
