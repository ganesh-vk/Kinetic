package app.kinetic.workout.data.repository

import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.core.logging.repositoryFailure
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.runCatchingCancellable
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.local.dao.WorkoutTemplateDao
import app.kinetic.workout.data.local.dao.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val TEMPLATE_TAG = "WorkoutTemplateRepository"

class WorkoutTemplateRepositoryImpl(
    private val templateDao: WorkoutTemplateDao,
    @Suppress("UnusedPrivateProperty")
    private val exerciseDao: ExerciseDao,
    private val logger: Logger? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : WorkoutTemplateRepository {
    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> =
        templateDao.getAllTemplates().map { graphs ->
            graphs.map { it.toDomain() }
        }

    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> =
        runCatchingCancellable {
            val graph = templateDao.getTemplateGraphById(id)
            if (graph != null) {
                AppResult.Success(graph.toDomain())
            } else {
                AppResult.Error(DomainError.TemplateError.NotFound)
            }
        }.getOrElse {
            logger?.repositoryFailure(TEMPLATE_TAG, "Failed to get template", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> =
        createTemplateWithNewExercises(template, emptyMap())

    override suspend fun createTemplateWithNewExercises(template: WorkoutTemplate, newExercises: Map<String, Exercise>): AppResult<Unit> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val trimmedName = template.name.trim()
                if (trimmedName.isBlank()) {
                    return@withWrite AppResult.Error(DomainError.TemplateError.InvalidName)
                }
                if (template.exercises.any { it.targetWeightKg?.let { load -> !load.isFinite() || load < 0.0 } == true }) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidWeight)
                }
                if (template.hasDuplicateOrders()) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidExerciseOrder)
                }
                val existing = templateDao.getTemplateByName(trimmedName)
                if (existing != null) {
                    return@withWrite AppResult.Error(DomainError.TemplateError.AlreadyExists)
                }
                if (newExercises.any { (id, exercise) -> id != exercise.id || template.exercises.none { it.exercise == exercise } }) {
                    return@withWrite AppResult.Error(DomainError.TemplateError.ExerciseConflict)
                }
                val entity = template.copy(name = trimmedName).toEntity()
                val exerciseEntities = template.exercises.withNormalizedSupersets().map { it.toEntity(template.id) }
                val targetEntities = template.exercises.flatMap { exercise ->
                    exercise.setTargets.map { it.toEntity(template.id, exercise.order) }
                }
                if (newExercises.isEmpty()) {
                    templateDao.insertTemplateWithExercises(entity, exerciseEntities, targetEntities)
                } else if (!templateDao.insertTemplateWithNewExercises(
                        entity, exerciseEntities, targetEntities, newExercises.values.map { it.toEntity() },
                    )) {
                    return@withWrite AppResult.Error(DomainError.TemplateError.ExerciseConflict)
                }
                AppResult.Success(Unit)
            }
        }.getOrElse {
            logger?.repositoryFailure(TEMPLATE_TAG, "Failed to create template", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val trimmedName = template.name.trim()
                if (trimmedName.isBlank()) {
                    return@withWrite AppResult.Error(DomainError.TemplateError.InvalidName)
                }
                if (template.exercises.any { it.targetWeightKg?.let { load -> !load.isFinite() || load < 0.0 } == true }) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidWeight)
                }
                if (template.hasDuplicateOrders()) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidExerciseOrder)
                }
                if (templateDao.getTemplateById(template.id) == null) {
                    return@withWrite AppResult.Error(DomainError.TemplateError.NotFound)
                }
                val existing = templateDao.getTemplateByName(trimmedName)
                if (existing != null && existing.id != template.id) {
                    return@withWrite AppResult.Error(DomainError.TemplateError.AlreadyExists)
                }
                val entity = template.copy(name = trimmedName).toEntity()
                val exerciseEntities = template.exercises.withNormalizedSupersets().map { it.toEntity(template.id) }
                val targetEntities = template.exercises.flatMap { exercise ->
                    exercise.setTargets.map { it.toEntity(template.id, exercise.order) }
                }
                templateDao.updateTemplateWithExercises(entity, exerciseEntities, targetEntities)
                AppResult.Success(Unit)
            }
        }.getOrElse {
            logger?.repositoryFailure(TEMPLATE_TAG, "Failed to update template", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun deleteTemplate(id: String): AppResult<Unit> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val entity = templateDao.getTemplateById(id)
                if (entity != null) {
                    templateDao.deleteTemplateAndPlanDayReferences(entity)
                    AppResult.Success(Unit)
                } else {
                    AppResult.Error(DomainError.TemplateError.NotFound)
                }
            }
        }.getOrElse {
            logger?.repositoryFailure(TEMPLATE_TAG, "Failed to delete template", it)
            AppResult.Error(DomainError.StorageError)
        }

    /** Child rows are inserted with REPLACE, so a repeated order would silently drop a row. */
    private fun WorkoutTemplate.hasDuplicateOrders(): Boolean =
        exercises.map { it.order }.let { it.size != it.toSet().size } ||
            exercises.any { exercise -> exercise.setTargets.map { it.order }.let { it.size != it.toSet().size } }
}
