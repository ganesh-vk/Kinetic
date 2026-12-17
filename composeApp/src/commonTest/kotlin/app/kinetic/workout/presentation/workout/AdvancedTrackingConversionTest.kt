package app.kinetic.workout.presentation.workout

import kotlin.test.Test
import kotlin.test.assertEquals

class AdvancedTrackingConversionTest {

    @Test
    fun `0 RIR converts to 9_5 RPE`() {
        assertEquals(9.5, AdvancedTrackingConversion.rirToRpe(0))
    }

    @Test
    fun `5 RIR converts to 4_5 RPE`() {
        assertEquals(4.5, AdvancedTrackingConversion.rirToRpe(5))
    }

    @Test
    fun `negative RIR coerces to 0`() {
        assertEquals(9.5, AdvancedTrackingConversion.rirToRpe(-1))
    }

    @Test
    fun `9_5 RPE converts to 0 RIR`() {
        assertEquals(0, AdvancedTrackingConversion.rpeToRir(9.5))
    }

    @Test
    fun `7_5 RPE converts to 2 RIR`() {
        assertEquals(2, AdvancedTrackingConversion.rpeToRir(7.5))
    }

    @Test
    fun `RPE to RIR and back is approximately consistent`() {
        val originalRir = 3
        val rpe = AdvancedTrackingConversion.rirToRpe(originalRir)
        val convertedBack = AdvancedTrackingConversion.rpeToRir(rpe)
        assertEquals(originalRir, convertedBack)
    }
}
