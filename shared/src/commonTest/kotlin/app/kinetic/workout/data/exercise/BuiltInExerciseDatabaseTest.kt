package app.kinetic.workout.data.exercise

import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ForceType
import app.kinetic.workout.domain.model.MechanicsType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.load
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.data.mapper.toDomain
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BuiltInExerciseDatabaseTest {
    @Test
    fun duration_built_ins_are_the_catalogued_cardio_and_stretching_exercises() {
        val durationIds = BuiltInExerciseDatabase.exercises
            .filter { it.trackingType == ExerciseTrackingType.DURATION }
            .map { it.id }

        assertTrue(
            durationIds.toSet().containsAll(
            setOf(
                "builtin-treadmill-run",
                "builtin-stationary-bike",
                "builtin-rowing-machine",
                "builtin-jump-rope",
                "builtin-plank",
                "builtin-hamstring-stretch",
                "builtin-quad-stretch",
                "builtin-shoulder-stretch",
                "builtin-hip-flexor-stretch",
                "builtin-walking",
                "builtin-elliptical",
                "builtin-calf-stretch",
                "builtin-side-plank",
                "builtin-hollow-body-hold",
            ),
            ),
        )
    }

    @Test
    fun catalog_has_unique_complete_builtin_definitions() {
        val exercises = BuiltInExerciseDatabase.exercises

        assertTrue(exercises.size >= 200)
        assertEquals(exercises.size, exercises.map { it.id }.distinct().size)
        assertEquals(exercises.size, exercises.map { it.name.lowercase() }.distinct().size)
        assertTrue(exercises.all { it.id.startsWith("builtin-") })
        assertTrue(exercises.all { it.name.isNotBlank() && it.aliases.all(String::isNotBlank) })
        assertTrue(exercises.all { it.primaryMuscleGroup != null && it.equipment.isNotEmpty() })
        assertTrue(exercises.all { !it.description.isNullOrBlank() })
        assertTrue(exercises.all { it.mechanicsType != null && it.forceType != null })
        assertTrue(exercises.all { it.defaultRestSeconds >= 0 })
        assertTrue(exercises.all { it.primaryMuscleGroup !in it.secondaryMuscleGroups })
        assertEquals(BuiltInExerciseDatabase.previousExercises.map { it.id }, exercises.map { it.id })
        assertEquals(exercises, exercises.map { it.toEntity().toDomain() })
    }

    @Test
    fun pulling_movements_separate_lats_from_upper_back_and_upper_traps() {
        val catalog = BuiltInExerciseDatabase.exercises.associateBy { it.id.removePrefix("builtin-") }
        val verticalPulls = listOf(
            "chin-ups", "pull-ups", "lat-pulldown", "close-grip-lat-pulldown",
            "neutral-grip-lat-pulldown", "single-arm-lat-pulldown", "assisted-pull-up", "weighted-pull-up",
        )
        verticalPulls.forEach { id ->
            val exercise = catalog.getValue(id)
            assertEquals(MuscleGroup.LATS, exercise.primaryMuscleGroup, id)
            assertEquals(
                setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.BACK),
                exercise.secondaryMuscleGroups,
                id,
            )
            assertEquals(ForceType.PULL, exercise.forceType, id)
            assertEquals(MechanicsType.COMPOUND, exercise.mechanicsType, id)
        }
        listOf("chest-supported-dumbbell-row", "chest-supported-machine-row", "seal-row", "seated-cable-row").forEach { id ->
            assertEquals(MuscleGroup.BACK, catalog.getValue(id).primaryMuscleGroup, id)
            assertEquals(
                setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.LATS),
                catalog.getValue(id).secondaryMuscleGroups,
                id,
            )
        }
        listOf("barbell-row", "pendlay-row", "t-bar-row", "meadows-row").forEach { id ->
            assertEquals(MuscleGroup.BACK, catalog.getValue(id).primaryMuscleGroup, id)
            assertTrue(MuscleGroup.LATS in catalog.getValue(id).secondaryMuscleGroups, id)
            assertTrue(MuscleGroup.LOWER_BACK in catalog.getValue(id).secondaryMuscleGroups, id)
        }
        assertEquals(MuscleGroup.LATS, catalog.getValue("straight-arm-pulldown").primaryMuscleGroup)
        assertEquals(MuscleGroup.TRAPS, catalog.getValue("shrugs").primaryMuscleGroup)
        val rowsAndPulldowns = catalog.filterKeys { id ->
            id != "upright-row" && listOf("-row", "pulldown", "pull-up", "chin-up").any { it in id }
        }
        assertTrue(rowsAndPulldowns.size >= 20)
        rowsAndPulldowns.forEach { (id, exercise) ->
            assertTrue(MuscleGroup.TRAPS != exercise.primaryMuscleGroup && MuscleGroup.TRAPS !in exercise.secondaryMuscleGroups, id)
        }
    }

    @Test
    fun every_built_in_has_complete_key_metadata() {
        val exercises = BuiltInExerciseDatabase.exercises.associateBy { it.id.removePrefix("builtin-") }
        // Single-joint movements and stretches without a meaningful assisting muscle group.
        val noSecondaryTargets = setOf(
            "triceps-pushdown", "overhead-triceps-extension", "skull-crushers", "kickback", "cable-overhead-extension",
            "tate-press", "single-arm-triceps-pushdown", "reverse-grip-pushdown", "cross-body-cable-extension",
            "machine-triceps-extension", "barbell-wrist-curl", "reverse-wrist-curl", "leg-extension", "sissy-squat",
            "frog-pump", "donkey-kick", "machine-hip-abduction", "machine-hip-adduction", "cable-hip-abduction",
            "clamshell", "fire-hydrant", "standing-calf-raise", "seated-calf-raise", "donkey-calf-raise",
            "single-leg-calf-raise", "calf-press-leg-press", "tibialis-raise",
            "hamstring-stretch", "quad-stretch", "shoulder-stretch", "hip-flexor-stretch", "calf-stretch",
            "chest-stretch", "lat-stretch", "triceps-stretch", "pigeon-stretch", "butterfly-stretch", "thoracic-rotation",
        )
        assertTrue(exercises.keys.containsAll(noSecondaryTargets))
        exercises.forEach { (id, exercise) ->
            assertTrue(exercise.name.isNotBlank(), id)
            assertTrue(!exercise.description.isNullOrBlank(), id)
            assertTrue(exercise.primaryMuscleGroup != null, id)
            assertTrue(exercise.equipment.isNotEmpty(), id)
            assertTrue(exercise.mechanicsType != null && exercise.forceType != null, id)
            assertTrue(exercise.defaultRestSeconds > 0, id)
            assertEquals(id in noSecondaryTargets, exercise.secondaryMuscleGroups.isEmpty(), id)
            if (exercise.category == ExerciseCategory.CARDIO || exercise.category == ExerciseCategory.STRETCHING) {
                assertEquals(ExerciseTrackingType.DURATION, exercise.trackingType, id)
            }
        }
    }

    @Test
    fun isolation_metadata_does_not_fabricate_secondary_targets() {
        val catalog = BuiltInExerciseDatabase.exercises.associateBy { it.id.removePrefix("builtin-") }
        listOf(
            "triceps-pushdown", "overhead-triceps-extension", "skull-crushers", "kickback",
            "cable-overhead-extension", "tate-press", "single-arm-triceps-pushdown", "reverse-grip-pushdown",
            "cross-body-cable-extension", "machine-triceps-extension", "leg-extension", "sissy-squat",
            "standing-calf-raise", "seated-calf-raise", "calf-press-leg-press", "machine-hip-abduction",
        ).forEach { id ->
            assertEquals(emptySet(), catalog.getValue(id).secondaryMuscleGroups, id)
            assertEquals(MechanicsType.ISOLATION, catalog.getValue(id).mechanicsType, id)
        }
        listOf("reverse-fly", "reverse-pec-deck", "reverse-cable-fly").forEach { id ->
            assertEquals(setOf(MuscleGroup.BACK), catalog.getValue(id).secondaryMuscleGroups, id)
            assertEquals(ForceType.PULL, catalog.getValue(id).forceType, id)
        }
        assertEquals(setOf(MuscleGroup.SHOULDERS), catalog.getValue("pec-deck-machine").secondaryMuscleGroups)
        assertEquals(setOf(MuscleGroup.FOREARMS), catalog.getValue("shrugs").secondaryMuscleGroups)
    }

    @Test
    fun audit_corrects_movement_specific_fields_not_only_missing_values() {
        val catalog = BuiltInExerciseDatabase.exercises.associateBy { it.id.removePrefix("builtin-") }
        assertEquals(MuscleGroup.GLUTES, catalog.getValue("barbell-deadlift").primaryMuscleGroup)
        assertEquals(MuscleGroup.LOWER_BACK, catalog.getValue("rack-pull").primaryMuscleGroup)
        assertEquals(MechanicsType.ISOLATION, catalog.getValue("hip-thrust").mechanicsType)
        assertEquals(MechanicsType.COMPOUND, catalog.getValue("face-pull").mechanicsType)
        assertEquals(ForceType.PULL, catalog.getValue("crunch").forceType)
        assertEquals(ForceType.PULL, catalog.getValue("dumbbell-pullover").forceType)
        assertEquals(ForceType.PULL, catalog.getValue("ski-erg").forceType)
        assertEquals(ExerciseCategory.STRENGTH, catalog.getValue("thruster").category)
        assertEquals(ExerciseCategory.STRONGMAN, catalog.getValue("farmers-carry").category)
        assertEquals(setOf(Equipment.BICYCLE), catalog.getValue("outdoor-cycling").equipment)
        assertTrue("Knee flexion" in catalog.getValue("glute-ham-raise").description.orEmpty())
        listOf("walking", "elliptical", "stair-climber", "assault-bike", "ski-erg", "swimming", "outdoor-cycling", "battle-ropes", "sled-push").forEach { id ->
            assertEquals(MechanicsType.COMPOUND, catalog.getValue(id).mechanicsType, id)
            assertEquals(ExerciseTrackingType.DURATION, catalog.getValue(id).trackingType, id)
        }
    }

    @Test
    fun every_unchanged_shipped_definition_refreshes_to_the_audited_metadata_idempotently() {
        val catalog = BuiltInExerciseDatabase.exercises.associateBy { it.id }
        BuiltInExerciseDatabase.previousExercises.forEach { previous ->
            val before = previous.toEntity()
            val after = BuiltInExerciseDatabase.refresh(before)
            assertEquals(catalog.getValue(previous.id).toEntity(), after, previous.id)
            assertEquals(after, BuiltInExerciseDatabase.refresh(after), previous.id)
        }
    }

    @Test
    fun rows_seeded_with_the_completed_c914afd_catalog_refresh_to_current_metadata() {
        val catalog = BuiltInExerciseDatabase.exercises.associateBy { it.id }
        BuiltInExerciseDatabase.previousExercises.forEach { raw ->
            val after = BuiltInExerciseDatabase.refresh(BuiltInExerciseMetadata.complete(raw).toEntity())
            assertEquals(catalog.getValue(raw.id).toEntity(), after, raw.id)
            assertEquals(after, BuiltInExerciseDatabase.refresh(after), raw.id)
        }
    }

    @Test
    fun lats_taxonomy_reaches_raw_and_c914afd_rows_but_not_user_edited_fields() {
        val raw = BuiltInExerciseDatabase.previousExercises.first { it.id == "builtin-pull-ups" }
        val expected = setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.BACK)
        listOf(raw, BuiltInExerciseMetadata.complete(raw)).forEach { stored ->
            val refreshed = BuiltInExerciseDatabase.refresh(stored.toEntity()).toDomain()
            assertEquals(MuscleGroup.LATS, refreshed.primaryMuscleGroup)
            assertEquals(expected, refreshed.secondaryMuscleGroups)
        }
        val edited = BuiltInExerciseMetadata.complete(raw).copy(
            secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.TRAPS),
            description = "My cues",
        ).toEntity()
        val refreshed = BuiltInExerciseDatabase.refresh(edited)
        assertEquals(edited.secondaryMuscleGroupsJson, refreshed.secondaryMuscleGroupsJson)
        assertEquals("My cues", refreshed.description)
        assertEquals(MuscleGroup.LATS.name, refreshed.primaryMuscleGroup)
    }

    @Test
    fun metadata_refresh_preserves_user_fields_timestamps_and_unrecognized_serialized_values() {
        val previous = BuiltInExerciseDatabase.previousExercises.first { it.id == "builtin-chin-ups" }.toEntity()
        val customized = previous.copy(
            description = "My technique notes",
            primaryMuscleGroup = "BICEPS",
            secondaryMuscleGroupsJson = "[\"BACK\",\"FUTURE_MUSCLE\"]",
            equipmentJson = "[\"TRX\",\"FUTURE_EQUIPMENT\"]",
            mechanicsType = "ISOLATION",
            forceType = "STATIC",
            category = "CUSTOM_CATEGORY",
            defaultRestSeconds = 17,
            weightUnitOverride = WeightUnit.LBS.name,
            trackingType = ExerciseTrackingType.DURATION.name,
            createdAt = Instant.fromEpochSeconds(1),
            updatedAt = Instant.fromEpochSeconds(2),
        )
        assertEquals(customized, BuiltInExerciseDatabase.refresh(customized))
        assertEquals(previous.copy(name = "My chin-up"), BuiltInExerciseDatabase.refresh(previous.copy(name = "My chin-up")))
        assertEquals(previous.copy(aliasesJson = "[]"), BuiltInExerciseDatabase.refresh(previous.copy(aliasesJson = "[]")))
        assertEquals(previous.copy(id = "custom"), BuiltInExerciseDatabase.refresh(previous.copy(id = "custom")))
    }

    @Test
    fun refresh_can_correct_untouched_fields_without_overwriting_other_user_edits() {
        val previous = BuiltInExerciseDatabase.previousExercises.first { it.id == "builtin-chin-ups" }.toEntity()
        val existing = previous.copy(description = "My notes", defaultRestSeconds = 0, weightUnitOverride = "LBS")
        val expected = BuiltInExerciseDatabase.exercises.first { it.id == existing.id }.toEntity()
            .copy(description = "My notes", defaultRestSeconds = 0, weightUnitOverride = "LBS")
        assertEquals(expected, BuiltInExerciseDatabase.refresh(existing))
    }

    @Test
    fun expanded_taxonomy_uses_true_targets_without_neighboring_muscle_fallbacks() {
        val catalog = BuiltInExerciseDatabase.exercises.associateBy { it.id.removePrefix("builtin-") }
        listOf("machine-hip-adduction", "butterfly-stretch").forEach { id ->
            assertEquals(MuscleGroup.ADDUCTORS, catalog.getValue(id).primaryMuscleGroup, id)
            assertEquals(emptySet(), catalog.getValue(id).secondaryMuscleGroups, id)
        }
        assertEquals(MuscleGroup.TIBIALIS_ANTERIOR, catalog.getValue("tibialis-raise").primaryMuscleGroup)
        assertEquals(emptySet(), catalog.getValue("tibialis-raise").secondaryMuscleGroups)
        assertEquals(MuscleGroup.HIP_FLEXORS, catalog.getValue("hip-flexor-stretch").primaryMuscleGroup)
        assertEquals(emptySet(), catalog.getValue("hip-flexor-stretch").secondaryMuscleGroups)
        listOf("sit-up", "decline-sit-up", "hanging-leg-raise", "captains-chair-knee-raise", "bicycle-crunch", "mountain-climber", "dead-bug", "hollow-body-hold").forEach { id ->
            assertTrue(MuscleGroup.HIP_FLEXORS in catalog.getValue(id).secondaryMuscleGroups, id)
        }
        listOf("sumo-deadlift", "sumo-squat", "barbell-back-squat", "front-squat", "romanian-deadlift", "lunges", "lateral-lunge").forEach { id ->
            assertTrue(MuscleGroup.ADDUCTORS in catalog.getValue(id).secondaryMuscleGroups, id)
        }
        listOf("machine-hip-abduction", "cable-hip-abduction", "clamshell", "fire-hydrant", "leg-extension", "leg-curl-seated", "plank", "crunch").forEach { id ->
            assertTrue(MuscleGroup.ADDUCTORS !in catalog.getValue(id).secondaryMuscleGroups, id)
        }
        assertTrue(MuscleGroup.HIP_FLEXORS !in catalog.getValue("plank").secondaryMuscleGroups)
    }

    @Test
    fun dedicated_equipment_preserves_every_existing_load_policy_and_bodyweight_support_identity() {
        val catalog = BuiltInExerciseDatabase.exercises.associateBy { it.id.removePrefix("builtin-") }
        val dedicatedEquipment = mapOf(
            "wrist-roller" to Equipment.WRIST_ROLLER,
            "battle-ropes" to Equipment.BATTLE_ROPES,
            "outdoor-cycling" to Equipment.BICYCLE,
            "jump-rope" to Equipment.JUMP_ROPE,
            "sled-push" to Equipment.SLED,
        )
        dedicatedEquipment.forEach { (id, equipment) ->
            assertEquals(setOf(equipment), catalog.getValue(id).equipment, id)
        }
        listOf("chin-ups", "pull-ups", "weighted-pull-up", "push-ups", "weighted-push-up", "hanging-leg-raise", "ab-rollout", "nordic-curl").forEach { id ->
            val previous = BuiltInExerciseDatabase.previousExercises.first { it.id == "builtin-$id" }
            assertEquals(previous.equipment, catalog.getValue(id).equipment, id)
            assertTrue(Equipment.BODYWEIGHT in catalog.getValue(id).equipment, id)
        }
        BuiltInExerciseDatabase.previousExercises.forEach { previous ->
            assertEquals(previous.load, catalog.getValue(previous.id.removePrefix("builtin-")).load, previous.id)
        }
    }

    @Test
    fun persisted_enum_names_and_order_are_unchanged_with_only_approved_values_appended() {
        assertEquals(
            listOf(
                "CHEST", "BACK", "SHOULDERS", "BICEPS", "TRICEPS", "FOREARMS", "ABS", "OBLIQUES", "LOWER_BACK",
                "GLUTES", "QUADS", "HAMSTRINGS", "CALVES", "TRAPS", "FULL_BODY", "ADDUCTORS", "HIP_FLEXORS", "TIBIALIS_ANTERIOR", "LATS",
            ),
            MuscleGroup.entries.map { it.name },
        )
        assertEquals(
            listOf(
                "BARBELL", "DUMBBELL", "CABLE", "MACHINE", "KETTLEBELL", "BODYWEIGHT", "BANDS", "MEDICINE_BALL",
                "SMITH_MACHINE", "EZ_BAR", "TRX", "NONE", "WRIST_ROLLER", "BATTLE_ROPES", "BICYCLE", "JUMP_ROPE", "SLED",
            ),
            Equipment.entries.map { it.name },
        )
    }
}
