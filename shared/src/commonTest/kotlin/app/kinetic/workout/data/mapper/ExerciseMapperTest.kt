package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.database.DatabaseConverters
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ForceType
import app.kinetic.workout.domain.model.MechanicsType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.Instant

class ExerciseMapperTest {
    @Test
    fun omitted_optional_details_are_persisted_as_absent() {
        val exercise = Exercise(
            id = "exercise-omitted",
            name = "Bodyweight Squat",
        )

        val entity = exercise.toEntity()

        assertNull(entity.primaryMuscleGroup)
        assertEquals("[]", entity.secondaryMuscleGroupsJson)
        assertEquals("[]", entity.equipmentJson)
        assertNull(entity.mechanicsType)
        assertNull(entity.forceType)
        assertNull(entity.weightUnitOverride)
        assertEquals("WEIGHT_REPS", entity.trackingType)
        assertEquals(exercise, entity.toDomain())
    }

    @Test
    fun retained_optional_details_round_trip_through_entity() {
        val exercise = Exercise(
            id = "exercise-1",
            name = "Bench Press",
            aliases = listOf("Barbell Bench Press"),
            description = "Press a barbell from the chest.",
            primaryMuscleGroup = MuscleGroup.CHEST,
            secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS),
            equipment = setOf(Equipment.BARBELL),
            mechanicsType = MechanicsType.COMPOUND,
            forceType = ForceType.PUSH,
            category = ExerciseCategory.STRENGTH,
            weightUnitOverride = WeightUnit.LBS,
            createdAt = Instant.fromEpochMilliseconds(1_000),
            updatedAt = Instant.fromEpochMilliseconds(2_000),
        )

        val result = exercise.toEntity().toDomain()

        assertEquals(exercise, result)
        assertEquals("LBS", exercise.toEntity().weightUnitOverride)
    }

    @Test
    fun tracking_type_round_trips_and_legacy_entity_defaults_to_weighted() {
        val durationExercise = Exercise(
            id = "duration-exercise",
            name = "Plank",
            trackingType = ExerciseTrackingType.DURATION,
        )

        val entity = durationExercise.toEntity()

        assertEquals("DURATION", entity.trackingType)
        assertEquals(durationExercise, entity.toDomain())
        assertEquals(
            ExerciseTrackingType.WEIGHT_REPS,
            durationExercise.toEntity().copy(trackingType = "").toDomain().trackingType,
        )
    }

    @Test
    fun stored_precision_matches_the_millisecond_room_converter() {
        val fine = Instant.parse("2026-10-11T22:37:15.245877Z")
        val entity = Exercise("bench", "Bench", createdAt = fine, updatedAt = fine).toEntity()
        val stored = DatabaseConverters().let { it.toInstant(it.fromInstant(fine)) }!!

        assertEquals(entity.copy(createdAt = stored, updatedAt = stored), entity.atStoredPrecision())
        assertEquals(Instant.parse("2026-10-11T22:37:15.245Z"), stored)
    }
}
