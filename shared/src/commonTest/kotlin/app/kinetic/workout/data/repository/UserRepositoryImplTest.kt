package app.kinetic.workout.data.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.UserDao
import app.kinetic.workout.data.local.entity.UserEntity
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.ThemeMode
import app.kinetic.workout.domain.model.preferences.UserPreferences
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

class UserRepositoryImplTest {
    @Test
    fun `save profile and preferences storage failures stay distinct from validation or conflicts`() = runTest {
        val dao = object : UserDao by UserRepositoryFakeUserDao(testUser().toEntity()) {
            override suspend fun upsertUser(user: UserEntity) { error("private data") }
        }
        val logger = app.kinetic.workout.core.logging.RecordingRepositoryLogger()
        val repository = UserRepositoryImpl(dao, UserRepositoryFixedClock, logger = logger)
        assertEquals(AppResult.Error(DomainError.StorageError), repository.saveUser(testUser()))
        assertEquals(AppResult.Error(DomainError.StorageError), repository.updateProfile("Valid", null))
        assertEquals(AppResult.Error(DomainError.StorageError), repository.updatePreferences(KineticPreferences()))
        assertEquals(AppResult.Error(DomainError.UserError.InvalidName), repository.updateProfile(" ", null))
        assertEquals(3, logger.messages.size)
        assertEquals(listOf<Throwable?>(null, null, null), logger.throwables)
    }
    @Test
    fun `profile update trims name and preserves both fields in one write`() = runTest {
        val initial = testUser()
        val dao = UserRepositoryFakeUserDao(initial.toEntity())
        val repository = UserRepositoryImpl(dao, UserRepositoryFixedClock, writeCoordinator = UserDataWriteCoordinator())

        val result = repository.updateProfile("  New Name  ", LocalDate(1992, 4, 12))

        val saved = assertIs<AppResult.Success<User>>(result).data
        assertEquals("New Name", saved.displayName)
        assertEquals(LocalDate(1992, 4, 12), saved.birthDate)
        assertEquals(initial.preferences, saved.preferences)
        assertEquals(1, dao.upsertCount)
    }

    @Test
    fun `simultaneous preference transforms retain both updates`() = runTest {
        val dao = UserRepositoryFakeUserDao(testUser().toEntity())
        val repository = UserRepositoryImpl(dao, UserRepositoryFixedClock, writeCoordinator = UserDataWriteCoordinator())

        val themeUpdate = async {
            repository.updatePreferences { preferences ->
                preferences.copy(ui = preferences.ui.copy(themeMode = ThemeMode.AMOLED))
            }
        }
        val progressionUpdate = async {
            repository.updatePreferences { preferences ->
                preferences.copy(
                    workout = preferences.workout.copy(lastCompletedPlanDayIndex = 2),
                )
            }
        }

        assertIs<AppResult.Success<User>>(themeUpdate.await())
        assertIs<AppResult.Success<User>>(progressionUpdate.await())

        val saved = dao.user.toDomain()
        assertEquals(ThemeMode.AMOLED, saved.preferences.ui.themeMode)
        assertEquals(2, saved.preferences.workout.lastCompletedPlanDayIndex)
    }

    @Test
    fun `profile update with height keeps a concurrent preference update`() = runTest {
        val delegate = UserRepositoryFakeUserDao(testUser().toEntity())
        // Yielding inside the read lets the other write run in between if the update is not atomic.
        val dao = object : UserDao by delegate {
            override suspend fun getUser(): UserEntity? = delegate.getUser().also { kotlinx.coroutines.yield() }
        }
        val repository = UserRepositoryImpl(dao, UserRepositoryFixedClock, writeCoordinator = UserDataWriteCoordinator())

        val profileUpdate = async { repository.updateProfileAtGeneration("  New Name  ", LocalDate(1992, 4, 12), 180.0, 0L) }
        val themeUpdate = async {
            repository.updatePreferences { it.copy(ui = it.ui.copy(themeMode = ThemeMode.AMOLED)) }
        }

        assertIs<AppResult.Success<User>>(profileUpdate.await())
        assertIs<AppResult.Success<User>>(themeUpdate.await())
        val saved = delegate.user.toDomain()
        assertEquals("New Name", saved.displayName)
        assertEquals(LocalDate(1992, 4, 12), saved.birthDate)
        assertEquals(180.0, saved.height)
        assertEquals(ThemeMode.AMOLED, saved.preferences.ui.themeMode)
        assertEquals(6L, saved.version)
    }
}

private fun testUser(): User = User(
    id = "user-1",
    username = "user",
    displayName = "Original Name",
    firstName = null,
    lastName = null,
    bio = null,
    profilePhotoUrl = null,
    birthDate = LocalDate(1990, 1, 1),
    gender = null,
    experienceLevel = ExperienceLevel.BEGINNER,
    bodyWeight = null,
    height = null,
    preferences = KineticPreferences(
        ui = KineticPreferences().ui.copy(themeMode = ThemeMode.DARK),
        user = UserPreferences(firstDayOfWeek = FirstDayOfWeek.MONDAY),
        workout = WorkoutPreferences(lastCompletedPlanId = "plan-1"),
    ),
    createdAt = Instant.fromEpochMilliseconds(1_000),
    updatedAt = Instant.fromEpochMilliseconds(2_000),
    version = 4L,
)

private object UserRepositoryFixedClock : ClockProvider {
    override fun now(): Instant = Instant.fromEpochMilliseconds(3_000)
}

private class UserRepositoryFakeUserDao(initialUser: UserEntity) : UserDao {
    private val userFlow = MutableStateFlow<UserEntity?>(initialUser)
    var user: UserEntity = initialUser
        private set
    var upsertCount: Int = 0
        private set

    override suspend fun getUser(): UserEntity? = user

    override fun observeUser(): Flow<UserEntity?> = userFlow

    override suspend fun upsertUser(user: UserEntity) {
        this.user = user
        upsertCount++
        userFlow.value = user
    }

    override suspend fun deleteUser(id: String) {
        if (user.id == id) userFlow.value = null
    }
}
