package app.kinetic.workout.domain.stats

import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlateMathCalculatorTest {

    private val standardPlates = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)

    @Test
    fun empty_bar_only_when_target_equals_bar() {
        val result = PlateMathCalculator.calculate(20.0, barWeightKg = 20.0, denominations = standardPlates)

        assertTrue(result.isExact)
        assertTrue(result.platesPerSide.isEmpty())
        assertEquals(20.0, result.totalWeightKg)
    }

    @Test
    fun standard_100kg_with_20kg_bar() {
        // 40kg per side → 25 + 15
        val result = PlateMathCalculator.calculate(100.0, barWeightKg = 20.0, denominations = standardPlates)

        assertTrue(result.isExact)
        assertEquals(100.0, result.totalWeightKg)
        assertEquals(
            listOf(
                PlateMathCalculator.PlateCount(25.0, 1),
                PlateMathCalculator.PlateCount(15.0, 1),
            ),
            result.platesPerSide,
        )
    }

    @Test
    fun uses_multiple_same_denomination() {
        // 140kg → 60kg/side → 2×25 + 10
        val result = PlateMathCalculator.calculate(140.0, barWeightKg = 20.0, denominations = standardPlates)

        assertTrue(result.isExact)
        assertEquals(
            listOf(
                PlateMathCalculator.PlateCount(25.0, 2),
                PlateMathCalculator.PlateCount(10.0, 1),
            ),
            result.platesPerSide,
        )
    }

    @Test
    fun target_below_bar_is_invalid() {
        val result = PlateMathCalculator.calculate(15.0, barWeightKg = 20.0, denominations = standardPlates)

        assertFalse(result.isExact)
        assertTrue(result.platesPerSide.isEmpty())
        assertEquals(20.0, result.totalWeightKg)
    }

    @Test
    fun inexact_when_plates_cannot_hit_target() {
        val result = PlateMathCalculator.calculate(
            targetWeightKg = 21.1,
            barWeightKg = 20.0,
            denominations = listOf(2.5),
        )

        // 0.55 per side not achievable with 2.5
        assertFalse(result.isExact)
        assertTrue(result.platesPerSide.isEmpty())
        assertEquals(20.0, result.totalWeightKg)
    }

    @Test
    fun fractional_plates() {
        // 97.5 → 38.75/side → 25 + 10 + 2.5 + 1.25
        val result = PlateMathCalculator.calculate(97.5, barWeightKg = 20.0, denominations = standardPlates)

        assertTrue(result.isExact)
        assertEquals(97.5, result.totalWeightKg)
        assertEquals(
            listOf(
                PlateMathCalculator.PlateCount(25.0, 1),
                PlateMathCalculator.PlateCount(10.0, 1),
                PlateMathCalculator.PlateCount(2.5, 1),
                PlateMathCalculator.PlateCount(1.25, 1),
            ),
            result.platesPerSide,
        )
    }

    @Test
    fun respects_custom_denominations_only() {
        val result = PlateMathCalculator.calculate(
            targetWeightKg = 60.0,
            barWeightKg = 20.0,
            denominations = listOf(10.0),
        )

        assertTrue(result.isExact)
        assertEquals(listOf(PlateMathCalculator.PlateCount(10.0, 2)), result.platesPerSide)
    }

    @Test
    fun pound_converted_weights_keep_plates_that_fit_exactly() {
        val pounds = { value: Double -> value.displayWeightToKg(WeightUnit.LBS) }
        // 135 lb on a 45 lb bar is one 45 lb plate per side; binary rounding must not drop it.
        val result = PlateMathCalculator.calculate(
            targetWeightKg = pounds(135.0),
            barWeightKg = pounds(45.0),
            denominations = listOf(45.0, 25.0, 10.0, 5.0, 2.5).map(pounds),
        )

        assertTrue(result.isExact)
        assertEquals(listOf(PlateMathCalculator.PlateCount(pounds(45.0), 1)), result.platesPerSide)
    }

    @Test
    fun pound_users_get_pound_plates_and_a_45_lb_bar() {
        val defaults = WorkoutPreferences()
        val result = PlateMathCalculator.calculate(
            targetWeightKg = 135.0.displayWeightToKg(WeightUnit.LBS),
            barWeightKg = PlateMathCalculator.barWeightKgFor(defaults.defaultBarWeightKg, WeightUnit.LBS),
            denominations = PlateMathCalculator.denominationsKgFor(defaults.defaultPlateDenominations, WeightUnit.LBS),
        )

        assertTrue(result.isExact)
        assertEquals("45", result.barWeightKg.kgToDisplay(WeightUnit.LBS))
        assertEquals(
            listOf("45" to 1),
            result.platesPerSide.map { it.weightKg.kgToDisplay(WeightUnit.LBS) to it.countPerSide },
        )
        assertEquals(
            listOf("45", "35", "25", "10", "5", "2.5"),
            PlateMathCalculator.denominationsKgFor(emptyList(), WeightUnit.LBS).map { it.kgToDisplay(WeightUnit.LBS) },
        )
    }

    @Test
    fun kilogram_users_and_custom_settings_keep_their_plates_and_bar() {
        val defaults = WorkoutPreferences()

        assertEquals(20.0, PlateMathCalculator.barWeightKgFor(defaults.defaultBarWeightKg, WeightUnit.KG))
        assertEquals(15.0, PlateMathCalculator.barWeightKgFor(15.0, WeightUnit.LBS))
        assertEquals(
            defaults.defaultPlateDenominations,
            PlateMathCalculator.denominationsKgFor(defaults.defaultPlateDenominations, WeightUnit.KG),
        )
        assertEquals(defaults.defaultPlateDenominations, PlateMathCalculator.denominationsKgFor(emptyList(), WeightUnit.KG))
        assertEquals(listOf(10.0, 5.0), PlateMathCalculator.denominationsKgFor(listOf(10.0, 5.0), WeightUnit.LBS))
    }
}
