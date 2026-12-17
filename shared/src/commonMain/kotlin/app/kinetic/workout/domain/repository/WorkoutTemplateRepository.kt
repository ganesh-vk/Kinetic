package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlinx.coroutines.flow.Flow

interface WorkoutTemplateRepository {
    fun getAllTemplates(): Flow<List<WorkoutTemplate>>

    suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate>

    suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit>

    /** Creates only the template and its new catalog dependencies, never existing definition edits. */
    suspend fun createTemplateWithNewExercises(
        template: WorkoutTemplate,
        newExercises: Map<String, Exercise>,
    ): AppResult<Unit> = if (newExercises.isEmpty()) createTemplate(template) else AppResult.Error(DomainError.StorageError)

    suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit>

    suspend fun deleteTemplate(id: String): AppResult<Unit>
}
