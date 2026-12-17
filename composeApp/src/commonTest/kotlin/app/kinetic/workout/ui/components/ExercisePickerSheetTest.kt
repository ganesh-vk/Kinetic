package app.kinetic.workout.ui.components

import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.MuscleGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExercisePickerSheetTest {
    @Test
    fun `picker omits equipment already present in the exercise name`() {
        val exercise = Exercise(
            id = "barbell-bench",
            name = "Barbell Bench Press",
            equipment = setOf(Equipment.BARBELL),
        )

        assertNull(exercisePickerSubtitle(exercise))
    }

    @Test
    fun `picker keeps useful equipment context when the name does not include it`() {
        val exercise = Exercise(
            id = "lat-pulldown",
            name = "Lat Pulldown",
            equipment = setOf(Equipment.CABLE, Equipment.MACHINE),
        )

        assertEquals("Cable", exercisePickerSubtitle(exercise))
    }

    @Test
    fun `picker does not show none as metadata`() {
        val exercise = Exercise(
            id = "bodyweight",
            name = "Push-ups",
            equipment = setOf(Equipment.NONE),
        )

        assertNull(exercisePickerSubtitle(exercise))
    }

    @Test
    fun `search ignores the muscle chip hidden while searching`() {
        val bench = Exercise(id = "bench", name = "Bench Press", primaryMuscleGroup = MuscleGroup.CHEST)
        val squat = Exercise(id = "squat", name = "Back Squat", primaryMuscleGroup = MuscleGroup.QUADS)
        val exercises = listOf(bench, squat)

        assertEquals(listOf(bench), filterPickerExercises(exercises, "", MuscleGroup.CHEST))
        assertEquals(listOf(squat), filterPickerExercises(exercises, "squat", MuscleGroup.CHEST))
    }
}
