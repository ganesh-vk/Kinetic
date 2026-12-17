package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.Exercise
import kotlinx.coroutines.flow.Flow

interface ExerciseRepository {
    fun getAllExercises(): Flow<List<Exercise>>

    suspend fun getExerciseById(id: String): AppResult<Exercise>

    suspend fun searchExercises(query: String): List<Exercise>

    suspend fun createExercise(exercise: Exercise): AppResult<Unit>

    suspend fun updateExercise(exercise: Exercise): AppResult<Unit>

    suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise>

    suspend fun deleteExercise(exercise: Exercise): AppResult<Unit>
}
