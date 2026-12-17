package app.kinetic.workout.data.repository

import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.core.logging.repositoryFailure
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.runCatchingCancellable
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.searchExercises
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.AnalyticsCacheRepository
import app.kinetic.workout.data.exercise.BuiltInExerciseDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock

private const val TAG = "ExerciseRepository"

class ExerciseRepositoryImpl(
    private val exerciseDao: ExerciseDao,
    private val logger: Logger? = null,
    private val analyticsCacheRepository: AnalyticsCacheRepository? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ExerciseRepository {
    private val seedMutex = Mutex()
    @kotlin.concurrent.Volatile
    private var seededGeneration: Long? = null

    override fun getAllExercises(): Flow<List<Exercise>> =
        exerciseDao.getAllExercises()
            .onStart {
                runCatchingCancellable {
                    ensureSeeded()
                }.onFailure {
                    logger?.repositoryFailure(TAG, "Failed to seed database", it)
                }
            }
            .map { entities ->
                entities.map { it.toDomain() }
            }

    private suspend fun ensureSeeded() {
        val generation = writeCoordinator.currentGeneration()
        if (seededGeneration == generation) return
        withContext(ioDispatcher) {
            seedMutex.withLock {
                val currentGeneration = writeCoordinator.currentGeneration()
                if (seededGeneration == currentGeneration) return@withLock
                val refreshed = writeCoordinator.withWrite(currentGeneration) {
                    val existingExercises = exerciseDao.getExercisesSnapshot()
                    val existingIds = existingExercises.mapTo(HashSet(existingExercises.size)) { it.id }
                    val missingBuiltIns = BuiltInExerciseDatabase.exercises
                        .filterNot { it.id in existingIds }
                        .map { it.toEntity() }
                    val corrections = existingExercises.mapNotNull { existing ->
                        BuiltInExerciseDatabase.refresh(existing).takeIf { it != existing }
                    }
                    if (missingBuiltIns.isNotEmpty() || corrections.isNotEmpty()) {
                        logger?.d(TAG, "Seeding ${missingBuiltIns.size} and refreshing ${corrections.size} built-in exercises...")
                        exerciseDao.insertExercises(missingBuiltIns + corrections)
                    }
                    corrections.isNotEmpty()
                }
                seededGeneration = currentGeneration
                if (refreshed) invalidateAnalyticsCache()
            }
        }
    }

    override suspend fun getExerciseById(id: String): AppResult<Exercise> =
        runCatchingCancellable {
            val entity = exerciseDao.getExerciseById(id)
            if (entity != null) {
                AppResult.Success(entity.toDomain())
            } else {
                AppResult.Error(DomainError.ExerciseError.NotFound)
            }
        }.getOrElse {
            logger?.repositoryFailure(TAG, "Failed to get exercise", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun searchExercises(query: String): List<Exercise> =
        searchExercises(exerciseDao.getExercisesSnapshot().map { it.toDomain() }, query)

    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                exerciseDao.insertExercise(exercise.toEntity())
                AppResult.Success(Unit)
            }
        }.getOrElse {
            logger?.repositoryFailure(TAG, "Failed to create exercise", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> =
        runCatchingCancellable {
            val result = writeCoordinator.withWrite {
                val existing = exerciseDao.getExerciseById(exercise.id)
                    ?: return@withWrite AppResult.Error(DomainError.ExerciseError.NotFound)
                // Recorded sets are only valid for their tracking type; changing it would invalidate history.
                if (existing.toDomain().trackingType != exercise.trackingType && exerciseDao.countRecordedSets(exercise.id) > 0) {
                    return@withWrite AppResult.Error(DomainError.ExerciseError.IncompatibleTrackingType)
                }
                exerciseDao.insertExercise(exercise.toEntity())
                AppResult.Success(Unit)
            }
            if (result is AppResult.Success) invalidateAnalyticsCache()
            result
        }.getOrElse {
            logger?.repositoryFailure(TAG, "Failed to update exercise", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> =
        runCatchingCancellable {
            val result = writeCoordinator.withWrite {
                if (sourceExerciseId == targetExerciseId) {
                    return@withWrite AppResult.Error(DomainError.ExerciseError.AlreadyExists)
                }
                val source = exerciseDao.getExerciseById(sourceExerciseId)?.toDomain()
                    ?: return@withWrite AppResult.Error(DomainError.ExerciseError.NotFound)
                val target = exerciseDao.getExerciseById(targetExerciseId)?.toDomain()
                    ?: return@withWrite AppResult.Error(DomainError.ExerciseError.NotFound)
                if (source.trackingType != target.trackingType) {
                    return@withWrite AppResult.Error(DomainError.ExerciseError.IncompatibleTrackingType)
                }
                val mergedAliases = (target.aliases + source.name + source.aliases)
                    .filterNot { it.equals(target.name, ignoreCase = true) }
                    .distinctBy { it.lowercase() }
                val updatedTarget = target.copy(
                    aliases = mergedAliases,
                    updatedAt = Clock.System.now(),
                )
                val targetEntity = updatedTarget.toEntity()
                val merged = exerciseDao.mergeExercise(
                    sourceExerciseId = sourceExerciseId,
                    targetExerciseId = targetExerciseId,
                    targetAliasesJson = targetEntity.aliasesJson,
                    updatedAt = updatedTarget.updatedAt,
                )
                if (!merged) {
                    return@withWrite AppResult.Error(DomainError.ExerciseError.AlreadyExists)
                }
                AppResult.Success(updatedTarget)
            }
            if (result is AppResult.Success) invalidateAnalyticsCache()
            result
        }.getOrElse {
            logger?.repositoryFailure(TAG, "Failed to merge exercise", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> =
        runCatchingCancellable {
            val result = writeCoordinator.withWrite {
                exerciseDao.deleteExercise(exercise.toEntity())
                AppResult.Success(Unit)
            }
            invalidateAnalyticsCache()
            result
        }.getOrElse {
            logger?.repositoryFailure(TAG, "Failed to delete exercise", it)
            AppResult.Error(DomainError.StorageError)
        }

    private suspend fun invalidateAnalyticsCache() {
        runCatchingCancellable { analyticsCacheRepository?.invalidate() }
    }
}
