package app.kinetic.workout.data.repository

import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.core.logging.repositoryFailure
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.runCatchingCancellable
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.UserDao
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.repository.UserRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

private const val USER_TAG = "UserRepository"

class UserRepositoryImpl(
    private val userDao: UserDao,
    private val clockProvider: ClockProvider,
    private val logger: Logger? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : UserRepository {
    override fun observeUser(): Flow<User?> = userDao.observeUser().map { it?.toDomain() }

    override suspend fun getUser(): AppResult<User> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val existing = userDao.getUser()?.toDomain()
                if (existing != null) {
                    AppResult.Success(existing)
                } else {
                    val defaultUser = defaultUser()
                    userDao.upsertUser(defaultUser.toEntity())
                    AppResult.Success(defaultUser)
                }
            }
        }.getOrElse {
            logger?.repositoryFailure(USER_TAG, "Failed to get user", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun saveUser(user: User): AppResult<User> =
        saveUserInternal(user)

    override suspend fun saveUserAtGeneration(user: User, generation: Long): AppResult<User> =
        saveUserInternal(user, generation)

    private suspend fun saveUserInternal(user: User, generation: Long? = null): AppResult<User> =
        runCatchingCancellable {
            writeCoordinator.withWrite(token = generation ?: writeCoordinator.currentGeneration()) {
                val updated = user.copy(updatedAt = clockProvider.now())
                userDao.upsertUser(updated.toEntity())
                AppResult.Success(updated)
            }
        }.getOrElse {
            logger?.repositoryFailure(USER_TAG, "Failed to save user", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> =
        updatePreferencesInternal({ _ -> preferences })

    override suspend fun updatePreferences(update: (KineticPreferences) -> KineticPreferences): AppResult<User> =
        updatePreferencesInternal(update)

    override suspend fun updatePreferencesAtGeneration(
        preferences: KineticPreferences,
        generation: Long,
    ): AppResult<User> = updatePreferencesInternal({ _ -> preferences }, generation)

    override suspend fun updatePreferencesAtGeneration(
        update: (KineticPreferences) -> KineticPreferences,
        generation: Long,
    ): AppResult<User> = updatePreferencesInternal(update, generation)

    private suspend fun updatePreferencesInternal(
        update: (KineticPreferences) -> KineticPreferences,
        generation: Long? = null,
    ): AppResult<User> =
        runCatchingCancellable {
            writeCoordinator.withWrite(token = generation ?: writeCoordinator.currentGeneration()) {
                val existing = userDao.getUser()?.toDomain() ?: defaultUser()
                val updated = existing.copy(
                    preferences = update(existing.preferences),
                    updatedAt = clockProvider.now(),
                    version = existing.version + 1,
                )
                userDao.upsertUser(updated.toEntity())
                AppResult.Success(updated)
            }
        }.getOrElse {
            logger?.repositoryFailure(USER_TAG, "Failed to update preferences", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun updateProfile(displayName: String, birthDate: LocalDate?): AppResult<User> =
        updateProfileInternal(displayName, birthDate)

    override suspend fun updateProfileAtGeneration(
        displayName: String,
        birthDate: LocalDate?,
        generation: Long,
    ): AppResult<User> = updateProfileInternal(displayName, birthDate, generation)

    override suspend fun updateProfileAtGeneration(
        displayName: String,
        birthDate: LocalDate?,
        heightCm: Double?,
        generation: Long,
    ): AppResult<User> = updateProfileInternal(displayName, birthDate, generation) { it.copy(height = heightCm) }

    private suspend fun updateProfileInternal(
        displayName: String,
        birthDate: LocalDate?,
        generation: Long? = null,
        updateOther: (User) -> User = { it },
    ): AppResult<User> {
        val normalizedName = displayName.trim()
        if (normalizedName.isBlank()) {
            return AppResult.Error(DomainError.UserError.InvalidName)
        }
        return runCatchingCancellable {
            writeCoordinator.withWrite(token = generation ?: writeCoordinator.currentGeneration()) {
                val existing = userDao.getUser()?.toDomain() ?: defaultUser()
                val updated = updateOther(existing).copy(
                    displayName = normalizedName,
                    birthDate = birthDate,
                    updatedAt = clockProvider.now(),
                    version = existing.version + 1,
                )
                userDao.upsertUser(updated.toEntity())
                AppResult.Success(updated)
            }
        }.getOrElse {
            logger?.repositoryFailure(USER_TAG, "Failed to update profile", it)
            AppResult.Error(DomainError.StorageError)
        }
    }

    private fun defaultUser(): User = createDefaultUser(clockProvider)
}

internal fun createDefaultUser(clockProvider: ClockProvider): User {
    val now = clockProvider.now()
    return User(
        id = "default-user",
        username = null,
        displayName = "Kinetic User",
        firstName = null,
        lastName = null,
        bio = null,
        profilePhotoUrl = null,
        birthDate = null,
        gender = null,
        experienceLevel = ExperienceLevel.BEGINNER,
        bodyWeight = null,
        height = null,
        preferences = KineticPreferences(),
        createdAt = now,
        updatedAt = now,
        version = 1L,
    )
}
