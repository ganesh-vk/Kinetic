package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.WorkoutPlan
import kotlinx.coroutines.flow.Flow

interface WorkoutPlanRepository {
    fun getAllPlans(): Flow<List<WorkoutPlan>>

    suspend fun getPlanById(id: String): AppResult<WorkoutPlan>

    suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit>

    suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit>

    suspend fun deletePlan(id: String): AppResult<Unit>
}
