package app.kinetic.workout.domain.usecase.bodyweight

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.repository.BodyweightEntryRepository
import kotlinx.coroutines.flow.Flow

class LogBodyweightEntryUseCase(
    private val repository: BodyweightEntryRepository,
) {
    suspend operator fun invoke(entry: BodyweightEntry): AppResult<Unit> = repository.logEntry(entry)

    suspend fun update(entry: BodyweightEntry): AppResult<Unit> = repository.updateEntry(entry)
}

class GetBodyweightHistoryUseCase(
    private val repository: BodyweightEntryRepository,
) {
    operator fun invoke(): Flow<List<BodyweightEntry>> = repository.observeHistory()
}

class DeleteBodyweightEntryUseCase(
    private val repository: BodyweightEntryRepository,
) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.deleteEntry(id)
}
