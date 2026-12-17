package app.kinetic.workout.data.repository

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.core.logging.repositoryFailure
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.local.dao.WorkoutPlanDao
import app.kinetic.workout.data.local.dao.WorkoutTemplateDao
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.data.planshare.KineticPlanShareCodec
import app.kinetic.workout.data.planshare.KineticPlanShareDecodeResult
import app.kinetic.workout.data.planshare.KineticPlanShareValidator
import app.kinetic.workout.data.planshare.PlanImportConflictResolver
import app.kinetic.workout.domain.model.planshare.PlanImportPreview
import app.kinetic.workout.data.planshare.toKineticPlanShare
import app.kinetic.workout.data.planshare.toDomain
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.PlanImportResult
import app.kinetic.workout.domain.repository.PlanTransferRepository
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Clock

private const val TAG = "PlanTransferRepository"

class PlanTransferRepositoryImpl(
    private val database: KineticDatabase,
    private val planDao: WorkoutPlanDao,
    private val templateDao: WorkoutTemplateDao,
    private val exerciseDao: ExerciseDao,
    private val planRepository: WorkoutPlanRepository,
    private val templateRepository: WorkoutTemplateRepository,
    private val exerciseRepository: ExerciseRepository,
    private val logger: Logger? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : PlanTransferRepository {
    @Suppress("TooGenericExceptionCaught")
    override suspend fun exportPlan(planId: String): AppResult<String> {
        return try {
            when (val planResult = planRepository.getPlanById(planId)) {
                is AppResult.Success -> AppResult.Success(KineticPlanShareCodec.encode(planResult.data.toKineticPlanShare()))
                is AppResult.Error -> planResult
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger?.repositoryFailure(TAG, "Failed to export plan", error)
            AppResult.Error(DomainError.PlanError.ShareExportFailed)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    override suspend fun previewImport(contents: String): AppResult<PlanImportPreview> {
        val share = when (val decoded = KineticPlanShareCodec.decode(contents)) {
            is KineticPlanShareDecodeResult.Success -> decoded.share
            KineticPlanShareDecodeResult.UnsupportedVersion ->
                return AppResult.Error(DomainError.PlanError.UnsupportedShare)
            KineticPlanShareDecodeResult.TooLarge,
            is KineticPlanShareDecodeResult.Invalid,
            -> return AppResult.Error(DomainError.PlanError.InvalidShare)
        }
        return try {
            val existingPlans = planRepository.getAllPlans().first()
            val existingTemplates = templateRepository.getAllTemplates().first()
            val existingExercises = exerciseRepository.getAllExercises().first()
            AppResult.Success(
                PlanImportConflictResolver.preview(
                    share = share,
                    existingPlans = existingPlans,
                    existingTemplates = existingTemplates,
                    existingExercises = existingExercises,
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger?.repositoryFailure(TAG, "Failed to preview plan import", error)
            AppResult.Error(DomainError.StorageError)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    override suspend fun importPlan(preview: PlanImportPreview): AppResult<PlanImportResult> {
        return try {
            if (!KineticPlanShareValidator.isValid(preview.share)) {
                return AppResult.Error(DomainError.PlanError.InvalidShare)
            }
            val result = writeCoordinator.withWrite {
                database.useWriterConnection { connection ->
                    connection.immediateTransaction {
                        insertPreview(preview)
                    }
                }
            }
            AppResult.Success(result)
        } catch (error: CancellationException) {
            throw error
        } catch (error: PlanShareConflictException) {
            logger?.repositoryFailure(TAG, "Plan import conflict", error)
            AppResult.Error(DomainError.PlanError.ShareConflict)
        } catch (error: Exception) {
            logger?.repositoryFailure(TAG, "Failed to import plan", error)
            AppResult.Error(DomainError.PlanError.ShareImportFailed)
        }
    }

    @Suppress("LongMethod", "ThrowsCount")
    private suspend fun insertPreview(preview: PlanImportPreview): PlanImportResult {
        check(planDao.getPlanById(preview.plannedPlanId) == null) { throw PlanShareConflictException("Plan ID changed") }
        val existingTemplateIds = preview.plannedTemplateIds.values
        check(existingTemplateIds.all { templateDao.getTemplateById(it) == null }) {
            throw PlanShareConflictException("Template ID changed")
        }

        val sourceExercises = preview.share.exercises.associateBy { it.id }
        val exerciseIds = mutableMapOf<String, String>()
        val newExercises = preview.exerciseResolutions.map { resolution ->
            val source = requireNotNull(sourceExercises[resolution.sourceExerciseId])
            val targetId = resolution.targetExerciseId
            if (targetId != null) {
                check(exerciseDao.getExerciseById(targetId) != null) {
                    throw PlanShareConflictException("Mapped exercise disappeared")
                }
                exerciseIds[source.id] = targetId
                null
            } else {
                check(exerciseDao.getExerciseById(resolution.importedExerciseId) == null) {
                    throw PlanShareConflictException("Exercise ID changed")
                }
                exerciseIds[source.id] = resolution.importedExerciseId
                source.toDomain(
                    idOverride = resolution.importedExerciseId,
                    now = Clock.System.now(),
                ).toEntity()
            }
        }.filterNotNull()
        if (newExercises.isNotEmpty()) exerciseDao.insertExercises(newExercises)

        val templatesBySourceId = preview.share.templates.associate { sourceTemplate ->
            val targetId = requireNotNull(preview.plannedTemplateIds[sourceTemplate.id])
            val template = sourceTemplate.toDomain(
                exercisesById = exerciseIds.mapValues { (_, id) ->
                    requireNotNull(exerciseDao.getExerciseById(id)).toDomain()
                },
                idOverride = targetId,
            ).copy(name = requireNotNull(preview.plannedTemplateNames[sourceTemplate.id]))
            templateDao.insertTemplateWithExercises(
                template = template.toEntity(),
                exercises = template.exercises.map { it.toEntity(targetId) },
                setTargets = template.exercises.flatMap { item ->
                    item.setTargets.map { target -> target.toEntity(targetId, item.order) }
                },
            )
            sourceTemplate.id to template
        }
        val importedPlan = preview.share.plan.toDomain(
            templatesById = templatesBySourceId,
            idOverride = preview.plannedPlanId,
        ).copy(name = preview.plannedPlanName)
        planDao.insertPlanWithDays(
            plan = importedPlan.toEntity(),
            days = importedPlan.days.map { day -> day.toEntity(importedPlan.id) },
        )
        return PlanImportResult(
            planId = importedPlan.id,
            templateCount = templatesBySourceId.size,
            exerciseCount = newExercises.size,
        )
    }
}

private class PlanShareConflictException(message: String) : IllegalStateException(message)
