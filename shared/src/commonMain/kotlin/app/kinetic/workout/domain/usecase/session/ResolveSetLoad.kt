package app.kinetic.workout.domain.usecase.session

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseLoad
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.entryWeightKg
import app.kinetic.workout.domain.model.load
import app.kinetic.workout.domain.model.withPerformedLoad
import app.kinetic.workout.domain.repository.WorkoutSessionRepository

/** Entry weight is external load; existing performed snapshots are never measured again. */
suspend fun WorkoutSessionRepository.resolveSetLoad(exercise: Exercise, entry: RecordedSet, previous: RecordedSet?): AppResult<RecordedSet> {
    val needsBodyweight = exercise.load != ExerciseLoad.WEIGHT &&
        (previous == null || (exercise.load == ExerciseLoad.BODYWEIGHT_PLUS_WEIGHT &&
            entry.weightKg != previous.entryWeightKg(exercise) && previous.bodyweightKg == null))
    return when (val bodyweight = if (needsBodyweight) getLatestBodyweightKg() else AppResult.Success(0.0)) {
        is AppResult.Success -> AppResult.Success(entry.withPerformedLoad(exercise, previous, bodyweight.data))
        is AppResult.Error -> bodyweight
    }
}
