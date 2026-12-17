package app.kinetic.workout.core.display

import kotlin.math.abs
import kotlin.math.floor

private const val DECIMAL_BASE = 10L
private const val HALF = 0.5

/**
 * Common replacement for `"%.Nf".format(value)`, which is JVM-only: rounds half away from
 * zero to [decimals] places and always uses '.' as the decimal separator.
 */
fun Double.toFixedDecimals(decimals: Int): String {
    require(decimals >= 0) { "decimals must not be negative" }
    if (!isFinite()) return toString()
    var scale = 1L
    repeat(decimals) { scale *= DECIMAL_BASE }
    val scaled = abs(this) * scale
    val units = floor(scaled).let { whole -> if (scaled - whole >= HALF) whole + 1 else whole }.toLong()
    val sign = if (this < 0.0) "-" else ""
    val integerPart = units / scale
    if (decimals == 0) return "$sign$integerPart"
    val fraction = (units % scale).toString().padStart(decimals, '0')
    return "$sign$integerPart.$fraction"
}
