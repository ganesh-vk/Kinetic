package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.ApprovalKind
import app.kinetic.workout.assistant.ApprovalRow
import app.kinetic.workout.assistant.ApprovalSection
import app.kinetic.workout.assistant.ToolApproval
import app.kinetic.workout.ui.components.DecisionButtons
import app.kinetic.workout.ui.components.DeletedItem
import app.kinetic.workout.ui.components.KineticCard
import kotlinx.coroutines.delay

/** Buttons ignore taps this long, so the second tap of a double tap can't answer a card that just replaced another. */
private const val ARM_DELAY_MS = 500L

/** A write waiting for the user. Everything but the buttons scrolls, so they stay reachable at any size. */
@Composable
internal fun ApprovalCard(
    approval: ToolApproval,
    onApprove: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val destructive = approval.kind == ApprovalKind.Destructive
    val routine = approval.routine
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(ARM_DELAY_MS)
        armed = true
    }
    val scroll = rememberScrollState()
    KineticCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)) {
            Column(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (destructive) {
                    Text(
                        text = "${approval.title}?",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    val effects = approval.preview.flatMap { it.rows }.joinToString(" · ") { it.label }
                    DeletedItem(approval.summary, effects.ifEmpty { null })
                } else if (routine != null) {
                    RoutineApprovalContent(approval.title, approval.summary, routine)
                } else {
                    Column(modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                        approval.title?.let { title ->
                            Text(text = title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(text = approval.summary, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    approval.preview.forEach { section -> PreviewSection(section) }
                }
            }
            if (routine != null) {
                HorizontalDivider(color = if (scroll.canScrollForward) MaterialTheme.colorScheme.outlineVariant else Color.Transparent)
            }
            DecisionButtons(
                confirmLabel = if (destructive) "Delete" else "Approve",
                dismissLabel = "Decline",
                onConfirm = onApprove,
                onDismiss = onDecline,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                destructive = destructive,
                confirmEnabled = armed,
                dismissEnabled = armed,
            )
        }
    }
}

@Composable
private fun PreviewSection(section: ApprovalSection) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        section.rows.forEach { row -> PreviewRow(row) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewRow(row: ApprovalRow) {
    val detail = row.detail ?: "None"
    val spoken = when {
        row.before != null -> "${row.label}: from ${row.before} to $detail"
        row.detail != null -> "${row.label}: $detail"
        else -> row.label
    }
    val value = row.before?.let { "$it → $detail" } ?: row.detail
    FlowRow(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = row.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(end = 16.dp),
        )
        value?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
