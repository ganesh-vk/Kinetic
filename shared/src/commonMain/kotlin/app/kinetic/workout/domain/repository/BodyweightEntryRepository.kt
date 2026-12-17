package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.BodyweightEntry
import kotlinx.coroutines.flow.Flow

interface BodyweightEntryRepository {
    fun observeHistory(): Flow<List<BodyweightEntry>>

    suspend fun logEntry(entry: BodyweightEntry): AppResult<Unit>

    suspend fun updateEntry(entry: BodyweightEntry): AppResult<Unit> =
        AppResult.Error(app.kinetic.workout.core.result.DomainError.BodyweightError.NotFound)

    suspend fun deleteEntry(id: String): AppResult<Unit>
}
