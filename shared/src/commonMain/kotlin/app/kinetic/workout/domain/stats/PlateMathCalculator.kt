package app.kinetic.workout.domain.stats

import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import kotlin.math.abs

/**
 * Greedy plate loading for a barbell (equal plates on both sides).
 * Pure functions — no I/O. All weights in kg.
 */
object PlateMathCalculator {
    private const val PLATE_FIT_TOLERANCE_KG = 1e-6
    private const val STANDARD_BAR_LB = 45.0
    private const val MEDIUM_PLATE_LB = 35.0
    private val POUND_PLATES_LB = listOf(STANDARD_BAR_LB, MEDIUM_PLATE_LB, 25.0, 10.0, 5.0, 2.5)
    private val DEFAULTS = WorkoutPreferences()

    /**
     * Bar weight for [weightUnit]: the untouched 20 kg default becomes a 45 lb bar
     * for pound users; a custom bar weight is kept.
     */
    fun barWeightKgFor(barWeightKg: Double, weightUnit: WeightUnit): Double =
        if (weightUnit == WeightUnit.LBS && barWeightKg == DEFAULTS.defaultBarWeightKg) {
            STANDARD_BAR_LB.displayWeightToKg(WeightUnit.LBS)
        } else {
            barWeightKg
        }

    /**
     * Plates for [weightUnit]: pound users get 45/35/25/10/5/2.5 lb plates in place
     * of the default kilogram set; a custom plate set is kept.
     */
    fun denominationsKgFor(denominations: List<Double>, weightUnit: WeightUnit): List<Double> = when {
        weightUnit == WeightUnit.LBS &&
            (denominations.isEmpty() || denominations == DEFAULTS.defaultPlateDenominations) ->
            POUND_PLATES_LB.map { it.displayWeightToKg(WeightUnit.LBS) }
        denominations.isEmpty() -> DEFAULTS.defaultPlateDenominations
        else -> denominations
    }

    data class PlateCount(
        val weightKg: Double,
        /** Plates on one side only. */
        val countPerSide: Int,
    )

    data class PlateLoading(
        val barWeightKg: Double,
        val targetWeightKg: Double,
        val platesPerSide: List<PlateCount>,
        val totalWeightKg: Double,
        val isExact: Boolean,
        val remainderKg: Double,
    )

    fun calculate(
        targetWeightKg: Double,
        barWeightKg: Double = 20.0,
        denominations: List<Double> = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25),
    ): PlateLoading {
        if (targetWeightKg < 0 || barWeightKg < 0) {
            return PlateLoading(
                barWeightKg = barWeightKg,
                targetWeightKg = targetWeightKg,
                platesPerSide = emptyList(),
                totalWeightKg = barWeightKg.coerceAtLeast(0.0),
                isExact = false,
                remainderKg = targetWeightKg,
            )
        }

        if (targetWeightKg < barWeightKg) {
            return PlateLoading(
                barWeightKg = barWeightKg,
                targetWeightKg = targetWeightKg,
                platesPerSide = emptyList(),
                totalWeightKg = barWeightKg,
                isExact = false,
                remainderKg = targetWeightKg - barWeightKg,
            )
        }

        val weightPerSide = (targetWeightKg - barWeightKg) / 2.0
        val platesPerSide = mutableListOf<PlateCount>()
        var remaining = weightPerSide

        for (denom in denominations.filter { it > 0 }.distinct().sortedDescending()) {
            // Converted (e.g. pound) weights carry binary rounding; never drop a plate that fits.
            val count = ((remaining + PLATE_FIT_TOLERANCE_KG) / denom).toInt()
            if (count > 0) {
                platesPerSide.add(PlateCount(weightKg = denom, countPerSide = count))
                remaining -= count * denom
            }
        }

        val platesTotalKg = platesPerSide.sumOf { it.weightKg * it.countPerSide * 2 }
        val totalWeightKg = barWeightKg + platesTotalKg
        val remainderKg = targetWeightKg - totalWeightKg
        val isExact = abs(remainderKg) < 0.01

        return PlateLoading(
            barWeightKg = barWeightKg,
            targetWeightKg = targetWeightKg,
            platesPerSide = platesPerSide,
            totalWeightKg = totalWeightKg,
            isExact = isExact,
            remainderKg = remainderKg,
        )
    }
}
