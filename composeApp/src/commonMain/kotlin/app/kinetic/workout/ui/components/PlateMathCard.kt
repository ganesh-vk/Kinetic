package app.kinetic.workout.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PlateMathCalculator
import kotlin.math.abs

@Composable
fun PlateMathCard(
    targetWeightKg: Double,
    barWeightKg: Double,
    denominations: List<Double>,
    weightUnit: WeightUnit,
    modifier: Modifier = Modifier,
) {
    val availableDenominations = remember(denominations, weightUnit) {
        PlateMathCalculator.denominationsKgFor(denominations, weightUnit)
    }
    val unitBarWeightKg = remember(barWeightKg, weightUnit) {
        PlateMathCalculator.barWeightKgFor(barWeightKg, weightUnit)
    }
    val loading = remember(targetWeightKg, unitBarWeightKg, availableDenominations) {
        PlateMathCalculator.calculate(
            targetWeightKg = targetWeightKg,
            barWeightKg = unitBarWeightKg,
            denominations = availableDenominations,
        )
    }

    KineticCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Plate loading",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Target ${targetWeightKg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            PlateLine(
                label = "Bar",
                value = "${loading.barWeightKg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}",
            )

            if (loading.platesPerSide.isEmpty()) {
                Text(
                    text = "No plates per side",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                loading.platesPerSide.forEach { plate ->
                    PlateLine(
                        label = "${plate.countPerSide} x ${plate.weightKg.kgToDisplay(weightUnit)} per side",
                        value = "${(plate.weightKg * plate.countPerSide * 2).kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}",
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            PlateLine(
                label = "Total loaded",
                value = "${loading.totalWeightKg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}",
                emphasized = true,
            )

            if (!loading.isExact) {
                val message = if (targetWeightKg < unitBarWeightKg) {
                    "Target is below the selected bar weight."
                } else {
                    "Cannot hit exact target; off by ${abs(loading.remainderKg).kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}."
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun PlateLine(
    label: String,
    value: String,
    emphasized: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
            color = if (emphasized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
        )
    }
}

fun Exercise.usesLoadableBar(): Boolean = equipment.any {
    it == Equipment.BARBELL || it == Equipment.EZ_BAR || it == Equipment.SMITH_MACHINE
}
