package app.kinetic.workout.domain.usecase.plan

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import kotlinx.coroutines.flow.Flow

class GetAllPlansUseCase(
    private val repository: WorkoutPlanRepository,
) {
    operator fun invoke(): Flow<List<WorkoutPlan>> = repository.getAllPlans()
}

class GetPlanByIdUseCase(
    private val repository: WorkoutPlanRepository,
) {
    suspend operator fun invoke(id: String): AppResult<WorkoutPlan> = repository.getPlanById(id)
}

class CreatePlanUseCase(
    private val repository: WorkoutPlanRepository,
) {
    suspend operator fun invoke(plan: WorkoutPlan, newTemplates: List<WorkoutTemplate> = emptyList()): AppResult<Unit> =
        if (newTemplates.isEmpty()) repository.createPlan(plan)
        else repository.createPlanWithNewTemplates(plan, newTemplates)
}

class UpdatePlanUseCase(
    private val repository: WorkoutPlanRepository,
) {
    suspend operator fun invoke(plan: WorkoutPlan): AppResult<Unit> = repository.updatePlan(plan)
}

class DeletePlanUseCase(
    private val repository: WorkoutPlanRepository,
) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.deletePlan(id)
}
