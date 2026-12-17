package app.kinetic.workout.core.display

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class UnitDisplayTest {

    @Test
    fun kgToDisplay_returns_same_value_for_kg() {
        assertEquals("0", 0.0.kgToDisplay(WeightUnit.KG))
        assertEquals("100", 100.0.kgToDisplay(WeightUnit.KG))
        assertEquals("25", 25.0.kgToDisplay(WeightUnit.KG))
        assertEquals("1", 1.0.kgToDisplay(WeightUnit.KG))
    }

    @Test
    fun kgToDisplay_rounds_to_at_most_two_decimals_for_kg() {
        assertEquals("100.2", 100.2.kgToDisplay(WeightUnit.KG))
        assertEquals("100.6", 100.6.kgToDisplay(WeightUnit.KG))
        assertEquals("100.5", 100.5.kgToDisplay(WeightUnit.KG))
        assertEquals("100.13", 100.126.kgToDisplay(WeightUnit.KG))
    }

    @Test
    fun kgToDisplay_converts_to_lbs() {
        assertEquals("220.46", 100.0.kgToDisplay(WeightUnit.LBS))
        assertEquals("0", 0.0.kgToDisplay(WeightUnit.LBS))
        assertEquals("11.02", 5.0.kgToDisplay(WeightUnit.LBS))
    }

    @Test
    fun displayWeightToKg_converts_lbs_input_to_storage_kg() {
        assertEquals(100.0, 100.0.displayWeightToKg(WeightUnit.KG))
        assertEquals(100.0, 220.462.displayWeightToKg(WeightUnit.LBS), 0.0001)
    }

    @Test
    fun convertDisplayedWeight_converts_between_units() {
        assertEquals("220.46", convertDisplayedWeight("100", WeightUnit.KG, WeightUnit.LBS))
        assertEquals("100.02", convertDisplayedWeight("220.5", WeightUnit.LBS, WeightUnit.KG))
        assertEquals("132.28", convertDisplayedWeight("60", WeightUnit.KG, WeightUnit.LBS))
        assertEquals("0", convertDisplayedWeight("0", WeightUnit.KG, WeightUnit.LBS))
    }

    @Test
    fun convertDisplayedWeight_preserves_invalid_blank_and_same_unit_entries() {
        assertEquals("", convertDisplayedWeight("", WeightUnit.KG, WeightUnit.LBS))
        assertEquals("abc", convertDisplayedWeight("abc", WeightUnit.KG, WeightUnit.LBS))
        assertEquals("100", convertDisplayedWeight("100", WeightUnit.LBS, WeightUnit.LBS))
    }

    @Test
    fun convertDisplayedWeight_uses_at_most_two_decimal_places_without_trailing_zeroes() {
        assertEquals("0.44", convertDisplayedWeight("0.2", WeightUnit.KG, WeightUnit.LBS))
        assertEquals("1", convertDisplayedWeight("2.20462", WeightUnit.LBS, WeightUnit.KG))
        assertEquals("22.05", convertDisplayedWeight("10", WeightUnit.KG, WeightUnit.LBS))
    }

    @Test
    fun exercise_unit_override_inherits_global_when_absent() {
        val exercise = Exercise(id = "bench", name = "Bench")
        assertEquals(WeightUnit.LBS, exercise.effectiveWeightUnit(WeightUnit.LBS))
        assertEquals(
            WeightUnit.KG,
            exercise.copy(weightUnitOverride = WeightUnit.KG).effectiveWeightUnit(WeightUnit.LBS),
        )
    }
}
