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
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val PLAN_TAG = "WorkoutPlanRepository"

class WorkoutPlanRepositoryImpl(
    private val planDao: WorkoutPlanDao,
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

    override suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit> = createPlanWithNewTemplates(plan, emptyList())

    override suspend fun createPlanWithNewTemplates(plan: WorkoutPlan, newTemplates: List<WorkoutTemplate>): AppResult<Unit> =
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
                if (newTemplates.isEmpty()) {
                    planDao.insertPlanWithDays(entity, dayEntities)
                } else {
                    newTemplatesError(plan, newTemplates)?.let { return@withWrite AppResult.Error(it) }
                    planDao.insertPlanWithNewTemplates(
                        plan = entity,
                        days = dayEntities,
                        templates = newTemplates.map { it.copy(name = it.name.trim()).toEntity() },
                        exercises = newTemplates.flatMap { template ->
                            template.exercises.withNormalizedSupersets().map { it.toEntity(template.id) }
                        },
                        setTargets = newTemplates.flatMap { template ->
                            template.exercises.flatMap { item -> item.setTargets.map { it.toEntity(template.id, item.order) } }
                        },
                    )
                }
                AppResult.Success(Unit)
            }
        }.getOrElse {
            logger?.repositoryFailure(PLAN_TAG, "Failed to create plan", it)
            AppResult.Error(DomainError.StorageError)
        }

    /** Plan days have no template foreign key, so references to existing templates are checked here. */
    private suspend fun newTemplatesError(plan: WorkoutPlan, newTemplates: List<WorkoutTemplate>): DomainError? {
        val newIds = newTemplates.map { it.id }
        val existingIds = plan.days.mapNotNull { it.template?.id }.distinct() - newIds.toSet()
        val names = newTemplates.map { it.name.trim().lowercase() }
        return when {
            newTemplates.any { it.name.isBlank() } -> DomainError.TemplateError.InvalidName
            names.distinct().size != names.size || newTemplates.any { templateDao.getTemplateByName(it.name.trim()) != null } ->
                DomainError.TemplateError.AlreadyExists
            existingIds.any { templateDao.getTemplateById(it) == null } -> DomainError.TemplateError.NotFound
            else -> null
        }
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
