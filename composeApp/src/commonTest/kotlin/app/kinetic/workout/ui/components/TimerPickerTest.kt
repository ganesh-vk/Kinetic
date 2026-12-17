package app.kinetic.workout.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class TimerPickerTest {

    @Test
    fun `timer picker normalizes values to its five second wheel`() {
        assertEquals(90, normalizeTimerPickerSeconds(92))
        assertEquals(0, normalizeTimerPickerSeconds(-1))
        assertEquals(655, normalizeTimerPickerSeconds(900))
    }

    @Test
    fun `wheel snapping uses pixel thresholds at different densities`() {
        assertEquals(10, wheelSelectionIndex(10, 17, 36f, 20))
        assertEquals(11, wheelSelectionIndex(10, 19, 36f, 20))
        assertEquals(10, wheelSelectionIndex(10, 53, 108f, 20))
        assertEquals(11, wheelSelectionIndex(10, 55, 108f, 20))
    }

    @Test
    fun `wheel snapping remains within timer values`() {
        assertEquals(0, wheelSelectionIndex(0, 0, 108f, 11))
        assertEquals(10, wheelSelectionIndex(10, 0, 108f, 11))
        assertEquals(10, wheelSelectionIndex(10, 107, 108f, 11))
    }
}
