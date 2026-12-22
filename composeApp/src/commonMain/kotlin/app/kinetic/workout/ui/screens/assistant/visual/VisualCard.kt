package app.kinetic.workout.ui.screens.assistant.visual

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.visual.ParagraphStyle
import app.kinetic.workout.assistant.visual.RecordItem
import app.kinetic.workout.assistant.visual.Visual
import app.kinetic.workout.assistant.visual.VisualAction
import app.kinetic.workout.assistant.visual.VisualBlock
import app.kinetic.workout.presentation.PersonalRecord
import app.kinetic.workout.ui.components.PRRecordTile
import app.kinetic.workout.ui.screens.data.components.DataSection
import app.kinetic.workout.ui.screens.data.components.DataVisualStyle
import kotlinx.coroutines.launch

private const val MIN_CELL_WIDTH = 112
private const val GAP = 8

/** What visuals can ask of the app. [onAction] returns why nothing happened, or null when it did. */
class VisualHandlers(
    val onAction: suspend (VisualAction) -> String?,
    val onOpenExercise: (exerciseId: String) -> Unit,
)

/** One `show` result as a card. [canSend] is false while a reply is running, when a follow-up would be ignored. */
@Composable
internal fun VisualCard(visual: Visual, canSend: Boolean, handlers: VisualHandlers, modifier: Modifier = Modifier) {
    // List positions are reused between chats; slider values and messages belong to this visual only.
    key(visual) {
        val only = visual.rows.singleOrNull()?.singleOrNull()
        if (only is VisualBlock.Template || only is VisualBlock.Routine) {
            // These cards carry their own name, so a section title would only repeat it.
            Box(modifier) { Block(only, canSend, handlers) }
        } else {
            DataSection(title = visual.title, modifier = modifier) {
                visual.rows.forEach { row ->
                    if (row.size == 1) Block(row.single(), canSend, handlers) else BlockRow(row, canSend, handlers)
                }
            }
        }
    }
}

/** Equal columns that wrap once they would be too narrow for the text size. */
@Composable
private fun BlockRow(blocks: List<VisualBlock>, canSend: Boolean, handlers: VisualHandlers) {
    val cellWidth = MIN_CELL_WIDTH.dp * LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + GAP.dp) / (cellWidth + GAP.dp)).toInt().coerceIn(1, blocks.size)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            blocks.chunked(columns).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                    line.forEach { block -> Box(Modifier.weight(1f)) { Block(block, canSend, handlers) } }
                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Block(block: VisualBlock, canSend: Boolean, handlers: VisualHandlers) {
    when (block) {
        is VisualBlock.Paragraph -> ParagraphBlock(block)
        is VisualBlock.Stat -> StatBlock(block)
        is VisualBlock.Progress -> ProgressBlock(block)
        is VisualBlock.Button -> ActionButton(block, enabled = canSend || block.action !is VisualAction.Send, onAction = handlers.onAction)
        is VisualBlock.OneRepMax -> OneRepMaxCalculatorBlock(block)
        is VisualBlock.Plates -> PlatesCalculatorBlock(block)
        is VisualBlock.Chart -> ChartBlock(block)
        is VisualBlock.Muscles -> MusclesBlock(block)
        is VisualBlock.Balance -> BalanceBlock(block)
        is VisualBlock.Calendar -> CalendarBlock(block)
        is VisualBlock.Records -> RecordsBlock(block, handlers.onOpenExercise)
        is VisualBlock.Template -> LinkCard(
            title = block.name,
            lines = block.exercises.map { it.name to it.target },
            openLabel = "Open template",
            action = VisualAction.OpenTemplate(block.id),
            onAction = handlers.onAction,
        )
        is VisualBlock.Routine -> LinkCard(
            title = block.name,
            lines = block.templates.map { it to "" },
            openLabel = "Open routine",
            action = VisualAction.OpenRoutine(block.id),
            onAction = handlers.onAction,
        )
        is VisualBlock.Drawing -> DrawingBlock(block)
    }
}

@Composable
private fun ParagraphBlock(block: VisualBlock.Paragraph) {
    val heading = block.style == ParagraphStyle.Heading
    Text(
        text = block.text,
        style = when (block.style) {
            ParagraphStyle.Heading -> MaterialTheme.typography.titleSmall
            ParagraphStyle.Body -> MaterialTheme.typography.bodyMedium
            ParagraphStyle.Caption -> MaterialTheme.typography.bodySmall
        },
        color = if (block.style == ParagraphStyle.Caption) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = if (heading) Modifier.semantics { heading() } else Modifier,
    )
}

@Composable
private fun StatBlock(block: VisualBlock.Stat) {
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BlockLabel(block.label)
        Text(block.value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        // Neutral colour: the app can't tell whether a change up is good, e.g. for bodyweight.
        block.delta?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun ProgressBlock(block: VisualBlock.Progress) {
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LabelledValue(block.label, block.value.orEmpty())
        LinearProgressIndicator(
            progress = { block.fraction },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = DataVisualStyle.track,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun ActionButton(block: VisualBlock.Button, enabled: Boolean, onAction: suspend (VisualAction) -> String?) {
    val runner = rememberActionRunner(onAction)
    val content: @Composable () -> Unit = { Text(block.label, textAlign = TextAlign.Center) }
    val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    Column {
        if (block.action is VisualAction.StartTemplate) {
            Button({ runner.run(block.action) }, modifier, enabled && !runner.busy, MaterialTheme.shapes.small) { content() }
        } else {
            FilledTonalButton({ runner.run(block.action) }, modifier, enabled && !runner.busy, MaterialTheme.shapes.small) { content() }
        }
        RefusalText(runner.refusal)
    }
}

/** A template or routine as it was when shown; opening it checks that it still exists. */
@Composable
private fun LinkCard(
    title: String,
    lines: List<Pair<String, String>>,
    openLabel: String,
    action: VisualAction,
    onAction: suspend (VisualAction) -> String?,
) {
    val runner = rememberActionRunner(onAction)
    Column {
        Surface(
            onClick = { runner.run(action) },
            enabled = !runner.busy,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                lines.forEach { (name, detail) -> LabelledValue(name, detail) }
                Text(openLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        RefusalText(runner.refusal)
    }
}

@Composable
private fun RecordsBlock(block: VisualBlock.Records, onOpenExercise: (String) -> Unit) {
    val records = remember(block) { block.records.map(RecordItem::toPersonalRecord) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
        records.forEach { record -> PRRecordTile(record, block.unit, onClick = { onOpenExercise(record.exerciseId) }) }
    }
}

private fun RecordItem.toPersonalRecord() = PersonalRecord(
    exerciseId = exerciseId,
    exerciseName = exerciseName,
    weightKg = weightKg,
    reps = reps,
    date = date,
    dimensions = setOf(dimension),
    estimatedOneRepMaxKg = oneRepMaxKg,
    setVolumeKg = volumeKg,
)

@Composable
internal fun BlockLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun LabelledValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(GAP.dp))
            Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Gives a canvas one spoken description in place of its parts. */
internal fun Modifier.described(description: String): Modifier = clearAndSetSemantics {
    contentDescription = description
    role = Role.Image
}

@Composable
private fun RefusalText(message: String?) {
    if (message == null) return
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

private class ActionRunner(private val launch: (suspend () -> Unit) -> Unit, private val onAction: suspend (VisualAction) -> String?) {
    /** Ignores further taps until the first one finishes. */
    var busy by mutableStateOf(false)
        private set
    var refusal by mutableStateOf<String?>(null)
        private set

    fun run(action: VisualAction) {
        if (busy) return
        busy = true
        refusal = null
        launch {
            try {
                refusal = onAction(action)
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun rememberActionRunner(onAction: suspend (VisualAction) -> String?): ActionRunner {
    val scope = rememberCoroutineScope()
    return remember(onAction) { ActionRunner({ block -> scope.launch { block() } }, onAction) }
}
