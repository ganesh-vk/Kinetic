package app.kinetic.workout.ui.components

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SetTableLayoutTest {
    @Test
    fun narrowAndLargeTextLayoutsReserveReadableInputs() {
        assertFalse(useStackedSetLayout(288f, 1f, false))
        assertFalse(useStackedSetLayout(288f, 1f, true))
        assertFalse(useStackedSetLayout(328f, 1f, true))
        assertTrue(useStackedSetLayout(288f, 2f, true))
        assertTrue(useStackedSetLayout(288f, 2f, false))
        assertTrue(useStackedSetLayout(260f, 1f, true))
        assertFalse(useStackedSetLayout(600f, 2f, true))
        assertFalse(useStackedSetLayout(600f, 1f, true))
        assertFalse(useStackedSetLayout(900f, 2f, true))
    }
}
