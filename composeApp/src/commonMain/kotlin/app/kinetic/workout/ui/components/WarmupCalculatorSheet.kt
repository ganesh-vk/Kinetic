package app.kinetic.workout.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.WarmupPlan
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
fun WarmupCalculatorAction(
    plan: WarmupPlan?,
    hasExistingSets: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (hasExistingSets) return
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        TextButton(
            onClick = onClick,
            enabled = plan != null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        ) {
            Text("Suggest warm-up sets", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WarmupCalculatorSheet(
    plan: WarmupPlan,
    weightUnit: WeightUnit,
    hasExistingWarmups: Boolean,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
) {
    val referenceDate = plan.reference.startedAt
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .date
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Warm-up sets", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                text = "Last session · $referenceDate · " +
                    "${plan.reference.loadKg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)} × ${plan.reference.reps}",
                style = MaterialTheme.typography.bodyMedium,
            )
            plan.suggestions.forEach { suggestion ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${suggestion.percentage}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("${suggestion.weightKg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)} × ${suggestion.reps}")
                }
            }
            if (hasExistingWarmups) {
                Text(
                    "Warm-up sets already added.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(
                onClick = onApply,
                enabled = !hasExistingWarmups,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            ) {
                Text("Add warm-up sets", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
