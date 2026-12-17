package app.kinetic.workout.core.display

import java.util.Locale
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** The common formatter replaced `"%.Nf".format(...)`; Android output must stay identical. */
class NumberDisplayJvmParityTest {
    @Test
    fun matches_string_format_for_chart_and_volume_values() {
        val random = Random(20261012)
        val values = (0..20_000).map { it / 100.0 } +
            (0..2_000).map { it * 0.05 } +
            List(50_000) { random.nextDouble(0.0, 1_000_000.0) }
        values.forEach { value ->
            listOf(0, 1).forEach { decimals ->
                assertEquals(String.format(Locale.US, "%.${decimals}f", value), value.toFixedDecimals(decimals), "$value/$decimals")
            }
        }
    }
}
