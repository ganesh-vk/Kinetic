package app.kinetic.workout.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExerciseNameMatcherTest {
    @Test
    fun smith_machine_does_not_match_generic_machine() {
        val machine = Exercise("machine", "Bench Press", equipment = setOf(Equipment.MACHINE))
        val smith = Exercise("smith", "Smith Machine Bench Press", equipment = setOf(Equipment.SMITH_MACHINE))

        assertNull(ExerciseNameMatcher.findUniqueExact("Bench Press (Smith Machine)", listOf(machine)))
        assertEquals(smith, ExerciseNameMatcher.findUniqueExact("Bench Press (Smith Machine)", listOf(machine, smith)))
    }

    @Test
    fun conflicting_aliases_cannot_override_equipment() {
        val barbell = Exercise(
            "barbell", "Incline Barbell Press",
            aliases = listOf("Incline Dumbbell Press"),
            equipment = setOf(Equipment.BARBELL),
        )

        assertNull(ExerciseNameMatcher.findUniqueExact("Incline Dumbbell Press", listOf(barbell)))
        assertEquals(0.0, ExerciseNameMatcher.similarity(listOf("Incline Dumbbell Press", "Incline Press"), barbell))
    }

    @Test
    fun parenthesized_variant_is_not_discarded() {
        val bench = Exercise("bench", "Bench Press", equipment = setOf(Equipment.BARBELL))

        assertNull(ExerciseNameMatcher.findUniqueExact("Bench Press (Close Grip)", listOf(bench)))
    }
}
