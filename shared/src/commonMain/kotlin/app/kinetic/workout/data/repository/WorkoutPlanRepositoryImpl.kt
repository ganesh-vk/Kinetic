package app.kinetic.workout.data.repository

import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.core.logging.repositoryFailure
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.runCatchingCancellable
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.local.dao.WorkoutPlanDao
import app.kinetic.workout.data.local.dao.WorkoutTemplateDao
import app.kinetic.workout.data.local.dao.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val PLAN_TAG = "WorkoutPlanRepository"

class WorkoutPlanRepositoryImpl(
    private val planDao: WorkoutPlanDao,
    @Suppress("UnusedPrivateProperty")
    private val templateDao: WorkoutTemplateDao,
    @Suppress("UnusedPrivateProperty")
    private val exerciseDao: ExerciseDao,
    private val logger: Logger? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : WorkoutPlanRepository {
    override fun getAllPlans(): Flow<List<WorkoutPlan>> =
        planDao.getAllPlans().map { graphs ->
            graphs.map { it.toDomain() }
        }

    override suspend fun getPlanById(id: String): AppResult<WorkoutPlan> =
        runCatchingCancellable {
            val graph = planDao.getPlanGraphById(id)
            if (graph != null) {
                AppResult.Success(graph.toDomain())
            } else {
                AppResult.Error(DomainError.PlanError.NotFound)
            }
        }.getOrElse {
            logger?.repositoryFailure(PLAN_TAG, "Failed to get plan", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val trimmedName = plan.name.trim()
                if (trimmedName.isBlank()) {
                    return@withWrite AppResult.Error(DomainError.PlanError.InvalidName)
                }
                val existing = planDao.getPlanByName(trimmedName)
                if (existing != null) {
                    return@withWrite AppResult.Error(DomainError.PlanError.AlreadyExists)
                }
                val entity = plan.copy(name = trimmedName).toEntity()
                val dayEntities = plan.days.map { it.toEntity(plan.id) }
                planDao.insertPlanWithDays(entity, dayEntities)
                AppResult.Success(Unit)
            }
        }.getOrElse {
            logger?.repositoryFailure(PLAN_TAG, "Failed to create plan", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val trimmedName = plan.name.trim()
                if (trimmedName.isBlank()) {
                    return@withWrite AppResult.Error(DomainError.PlanError.InvalidName)
                }
                val existing = planDao.getPlanByName(trimmedName)
                if (existing != null && existing.id != plan.id) {
                    return@withWrite AppResult.Error(DomainError.PlanError.AlreadyExists)
                }
                val entity = plan.copy(name = trimmedName).toEntity()
                val dayEntities = plan.days.map { it.toEntity(plan.id) }
                if (plan.version > 0 && planDao.updatePlanWithDays(entity, dayEntities)) {
                    AppResult.Success(Unit)
                } else {
                    AppResult.Error(
                        if (planDao.getPlanById(plan.id) == null) DomainError.PlanError.NotFound
                        else DomainError.PlanError.VersionConflict,
                    )
                }
            }
        }.getOrElse {
            logger?.repositoryFailure(PLAN_TAG, "Failed to update plan", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun deletePlan(id: String): AppResult<Unit> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val entity = planDao.getPlanById(id)
                if (entity != null) {
                    planDao.deletePlanWithDays(entity)
                    AppResult.Success(Unit)
                } else {
                    AppResult.Error(DomainError.PlanError.NotFound)
                }
            }
        }.getOrElse {
            logger?.repositoryFailure(PLAN_TAG, "Failed to delete plan", it)
            AppResult.Error(DomainError.StorageError)
        }
}
