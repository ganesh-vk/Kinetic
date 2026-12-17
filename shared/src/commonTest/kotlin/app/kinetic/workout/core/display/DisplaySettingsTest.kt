package app.kinetic.workout.core.display

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.Gender
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.repository.UserRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock

class DisplaySettingsTest {

    private class FakeUserRepository : UserRepository {
        var user: User = User(
            id = "test-user-id",
            username = "test",
            displayName = "Test User",
            firstName = null,
            lastName = null,
            bio = null,
            profilePhotoUrl = null,
            birthDate = null,
            gender = Gender.MALE,
            experienceLevel = ExperienceLevel.BEGINNER,
            bodyWeight = 75.0,
            height = 180.0,
            preferences = KineticPreferences(),
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
            version = 1L,
        )

        override fun observeUser(): Flow<User?> = flowOf(user)

        override suspend fun getUser(): AppResult<User> = AppResult.Success(user)

        override suspend fun saveUser(user: User): AppResult<User> {
            this.user = user
            return AppResult.Success(user)
        }

        override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> {
            this.user = this.user.copy(preferences = preferences)
            return AppResult.Success(user)
        }
    }

    @Test
    fun loadFromPreferences_updates_states() = runBlocking {
        val fakeRepo = FakeUserRepository()
        val settings = DisplaySettings(fakeRepo)

        fakeRepo.updatePreferences(
            fakeRepo.user.preferences.copy(
                user = fakeRepo.user.preferences.user.copy(weightUnit = WeightUnit.LBS, languageCode = "de"),
                ui = fakeRepo.user.preferences.ui.copy(showExerciseNotes = false),
            ),
        )

        settings.loadFromPreferences()

        assertEquals(WeightUnit.LBS, settings.weightUnit.value)
        assertEquals(false, settings.showExerciseNotes.value)
        assertEquals("de", settings.languageCode.value)
    }

    @Test
    fun setWeightUnit_persists_and_updates_state() = runBlocking {
        val fakeRepo = FakeUserRepository()
        val settings = DisplaySettings(fakeRepo)

        settings.setWeightUnit(WeightUnit.LBS)

        assertEquals(WeightUnit.LBS, settings.weightUnit.value)
        assertEquals(WeightUnit.LBS, fakeRepo.user.preferences.user.weightUnit)
    }

    @Test
    fun height_display_conversion_round_trips_between_cm_and_inches() {
        val inches = 180.0.cmToDisplayHeight(HeightUnit.IN)

        assertEquals(70.8661, inches, 0.001)
        assertEquals(180.0, inches.displayHeightToCm(HeightUnit.IN), 0.001)
        assertEquals(180.0, 180.0.cmToDisplayHeight(HeightUnit.CM), 0.001)
    }

    @Test
    fun setShowExerciseNotes_persists_and_updates_state() = runBlocking {
        val fakeRepo = FakeUserRepository()
        val settings = DisplaySettings(fakeRepo)

        settings.setShowExerciseNotes(false)

        assertEquals(false, settings.showExerciseNotes.value)
        assertEquals(false, fakeRepo.user.preferences.ui.showExerciseNotes)
    }

    @Test
    fun setLanguageCode_persists_and_updates_state() = runBlocking {
        val fakeRepo = FakeUserRepository()
        val settings = DisplaySettings(fakeRepo)

        settings.setLanguageCode("fr")

        assertEquals("fr", settings.languageCode.value)
        assertEquals("fr", fakeRepo.user.preferences.user.languageCode)
    }
}
