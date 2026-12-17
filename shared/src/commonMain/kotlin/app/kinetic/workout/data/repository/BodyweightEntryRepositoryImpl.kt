package app.kinetic.workout.data.repository

import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.core.logging.repositoryFailure
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.runCatchingCancellable
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.BodyweightEntryDao
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.repository.BodyweightEntryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val BODYWEIGHT_TAG = "BodyweightEntryRepository"

class BodyweightEntryRepositoryImpl(
    private val entryDao: BodyweightEntryDao,
    private val logger: Logger? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : BodyweightEntryRepository {
    override fun observeHistory(): Flow<List<BodyweightEntry>> =
        entryDao.getAllEntries().map { entities ->
            entities.map { it.toDomain() }
        }

    override suspend fun logEntry(entry: BodyweightEntry): AppResult<Unit> =
        runCatchingCancellable {
            if (!entry.weightKg.isFinite() || entry.weightKg <= 0) {
                return@runCatchingCancellable AppResult.Error(DomainError.BodyweightError.InvalidWeight)
            }
            writeCoordinator.withWrite {
                entryDao.insertEntry(entry.toEntity())
                AppResult.Success(Unit)
            }
        }.getOrElse {
            logger?.repositoryFailure(BODYWEIGHT_TAG, "Failed to log bodyweight entry", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun deleteEntry(id: String): AppResult<Unit> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val entity = entryDao.getEntryById(id)
                if (entity != null) {
                    entryDao.deleteEntry(entity)
                    AppResult.Success(Unit)
                } else {
                    AppResult.Error(DomainError.BodyweightError.NotFound)
                }
            }
        }.getOrElse {
            logger?.repositoryFailure(BODYWEIGHT_TAG, "Failed to delete bodyweight entry", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun updateEntry(entry: BodyweightEntry): AppResult<Unit> =
        runCatchingCancellable {
            if (!entry.weightKg.isFinite() || entry.weightKg <= 0) {
                return@runCatchingCancellable AppResult.Error(DomainError.BodyweightError.InvalidWeight)
            }
            writeCoordinator.withWrite {
                if (entryDao.getEntryById(entry.id) == null) {
                    AppResult.Error(DomainError.BodyweightError.NotFound)
                } else {
                    if (entryDao.updateEntry(entry.toEntity()) == 1) {
                        AppResult.Success(Unit)
                    } else {
                        AppResult.Error(DomainError.BodyweightError.NotFound)
                    }
                }
            }
        }.getOrElse {
            logger?.repositoryFailure(BODYWEIGHT_TAG, "Failed to update bodyweight entry", it)
            AppResult.Error(DomainError.StorageError)
        }
}
