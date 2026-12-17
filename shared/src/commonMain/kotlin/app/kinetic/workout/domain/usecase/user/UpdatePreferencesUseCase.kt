package app.kinetic.workout.domain.usecase.user

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.repository.UserRepository

class UpdatePreferencesUseCase(
    private val userRepository: UserRepository,
) {
    suspend operator fun invoke(preferences: KineticPreferences): AppResult<User> = userRepository.updatePreferences(preferences)

    suspend operator fun invoke(update: (KineticPreferences) -> KineticPreferences): AppResult<User> =
        userRepository.updatePreferences(update)

    suspend operator fun invoke(preferences: KineticPreferences, generation: Long): AppResult<User> =
        userRepository.updatePreferencesAtGeneration(preferences, generation)

    suspend operator fun invoke(
        update: (KineticPreferences) -> KineticPreferences,
        generation: Long,
    ): AppResult<User> = userRepository.updatePreferencesAtGeneration(update, generation)
}
