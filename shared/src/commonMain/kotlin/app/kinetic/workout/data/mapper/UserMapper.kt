package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.entity.UserEntity
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.Gender
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.sanitizedPlanAdherenceEvents
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val userJson = Json { ignoreUnknownKeys = true }

fun UserEntity.toDomain(): User =
    User(
        id = id,
        username = username,
        displayName = displayName,
        firstName = firstName,
        lastName = lastName,
        bio = bio,
        profilePhotoUrl = profilePhotoUrl,
        birthDate = birthDate,
        gender = gender?.let { Gender.valueOf(it) },
        experienceLevel = ExperienceLevel.valueOf(experienceLevel),
        bodyWeight = bodyWeightKg,
        height = heightCm,
        preferences = userJson.decodeFromString<KineticPreferences>(preferencesJson).let { preferences ->
            preferences.copy(
                workout = preferences.workout.copy(
                    planAdherenceEvents = preferences.workout.planAdherenceEvents.sanitizedPlanAdherenceEvents(),
                ),
            )
        },
        createdAt = createdAt,
        updatedAt = updatedAt,
        version = version,
    )

fun User.toEntity(): UserEntity =
    UserEntity(
        id = id,
        username = username,
        displayName = displayName,
        firstName = firstName,
        lastName = lastName,
        bio = bio,
        profilePhotoUrl = profilePhotoUrl,
        birthDate = birthDate,
        gender = gender?.name,
        experienceLevel = experienceLevel.name,
        bodyWeightKg = bodyWeight,
        heightCm = height,
        preferencesJson = userJson.encodeToString(
            preferences.copy(
                workout = preferences.workout.copy(
                    planAdherenceEvents = preferences.workout.planAdherenceEvents.sanitizedPlanAdherenceEvents(),
                ),
            ),
        ),
        createdAt = createdAt,
        updatedAt = updatedAt,
        version = version,
    )
