package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError

interface AppDataRepository {
    suspend fun clearAllAppData(): AppResult<Unit>

    suspend fun exportBackup(): AppResult<String> = AppResult.Error(DomainError.DataError.BackupFailed)

    suspend fun restoreBackup(contents: String): AppResult<Unit> = AppResult.Error(DomainError.DataError.RestoreFailed)
}
