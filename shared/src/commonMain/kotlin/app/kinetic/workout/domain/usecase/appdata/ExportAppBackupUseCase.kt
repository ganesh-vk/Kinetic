package app.kinetic.workout.domain.usecase.appdata

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.repository.AppDataRepository

class ExportAppBackupUseCase(
    private val appDataRepository: AppDataRepository,
) {
    suspend operator fun invoke(): AppResult<String> = appDataRepository.exportBackup()
}
