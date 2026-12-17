package app.kinetic.workout.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Instant

class WorkoutTemplateConversionTest {
    @Test
    fun `historic workout preserves exercises set targets working weight and rest`() {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        val session = WorkoutSession(
            sessionId = "session-1",
            name = "Upper A",
            description = "Imported from Hevy",
            startedAt = Instant.parse("2026-06-01T08:00:00Z"),
            endedAt = Instant.parse("2026-06-01T09:00:00Z"),
            status = SessionStatus.COMPLETED,
            notes = "Strong session",
            exercises = listOf(
                ExerciseInSession(
                    exercise = exercise,
                    order = 4,
                    restBetweenSets = 120.seconds,
                    notes = "Pause on chest",
                    sets = listOf(
                        RecordedSet(setType = SetType.Warmup, reps = 10, weightKg = 20.0),
                        RecordedSet(setType = SetType.Normal, reps = 8, weightKg = 70.0),
                        RecordedSet(setType = SetType.Failure, reps = 6, weightKg = 70.0),
                    ),
                ),
            ),
        )

        val template = session.toWorkoutTemplate(name = "Imported Upper", id = "template-1")

        assertEquals("template-1", template.id)
        assertEquals("Imported Upper", template.name)
        assertEquals("Imported from Hevy", template.description)
        assertEquals("Strong session", template.notes)
        assertEquals(60.minutes, template.estimatedDuration)
        val target = template.exercises.single()
        assertEquals(0, target.order)
        assertEquals(3, target.targetSets)
        assertEquals(8, target.targetReps)
        assertEquals(70.0, target.targetWeightKg)
        assertEquals(120.seconds, target.restBetweenSets)
        assertEquals("Pause on chest", target.notes)
        assertEquals(listOf(10, 8, 6), target.setTargets.map { it.targetReps })
        assertEquals(listOf(SetType.Warmup, SetType.Normal, SetType.Failure), target.setTargets.map { it.setType })
    }
}
