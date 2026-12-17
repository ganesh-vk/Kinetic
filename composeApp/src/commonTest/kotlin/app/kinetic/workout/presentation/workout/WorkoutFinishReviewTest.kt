package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class WorkoutFinishReviewTest {
    private val bench = Exercise("bench", "Bench")
    private val row = ExerciseInTemplate(bench, 0, targetSets = 3, targetReps = 8, targetWeightKg = 60.0,
        restBetweenSets = 90.seconds, notes = "Template cue", progressionType = ProgressionType.DOUBLE_PROGRESSION,
        setTargets = listOf(TemplateSetTarget(1, SetType.Warmup, 10), TemplateSetTarget(2, targetReps = 8),
            TemplateSetTarget(3, SetType.Failure, 6)))
    private val template = WorkoutTemplate("template", "Template", exercises = listOf(row), notes = "Keep")
    private val occurrence = ExerciseInSession(1, bench, 0, plannedSetTargets = row.setTargets,
        sets = listOf(RecordedSet(id = 2, reps = 12, weightKg = 80.0)), notes = "Workout note")
    private val session = WorkoutSession("session", name = "Workout", startedAt = Instant.fromEpochMilliseconds(0),
        exercises = listOf(occurrence))

    @Test fun unloggedPlannedRowsAreNotDeletionsAndPerformanceDoesNotReplaceTargets() {
        val result = reviewedTemplateStructure(session, template, emptyMap())
        assertTrue(template.hasSameStructure(result))
        assertEquals(template, result)
    }

    @Test fun uncheckedAdditionRemovalAndTypeChangesPreserveGuidanceAndProgression() {
        val result = reviewedTemplateStructure(session, template, mapOf(1L to listOf(
            WorkoutSetStructure(2, SetType.Normal), WorkoutSetStructure(3, SetType.Normal), WorkoutSetStructure(4, SetType.Failure))))
        assertFalse(template.hasSameStructure(result))
        val updated = result.exercises.single()
        assertEquals(listOf(8, 6, 8), updated.setTargets.map { it.targetReps })
        assertEquals(row.copy(setTargets = updated.setTargets), updated)
        assertEquals(template.notes, result.notes)
    }

    @Test fun supersetChangesAreStructuralAndSavedToTheTemplate() {
        val squat = Exercise("squat", "Squat")
        val two = template.copy(exercises = listOf(row, ExerciseInTemplate(squat, 1)))
        val grouped = session.copy(exercises = listOf(
            occurrence.copy(supersetGroup = 1),
            ExerciseInSession(2, squat, 1, supersetGroup = 1),
        ))
        val result = reviewedTemplateStructure(grouped, two, emptyMap())
        assertFalse(two.hasSameStructure(result))
        assertEquals(listOf(1, 1), result.exercises.map { it.supersetGroup })
        assertTrue(result.hasSameStructure(reviewedTemplateStructure(grouped, result, emptyMap())))
    }

    @Test fun reorderingRemovalAndSwappingAreStructuralButNeverCopyWorkoutNotes() {
        val squat = Exercise("squat", "Squat")
        val two = template.copy(exercises = listOf(row, ExerciseInTemplate(squat, 1, notes = "Squat cue")))
        val swapped = session.copy(exercises = listOf(occurrence.copy(exercise = squat)))
        val result = reviewedTemplateStructure(swapped, two, emptyMap())
        assertFalse(two.hasSameStructure(result))
        assertEquals("Squat cue", result.exercises.single().notes)
        val fresh = reviewedTemplateStructure(session.copy(exercises = listOf(occurrence.copy(exercise = Exercise("new", "New")))), template, emptyMap())
        assertNull(fresh.exercises.single().notes)
        assertEquals(ProgressionType.NONE, fresh.exercises.single().progressionType)
    }

    @Test fun duplicateOccurrenceReorderKeepsItsOwnTargetsNotesAndProgression() {
        val second = row.copy(order = 1, targetWeightKg = 90.0, notes = "Second occurrence",
            progressionType = ProgressionType.NONE)
        val two = template.copy(exercises = listOf(row, second))
        val reordered = session.copy(exercises = listOf(occurrence.copy(sessionExerciseId = 2, order = 0),
            occurrence.copy(order = 1)))
        val result = reviewedTemplateStructure(reordered, two, emptyMap(), mapOf(1L to 0, 2L to 1))
        assertEquals(second.copy(order = 0), result.exercises[0])
        assertEquals(row.copy(order = 1), result.exercises[1])
    }

    @Test fun newDuplicateDoesNotStealExistingOccurrenceGuidance() {
        val result = reviewedTemplateStructure(session.copy(exercises = listOf(
            occurrence.copy(sessionExerciseId = 2, order = 0), occurrence.copy(order = 1))),
            template, emptyMap(), mapOf(1L to 0))
        assertNull(result.exercises[0].notes)
        assertEquals(ProgressionType.NONE, result.exercises[0].progressionType)
        assertEquals(row.copy(order = 1), result.exercises[1])
    }
}
