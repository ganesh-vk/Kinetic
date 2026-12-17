package app.kinetic.workout.domain.model.preferences

import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.Gender
import kotlinx.serialization.Serializable

@Serializable
data class UserPreferences(
    val experienceLevel: ExperienceLevel = ExperienceLevel.BEGINNER,
    val gender: Gender? = null,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val heightUnit: HeightUnit = HeightUnit.CM,
    val dateFormat: DateFormat = DateFormat.DMY,
    val firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
    val bodyweightStatistic: BodyweightStatistic = BodyweightStatistic.MEAN,
    val languageCode: String = "en",
)

@Serializable
enum class WeightUnit {
    KG,
    LBS,
}

@Serializable
enum class HeightUnit {
    CM,
    IN,
}

@Serializable
enum class DateFormat {
    DMY,
    MDY,
    YMD,
}

@Serializable
enum class FirstDayOfWeek {
    MONDAY,
    TUESDAY,
    WEDNESDAY,
    THURSDAY,
    FRIDAY,
    SATURDAY,
    SUNDAY,
}

@Serializable
enum class BodyweightStatistic {
    MEAN,
    MEDIAN,
}
