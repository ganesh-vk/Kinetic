package app.kinetic.workout.presentation

import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import kotlinx.datetime.Instant

data class PersonalRecord(
    val exerciseId: String,
    val exerciseName: String,
    val weightKg: Double,
    val reps: Int,
    val date: Instant,
    val dimensions: Set<PersonalRecordDimension> = setOf(PersonalRecordDimension.WEIGHT),
    val estimatedOneRepMaxKg: Double? = null,
    val setVolumeKg: Double? = null,
    val weightUnit: WeightUnit? = null,
)
