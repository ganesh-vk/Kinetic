package app.kinetic.workout.domain.usecase.measurement

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.MeasurementCheckIn
import app.kinetic.workout.domain.model.MeasurementDefinition
import app.kinetic.workout.domain.model.MeasurementTrackingData
import app.kinetic.workout.domain.repository.MeasurementRepository
import kotlinx.coroutines.flow.Flow

class ObserveMeasurementsUseCase(private val repository: MeasurementRepository) {
    operator fun invoke(): Flow<MeasurementTrackingData> = repository.observeTrackingData()
}

class CreateMeasurementDefinitionUseCase(private val repository: MeasurementRepository) {
    suspend operator fun invoke(definition: MeasurementDefinition): AppResult<Unit> = repository.createDefinition(definition)
}

class ArchiveMeasurementDefinitionUseCase(private val repository: MeasurementRepository) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.archiveDefinition(id)
}

class SaveMeasurementCheckInUseCase(private val repository: MeasurementRepository) {
    suspend operator fun invoke(checkIn: MeasurementCheckIn, isUpdate: Boolean): AppResult<Unit> =
        repository.saveCheckIn(checkIn, isUpdate)
}

class DeleteMeasurementCheckInUseCase(private val repository: MeasurementRepository) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.deleteCheckIn(id)
}

data class MeasurementUseCases(
    val observe: ObserveMeasurementsUseCase,
    val createDefinition: CreateMeasurementDefinitionUseCase,
    val archiveDefinition: ArchiveMeasurementDefinitionUseCase,
    val saveCheckIn: SaveMeasurementCheckInUseCase,
    val deleteCheckIn: DeleteMeasurementCheckInUseCase,
)
