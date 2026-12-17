package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

interface UserRepository {
    fun observeUser(): Flow<User?>

    suspend fun getUser(): AppResult<User>

    suspend fun saveUser(user: User): AppResult<User>

    suspend fun saveUserAtGeneration(user: User, generation: Long): AppResult<User> = saveUser(user)

    suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User>

    suspend fun updatePreferences(update: (KineticPreferences) -> KineticPreferences): AppResult<User> =
        when (val result = getUser()) {
            is AppResult.Success -> updatePreferences(update(result.data.preferences))
            is AppResult.Error -> result
        }

    suspend fun updatePreferencesAtGeneration(
        preferences: KineticPreferences,
        generation: Long,
    ): AppResult<User> = updatePreferences(preferences)

    suspend fun updatePreferencesAtGeneration(
        update: (KineticPreferences) -> KineticPreferences,
        generation: Long,
    ): AppResult<User> = updatePreferences(update)

    suspend fun updateProfile(displayName: String, birthDate: LocalDate?): AppResult<User> {
        val normalizedName = displayName.trim()
        if (normalizedName.isBlank()) return AppResult.Error(DomainError.UserError.InvalidName)
        return when (val result = getUser()) {
            is AppResult.Success -> saveUser(result.data.copy(displayName = normalizedName, birthDate = birthDate))
            is AppResult.Error -> result
        }
    }

    suspend fun updateProfileAtGeneration(
        displayName: String,
        birthDate: LocalDate?,
        generation: Long,
    ): AppResult<User> = updateProfile(displayName, birthDate)

    /** Updates the profile fields and height from the stored user, without overwriting other fields. */
    suspend fun updateProfileAtGeneration(
        displayName: String,
        birthDate: LocalDate?,
        heightCm: Double?,
        generation: Long,
    ): AppResult<User> {
        val normalizedName = displayName.trim()
        if (normalizedName.isBlank()) return AppResult.Error(DomainError.UserError.InvalidName)
        return when (val result = getUser()) {
            is AppResult.Success -> saveUserAtGeneration(
                result.data.copy(
                    displayName = normalizedName,
                    birthDate = birthDate,
                    height = heightCm,
                    version = result.data.version + 1,
                ),
                generation,
            )
            is AppResult.Error -> result
        }
    }
}
