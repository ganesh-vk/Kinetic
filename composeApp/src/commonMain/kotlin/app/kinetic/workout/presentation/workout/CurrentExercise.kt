package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.WorkoutSession

/** The exercise to perform next; [setNumber] is 1-based and [setCount] is null for unplanned exercises. */
data class CurrentExercise(val name: String, val setNumber: Int, val setCount: Int?) {
    val setLabel: String get() = setCount?.let { "Set $setNumber of $it" } ?: "Set $setNumber"
}

/**
 * The last-logged exercise while it has sets left; otherwise later exercises, then earlier skipped
 * ones. Before any set is logged, the first exercise with sets left. Null when every exercise is done.
 */
fun currentExercise(session: WorkoutSession, lastLoggedSessionExerciseId: Long?): CurrentExercise? {
    val exercises = session.exercises.sortedBy { it.order }
    val lastIndex = exercises.indexOfFirst { it.sessionExerciseId == lastLoggedSessionExerciseId }
    val candidates = if (lastIndex < 0) {
        exercises
    } else {
        exercises.drop(lastIndex) + exercises.take(lastIndex)
    }
    return candidates.firstNotNullOfOrNull { exercise ->
        exercise.nextSet()?.let { (number, count) -> CurrentExercise(exercise.exercise.name, number, count) }
    }
}

/** 1-based position of the first unlogged planned set and the planned count, or null when none are left. */
private fun ExerciseInSession.nextSet(): Pair<Int, Int?>? {
    if (plannedSetTargets.isEmpty()) return if (sets.isEmpty()) 1 to null else null
    val logged = sets.mapTo(hashSetOf()) { it.id }
    val planned = plannedSetTargets.sortedBy { it.order }
    val index = planned.indexOfFirst { it.order !in logged }
    return if (index < 0) null else (index + 1) to planned.size
}
