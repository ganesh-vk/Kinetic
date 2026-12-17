package app.kinetic.workout.ui.components

import app.kinetic.workout.domain.model.RecordedSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecordedSetLookupTest {
    @Test
    fun `ordered lookup preserves gaps and the first duplicate`() {
        val first = RecordedSet(id = 3, reps = 8, weightKg = 60.0)
        val sets = listOf(first, first.copy(weightKg = 70.0), first.copy(id = 9))
        val lookup = RecordedSetLookup(sets)

        assertEquals(first, lookup.matchingSet(3, 1))
        assertNull(lookup.matchingSet(2, 0))
        assertEquals(sets[1], lookup.matchingSet(null, 1))
    }

    @Test
    fun `unordered legacy sets retain positional fallback`() {
        val sets = listOf(RecordedSet(id = 0, reps = 8, weightKg = null), RecordedSet(id = 0, reps = 5, weightKg = null))
        val lookup = RecordedSetLookup(sets)

        assertEquals(sets[1], lookup.matchingSet(8, 1))
        assertNull(lookup.matchingSet(8, 2))
        assertNull(RecordedSetLookup(emptyList()).matchingSet(1, 0))
    }

    @Test
    fun `large gapped history matches existing row semantics`() {
        val sets = List(2_000) { RecordedSet(id = it * 2 + 1, reps = it + 1, weightKg = null) }
        val lookup = RecordedSetLookup(sets)

        sets.forEachIndexed { index, set ->
            assertEquals(set, lookup.matchingSet(set.id, index))
            assertNull(lookup.matchingSet(set.id + 1, index))
        }
    }
}
