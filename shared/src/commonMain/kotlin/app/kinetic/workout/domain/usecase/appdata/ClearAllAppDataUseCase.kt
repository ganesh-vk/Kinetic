package app.kinetic.workout.domain.usecase.appdata

import app.kinetic.workout.assistant.AssistantConversations
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.repository.AppDataRepository

/** Clears app data and assistant chats. Assistant models and sign-in are per-device settings and stay. */
class ClearAllAppDataUseCase(
    private val appDataRepository: AppDataRepository,
    private val conversations: AssistantConversations? = null,
) {
    suspend operator fun invoke(): AppResult<Unit> {
        val result = appDataRepository.clearAllAppData()
        if (result is AppResult.Success) conversations?.deleteAll()
        return result
    }
}
