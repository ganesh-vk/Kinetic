package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import kotlin.math.pow

/**
 * Estimated one-rep max from weight × reps using common strength formulas.
 * Pure functions — no I/O.
 */
object OneRepMaxCalculator {

    /**
     * @return Estimated 1RM in kg, or null if inputs are invalid for the formula.
     */
    fun calculate(
        weightKg: Double,
        reps: Int,
        formula: OneRepMaxFormula,
    ): Double? {
        if (weightKg <= 0 || reps <= 0) return null
        if (reps == 1) return weightKg

        return when (formula) {
            OneRepMaxFormula.EPLEY -> weightKg * (1.0 + reps / 30.0)
            OneRepMaxFormula.BRZYCKI -> {
                if (reps >= 37) null
                else weightKg * 36.0 / (37 - reps)
            }
            OneRepMaxFormula.LANDER -> {
                val denominator = 101.3 - 2.67123 * reps
                if (denominator <= 0) null
                else weightKg * 100.0 / denominator
            }
            OneRepMaxFormula.LOMBARDI -> weightKg * reps.toDouble().pow(0.10)
        }
    }

    fun findBestOneRepMax(
        sets: List<RecordedSet>,
        formula: OneRepMaxFormula,
    ): Double? {
        return sets
            .filterNot { it.setType == SetType.Warmup }
            .mapNotNull { set ->
                val weight = set.weightKg ?: return@mapNotNull null
                calculate(weight, set.reps, formula)
            }
            .maxOrNull()
    }
}
