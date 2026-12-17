package app.kinetic.workout.core.display

import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.model.Exercise
import kotlin.math.roundToLong

private const val CM_PER_INCH = 2.54

private const val KG_TO_LBS = 2.20462
private const val WEIGHT_DISPLAY_DECIMAL_SCALE = 100.0

fun Double.kgToDisplay(weightUnit: WeightUnit): String {
    val converted = if (weightUnit == WeightUnit.LBS) this * KG_TO_LBS else this
    val rounded = (converted * WEIGHT_DISPLAY_DECIMAL_SCALE).roundToLong() / WEIGHT_DISPLAY_DECIMAL_SCALE
    return if (rounded == rounded.toLong().toDouble())
        rounded.toLong().toString()
    else
        rounded.toString()
}

fun Double.displayWeightToKg(weightUnit: WeightUnit): Double =
    if (weightUnit == WeightUnit.LBS) this / KG_TO_LBS else this

fun convertDisplayedWeight(displayed: String, from: WeightUnit, to: WeightUnit): String {
    if (from == to) return displayed
    val value = displayed.toDoubleOrNull() ?: return displayed
    val converted = value.displayWeightToKg(from).let { kilograms ->
        if (to == WeightUnit.LBS) kilograms * KG_TO_LBS else kilograms
    }
    val rounded = (converted * WEIGHT_DISPLAY_DECIMAL_SCALE).roundToLong() / WEIGHT_DISPLAY_DECIMAL_SCALE
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

fun WeightUnit.opposite(): WeightUnit = when (this) {
    WeightUnit.KG -> WeightUnit.LBS
    WeightUnit.LBS -> WeightUnit.KG
}

fun weightUnitLabel(weightUnit: WeightUnit): String =
    if (weightUnit == WeightUnit.LBS) "LBS" else "KG"

/** Resolves an exercise's persisted override, falling back to the global preference. */
fun Exercise.effectiveWeightUnit(globalUnit: WeightUnit): WeightUnit =
    weightUnitOverride ?: globalUnit

fun Double.cmToDisplayHeight(heightUnit: HeightUnit): Double =
    if (heightUnit == HeightUnit.IN) this / CM_PER_INCH else this

fun Double.displayHeightToCm(heightUnit: HeightUnit): Double =
    if (heightUnit == HeightUnit.IN) this * CM_PER_INCH else this

fun heightUnitLabel(heightUnit: HeightUnit): String =
    if (heightUnit == HeightUnit.IN) "IN" else "CM"
