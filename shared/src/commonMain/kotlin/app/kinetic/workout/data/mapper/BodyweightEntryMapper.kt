package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.entity.BodyweightEntryEntity
import app.kinetic.workout.domain.model.BodyweightEntry

fun BodyweightEntryEntity.toDomain(): BodyweightEntry =
    BodyweightEntry(
        id = id,
        recordedAt = recordedAt,
        weightKg = weightKg,
        notes = notes,
        isEmptyStomach = isEmptyStomach,
    )

fun BodyweightEntry.toEntity(): BodyweightEntryEntity =
    BodyweightEntryEntity(
        id = id,
        recordedAt = recordedAt,
        weightKg = weightKg,
        notes = notes,
        isEmptyStomach = isEmptyStomach,
    )
