package app.kinetic.workout.ui.screens.assistant.visual

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.visual.VisualBlock
import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.toFixedDecimals
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.OneRepMaxCalculator
import app.kinetic.workout.ui.components.PlateMathCard
import app.kinetic.workout.ui.screens.data.components.DataVisualStyle
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val MAX_SLIDER_REPS = 20
private const val KG_STEP = 2.5
private const val LB_STEP = 5.0
private const val MIN_SLIDER_KG = 200.0
private const val MIN_SLIDER_LB = 440.0

@Composable
internal fun OneRepMaxCalculatorBlock(block: VisualBlock.OneRepMax) {
    var weightKg by rememberSaveable { mutableStateOf(block.weightKg) }
    var reps by rememberSaveable { mutableIntStateOf(block.reps) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        WeightSlider(weightKg, block.weightKg, block.unit) { weightKg = it }
        ValueSlider("Reps", reps.toString(), reps.toFloat(), 1f..maxOf(MAX_SLIDER_REPS, block.reps).toFloat()) { reps = it.roundToInt() }
        val estimate = OneRepMaxCalculator.calculate(weightKg, reps, block.formula)
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            BlockLabel("Estimated one-rep max")
            Text(
                text = estimate?.let { "${it.kgToDisplay(block.unit).toDouble().toFixedDecimals(1)} ${weightUnitLabel(block.unit).lowercase()}" } ?: "—",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
internal fun PlatesCalculatorBlock(block: VisualBlock.Plates) {
    var weightKg by rememberSaveable { mutableStateOf(block.weightKg) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WeightSlider(weightKg, block.weightKg, block.unit) { weightKg = it }
        PlateMathCard(weightKg, block.barKg, block.platesKg, block.unit)
    }
}

/** Slides in plate-sized steps; the starting weight is kept exactly until the user moves it. */
@Composable
private fun WeightSlider(weightKg: Double, startKg: Double, unit: WeightUnit, onChange: (Double) -> Unit) {
    val step = if (unit == WeightUnit.LBS) LB_STEP else KG_STEP
    val start = startKg.kgToDisplay(unit).toDouble()
    val max = maxOf(if (unit == WeightUnit.LBS) MIN_SLIDER_LB else MIN_SLIDER_KG, ceil(start * 2 / step) * step)
    ValueSlider("Weight", weightText(weightKg, unit), weightKg.kgToDisplay(unit).toFloat(), step.toFloat()..max.toFloat()) { value ->
        onChange(((value / step).roundToInt() * step).displayWeightToKg(unit))
    }
}

@Composable
private fun ValueSlider(label: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        LabelledValue(label, valueText)
        Slider(
            value = value.coerceIn(range),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(inactiveTrackColor = DataVisualStyle.track),
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = valueText
            },
        )
    }
}

private fun weightText(kg: Double, unit: WeightUnit): String = "${kg.kgToDisplay(unit)} ${weightUnitLabel(unit).lowercase()}"
