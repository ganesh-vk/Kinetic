package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.ApprovalKind
import app.kinetic.workout.assistant.ApprovalRow
import app.kinetic.workout.assistant.ApprovalSection
import app.kinetic.workout.assistant.ToolApproval
import app.kinetic.workout.ui.components.KineticCard
import kotlinx.coroutines.delay

/** Buttons ignore taps this long, so the second tap of a double tap can't answer a card that just replaced another. */
private const val ARM_DELAY_MS = 500L

/** A write waiting for the user. Everything but the buttons scrolls, so they stay reachable at any size. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ApprovalCard(
    approval: ToolApproval,
    onApprove: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(ARM_DELAY_MS)
        armed = true
    }
    KineticCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Column(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    approval.title?.let { title ->
                        Text(text = title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = approval.summary,
                        style = if (approval.title == null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                approval.preview.forEach { section -> PreviewSection(section) }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDecline, enabled = armed, modifier = Modifier.heightIn(min = 48.dp)) { Text("Decline") }
                if (approval.kind == ApprovalKind.Destructive) {
                    Button(
                        onClick = onApprove,
                        enabled = armed,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) { Text("Delete") }
                } else {
                    Button(onClick = onApprove, enabled = armed, modifier = Modifier.heightIn(min = 48.dp)) { Text("Approve") }
                }
            }
        }
    }
}

@Composable
private fun PreviewSection(section: ApprovalSection) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        section.heading?.let { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }
        section.rows.forEach { row -> PreviewRow(row) }
    }
}

@Composable
private fun PreviewRow(row: ApprovalRow) {
    val detail = row.detail ?: "None"
    val spoken = when {
        row.before != null -> "${row.label}: from ${row.before} to $detail"
        row.detail != null -> "${row.label}: $detail"
        else -> row.label
    }
    Column(modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }) {
        Text(text = row.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        val change = row.before?.let { "$it → $detail" } ?: row.detail
        change?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
