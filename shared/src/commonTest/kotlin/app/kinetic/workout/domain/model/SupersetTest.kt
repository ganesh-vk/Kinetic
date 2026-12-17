package app.kinetic.workout.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SupersetTest {
    @Test
    fun `only contiguous runs of two or more are supersets and they are renumbered in order`() {
        assertEquals(listOf(1, 1, null, 2, 2, 2), normalizeSupersetGroups(listOf(9, 9, null, 4, 4, 4)))
        assertEquals(listOf(null, null, null), normalizeSupersetGroups(listOf(3, null, 3)))
        assertEquals(listOf(null, 1, 1, 2, 2), normalizeSupersetGroups(listOf(5, 7, 7, 8, 8)))
        assertEquals(emptyList(), normalizeSupersetGroups(emptyList()))
    }

    @Test
    fun `superset with next creates extends and merges groups`() {
        assertEquals(listOf(1, 1, null), supersetWithNext(listOf(null, null, null), 0))
        assertEquals(listOf(1, 1, 1), supersetWithNext(listOf(1, 1, null), 1))
        assertEquals(listOf(1, 1, 1), supersetWithNext(listOf(null, 1, 1), 0))
        assertEquals(listOf(1, 1, 1, 1), supersetWithNext(listOf(1, 1, 2, 2), 1))
        assertEquals(listOf(null, null), supersetWithNext(listOf(null, null), 1))
    }

    @Test
    fun `removing from a superset dissolves a group left with one exercise or split apart`() {
        assertEquals(listOf(null, null, null), removeFromSuperset(listOf(1, 1, null), 0))
        assertEquals(listOf(null, 1, 1), removeFromSuperset(listOf(1, 1, 1), 0))
        assertEquals(listOf(null, null, null), removeFromSuperset(listOf(1, 1, 1), 1))
    }

    @Test
    fun `positions and rest follow the last exercise of each group`() {
        val groups = listOf(1, 1, 1, null, 2, 2)
        assertEquals(
            listOf(SupersetPosition.FIRST, SupersetPosition.MIDDLE, SupersetPosition.LAST, null, SupersetPosition.FIRST, SupersetPosition.LAST),
            groups.indices.map { supersetPosition(groups, it) },
        )
        assertEquals(listOf(false, false, true, true, false, true), groups.indices.map { startsRestAfterSet(groups, it) })
        assertTrue(startsRestAfterSet(groups, 99))
        assertFalse(startsRestAfterSet(listOf(1, 1), 0))
    }

    @Test
    fun `normalization follows exercise order and session to template keeps groups`() {
        val bench = Exercise(id = "bench", name = "Bench")
        val row = Exercise(id = "row", name = "Row")
        val session = WorkoutSession(
            sessionId = "s",
            name = "Upper",
            startedAt = kotlinx.datetime.Instant.fromEpochMilliseconds(0),
            exercises = listOf(
                ExerciseInSession(exercise = row, order = 1, supersetGroup = 3),
                ExerciseInSession(exercise = bench, order = 0, supersetGroup = 3),
                ExerciseInSession(exercise = bench, order = 2, supersetGroup = 3),
            ),
        )
        assertEquals(listOf(1, 1, 1), session.exercises.withNormalizedSupersets().map { it.supersetGroup })
        val template = session.copy(exercises = session.exercises.sortedBy { it.order }.take(2) +
            ExerciseInSession(exercise = row, order = 2)).toWorkoutTemplate(name = "Upper", id = "t")
        assertEquals(listOf(1, 1, null), template.exercises.map { it.supersetGroup })
    }
}
