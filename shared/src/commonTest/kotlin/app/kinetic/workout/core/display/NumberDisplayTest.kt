package app.kinetic.workout.core.display

import kotlin.test.Test
import kotlin.test.assertEquals

class NumberDisplayTest {
    @Test
    fun one_decimal_pads_and_rounds_half_away_from_zero() {
        assertEquals("0.0", 0.0.toFixedDecimals(1))
        assertEquals("12.0", 12.0.toFixedDecimals(1))
        assertEquals("12.5", 12.46.toFixedDecimals(1))
        assertEquals("0.2", 0.15.toFixedDecimals(1))
        assertEquals("1.5", 1.45.toFixedDecimals(1))
        assertEquals("10.0", 9.96.toFixedDecimals(1))
        assertEquals("-2.5", (-2.45).toFixedDecimals(1))
        assertEquals("-0.0", (-0.04).toFixedDecimals(1))
    }

    @Test
    fun zero_decimals_rounds_to_a_whole_number() {
        assertEquals("3", 2.5.toFixedDecimals(0))
        assertEquals("2", 2.49.toFixedDecimals(0))
        assertEquals("1000", 999.5.toFixedDecimals(0))
        assertEquals("-3", (-2.5).toFixedDecimals(0))
    }

    @Test
    fun non_finite_values_match_platform_text() {
        assertEquals("NaN", Double.NaN.toFixedDecimals(1))
        assertEquals("Infinity", Double.POSITIVE_INFINITY.toFixedDecimals(0))
    }
}
