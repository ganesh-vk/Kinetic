package app.kinetic.workout.data.mapper

import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.Gender
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.ThemeMode
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

class UserMapperTest {
    @Test
    fun user_round_trips_with_merged_preferences() {
        val user = User(
            id = "user-1",
            username = "kinetic",
            displayName = "Kinetic User",
            firstName = "Kin",
            lastName = "Etic",
            bio = "Training",
            profilePhotoUrl = null,
            birthDate = LocalDate(1990, 1, 1),
            gender = Gender.PREFER_NOT_TO_SAY,
            experienceLevel = ExperienceLevel.INTERMEDIATE,
            bodyWeight = 80.0,
            height = 180.0,
            preferences = KineticPreferences().copy(
                ui = KineticPreferences().ui.copy(themeMode = ThemeMode.AMOLED, showExerciseNotes = false),
                user = KineticPreferences().user.copy(
                    weightUnit = WeightUnit.LBS,
                    heightUnit = HeightUnit.IN,
                    firstDayOfWeek = FirstDayOfWeek.SUNDAY,
                    languageCode = "fr",
                ),
            ),
            createdAt = Instant.fromEpochMilliseconds(1_000),
            updatedAt = Instant.fromEpochMilliseconds(2_000),
            version = 3L,
        )

        val result = user.toEntity().toDomain()

        assertEquals(user, result)
    }
}
