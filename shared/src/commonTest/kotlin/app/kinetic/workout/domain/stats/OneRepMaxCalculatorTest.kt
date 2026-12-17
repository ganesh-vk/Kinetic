package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OneRepMaxCalculatorTest {

    @Test
    fun invalid_inputs_return_null() {
        assertNull(OneRepMaxCalculator.calculate(0.0, 5, OneRepMaxFormula.EPLEY))
        assertNull(OneRepMaxCalculator.calculate(-10.0, 5, OneRepMaxFormula.EPLEY))
        assertNull(OneRepMaxCalculator.calculate(100.0, 0, OneRepMaxFormula.EPLEY))
        assertNull(OneRepMaxCalculator.calculate(100.0, -1, OneRepMaxFormula.EPLEY))
    }

    @Test
    fun single_rep_returns_weight() {
        assertEquals(100.0, OneRepMaxCalculator.calculate(100.0, 1, OneRepMaxFormula.EPLEY))
        assertEquals(100.0, OneRepMaxCalculator.calculate(100.0, 1, OneRepMaxFormula.BRZYCKI))
    }

    @Test
    fun epley_formula() {
        // 100 × (1 + 5/30) = 116.666...
        val result = OneRepMaxCalculator.calculate(100.0, 5, OneRepMaxFormula.EPLEY)!!
        assertTrue(abs(result - 116.666666) < 0.001)
    }

    @Test
    fun brzycki_formula() {
        // 100 × 36 / (37 - 5) = 112.5
        assertEquals(112.5, OneRepMaxCalculator.calculate(100.0, 5, OneRepMaxFormula.BRZYCKI))
    }

    @Test
    fun brzycki_rejects_reps_at_or_above_37() {
        assertNull(OneRepMaxCalculator.calculate(100.0, 37, OneRepMaxFormula.BRZYCKI))
    }

    @Test
    fun lander_formula() {
        // 100 × 100 / (101.3 - 2.67123 × 5)
        val expected = 100.0 * 100.0 / (101.3 - 2.67123 * 5)
        val result = OneRepMaxCalculator.calculate(100.0, 5, OneRepMaxFormula.LANDER)!!
        assertTrue(abs(result - expected) < 0.001)
    }

    @Test
    fun lombardi_formula() {
        // 100 × 5^0.10
        val expected = 100.0 * 5.0.powApprox()
        val result = OneRepMaxCalculator.calculate(100.0, 5, OneRepMaxFormula.LOMBARDI)!!
        assertTrue(abs(result - expected) < 0.001)
    }

    @Test
    fun findBestOneRepMax_picks_highest_estimate() {
        val sets = listOf(
            set(weightKg = 100.0, reps = 5),
            set(weightKg = 120.0, reps = 3),
            set(weightKg = null, reps = 8),
        )
        val best = OneRepMaxCalculator.findBestOneRepMax(sets, OneRepMaxFormula.EPLEY)!!
        val from120x3 = OneRepMaxCalculator.calculate(120.0, 3, OneRepMaxFormula.EPLEY)!!
        assertEquals(from120x3, best)
    }

    @Test
    fun findBestOneRepMax_empty_returns_null() {
        assertNull(OneRepMaxCalculator.findBestOneRepMax(emptyList(), OneRepMaxFormula.EPLEY))
    }

    @Test
    fun findBestOneRepMax_ignores_warmup_sets() {
        val warmup = RecordedSet(setType = SetType.Warmup, reps = 10, weightKg = 200.0)
        val sets = listOf(
            warmup,
            set(weightKg = 100.0, reps = 5),
        )
        val best = OneRepMaxCalculator.findBestOneRepMax(sets, OneRepMaxFormula.EPLEY)!!
        assertEquals(
            OneRepMaxCalculator.calculate(100.0, 5, OneRepMaxFormula.EPLEY)!!,
            best,
        )
    }

    @Test
    fun findBestOneRepMax_warmup_only_returns_null() {
        val sets = listOf(
            RecordedSet(setType = SetType.Warmup, reps = 10, weightKg = 200.0),
        )
        assertNull(OneRepMaxCalculator.findBestOneRepMax(sets, OneRepMaxFormula.EPLEY))
    }

    @Test
    fun findBestOneRepMax_counts_drop_and_failure_sets() {
        val sets = listOf(
            RecordedSet(setType = SetType.Failure, reps = 6, weightKg = 100.0),
            RecordedSet(setType = SetType.Drop, reps = 10, weightKg = 60.0),
        )
        val best = OneRepMaxCalculator.findBestOneRepMax(sets, OneRepMaxFormula.EPLEY)!!
        assertEquals(
            OneRepMaxCalculator.calculate(100.0, 6, OneRepMaxFormula.EPLEY)!!,
            best,
        )
    }

    private fun set(weightKg: Double?, reps: Int) = RecordedSet(
        setType = SetType.Normal,
        reps = reps,
        weightKg = weightKg,
    )

    private fun Double.powApprox(): Double = pow(0.10)
}
