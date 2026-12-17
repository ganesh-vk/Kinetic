package app.kinetic.workout.domain.usecase.exercise

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.repository.ExerciseRepository
import kotlinx.coroutines.flow.Flow

class GetAllExercisesUseCase(
    private val repository: ExerciseRepository,
) {
    operator fun invoke(): Flow<List<Exercise>> = repository.getAllExercises()
}

class GetExerciseByIdUseCase(
    private val repository: ExerciseRepository,
) {
    suspend operator fun invoke(id: String): AppResult<Exercise> = repository.getExerciseById(id)
}

class SearchExercisesUseCase(
    private val repository: ExerciseRepository,
) {
    suspend operator fun invoke(query: String): List<Exercise> = repository.searchExercises(query)
}

class CreateExerciseUseCase(
    private val repository: ExerciseRepository,
) {
    suspend operator fun invoke(exercise: Exercise): AppResult<Unit> = repository.createExercise(exercise)
}
