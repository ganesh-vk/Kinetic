package app.kinetic.workout.data.planshare

import app.kinetic.workout.domain.model.planshare.PlanShareDay

import app.kinetic.workout.domain.model.planshare.PlanImportConflictKind

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class KineticPlanShareTest {
    @Test
    fun `expanded muscle and equipment values survive plan share validation and conversion`() {
        val share = samplePlan().toKineticPlanShare()
        for (muscle in listOf(MuscleGroup.ADDUCTORS, MuscleGroup.HIP_FLEXORS, MuscleGroup.TIBIALIS_ANTERIOR)) {
            val exercise = sampleExercise().copy(primaryMuscleGroup = muscle,
                secondaryMuscleGroups = setOf(MuscleGroup.CALVES), equipment = Equipment.entries.toSet())
            val updated = share.copy(exercises = listOf(exercise.toPlanShareExercise()))
            val decoded = assertIs<KineticPlanShareDecodeResult.Success>(KineticPlanShareCodec.decode(KineticPlanShareCodec.encode(updated)))
            val restored = decoded.share.exercises.single().toDomain(now = exercise.createdAt)
            assertEquals(muscle, restored.primaryMuscleGroup)
            assertEquals(exercise.secondaryMuscleGroups, restored.secondaryMuscleGroups)
            assertEquals(exercise.equipment, restored.equipment)
            assertIs<KineticPlanShareDecodeResult.Invalid>(KineticPlanShareCodec.decode(
                KineticPlanShareCodec.encode(updated).replace(muscle.name, "UNRECOGNIZED_MUSCLE")))
        }
    }

    @Test
    fun `plan share round trips in stable plan-only format`() {
        val share = samplePlan().toKineticPlanShare()

        val encoded = KineticPlanShareCodec.encode(share)
        val decoded = assertIs<KineticPlanShareDecodeResult.Success>(KineticPlanShareCodec.decode(encoded))

        assertEquals(share, decoded.share)
        assertEquals(encoded, KineticPlanShareCodec.encode(decoded.share))
        assertTrue(encoded.contains("\"format\":\"kinetic-plan\""))
        assertTrue(encoded.contains("\"durationWeeks\":8"))
        assertTrue(encoded.contains("\"deloadWeeks\":[4]"))
        assertFalse(encoded.contains("workoutSessions"))
    }

    @Test
    fun `periodic plan uses version two while legacy fixed share stays version one`() {
        val fixed = KineticPlanShareCodec.encode(samplePlan().toKineticPlanShare())
        assertTrue(fixed.contains("\"version\":1"))
        assertFalse(fixed.contains("periodicDeloadEveryWeeks"))
        assertIs<KineticPlanShareDecodeResult.Success>(KineticPlanShareCodec.decode(fixed))

        val periodic = samplePlan().copy(deloadWeeks = emptySet(), periodicDeloadEveryWeeks = 4)
        val encoded = KineticPlanShareCodec.encode(periodic.toKineticPlanShare())
        assertTrue(encoded.contains("\"version\":2"))
        val decoded = assertIs<KineticPlanShareDecodeResult.Success>(KineticPlanShareCodec.decode(encoded)).share
        assertEquals(4, decoded.plan.periodicDeloadEveryWeeks)
        assertEquals(4, decoded.plan.copy(days = emptyList()).toDomain(emptyMap()).periodicDeloadEveryWeeks)
        assertIs<KineticPlanShareDecodeResult.Invalid>(
            KineticPlanShareCodec.decode(encoded.replace("\"periodicDeloadEveryWeeks\":4", "\"periodicDeloadEveryWeeks\":0")),
        )
    }

    @Test
    fun `superset groups use version three and round trip into the imported template`() {
        val exercise = sampleTemplate().exercises.single()
        val grouped = sampleTemplate().copy(exercises = listOf(
            exercise.copy(supersetGroup = 5),
            exercise.copy(order = 1, supersetGroup = 5),
            exercise.copy(order = 2),
        ))
        val plan = samplePlan().copy(version = 7, days = listOf(WorkoutPlanDay(1, "Monday", grouped)))
        val encoded = KineticPlanShareCodec.encode(plan.toKineticPlanShare())
        assertTrue(encoded.contains("\"version\":3"))
        val share = assertIs<KineticPlanShareDecodeResult.Success>(KineticPlanShareCodec.decode(encoded)).share
        assertEquals(listOf(1, 1, null), share.templates.single().exercises.map { it.supersetGroup })
        val restored = share.templates.single().toDomain(mapOf(exercise.exercise.id to exercise.exercise))
        assertEquals(listOf(1, 1, null), restored.exercises.map { it.supersetGroup })
        assertIs<KineticPlanShareDecodeResult.Invalid>(KineticPlanShareCodec.decode(encoded.replace("\"version\":3", "\"version\":2")))
        assertFalse(KineticPlanShareCodec.encode(samplePlan().toKineticPlanShare()).contains("supersetGroup"))
    }

    @Test
    fun `codec rejects unsupported versions oversize and broken relationships`() {
        val encoded = KineticPlanShareCodec.encode(samplePlan().toKineticPlanShare())
        assertIs<KineticPlanShareDecodeResult.UnsupportedVersion>(
            KineticPlanShareCodec.decode(encoded.replace("\"version\":1", "\"version\":99")),
        )
        assertEquals(
            KineticPlanShareDecodeResult.TooLarge,
            KineticPlanShareCodec.decode("x".repeat(MAX_PLAN_SHARE_BYTES + 1)),
        )

        val invalid = samplePlan().toKineticPlanShare().copy(
            plan = samplePlan().toKineticPlanShare().plan.copy(
                days = listOf(PlanShareDay(dayNumber = 2, templateId = "template")),
            ),
        )
        assertFalse(KineticPlanShareValidator.isValid(invalid))
        assertIs<KineticPlanShareDecodeResult.Invalid>(
            KineticPlanShareCodec.decode(
                Json { encodeDefaults = true }.encodeToString(invalid),
            ),
        )

        val oversizedText = samplePlan().toKineticPlanShare().copy(
            plan = samplePlan().toKineticPlanShare().plan.copy(
                description = "x".repeat(4_001),
                days = listOf(PlanShareDay(1, "x".repeat(4_001), "template")),
            ),
        )
        assertFalse(KineticPlanShareValidator.isValid(oversizedText))
    }

    @Test
    fun `exercise tracking type survives plan sharing and legacy payloads default to weighted`() {
        val durationExercise = sampleExercise().copy(trackingType = ExerciseTrackingType.DURATION)
        val durationDto = durationExercise.toPlanShareExercise()

        assertEquals("DURATION", durationDto.trackingType)
        assertEquals(
            ExerciseTrackingType.DURATION,
            durationDto.toDomain(now = Instant.parse("2026-08-03T00:00:00Z")).trackingType,
        )

        val legacy = KineticPlanShareCodec.encode(samplePlan().toKineticPlanShare())
            .replace(",\"trackingType\":\"WEIGHT_REPS\"", "")
        val decoded = assertIs<KineticPlanShareDecodeResult.Success>(KineticPlanShareCodec.decode(legacy))

        assertEquals("WEIGHT_REPS", decoded.share.exercises.single().trackingType)

        val padded = KineticPlanShareCodec.encode(samplePlan().toKineticPlanShare())
            .replace("\"trackingType\":\"WEIGHT_REPS\"", "\"trackingType\":\" duration \"")
        val paddedExercise = assertIs<KineticPlanShareDecodeResult.Success>(KineticPlanShareCodec.decode(padded))
            .share.exercises.single()
        assertEquals(ExerciseTrackingType.DURATION, paddedExercise.toDomain(now = Instant.parse("2026-08-03T00:00:00Z")).trackingType)
    }

    @Test
    fun `preview deterministically reids plan templates and conflicting exercises`() {
        val share = samplePlan().toKineticPlanShare()
        val existingPlan = samplePlan().copy(id = "plan", name = "Shared plan")
        val conflictingExercise = sampleExercise().copy(id = "exercise", name = "Different squat")
        val compatibleByName = sampleExercise().copy(id = "catalog-squat")
        val preview = PlanImportConflictResolver.preview(
            share = share,
            existingPlans = listOf(existingPlan),
            existingTemplates = listOf(sampleTemplate().copy(id = "template", name = "Routine")),
            existingExercises = listOf(conflictingExercise, compatibleByName),
        )

        assertEquals("plan-plan-imported", preview.plannedPlanId)
        assertEquals("Shared plan (Imported)", preview.plannedPlanName)
        assertEquals("template-template-imported", preview.plannedTemplateIds.getValue("template"))
        assertEquals("Routine (Imported)", preview.plannedTemplateNames.getValue("template"))
        val exercise = preview.exerciseResolutions.single()
        assertEquals("catalog-squat", exercise.targetExerciseId)
        assertTrue(preview.conflicts.any { it.kind == PlanImportConflictKind.PLAN_ID })
        assertTrue(preview.conflicts.any { it.kind == PlanImportConflictKind.EXERCISE_DEFINITION })
        assertEquals("catalog-squat", preview.conflicts.first { it.kind == PlanImportConflictKind.EXERCISE_DEFINITION }
            .choices.first { it.suggested }.targetExerciseId)

        val chosenNew = preview.withExerciseChoices(mapOf("exercise" to null))
        assertEquals(null, chosenNew.exerciseResolutions.single().targetExerciseId)
    }

    @Test
    fun `preview stores trimmed plan and template names`() {
        val share = samplePlan().copy(
            name = " Shared plan ",
            days = listOf(WorkoutPlanDay(1, "Monday", sampleTemplate().copy(name = " Routine "))),
        ).toKineticPlanShare()

        val preview = PlanImportConflictResolver.preview(share, emptyList(), emptyList(), emptyList())

        assertEquals("Shared plan", preview.plannedPlanName)
        assertEquals("Routine", preview.plannedTemplateNames.getValue("template"))
    }

    @Test
    fun `renamed conflicting ids and names stay within the share limits`() {
        val longId = "p".repeat(256)
        val longName = "N".repeat(200)
        val template = sampleTemplate().copy(id = "t".repeat(256), name = "R".repeat(200))
        val share = samplePlan().copy(id = longId, name = longName, days = listOf(WorkoutPlanDay(1, "Monday", template)))
            .toKineticPlanShare()
        assertTrue(KineticPlanShareValidator.isValid(share))
        val existingPlans = listOf(
            samplePlan().copy(id = longId, name = longName),
            samplePlan().copy(id = "plan-" + "p".repeat(242) + "-imported", name = longName.take(189) + " (Imported)"),
        )

        val preview = PlanImportConflictResolver.preview(share, existingPlans, listOf(template), emptyList())

        assertEquals(256, preview.plannedPlanId.length)
        assertTrue(preview.plannedPlanId.endsWith("-imported-2"))
        assertEquals(longName.take(187) + " (Imported 2)", preview.plannedPlanName)
        val templateId = preview.plannedTemplateIds.getValue(template.id)
        assertTrue(templateId.length <= 256 && templateId.startsWith("template-") && templateId.endsWith("-imported"))
        assertEquals(template.name.take(189) + " (Imported)", preview.plannedTemplateNames.getValue(template.id))
        assertTrue(preview.plannedTemplateNames.values.all { it.length <= 200 })
    }

    private fun samplePlan(): WorkoutPlan = WorkoutPlan(
        id = "plan",
        name = "Shared plan",
        description = "A portable plan",
        createdAt = Instant.parse("2026-08-01T00:00:00Z"),
        updatedAt = Instant.parse("2026-08-02T00:00:00Z"),
        version = 3,
        durationWeeks = 8,
        blockStartedOn = LocalDate(2026, 8, 3),
        deloadWeeks = setOf(4),
        days = listOf(WorkoutPlanDay(1, "Monday", sampleTemplate())),
    )

    private fun sampleTemplate(): WorkoutTemplate = WorkoutTemplate(
        id = "template",
        name = "Routine",
        exercises = listOf(
            ExerciseInTemplate(
                exercise = sampleExercise(),
                order = 0,
                targetSets = 3,
                targetReps = 5,
                targetWeightKg = 80.0,
                progressionType = app.kinetic.workout.domain.model.ProgressionType.DOUBLE_PROGRESSION,
                progressionMinReps = 5,
                progressionMaxReps = 8,
                progressionIncrementKg = 2.5,
            ),
        ),
    )

    private fun sampleExercise(): Exercise = Exercise(
        id = "exercise",
        name = "Back Squat",
        aliases = listOf("Squat"),
        defaultRestSeconds = 120,
        createdAt = Instant.parse("2026-08-01T00:00:00Z"),
        updatedAt = Instant.parse("2026-08-01T00:00:00Z"),
    )
}
