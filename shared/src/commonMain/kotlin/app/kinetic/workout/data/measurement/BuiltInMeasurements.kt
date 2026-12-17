package app.kinetic.workout.data.measurement

import app.kinetic.workout.data.local.entity.MeasurementDefinitionEntity

object BuiltInMeasurements {
    val definitions = listOf("Waist", "Neck", "Chest", "Hips").mapIndexed { index, name ->
        MeasurementDefinitionEntity(
            id = "builtin-${name.lowercase()}",
            name = name,
            isBuiltIn = true,
            isArchived = false,
            displayOrder = index,
        )
    }
}
