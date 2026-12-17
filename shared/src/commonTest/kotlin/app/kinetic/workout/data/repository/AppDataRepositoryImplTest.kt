package app.kinetic.workout.data.repository

import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.UserDao
import app.kinetic.workout.data.local.entity.UserEntity
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.Instant

class AppDataRepositoryImplTest {
    @Test
    fun `default user restoration does not reacquire clear mutex`() = runTest {
        val userDao = AppDataFakeUserDao()
        val coordinator = UserDataWriteCoordinator()

        withTimeout(1_000) {
            coordinator.withClear {
                restoreDefaultUser(userDao, AppDataFixedClock)
            }
        }

        val user = assertNotNull(userDao.user).toDomain()
        assertEquals("default-user", user.id)
        assertEquals("Kinetic User", user.displayName)
        assertEquals(KineticPreferences(), user.preferences)
        coordinator.withWrite { }
    }
}

private object AppDataFixedClock : ClockProvider {
    override fun now(): Instant = Instant.fromEpochMilliseconds(3_000)
}

private class AppDataFakeUserDao : UserDao {
    private val userFlow = MutableStateFlow<UserEntity?>(null)
    var user: UserEntity? = null
        private set

    override suspend fun getUser(): UserEntity? = user

    override fun observeUser(): Flow<UserEntity?> = userFlow

    override suspend fun upsertUser(user: UserEntity) {
        this.user = user
        userFlow.value = user
    }

    override suspend fun deleteUser(id: String) {
        if (user?.id == id) {
            user = null
            userFlow.value = null
        }
    }
}
