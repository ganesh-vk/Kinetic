package app.kinetic.workout.domain.usecase.user

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.repository.UserRepository
import kotlinx.datetime.LocalDate

class SaveUserUseCase(
    private val userRepository: UserRepository,
) {
    suspend operator fun invoke(user: User): AppResult<User> = userRepository.saveUser(user)

    suspend operator fun invoke(user: User, generation: Long): AppResult<User> =
        userRepository.saveUserAtGeneration(user, generation)

    suspend fun updateProfile(displayName: String, birthDate: LocalDate?): AppResult<User> =
        userRepository.updateProfile(displayName, birthDate)

    suspend fun updateProfile(
        displayName: String,
        birthDate: LocalDate?,
        generation: Long,
    ): AppResult<User> = userRepository.updateProfileAtGeneration(displayName, birthDate, generation)

    suspend fun updateProfile(
        displayName: String,
        birthDate: LocalDate?,
        heightCm: Double?,
        generation: Long,
    ): AppResult<User> = userRepository.updateProfileAtGeneration(displayName, birthDate, heightCm, generation)
}
