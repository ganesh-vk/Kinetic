@file:OptIn(ExperimentalComposeUiApi::class)

package app.kinetic.workout.ui.screens.workout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.presentation.workout.ExerciseComparison
import app.kinetic.workout.presentation.workout.SummaryPersonalRecord
import app.kinetic.workout.presentation.workout.WorkoutSummaryScreenModel
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.KineticTopAppBar
import app.kinetic.workout.ui.components.SectionHeader
import app.kinetic.workout.ui.components.KineticTextFieldDefaults
import app.kinetic.workout.ui.components.formatRecordDate
import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.paletteColor
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Bookmark_add
import com.composables.icons.materialsymbols.outlined.Edit_note
import com.composables.icons.materialsymbols.outlinedfilled.Check
import com.composables.icons.materialsymbols.outlinedfilled.Trophy
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun WorkoutSummaryScreen(
    screenModel: WorkoutSummaryScreenModel,
    sessionId: String,
    onBack: () -> Unit = {},
    onConfirm: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()
    var showTemplateDialog by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf("") }
    var showNotes by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(sessionId) {
        screenModel.loadSummary(sessionId)
    }

    BackHandler {
        if (!state.isSaving) screenModel.confirmAndSave(onBack)
    }

    if (showTemplateDialog) {
        AlertDialog(
            onDismissRequest = { showTemplateDialog = false },
            title = { Text("Save as template") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = templateName,
                        onValueChange = { templateName = it },
                        placeholder = { Text("Template name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = KineticTextFieldDefaults.shape,
                        colors = KineticTextFieldDefaults.dialogColors(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        screenModel.saveAsTemplate(templateName)
                        showTemplateDialog = false
                    },
                    enabled = templateName.isNotBlank() && !state.isSaving,
                ) {
                    Text("Save template")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTemplateDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (state.isLoading) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        KineticTopAppBar(
            title = "",
            onBack = {
                if (!state.isSaving) screenModel.confirmAndSave(onBack)
            },
            actions = {
                IconButton(onClick = { showNotes = !showNotes }) {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Edit_note,
                        contentDescription = "Notes",
                        tint = if (state.workoutNotes.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            },
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "hero") { SummaryHero(state.sessionName, state.completedAt, state.durationSeconds, state.isDeload) }

            item(key = "stats") {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatTile(
                        label = "Volume",
                        value = state.totalVolume.kgToDisplay(state.weightUnit),
                        unit = weightUnitLabel(state.weightUnit),
                        delta = state.volumeChangePercent?.let(::percentDelta)
                            ?: state.volumeChangeKg?.let { signedWeight(it, state.weightUnit) },
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Sets",
                        value = state.completedSets.toString(),
                        unit = null,
                        delta = null,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "PRs",
                        value = state.personalRecordsHit.toString(),
                        unit = null,
                        delta = null,
                        accent = if (state.personalRecordsHit > 0) paletteColor(PaletteSlot.Yellow) else null,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (showNotes || state.workoutNotes.isNotBlank()) {
                item(key = "notes") {
                    TextField(
                        value = state.workoutNotes,
                        onValueChange = screenModel::updateNotes,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        placeholder = { Text("Add notes") },
                        minLines = 2,
                        maxLines = 5,
                        shape = KineticTextFieldDefaults.shape,
                        colors = KineticTextFieldDefaults.colors(),
                    )
                }
            }

            if (state.personalRecords.isNotEmpty()) {
                item(key = "records") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(title = "Personal records")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                items = state.personalRecords,
                                key = { index, record -> "$index:${record.exerciseName}" },
                            ) { _, record -> RecordCard(record) }
                        }
                    }
                }
            }

            if (state.exerciseComparisons.isNotEmpty()) {
                item(key = "exercises") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "Exercises",
                            trailing = state.previousWorkoutAt?.let { "vs ${formatRecordDate(it, short = true)}" },
                        )
                        KineticCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Column {
                                state.exerciseComparisons.forEachIndexed { index, comparison ->
                                    ExerciseRow(comparison, showDelta = state.previousWorkoutName != null)
                                    if (index < state.exerciseComparisons.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            state.message?.let { message ->
                item(key = "message") {
                    Text(
                        text = message,
                        color = if (state.isTemplateSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = {
                    templateName = state.sessionName
                    showTemplateDialog = true
                },
                enabled = !state.isSaving && !state.isTemplateSaved,
                modifier = Modifier.size(56.dp),
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Bookmark_add,
                    contentDescription = if (state.isTemplateSaved) "Template saved" else "Save as template",
                )
            }
            Button(
                onClick = { screenModel.confirmAndSave(onConfirm) },
                enabled = !state.isSaving,
                modifier = Modifier.weight(1f).height(56.dp),
                shape = CircleShape,
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text("Done", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun SummaryHero(name: String, completedAt: kotlinx.datetime.Instant?, durationSeconds: Long, isDeload: Boolean) {
    val complete = paletteColor(PaletteSlot.Green)
    val scale = remember { Animatable(HERO_START_SCALE) }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .scale(scale.value)
                .clip(CircleShape)
                .background(complete.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.size(60.dp).clip(CircleShape).background(complete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MaterialSymbols.OutlinedFilled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Workout complete",
            style = MaterialTheme.typography.labelLarge,
            color = complete,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = listOfNotNull(completedAt?.let { formatRecordDate(it) }, formatDuration(durationSeconds)).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isDeload) {
            val tertiary = MaterialTheme.colorScheme.tertiary
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Deload",
                modifier = Modifier
                    .clip(CircleShape)
                    .background(tertiary.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = tertiary,
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    unit: String?,
    delta: String?,
    modifier: Modifier = Modifier,
    accent: Color? = null,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(20.dp))
            .background(accent?.copy(alpha = 0.12f) ?: MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent ?: MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (unit != null) {
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        if (delta != null) DeltaPill(delta)
    }
}

@Composable
private fun DeltaPill(text: String) {
    val color = deltaColor(text)
    Text(
        text = text,
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = color,
        maxLines = 1,
    )
}

@Composable
private fun RecordCard(record: SummaryPersonalRecord) {
    val trophy = paletteColor(PaletteSlot.Yellow)
    val unit = weightUnitLabel(record.weightUnit)
    // Headline the most intuitive record this set broke.
    val (label, figureKg) = when {
        PersonalRecordDimension.WEIGHT in record.dimensions -> "Heaviest" to record.weightKg
        PersonalRecordDimension.ESTIMATED_ONE_REP_MAX in record.dimensions && record.estimatedOneRepMaxKg != null ->
            "Est. 1RM" to record.estimatedOneRepMaxKg
        else -> "Set volume" to record.setVolumeKg
    }
    Column(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(trophy.copy(alpha = 0.16f))
                .padding(start = 6.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(MaterialSymbols.OutlinedFilled.Trophy, contentDescription = null, tint = trophy, modifier = Modifier.size(14.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${figureKg.kgToDisplay(record.weightUnit)} $unit",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = record.exerciseName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${record.weightKg.kgToDisplay(record.weightUnit)} $unit × ${record.reps}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun ExerciseRow(comparison: ExerciseComparison, showDelta: Boolean) {
    val weightUnit = comparison.weightUnit
    val volumeDelta = comparison.previousVolumeKg?.let { comparison.currentVolumeKg - it }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = comparison.exerciseName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val best = comparison.currentBestWeightKg?.let { "${formatWeight(it, weightUnit)} × ${comparison.currentBestReps ?: 0}" }
            Text(
                text = listOfNotNull("${comparison.currentSets} ${if (comparison.currentSets == 1) "set" else "sets"}", best).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showDelta) {
            DeltaPill(
                when {
                    volumeDelta == null -> "New"
                    abs(volumeDelta) < VOLUME_EPSILON_KG -> "Same"
                    else -> signedWeight(volumeDelta, weightUnit)
                },
            )
        }
    }
}

private const val VOLUME_EPSILON_KG = 0.05
private const val HERO_START_SCALE = 0.4f

@Composable
private fun deltaColor(value: String): Color = when {
    value.startsWith("+") -> paletteColor(PaletteSlot.Green)
    value.startsWith("−") || value.startsWith("-") -> MaterialTheme.colorScheme.error
    value == "New" -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun formatWeight(weightKg: Double, unit: WeightUnit): String {
    return "${weightKg.kgToDisplay(unit)} ${weightUnitLabel(unit)}"
}

private fun signedWeight(deltaKg: Double, unit: WeightUnit): String =
    "${if (deltaKg >= 0) "+" else "−"}${formatWeight(abs(deltaKg), unit)}"

private fun percentDelta(percent: Double): String {
    val rounded = percent.roundToInt()
    return when {
        rounded > 0 -> "+$rounded%"
        rounded < 0 -> "−${abs(rounded)}%"
        else -> "Same"
    }
}

private fun formatDuration(seconds: Long): String {
    return app.kinetic.workout.presentation.workout.formatWorkoutDuration(seconds)
}
