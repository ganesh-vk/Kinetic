package app.kinetic.workout.domain.usecase.user

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.repository.UserRepository

class GetUserUseCase(
    private val userRepository: UserRepository,
) {
    suspend operator fun invoke(): AppResult<User> = userRepository.getUser()
}
