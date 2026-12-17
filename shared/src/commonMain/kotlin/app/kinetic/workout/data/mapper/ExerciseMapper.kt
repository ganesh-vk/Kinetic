package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ForceType
import app.kinetic.workout.domain.model.MechanicsType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlinx.datetime.Instant
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val exerciseJson = Json { ignoreUnknownKeys = true }
private val CAMEL_CASE_REGEX = Regex("([a-z])([A-Z])")

private fun normalizeEnum(value: String): String {
    for (index in value.indices) {
        if (value[index] in 'a'..'z') {
            return value.replace(CAMEL_CASE_REGEX, "$1_$2").uppercase()
        }
    }
    return value
}

fun ExerciseEntity.toDomain(): Exercise =
    Exercise(
        id = id,
        name = name,
        aliases = exerciseJson.decodeFromString<List<String>>(aliasesJson),
        description = description,
        primaryMuscleGroup = primaryMuscleGroup?.let { runCatching { enumValueOf<MuscleGroup>(normalizeEnum(it)) }.getOrNull() },
        secondaryMuscleGroups = decodeEnums<MuscleGroup>(secondaryMuscleGroupsJson),
        equipment = decodeEnums<Equipment>(equipmentJson),
        mechanicsType = mechanicsType?.let { runCatching { MechanicsType.valueOf(normalizeEnum(it)) }.getOrNull() },
        forceType = forceType?.let { runCatching { ForceType.valueOf(normalizeEnum(it)) }.getOrNull() },
        category = runCatching { ExerciseCategory.valueOf(normalizeEnum(category)) }.getOrNull() ?: ExerciseCategory.STRENGTH,
        defaultRestSeconds = defaultRestSeconds,
        weightUnitOverride = weightUnitOverride?.let {
            runCatching { WeightUnit.valueOf(normalizeEnum(it)) }.getOrNull()
        },
        createdAt = createdAt,
        updatedAt = updatedAt,
        trackingType = runCatching { ExerciseTrackingType.valueOf(normalizeEnum(trackingType)) }
            .getOrDefault(ExerciseTrackingType.WEIGHT_REPS),
    )

private inline fun <reified T : Enum<T>> decodeEnums(rawJson: String): Set<T> =
    exerciseJson
        .decodeFromString<List<String>>(rawJson)
        .mapNotNull { value ->
            runCatching { enumValueOf<T>(normalizeEnum(value)) }.getOrNull()
        }
        .toSet()

fun Exercise.toEntity(): ExerciseEntity =
    ExerciseEntity(
        id = id,
        name = name,
        aliasesJson = exerciseJson.encodeToString(aliases),
        description = description,
        primaryMuscleGroup = primaryMuscleGroup?.name,
        secondaryMuscleGroupsJson = exerciseJson.encodeToString(secondaryMuscleGroups.map { it.name }),
        equipmentJson = exerciseJson.encodeToString(equipment.map { it.name }),
        mechanicsType = mechanicsType?.name,
        forceType = forceType?.name,
        category = category.name,
        defaultRestSeconds = defaultRestSeconds,
        weightUnitOverride = weightUnitOverride?.name,
        createdAt = createdAt,
        updatedAt = updatedAt,
        trackingType = trackingType.name,
    )

/**
 * Room stores catalog timestamps as epoch milliseconds, so an in-memory definition with a
 * finer clock reading must be truncated before it is compared with a stored row.
 */
fun ExerciseEntity.atStoredPrecision(): ExerciseEntity = copy(
    createdAt = Instant.fromEpochMilliseconds(createdAt.toEpochMilliseconds()),
    updatedAt = Instant.fromEpochMilliseconds(updatedAt.toEpochMilliseconds()),
)
