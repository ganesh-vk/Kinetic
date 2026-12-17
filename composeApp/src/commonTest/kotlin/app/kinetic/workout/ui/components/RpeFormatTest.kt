package app.kinetic.workout.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class RpeFormatTest {
    @Test fun `RPE omits only trailing integral decimals`() {
        assertEquals("8", formatRpe(8.0))
        assertEquals("0", formatRpe(0.0))
        assertEquals("10", formatRpe(10.0))
        assertEquals("8.5", formatRpe(8.5))
        assertEquals("8.25", formatRpe(8.25))
    }
}
