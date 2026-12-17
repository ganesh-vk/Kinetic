package app.kinetic.workout.ui.components

import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull
import kotlinx.datetime.Instant

class CreateExerciseSheetTest {
    private val updatedAt = Instant.fromEpochMilliseconds(1_000)

    @Test
    fun expanded_catalog_categories_are_retained_when_editing_and_reopening() {
        val equipment = setOf(Equipment.WRIST_ROLLER, Equipment.BATTLE_ROPES, Equipment.BICYCLE, Equipment.JUMP_ROPE, Equipment.SLED)
        val secondary = setOf(MuscleGroup.HIP_FLEXORS, MuscleGroup.TIBIALIS_ANTERIOR)
        val existing = Exercise("custom", "Custom movement", primaryMuscleGroup = MuscleGroup.ADDUCTORS,
            secondaryMuscleGroups = secondary, equipment = equipment)
        val defaults = exerciseFormDefaults(existing)
        val result = exerciseFromForm(base = existing, name = existing.name, description = "", defaultRestSeconds = 90,
            category = ExerciseCategory.STRENGTH, selectedEquipment = defaults.selectedEquipment,
            primaryMuscleGroup = defaults.primaryMuscleGroup, secondaryMuscleGroups = defaults.secondaryMuscleGroups,
            mechanicsType = defaults.mechanicsType, forceType = defaults.forceType, updatedAt = updatedAt)
        assertEquals(equipment, result.equipment)
        assertEquals(MuscleGroup.ADDUCTORS, result.primaryMuscleGroup)
        assertEquals(secondary, result.secondaryMuscleGroups)
        assertEquals(result, result.toEntity().toDomain())
    }

    @Test
    fun omitted_optional_details_remain_absent_after_persistence() {
        val defaults = exerciseFormDefaults(null)

        assertEquals(emptySet(), defaults.selectedEquipment)
        assertNull(defaults.primaryMuscleGroup)
        assertEquals(emptySet(), defaults.secondaryMuscleGroups)
        assertNull(defaults.mechanicsType)
        assertNull(defaults.forceType)
        assertNull(defaults.weightUnitOverride)

        val result = exerciseFromForm(
            base = Exercise(id = "exercise-omitted", name = ""),
            name = "Bodyweight Squat",
            description = "",
            defaultRestSeconds = 90,
            category = ExerciseCategory.STRENGTH,
            selectedEquipment = defaults.selectedEquipment,
            primaryMuscleGroup = defaults.primaryMuscleGroup,
            secondaryMuscleGroups = defaults.secondaryMuscleGroups,
            mechanicsType = defaults.mechanicsType,
            forceType = defaults.forceType,
            updatedAt = updatedAt,
        )

        assertNull(result.primaryMuscleGroup)
        assertNull(result.mechanicsType)
        assertNull(result.forceType)
        assertEquals(emptySet(), result.secondaryMuscleGroups)
        assertEquals(emptySet(), result.equipment)
        assertEquals(result, result.toEntity().toDomain())
    }

    @Test
    fun cleared_optional_details_remain_cleared_after_persistence() {
        val result = exerciseFromForm(
            base = Exercise(
                id = "exercise-cleared",
                name = "Bench Press",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
            ),
            name = "Bench Press",
            description = "",
            defaultRestSeconds = 90,
            category = ExerciseCategory.STRENGTH,
            selectedEquipment = emptySet(),
            primaryMuscleGroup = null,
            secondaryMuscleGroups = emptySet(),
            mechanicsType = null,
            forceType = null,
            updatedAt = updatedAt,
        )

        assertNull(result.primaryMuscleGroup)
        assertNull(result.mechanicsType)
        assertNull(result.forceType)
        assertEquals(emptySet(), result.secondaryMuscleGroups)
        assertEquals(emptySet(), result.equipment)
        assertEquals(result, result.toEntity().toDomain())
    }

    @Test
    fun retained_optional_details_round_trip_after_persistence() {
        val result = exerciseFromForm(
            base = Exercise(id = "exercise-retained", name = ""),
            name = "Bench Press",
            description = "Press from the chest",
            defaultRestSeconds = 120,
            category = ExerciseCategory.STRENGTH,
            selectedEquipment = setOf(Equipment.BARBELL),
            primaryMuscleGroup = MuscleGroup.CHEST,
            secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS),
            mechanicsType = MechanicsType.COMPOUND,
            forceType = ForceType.PUSH,
            weightUnitOverride = WeightUnit.LBS,
            updatedAt = updatedAt,
        )

        assertEquals(MuscleGroup.CHEST, result.primaryMuscleGroup)
        assertEquals(setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS), result.secondaryMuscleGroups)
        assertEquals(setOf(Equipment.BARBELL), result.equipment)
        assertEquals(MechanicsType.COMPOUND, result.mechanicsType)
        assertEquals(ForceType.PUSH, result.forceType)
        assertEquals(WeightUnit.LBS, result.weightUnitOverride)
        assertEquals(result, result.toEntity().toDomain())
    }

    @Test
    fun duration_tracking_clears_per_exercise_weight_unit() {
        val existing = Exercise(
            id = "duration-exercise",
            name = "Treadmill Walk",
            weightUnitOverride = WeightUnit.LBS,
        )

        val result = exerciseFromForm(
            base = existing,
            name = existing.name,
            description = "",
            defaultRestSeconds = 90,
            category = ExerciseCategory.CARDIO,
            selectedEquipment = emptySet(),
            primaryMuscleGroup = null,
            secondaryMuscleGroups = emptySet(),
            mechanicsType = null,
            forceType = null,
            updatedAt = updatedAt,
            weightUnitOverride = WeightUnit.LBS,
            trackingType = ExerciseTrackingType.DURATION,
        )

        assertEquals(ExerciseTrackingType.DURATION, result.trackingType)
        assertNull(result.weightUnitOverride)
        assertEquals(result, result.toEntity().toDomain())
    }

    @Test
    fun unchanged_form_is_clean_and_any_edited_field_is_dirty() {
        val existing = Exercise("edit", "Row", description = "  Pull  ", primaryMuscleGroup = MuscleGroup.LATS,
            secondaryMuscleGroups = setOf(MuscleGroup.BICEPS), equipment = setOf(Equipment.CABLE),
            createdAt = updatedAt, updatedAt = updatedAt)
        val later = Instant.fromEpochMilliseconds(2_000)
        fun edit(
            name: String = existing.name,
            description: String = existing.description.orEmpty(),
            secondary: Set<MuscleGroup> = existing.secondaryMuscleGroups,
            primary: MuscleGroup? = existing.primaryMuscleGroup,
            rest: Int = existing.defaultRestSeconds,
            tracking: ExerciseTrackingType = existing.trackingType,
        ) = exerciseFromForm(base = existing, name = name, description = description, defaultRestSeconds = rest,
            category = existing.category, selectedEquipment = existing.equipment, primaryMuscleGroup = primary,
            secondaryMuscleGroups = secondary, mechanicsType = null, forceType = null, updatedAt = later,
            trackingType = tracking)

        assertFalse(exerciseFormChanged(existing, edit()))
        assertTrue(exerciseFormChanged(existing, edit(secondary = setOf(MuscleGroup.BICEPS, MuscleGroup.TRAPS))))
        assertTrue(exerciseFormChanged(existing, edit(secondary = emptySet())))
        assertTrue(exerciseFormChanged(existing, edit(primary = MuscleGroup.BACK)))
        assertTrue(exerciseFormChanged(existing, edit(name = "Cable row")))
        assertTrue(exerciseFormChanged(existing, edit(description = "Pull low")))
        assertTrue(exerciseFormChanged(existing, edit(rest = 120)))
        assertTrue(exerciseFormChanged(existing, edit(tracking = ExerciseTrackingType.DURATION)))
    }

    @Test
    fun blank_new_exercise_form_is_clean_until_filled() {
        val blank = Exercise("new", "", createdAt = updatedAt)
        fun form(name: String, primary: MuscleGroup?) = exerciseFromForm(base = blank, name = name, description = "",
            defaultRestSeconds = 90, category = ExerciseCategory.STRENGTH, selectedEquipment = emptySet(),
            primaryMuscleGroup = primary, secondaryMuscleGroups = emptySet(), mechanicsType = null, forceType = null,
            updatedAt = updatedAt)

        assertFalse(exerciseFormChanged(null, form("", null)))
        assertTrue(exerciseFormChanged(null, form("", MuscleGroup.CHEST)))
        assertTrue(exerciseFormChanged(null, form("Fly", null)))
    }

    @Test
    fun muscle_picker_lists_every_group_once_with_back_muscles_together() {
        assertEquals(MuscleGroup.entries.toSet(), MuscleGroupPickerOrder.toSet())
        assertEquals(MuscleGroup.entries.size, MuscleGroupPickerOrder.size)
        val back = MuscleGroupPickerOrder.indexOf(MuscleGroup.BACK)
        assertEquals(MuscleGroup.LATS, MuscleGroupPickerOrder[back + 1])
    }
}
