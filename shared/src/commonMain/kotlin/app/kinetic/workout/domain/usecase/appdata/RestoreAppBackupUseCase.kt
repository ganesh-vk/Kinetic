package app.kinetic.workout.domain.usecase.appdata

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.repository.AppDataRepository

class RestoreAppBackupUseCase(
    private val appDataRepository: AppDataRepository,
) {
    suspend operator fun invoke(contents: String): AppResult<Unit> = appDataRepository.restoreBackup(contents)
}
