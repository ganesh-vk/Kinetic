package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.MeasurementCheckIn
import app.kinetic.workout.domain.model.MeasurementDefinition
import app.kinetic.workout.domain.model.MeasurementTrackingData
import kotlinx.coroutines.flow.Flow

interface MeasurementRepository {
    fun observeTrackingData(): Flow<MeasurementTrackingData>

    suspend fun createDefinition(definition: MeasurementDefinition): AppResult<Unit>

    suspend fun archiveDefinition(id: String): AppResult<Unit>

    suspend fun saveCheckIn(checkIn: MeasurementCheckIn, isUpdate: Boolean): AppResult<Unit>

    suspend fun deleteCheckIn(id: String): AppResult<Unit>
}
