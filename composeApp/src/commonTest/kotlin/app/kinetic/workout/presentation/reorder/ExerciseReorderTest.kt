package app.kinetic.workout.presentation.reorder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExerciseReorderTest {
    @Test
    fun `maps full lazy list indexes to exercise indexes`() {
        assertEquals(
            ExerciseReorderIndexes(fromIndex = 0, toIndex = 1),
            mapExerciseReorderIndexes(fromListIndex = 2, toListIndex = 3, exerciseCount = 3),
        )
    }

    @Test
    fun `clamps destinations outside exercise rows`() {
        assertEquals(
            ExerciseReorderIndexes(fromIndex = 1, toIndex = 0),
            mapExerciseReorderIndexes(fromListIndex = 3, toListIndex = 0, exerciseCount = 3),
        )
        assertEquals(
            ExerciseReorderIndexes(fromIndex = 0, toIndex = 2),
            mapExerciseReorderIndexes(fromListIndex = 2, toListIndex = 6, exerciseCount = 3),
        )
    }

    @Test
    fun `ignores structural source rows and empty exercise lists`() {
        assertNull(mapExerciseReorderIndexes(fromListIndex = 1, toListIndex = 2, exerciseCount = 3))
        assertNull(mapExerciseReorderIndexes(fromListIndex = 2, toListIndex = 2, exerciseCount = 0))
    }
}
