package app.kinetic.workout.ui.components

import app.kinetic.workout.domain.calculateBodyHeatScores
import app.kinetic.workout.data.exercise.BuiltInExerciseDatabase
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BodySvgMappingTest {
    @Test
    fun `built in chin ups light lats and upper back without traps or lumbar activation`() {
        val chinUp = BuiltInExerciseDatabase.exercises.single { it.id == "builtin-chin-ups" }
        val session = WorkoutSession(sessionId = "chin-ups", name = "Chin Ups", startedAt = Instant.fromEpochMilliseconds(0),
            exercises = listOf(ExerciseInSession(exercise = chinUp, order = 0,
                sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 70.0)))))
        val scores = calculateBodyHeatScores(listOf(session))
        assertEquals(1.0, scores[MuscleGroup.LATS])
        assertEquals(0.5, scores[MuscleGroup.BICEPS])
        assertEquals(0.5, scores[MuscleGroup.BACK])
        assertEquals(null, scores[MuscleGroup.TRAPS])
        val lit = bodySvgRegions(BodyHeatmapView.Back).filter { (scores[it.muscleGroup] ?: 0.0) > 0.0 }
        assertEquals(2, lit.count { "latissimus-dorsi" in it.id })
        assertTrue(lit.none { it.id.endsWith("-upper_back-left-trapezius") || it.id.endsWith("-upper_back-right-trapezius") })
        assertTrue(lit.none { "lower_back" in it.id })
    }

    @Test
    fun `named pectorals never include arms or abdominal regions`() {
        val regions = bodySvgRegions(BodyHeatmapView.Front)
        assertEquals(setOf("front-chest-right-pectoralis-major", "front-chest-left-pectoralis-major"),
            regions.filter { it.muscleGroup == MuscleGroup.CHEST }.map { it.id }.toSet())
        assertEquals(2, regions.count { it.muscleGroup == MuscleGroup.TRICEPS })
        assertEquals(8, regions.count { it.muscleGroup == MuscleGroup.ABS })
        assertTrue(regions.filter { it.muscleGroup == MuscleGroup.TRICEPS }.all { "triceps" in it.id })
    }

    @Test
    fun `traps cover only the upper trapezius and lats are separate from upper back`() {
        val regions = bodySvgRegions(BodyHeatmapView.Back)
        val traps = regions.filter { it.muscleGroup == MuscleGroup.TRAPS }
        assertEquals(setOf("back-upper_back-left-trapezius", "back-upper_back-right-trapezius"), traps.map { it.id }.toSet())
        // Upper trapezius ends at the shoulder blades; it previously ran down to mid-back (y 510).
        val trapsLowestY = traps.flatMap { region ->
            Regex("-?\\d+(\\.\\d+)?").findAll(region.pathData).map { it.value.toFloat() }.toList()
                .filterIndexed { index, _ -> index % 2 == 1 }
        }.max()
        assertTrue(trapsLowestY < 340f, "Traps extend to y=$trapsLowestY")
        val upperBack = regions.filter { it.muscleGroup == MuscleGroup.BACK }
        assertEquals(4, upperBack.size)
        assertEquals(2, upperBack.count { it.id.endsWith("-middle-and-lower-trapezius") })
        assertEquals(2, upperBack.count { it.id.endsWith("-infraspinatus-and-teres") })
        val lats = regions.filter { it.muscleGroup == MuscleGroup.LATS }
        assertEquals(4, lats.size)
        assertTrue(lats.all { it.id.endsWith("-latissimus-dorsi") || it.id.endsWith("-teres-major") })
        // The lats are also visible on the front, below the armpit beside the serratus.
        assertEquals(setOf("front-lats-right-latissimus-dorsi", "front-lats-left-latissimus-dorsi"),
            bodySvgRegions(BodyHeatmapView.Front).filter { it.muscleGroup == MuscleGroup.LATS }.map { it.id }.toSet())
    }

    @Test
    fun `all regions retain anatomical left right symmetry and viewport`() {
        assertEquals(1086f, BODY_SVG_WIDTH)
        assertEquals(1448f, BODY_SVG_HEIGHT)
        for (view in BodyHeatmapView.entries) {
            val regions = bodySvgRegions(view)
            assertEquals(regions.size, regions.map { it.id }.toSet().size)
            val right = regions.filter { "-right-" in it.id }.associateBy { it.id.replace("-right-", "-side-") }
            val left = regions.filter { "-left-" in it.id }.associateBy { it.id.replace("-left-", "-side-") }
            assertEquals(right.keys, left.keys)
            right.forEach { (id, region) ->
                val opposite = left.getValue(id)
                assertEquals(region.muscleGroup, opposite.muscleGroup)
                assertEquals(region.pathData, opposite.pathData)
                assertTrue(region.mirrored != opposite.mirrored)
            }
            assertTrue(regions.all { it.pathData.startsWith("M") && it.pathData.endsWith("Z") })
        }
    }

    @Test
    fun `unsupported anatomy stays neutral and every tracked muscle has a region`() {
        val regions = BodyHeatmapView.entries.flatMap(::bodySvgRegions)
        val unsupported = regions.filter { region ->
            "-serratus-" in region.id
        }
        assertEquals(6, unsupported.size)
        assertTrue(unsupported.all { it.muscleGroup == null })
        assertEquals(MuscleGroup.entries.toSet() - MuscleGroup.FULL_BODY, regions.mapNotNull { it.muscleGroup }.toSet())
    }

    @Test
    fun `new leg groups map to their own surface anatomy not quads or posterior calves`() {
        val front = bodySvgRegions(BodyHeatmapView.Front)
        val back = bodySvgRegions(BodyHeatmapView.Back)
        assertEquals(2, front.count { it.muscleGroup == MuscleGroup.ADDUCTORS && "medial-thigh-adductors" in it.id })
        assertEquals(2, back.count { it.muscleGroup == MuscleGroup.ADDUCTORS && "adductor-magnus" in it.id })
        assertEquals(2, front.count { it.muscleGroup == MuscleGroup.TIBIALIS_ANTERIOR && "tibialis-anterior" in it.id })
        assertEquals(2, front.count { it.muscleGroup == MuscleGroup.HIP_FLEXORS && "tensor-fasciae-latae" in it.id })
        assertTrue(back.none { it.muscleGroup == MuscleGroup.HIP_FLEXORS || it.muscleGroup == MuscleGroup.TIBIALIS_ANTERIOR })
    }

    @Test
    fun `logged bench sets light chest and secondary arms but not abs or neutral anatomy`() {
        val session = WorkoutSession(
            sessionId = "bench", name = "Bench", startedAt = Instant.fromEpochMilliseconds(0),
            exercises = listOf(ExerciseInSession(
                exercise = Exercise("bench", "Bench", primaryMuscleGroup = MuscleGroup.CHEST,
                    secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS)),
                order = 1,
                sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 60.0),
                    RecordedSet(id = 2, reps = 8, weightKg = 20.0, setType = SetType.Warmup)),
            )),
        )
        val scores = calculateBodyHeatScores(listOf(session))
        assertEquals(mapOf(MuscleGroup.CHEST to 1.0, MuscleGroup.TRICEPS to 0.5, MuscleGroup.SHOULDERS to 0.5), scores)
        val lit = BodyHeatmapView.entries.flatMap(::bodySvgRegions).filter { (scores[it.muscleGroup] ?: 0.0) > 0.0 }
        assertEquals(10, lit.size)
        assertTrue(lit.all { it.muscleGroup in scores })
        assertTrue(lit.none { "-abs-" in it.id || it.muscleGroup == null })
    }
}
