package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlinx.coroutines.flow.Flow

interface WorkoutPlanRepository {
    fun getAllPlans(): Flow<List<WorkoutPlan>>

    suspend fun getPlanById(id: String): AppResult<WorkoutPlan>

    suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit>

    /** Creates the plan and the templates its days introduce in one transaction: all of them or none. */
    suspend fun createPlanWithNewTemplates(plan: WorkoutPlan, newTemplates: List<WorkoutTemplate>): AppResult<Unit> =
        if (newTemplates.isEmpty()) createPlan(plan) else AppResult.Error(DomainError.StorageError)

    suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit>

    suspend fun deletePlan(id: String): AppResult<Unit>
}
