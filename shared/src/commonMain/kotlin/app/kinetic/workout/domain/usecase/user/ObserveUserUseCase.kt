package app.kinetic.workout.domain.usecase.user

import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.repository.UserRepository
import kotlinx.coroutines.flow.Flow

class ObserveUserUseCase(
    private val userRepository: UserRepository,
) {
    operator fun invoke(): Flow<User?> = userRepository.observeUser()
}
