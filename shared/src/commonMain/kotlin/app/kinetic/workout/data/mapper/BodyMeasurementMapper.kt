package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.entity.MeasurementCheckInEntity
import app.kinetic.workout.data.local.entity.MeasurementDefinitionEntity
import app.kinetic.workout.data.local.entity.MeasurementValueEntity
import app.kinetic.workout.domain.model.BodyMeasurementValue
import app.kinetic.workout.domain.model.MeasurementCheckIn
import app.kinetic.workout.domain.model.MeasurementDefinition

fun MeasurementDefinitionEntity.toDomain(): MeasurementDefinition = MeasurementDefinition(
    id = id,
    name = name,
    isBuiltIn = isBuiltIn,
    isArchived = isArchived,
    displayOrder = displayOrder,
)

fun MeasurementDefinition.toEntity(): MeasurementDefinitionEntity = MeasurementDefinitionEntity(
    id = id,
    name = name,
    isBuiltIn = isBuiltIn,
    isArchived = isArchived,
    displayOrder = displayOrder,
)

fun MeasurementCheckInEntity.toDomain(values: List<MeasurementValueEntity>): MeasurementCheckIn = MeasurementCheckIn(
    id = id,
    recordedAt = recordedAt,
    notes = notes,
    values = values.map { BodyMeasurementValue(it.definitionId, it.valueCm) },
    weightKg = weightKg,
    isEmptyStomach = isEmptyStomach,
    photoUris = photoUris.lines().map(String::trim).filter(String::isNotEmpty),
)

fun MeasurementCheckIn.toEntity(): MeasurementCheckInEntity = MeasurementCheckInEntity(
    id = id,
    recordedAt = recordedAt,
    notes = notes,
    weightKg = weightKg,
    isEmptyStomach = isEmptyStomach,
    photoUris = photoUris.filter(String::isNotBlank).joinToString("\n"),
)

fun MeasurementCheckIn.toValueEntities(): List<MeasurementValueEntity> = values.map {
    MeasurementValueEntity(checkInId = id, definitionId = it.definitionId, valueCm = it.valueCm)
}
