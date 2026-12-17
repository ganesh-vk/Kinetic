package app.kinetic.workout.data.repository

import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.core.logging.repositoryFailure
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.runCatchingCancellable
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.MeasurementDao
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.data.mapper.toValueEntities
import app.kinetic.workout.data.measurement.BuiltInMeasurements
import app.kinetic.workout.domain.model.MeasurementCheckIn
import app.kinetic.workout.domain.model.MeasurementDefinition
import app.kinetic.workout.domain.model.MeasurementTrackingData
import app.kinetic.workout.domain.repository.MeasurementRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

private const val MEASUREMENT_TAG = "MeasurementRepository"

class MeasurementRepositoryImpl(
    private val dao: MeasurementDao,
    private val logger: Logger? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : MeasurementRepository {
    override fun observeTrackingData(): Flow<MeasurementTrackingData> = flow {
        writeCoordinator.withWrite { dao.insertDefinitions(BuiltInMeasurements.definitions) }
        emitAll(
            combine(dao.observeDefinitions(), dao.observeCheckIns(), dao.observeValues()) { definitions, checkIns, values ->
                val valuesByCheckIn = values.groupBy { it.checkInId }
                MeasurementTrackingData(
                    definitions = definitions.map { it.toDomain() },
                    checkIns = checkIns.map { it.toDomain(valuesByCheckIn[it.id].orEmpty()) },
                )
            },
        )
    }

    override suspend fun createDefinition(definition: MeasurementDefinition): AppResult<Unit> {
        val name = definition.name.trim()
        val hasInvalidIdentity = definition.id.isBlank() || name.isBlank() || definition.displayOrder < 0
        if (hasInvalidIdentity || definition.isBuiltIn || definition.isArchived) {
            return AppResult.Error(DomainError.MeasurementError.InvalidDefinition)
        }
        return runCatchingCancellable {
            writeCoordinator.withWrite {
                if (dao.getDefinitions().any { it.name.trim().equals(name, ignoreCase = true) }) {
                    AppResult.Error(DomainError.MeasurementError.DuplicateDefinition)
                } else {
                    dao.insertDefinition(definition.copy(name = name).toEntity())
                    AppResult.Success(Unit)
                }
            }
        }.getOrElse {
            logger?.repositoryFailure(MEASUREMENT_TAG, "Failed to create measurement definition", it)
            AppResult.Error(DomainError.StorageError)
        }
    }

    override suspend fun archiveDefinition(id: String): AppResult<Unit> = runCatchingCancellable {
        writeCoordinator.withWrite {
            val definition = dao.getDefinition(id)
                ?: return@withWrite AppResult.Error(DomainError.MeasurementError.NotFound)
            if (definition.isBuiltIn) {
                AppResult.Error(DomainError.MeasurementError.BuiltInDefinition)
            } else if (dao.archiveDefinition(id) == 1) {
                AppResult.Success(Unit)
            } else {
                AppResult.Error(DomainError.MeasurementError.NotFound)
            }
        }
    }.getOrElse {
        logger?.repositoryFailure(MEASUREMENT_TAG, "Failed to archive measurement definition", it)
        AppResult.Error(DomainError.StorageError)
    }

    override suspend fun saveCheckIn(checkIn: MeasurementCheckIn, isUpdate: Boolean): AppResult<Unit> {
        if (!checkIn.isValid()) return AppResult.Error(DomainError.MeasurementError.InvalidCheckIn)
        return runCatchingCancellable {
            writeCoordinator.withWrite {
                val existing = dao.getCheckIn(checkIn.id)
                if (isUpdate != (existing != null)) {
                    AppResult.Error(
                        if (isUpdate) DomainError.MeasurementError.NotFound
                        else DomainError.MeasurementError.InvalidCheckIn,
                    )
                } else {
                    val definitionIds = dao.getDefinitions().mapTo(mutableSetOf()) { it.id }
                    if (checkIn.values.any { it.definitionId !in definitionIds }) {
                        AppResult.Error(DomainError.MeasurementError.InvalidCheckIn)
                    } else {
                        dao.replaceCheckIn(checkIn.toEntity(), checkIn.toValueEntities())
                        AppResult.Success(Unit)
                    }
                }
            }
        }.getOrElse {
            logger?.repositoryFailure(MEASUREMENT_TAG, "Failed to save measurement check-in", it)
            AppResult.Error(DomainError.StorageError)
        }
    }

    override suspend fun deleteCheckIn(id: String): AppResult<Unit> = runCatchingCancellable {
        writeCoordinator.withWrite {
            if (dao.deleteCheckIn(id) == 1) AppResult.Success(Unit)
            else AppResult.Error(DomainError.MeasurementError.NotFound)
        }
    }.getOrElse {
        logger?.repositoryFailure(MEASUREMENT_TAG, "Failed to delete measurement check-in", it)
        AppResult.Error(DomainError.StorageError)
    }
}

internal fun MeasurementCheckIn.isValid(): Boolean {
    if (id.isBlank()) return false
    if (weightKg != null && (!weightKg.isFinite() || weightKg <= 0.0)) return false
    if (values.isNotEmpty()) {
        if (values.map { it.definitionId }.distinct().size != values.size) return false
        if (!values.all { it.definitionId.isNotBlank() && it.valueCm.isFinite() && it.valueCm > 0.0 }) return false
    }
    val hasWeight = weightKg != null
    val hasValues = values.isNotEmpty()
    val hasPhotos = photoUris.any { it.isNotBlank() }
    val hasNotes = !notes.isNullOrBlank()
    return hasWeight || hasValues || hasPhotos || hasNotes
}
