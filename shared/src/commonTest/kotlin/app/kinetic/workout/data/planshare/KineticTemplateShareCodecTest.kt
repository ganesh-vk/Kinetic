package app.kinetic.workout.data.planshare

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.datetime.Instant

class KineticTemplateShareCodecTest {
    private val template = WorkoutTemplate(
        id = "template-1", name = "Custom day",
        exercises = listOf(
            ExerciseInTemplate(
                exercise = Exercise(id = "custom-1", name = "Custom lift"), order = 0,
                targetSets = 2, targetReps = 8, targetWeightKg = 40.0,
                setTargets = listOf(
                    TemplateSetTarget(1, SetType.Warmup, 10),
                    TemplateSetTarget(2, SetType.Normal, 8),
                ),
            ),
        ),
    )

    @Test
    fun `standalone round trip retains definitions and targets`() {
        val encoded = KineticTemplateShareCodec.encode(template)
        assertTrue(encoded.contains("kinetic-template"))
        val share = assertIs<TemplateShareDecodeResult.Success>(KineticTemplateShareCodec.decode(encoded)).share
        val restored = share.template.toDomain(share.exercises.associate { it.id to it.toDomain() })
        assertEquals(template.exercises.single().copy(exercise = restored.exercises.single().exercise), restored.exercises.single())
        assertEquals(template.name, restored.name)
        assertEquals("custom-1", share.exercises.single().id)
    }

    @Test
    fun `editor one-based exercise orders export as contiguous share orders`() {
        val editorTemplate = template.copy(
            exercises = listOf(
                template.exercises.single().copy(order = 1),
                template.exercises.single().copy(exercise = Exercise(id = "custom-2", name = "Second lift"), order = 2),
            ),
        )

        val share = assertIs<TemplateShareDecodeResult.Success>(
            KineticTemplateShareCodec.decode(KineticTemplateShareCodec.encode(editorTemplate)),
        ).share
        assertEquals(listOf(0, 1), share.template.exercises.map { it.order })
        assertEquals(listOf("custom-1", "custom-2"), share.template.exercises.map { it.exerciseId })
        val plan = WorkoutPlan(
            id = "plan", name = "Plan", createdAt = Instant.fromEpochMilliseconds(0),
            updatedAt = Instant.fromEpochMilliseconds(0), version = 1,
            days = listOf(WorkoutPlanDay(1, null, editorTemplate)),
        )
        assertIs<KineticPlanShareDecodeResult.Success>(KineticPlanShareCodec.decode(KineticPlanShareCodec.encode(plan.toKineticPlanShare())))
    }

    @Test
    fun `grouped templates use version two and ungrouped stay version one`() {
        assertTrue(KineticTemplateShareCodec.encode(template).contains("\"version\":1"))
        val exercise = template.exercises.single()
        val grouped = template.copy(exercises = listOf(
            exercise.copy(supersetGroup = 1),
            exercise.copy(exercise = Exercise(id = "custom-2", name = "Second lift"), order = 1, supersetGroup = 1),
        ))
        val encoded = KineticTemplateShareCodec.encode(grouped)
        assertTrue(encoded.contains("\"version\":2"))
        val share = assertIs<TemplateShareDecodeResult.Success>(KineticTemplateShareCodec.decode(encoded)).share
        assertEquals(listOf(1, 1), share.template.exercises.map { it.supersetGroup })
        assertIs<TemplateShareDecodeResult.Invalid>(KineticTemplateShareCodec.decode(encoded.replace("\"version\":2", "\"version\":1")))
    }

    @Test
    fun `invalid references versions and oversized files fail safely`() {
        val encoded = KineticTemplateShareCodec.encode(template)
        assertIs<TemplateShareDecodeResult.Invalid>(KineticTemplateShareCodec.decode(
            encoded.replace("\"exerciseId\":\"custom-1\"", "\"exerciseId\":\"missing-1\""),
        ))
        assertIs<TemplateShareDecodeResult.Invalid>(KineticTemplateShareCodec.decode(encoded.replace("\"version\":1", "\"version\":3")))
        assertIs<TemplateShareDecodeResult.Invalid>(KineticTemplateShareCodec.decode("x".repeat(MAX_PLAN_SHARE_BYTES + 1)))
        assertIs<TemplateShareDecodeResult.Invalid>(KineticTemplateShareCodec.decode("{}"))
    }
}
