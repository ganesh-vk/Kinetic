package app.kinetic.workout.domain.usecase.template

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import kotlinx.coroutines.flow.Flow

class GetAllTemplatesUseCase(
    private val repository: WorkoutTemplateRepository,
) {
    operator fun invoke(): Flow<List<WorkoutTemplate>> = repository.getAllTemplates()
}

class GetTemplateByIdUseCase(
    private val repository: WorkoutTemplateRepository,
) {
    suspend operator fun invoke(id: String): AppResult<WorkoutTemplate> = repository.getTemplateById(id)
}

class CreateTemplateUseCase(
    private val repository: WorkoutTemplateRepository,
) {
    suspend operator fun invoke(template: WorkoutTemplate, newExercises: Map<String, Exercise> = emptyMap()): AppResult<Unit> =
        if (newExercises.isEmpty()) repository.createTemplate(template)
        else repository.createTemplateWithNewExercises(template, newExercises)
}

class UpdateTemplateUseCase(
    private val repository: WorkoutTemplateRepository,
) {
    suspend operator fun invoke(template: WorkoutTemplate): AppResult<Unit> = repository.updateTemplate(template)
}

class DeleteTemplateUseCase(
    private val repository: WorkoutTemplateRepository,
) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.deleteTemplate(id)
}
