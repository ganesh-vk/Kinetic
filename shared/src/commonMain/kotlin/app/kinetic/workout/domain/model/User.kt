package app.kinetic.workout.domain.model

import app.kinetic.workout.domain.model.preferences.KineticPreferences
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

data class User(
    val id: String,
    val username: String?,
    val displayName: String,
    val firstName: String?,
    val lastName: String?,
    val bio: String?,
    val profilePhotoUrl: String?,
    val birthDate: LocalDate?,
    val gender: Gender?,
    val experienceLevel: ExperienceLevel,
    val bodyWeight: Double?,
    val height: Double?,
    val preferences: KineticPreferences,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
)

@Serializable
enum class Gender {
    MALE,
    FEMALE,
    PREFER_NOT_TO_SAY,
}

@Serializable
enum class ExperienceLevel {
    BEGINNER,
    INTERMEDIATE,
    ADVANCED,
    ELITE,
}
