package app.kinetic.workout.domain

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession

private const val SECONDARY_MUSCLE_CREDIT = 0.5

fun calculateBodyHeatScores(sessions: List<WorkoutSession>): Map<MuscleGroup, Double> =
    bodyHeatScores(
        sessions.flatMap { session ->
            session.exercises.map { entry -> entry.exercise to entry.sets.count { it.setType != SetType.Warmup } }
        },
    )

/** Working sets credited to each muscle, from exercises and their working-set counts. */
fun bodyHeatScores(workingSets: List<Pair<Exercise, Int>>): Map<MuscleGroup, Double> {
    val scores = mutableMapOf<MuscleGroup, Double>()
    workingSets.filter { (_, count) -> count > 0 }.forEach { (exercise, count) ->
        muscleWeights(exercise.primaryMuscleGroup, exercise.secondaryMuscleGroups).forEach { (group, weight) ->
            scores[group] = (scores[group] ?: 0.0) + count * weight
        }
    }
    return scores
}

fun calculatePrimaryMuscleSetCounts(session: WorkoutSession): Map<MuscleGroup, Int> =
    primaryMuscleSetCounts(session.exercises.map { entry -> entry.exercise to entry.sets.count { it.setType != SetType.Warmup } })

/** Working sets by primary muscle only, from exercises and their working-set counts. */
fun primaryMuscleSetCounts(workingSets: List<Pair<Exercise, Int>>): Map<MuscleGroup, Int> =
    workingSets
        .mapNotNull { (exercise, setCount) -> exercise.primaryMuscleGroup?.let { it to setCount } }
        .filter { (_, setCount) -> setCount > 0 }
        .groupingBy { it.first }
        .fold(0) { total, (_, setCount) -> total + setCount }

fun muscleWeights(primary: MuscleGroup?, secondary: Set<MuscleGroup>): Map<MuscleGroup, Double> = buildMap {
    secondary.flatMap { it.creditedMuscles() }.forEach { put(it, SECONDARY_MUSCLE_CREDIT) }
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
