package app.kinetic.workout.domain.model

import kotlinx.datetime.Instant

data class MeasurementDefinition(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val isArchived: Boolean,
    val displayOrder: Int,
)

data class BodyMeasurementValue(
    val definitionId: String,
    val valueCm: Double,
)

data class MeasurementCheckIn(
    val id: String,
    val recordedAt: Instant,
    val notes: String? = null,
    val values: List<BodyMeasurementValue> = emptyList(),
    val weightKg: Double? = null,
    val isEmptyStomach: Boolean? = null,
    val photoUris: List<String> = emptyList(),
)

typealias BodyCheckIn = MeasurementCheckIn

data class MeasurementTrackingData(
    val definitions: List<MeasurementDefinition>,
    val checkIns: List<MeasurementCheckIn>,
)
