package app.kinetic.workout.ui.screens.exercise

import app.kinetic.workout.core.display.toFixedDecimals
import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.paletteColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.exercise.ExerciseProgressionMetric
import app.kinetic.workout.presentation.exercise.ExerciseProgressionPoint
import app.kinetic.workout.presentation.exercise.ExerciseStatsScreenModel
import app.kinetic.workout.presentation.exercise.ExerciseStatsUiState
import app.kinetic.workout.presentation.exercise.ExerciseTab
import app.kinetic.workout.presentation.exercise.TimeRangeFilter
import app.kinetic.workout.presentation.exercise.formatExerciseDuration
import app.kinetic.workout.presentation.exercise.isWeightMetric
import app.kinetic.workout.presentation.exercise.progressionMetricsFor
import app.kinetic.workout.ui.components.EditExerciseSheet
import app.kinetic.workout.ui.components.ExerciseMuscleMap
import app.kinetic.workout.ui.components.ChoiceBottomSheet
import app.kinetic.workout.ui.components.ChoiceBottomSheetOption
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.KineticTopAppBar
import app.kinetic.workout.ui.components.PlateMathCard
import app.kinetic.workout.ui.components.SectionHeader
import app.kinetic.workout.ui.components.SparseDateAxis
import app.kinetic.workout.ui.components.dateFractions
import app.kinetic.workout.ui.components.chartPointSelection
import app.kinetic.workout.ui.components.lineChartCoordinates
import app.kinetic.workout.ui.components.sessionDateTicks
import app.kinetic.workout.ui.components.usesLoadableBar
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.composables.icons.materialsymbols.outlined.Edit
import com.composables.icons.materialsymbols.outlined.Info
import com.composables.icons.materialsymbols.outlined.Keyboard_arrow_down
import kotlin.math.abs
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.exercise_stats
import kinetic.composeapp.generated.resources.no_sessions_yet

private const val CHART_GRID_LINE_COUNT = 4
private const val CHART_GRID_DIVISIONS = 3f
private const val DENSE_SERIES_POINT_LIMIT = 24
private const val EQUAL_VALUE_UPPER_SCALE = 1.1
private const val CHART_RANGE_PADDING_FRACTION = 0.1
private const val MIN_CHART_VALUE_RANGE = 0.001

@Composable
fun ExerciseStatsScreen(
    screenModel: ExerciseStatsScreenModel,
    exerciseId: String,
    onBack: () -> Unit,
    onNavigateToHistoricWorkout: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()
    var showEditSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(exerciseId) {
        screenModel.loadStats(exerciseId)
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            screenModel.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            KineticTopAppBar(
                title = state.exercise?.name ?: stringResource(Res.string.exercise_stats),
                onBack = onBack,
                actions = {
                    if (state.exercise != null) {
                        IconButton(onClick = { showEditSheet = true }) {
                            Icon(
                                imageVector = MaterialSymbols.Outlined.Edit,
                                contentDescription = "Edit exercise",
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier.fillMaxSize(),
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            TabRow(
                selectedTabIndex = state.selectedTab.ordinal,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                divider = {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                    )
                },
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[state.selectedTab.ordinal]),
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
            ) {
                Tab(
                    selected = state.selectedTab == ExerciseTab.SUMMARY,
                    onClick = { screenModel.selectTab(ExerciseTab.SUMMARY) },
                    text = {
                        Text(
                            text = "Summary",
                            fontWeight = if (state.selectedTab == ExerciseTab.SUMMARY) FontWeight.SemiBold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                )
                Tab(
                    selected = state.selectedTab == ExerciseTab.HISTORY,
                    onClick = { screenModel.selectTab(ExerciseTab.HISTORY) },
                    text = {
                        Text(
                            text = "History",
                            fontWeight = if (state.selectedTab == ExerciseTab.HISTORY) FontWeight.SemiBold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                )
            }

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator()
                } else {
                    when (state.selectedTab) {
                        ExerciseTab.SUMMARY -> ExerciseSummaryContent(
                            state = state,
                            onSelectProgressionMetric = screenModel::selectProgressionMetric,
                            onSelectTimeRange = screenModel::selectTimeRange,
                            onSelectPointIndex = screenModel::selectPointIndex,
                        )
                        ExerciseTab.HISTORY -> ExerciseHistoryContent(
                            state = state,
                            onNavigateToHistoricWorkout = onNavigateToHistoricWorkout,
                        )
                    }
                }
            }
        }
    }

    if (showEditSheet && state.exercise != null) {
        val exerciseToEdit = state.exercise
        if (exerciseToEdit != null) {
            EditExerciseSheet(
                exercise = exerciseToEdit,
                onDismiss = { showEditSheet = false },
                onSaved = { updated ->
                    screenModel.updateExercise(updated) { showEditSheet = false }
                },
            )
        }
    }
}

private const val SECONDARY_MUSCLE_OPACITY = 0.5f

@Composable
private fun MuscleLabel(label: String, names: String, opacity: Float) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = opacity), RoundedCornerShape(4.dp)))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(names.lowercase().replace('_', ' ').replaceFirstChar(Char::titlecase), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ExerciseSummaryContent(
    state: ExerciseStatsUiState,
    onSelectProgressionMetric: (ExerciseProgressionMetric) -> Unit,
    onSelectTimeRange: (TimeRangeFilter) -> Unit,
    onSelectPointIndex: (Int) -> Unit,
) {
    val exercise = state.exercise ?: return
    var showInterpretation by remember { mutableStateOf(false) }

    if (showInterpretation) {
        AlertDialog(
            onDismissRequest = { showInterpretation = false },
            title = { Text(state.selectedProgressionMetric.label) },
            text = { Text(state.progressionInterpretation) },
            confirmButton = { TextButton(onClick = { showInterpretation = false }) { Text("Close") } },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                val primary = exercise.primaryMuscleGroup
                val secondary = exercise.secondaryMuscleGroups.filterNot { it == primary }.toSet()
                if (primary != null || secondary.isNotEmpty()) {
                    KineticCard(modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            ExerciseMuscleMap(primary, secondary, Modifier.weight(1f).height(148.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                primary?.let { MuscleLabel("Primary", it.name, 1f) }
                                if (secondary.isNotEmpty()) MuscleLabel("Secondary", secondary.joinToString { it.name }, SECONDARY_MUSCLE_OPACITY)
                            }
                        }
                    }
                }
                val tags = listOfNotNull(
                    if (exercise.trackingType == ExerciseTrackingType.DURATION) "Duration" else null,
                    exercise.equipment.firstOrNull()?.takeIf { it != Equipment.NONE }?.name?.lowercase()?.replace('_', ' ')?.replaceFirstChar(Char::titlecase),
                    exercise.category.name.lowercase().replaceFirstChar(Char::titlecase),
                    exercise.mechanicsType?.name?.lowercase()?.replaceFirstChar(Char::titlecase),
                )
                if (tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        tags.forEach { tag ->
                            TagChip(text = tag)
                        }
                    }
                }
            }
        }

        // 2. Progression Section: Readout + Time Range Dropdown + Chart + Metric Pills
        item(key = "progression") {
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                KineticCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        ChartHeaderRow(
                            state = state,
                            onSelectTimeRange = onSelectTimeRange,
                            onShowInterpretation = if (state.progressionInterpretation.isNotBlank()) {
                                { showInterpretation = true }
                            } else null,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        ExerciseProgressionChart(
                            points = state.progressionPoints,
                            metric = state.selectedProgressionMetric,
                            weightUnit = state.weightUnit,
                            selectedIndex = state.selectedPointIndex,
                            onSelectIndex = onSelectPointIndex,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        MetricSelectorRow(
                            trackingType = exercise.trackingType,
                            selectedMetric = state.selectedProgressionMetric,
                            onSelectMetric = onSelectProgressionMetric,
                        )
                    }
                }
            }
        }

        // 3. Personal Records
        item(key = "records-header") {
            SectionHeader(title = "Personal records")
        }
        item(key = "records-card") {
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                KineticCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (exercise.trackingType == ExerciseTrackingType.DURATION) {
                            PersonalRecordRow(
                                label = "Longest set",
                                value = state.longestSetDurationSeconds?.let(::formatExerciseDuration) ?: "—",
                            )
                            PersonalRecordRow(
                                label = "Total time",
                                value = if (state.totalDurationSeconds > 0) formatExerciseDuration(state.totalDurationSeconds) else "—",
                            )
                            PersonalRecordRow(
                                label = "Total sets",
                                value = state.totalSets.toString(),
                            )
                            PersonalRecordRow(
                                label = "Total sessions",
                                value = state.totalSessions.toString(),
                            )
                        } else {
                            val maxWeightText = state.personalRecord?.let {
                                "${it.weightKg.kgToDisplay(state.weightUnit)} ${weightUnitLabel(state.weightUnit)}"
                            } ?: "—"
                            PersonalRecordRow(
                                label = "Heaviest weight",
                                value = maxWeightText,
                            )

                            val oneRmText = state.bestOneRepMaxKg?.let {
                                "${it.kgToDisplay(state.weightUnit)} ${weightUnitLabel(state.weightUnit)}"
                            } ?: "—"
                            PersonalRecordRow(
                                label = "Best 1RM",
                                value = oneRmText,
                            )

                            val bestSetVolText = if (state.bestSetVolumeWeightKg != null && state.bestSetVolumeReps != null) {
                                "${state.bestSetVolumeWeightKg.kgToDisplay(state.weightUnit)} ${weightUnitLabel(state.weightUnit)} x ${state.bestSetVolumeReps}"
                            } else if (state.bestSetVolumeKg != null) {
                                "${formatVolume(state.bestSetVolumeKg, state.weightUnit)} ${weightUnitLabel(state.weightUnit)}"
                            } else {
                                "—"
                            }
                            PersonalRecordRow(
                                label = "Best set volume",
                                value = bestSetVolText,
                            )

                            PersonalRecordRow(
                                label = "Total volume",
                                value = if (state.totalVolume > 0.0) "${formatVolume(state.totalVolume, state.weightUnit)} ${weightUnitLabel(state.weightUnit)}" else "—",
                            )

                            PersonalRecordRow(
                                label = "Total reps",
                                value = if (state.totalReps > 0) state.totalReps.toString() else "—",
                            )

                            PersonalRecordRow(
                                label = "Total sessions",
                                value = state.totalSessions.toString(),
                            )
                        }
                    }
                }
            }
        }

        // 4. Plate Math
        val personalRecord = state.personalRecord
        if (
            exercise.trackingType == ExerciseTrackingType.WEIGHT_REPS &&
            state.plateMathEnabled &&
            exercise.usesLoadableBar() &&
            personalRecord != null
        ) {
            item(key = "plate-math") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    PlateMathCard(
                        targetWeightKg = personalRecord.weightKg,
                        barWeightKg = state.defaultBarWeightKg,
                        denominations = state.plateDenominations,
                        weightUnit = state.weightUnit,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartHeaderRow(
    state: ExerciseStatsUiState,
    onSelectTimeRange: (TimeRangeFilter) -> Unit,
    onShowInterpretation: (() -> Unit)?,
) {
    var showRangeSheet by remember { mutableStateOf(false) }
    val activePoint = state.selectedPointIndex?.let { state.progressionPoints.getOrNull(it) }
        ?: state.progressionPoints.lastOrNull()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (activePoint != null) {
            val metric = state.selectedProgressionMetric
            val displayVal = if (metric.isWeightMetric()) {
                "${progressionDisplayValue(activePoint.valueKg, state.weightUnit).formatOneDecimal()} ${weightUnitLabel(state.weightUnit)}"
            } else if (metric == ExerciseProgressionMetric.DURATION) {
                "${formatExerciseDuration(activePoint.valueKg.toLong())} min:sec"
            } else {
                "${activePoint.valueKg.toInt()} reps"
            }
            Column(
                modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {
                    contentDescription = "${activePoint.performedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date}: $displayVal"
                    liveRegion = LiveRegionMode.Polite
                },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = displayVal,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = formatShortDate(activePoint.performedAt),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Text(
                text = "—",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (onShowInterpretation != null) {
            IconButton(onClick = onShowInterpretation) {
                Icon(MaterialSymbols.Outlined.Info, contentDescription = "About this metric", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .heightIn(min = 48.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { showRangeSheet = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = state.selectedTimeRange.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                    imageVector = MaterialSymbols.Outlined.Keyboard_arrow_down,
                    contentDescription = "Select time range",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
    if (showRangeSheet) {
        ChoiceBottomSheet(
            title = "Time range",
            options = TimeRangeFilter.entries.map { ChoiceBottomSheetOption(it, it.label) },
            selected = state.selectedTimeRange,
            onSelect = {
                onSelectTimeRange(it)
                showRangeSheet = false
            },
            onDismiss = { showRangeSheet = false },
        )
    }
}

@Composable
private fun MetricSelectorRow(
    trackingType: ExerciseTrackingType,
    selectedMetric: ExerciseProgressionMetric,
    onSelectMetric: (ExerciseProgressionMetric) -> Unit,
) {
    val metrics = progressionMetricsFor(trackingType)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        metrics.forEach { metric ->
            MetricPill(
                text = metric.label,
                selected = metric == selectedMetric,
                onClick = { onSelectMetric(metric) },
            )
        }
    }
}

@Composable
private fun MetricPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val backgroundColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val textColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(backgroundColor)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
        )
    }
}

@Composable
private fun PersonalRecordRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f, fill = false),
            textAlign = TextAlign.End,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ExerciseHistoryContent(
    state: ExerciseStatsUiState,
    onNavigateToHistoricWorkout: (String) -> Unit,
) {
    val exercise = state.exercise ?: return

    if (state.sessionHistory.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(Res.string.no_sessions_yet),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.sessionHistory, key = { it.sessionId }) { session ->
            val sets = exerciseSets(session, exercise.id)

            KineticCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onNavigateToHistoricWorkout(session.sessionId) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = formatDateTime(session.startedAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Chevron_right,
                            contentDescription = "Open historic workout",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                        modifier = Modifier.padding(vertical = 10.dp),
                    )

                    Text(
                        text = exercise.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    // Set Table Header
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Set",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(44.dp),
                        )
                        Text(
                            text = if (exercise.trackingType == ExerciseTrackingType.DURATION) "Duration" else "Weight & reps",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "RPE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(72.dp),
                            textAlign = TextAlign.End,
                        )
                    }

                    // Set Table Rows
                    sets.forEachIndexed { setIndex, set ->
                        val normalSetNumber = sets.take(setIndex + 1).count { it.setType == SetType.Normal }.coerceAtLeast(1).toString()
                        val badgeText = when (set.setType) {
                            SetType.Normal -> normalSetNumber
                            SetType.Warmup -> "W"
                            SetType.Drop -> "D"
                            SetType.Failure -> "F"
                            SetType.PR -> "PR"
                        }
                        val badgeColor = when (set.setType) {
                            SetType.Warmup -> paletteColor(PaletteSlot.Yellow)
                            SetType.Drop -> paletteColor(PaletteSlot.Blue)
                            SetType.Failure -> paletteColor(PaletteSlot.Red)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeColor,
                                modifier = Modifier.width(44.dp),
                            )
                            val loadText = if (exercise.trackingType == ExerciseTrackingType.DURATION) {
                                set.duration?.inWholeSeconds?.takeIf { it > 0L }?.let(::formatExerciseDuration) ?: "—"
                            } else {
                                val w = set.weightKg?.kgToDisplay(state.weightUnit) ?: "—"
                                "$w ${weightUnitLabel(state.weightUnit)} x ${set.reps}"
                            }
                            Text(
                                text = loadText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = set.rpe?.let { "@ ${app.kinetic.workout.ui.components.formatRpe(it)} rpe" } ?: "—",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(72.dp),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun exerciseSets(session: WorkoutSession, exerciseId: String): List<RecordedSet> =
    session.exercises
        .filter { it.exercise.id == exerciseId }
        .sortedBy { it.order }
        .flatMap { it.sets }

@Composable
private fun TagChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun ExerciseProgressionChart(
    points: List<ExerciseProgressionPoint>,
    metric: ExerciseProgressionMetric,
    weightUnit: WeightUnit,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit,
) {
    if (points.isEmpty()) {
        Box(modifier = Modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.Center) {
            Text(
                text = "No eligible ${metric.label.lowercase()} data in selected period",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    val isDuration = metric == ExerciseProgressionMetric.DURATION
    val isWeight = metric.isWeightMetric()
    val displayValues = points.map { point ->
        if (isWeight) progressionDisplayValue(point.valueKg, weightUnit) else point.valueKg
    }
    val dates = points.map { it.performedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date }
    val fractions = dateFractions(dates)
    val (minValue, maxValue) = progressionChartBounds(displayValues)
    val valueRange = (maxValue - minValue).coerceAtLeast(MIN_CHART_VALUE_RANGE)
    val unit = if (isWeight) weightUnitLabel(weightUnit) else if (isDuration) "min:sec" else "reps"

    val density = LocalDensity.current
    val axisWidth = 48.dp * density.fontScale.coerceAtLeast(1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp),
    ) {
        val availableLabelSlots = (maxWidth / (68.dp * density.fontScale.coerceAtLeast(1f))).toInt().coerceAtLeast(2)
        val dateTicks = sessionDateTicks(dates, availableLabelSlots)
        val primary = MaterialTheme.colorScheme.onSurfaceVariant
        val selectedColor = MaterialTheme.colorScheme.primary
        val outlineVariant = MaterialTheme.colorScheme.outlineVariant

        val labels = points.indices.map { index ->
            "${dates[index]}: ${formatChartValue(displayValues[index], metric)}" +
                if (unit.isBlank()) "" else " $unit"
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()
                    .chartPointSelection(labels, selectedIndex, onSelectIndex) { size ->
                        with(density) {
                            lineChartCoordinates(displayValues, fractions, size, axisWidth.toPx(),
                                6.dp.toPx(), 8.dp.toPx(), minValue, minValue + valueRange)
                        }
                    }) {
                    val plotLeft = axisWidth.toPx()
                    val plotRight = size.width - 6.dp.toPx()
                    val plotTop = 8.dp.toPx()
                    val plotBottom = size.height - 8.dp.toPx()
                    val plotWidth = (plotRight - plotLeft).coerceAtLeast(0f)
                    val plotHeight = (plotBottom - plotTop).coerceAtLeast(0f)
                    repeat(CHART_GRID_LINE_COUNT) { line ->
                        val y = plotTop + plotHeight * line / CHART_GRID_DIVISIONS
                        drawLine(
                            outlineVariant.copy(alpha = 0.25f),
                            Offset(plotLeft, y),
                            Offset(plotRight, y),
                        )
                    }
                    val coordinates = displayValues.mapIndexed { index, value ->
                        Offset(
                            x = plotLeft + plotWidth * fractions[index],
                            y = plotBottom - ((value - minValue) / valueRange).toFloat() * plotHeight,
                        )
                    }
                    if (coordinates.size > 1) {
                        val linePath = Path().apply {
                            moveTo(coordinates.first().x, coordinates.first().y)
                            coordinates.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        val areaPath = Path().apply {
                            moveTo(coordinates.first().x, plotBottom)
                            coordinates.forEach { lineTo(it.x, it.y) }
                            lineTo(coordinates.last().x, plotBottom)
                            close()
                        }
                        drawPath(
                            areaPath,
                            Brush.verticalGradient(
                                listOf(primary.copy(alpha = 0.08f), primary.copy(alpha = 0.01f)),
                                startY = plotTop,
                                endY = plotBottom,
                            ),
                        )
                        drawPath(linePath, primary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    }
                    if (coordinates.size <= DENSE_SERIES_POINT_LIMIT) {
                        coordinates.forEach { coordinate -> drawCircle(primary, 2.5.dp.toPx(), coordinate) }
                    }

                    val activeCoord = selectedIndex?.let { coordinates.getOrNull(it) } ?: coordinates.lastOrNull()
                    if (activeCoord != null) {
                        drawLine(
                            color = selectedColor.copy(alpha = 0.4f),
                            start = Offset(activeCoord.x, plotTop),
                            end = Offset(activeCoord.x, plotBottom),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                        drawCircle(selectedColor.copy(alpha = 0.16f), 7.dp.toPx(), activeCoord)
                        drawCircle(selectedColor, 3.5.dp.toPx(), activeCoord)
                    }
                }
                Text(
                    text = formatChartValue(maxValue, metric),
                    modifier = Modifier.align(Alignment.TopStart),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatChartValue(minValue, metric),
                    modifier = Modifier.align(Alignment.BottomStart),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SparseDateAxis(dateTicks, Modifier.padding(start = axisWidth, end = 6.dp))
        }
    }
}

internal fun findNearestFractionIndex(fraction: Float, fractions: List<Float>): Int {
    if (fractions.isEmpty()) return 0
    var bestIndex = 0
    var bestDiff = Float.MAX_VALUE
    for (i in fractions.indices) {
        val diff = abs(fractions[i] - fraction)
        if (diff < bestDiff) {
            bestDiff = diff
            bestIndex = i
        }
    }
    return bestIndex
}

private fun formatProgressionValue(value: Double): String =
    if (value >= 1000.0) "${(value / 1000.0).toFixedDecimals(1)}k" else value.toFixedDecimals(1)

private fun formatChartValue(value: Double, metric: ExerciseProgressionMetric): String =
    if (metric == ExerciseProgressionMetric.DURATION) {
        formatExerciseDuration(value.toLong())
    } else if (metric == ExerciseProgressionMetric.TOTAL_REPS) {
        if (value >= 1000.0) "${(value / 1000.0).toFixedDecimals(1)}k" else value.toFixedDecimals(0)
    } else {
        formatProgressionValue(value)
    }

private fun Double.formatOneDecimal(): String =
    if (this == this.toLong().toDouble()) this.toLong().toString() else toFixedDecimals(1)

internal fun progressionDisplayValue(valueKg: Double, weightUnit: WeightUnit): Double =
    if (weightUnit == WeightUnit.LBS) valueKg * 2.20462 else valueKg

internal fun progressionChartBounds(values: List<Double>): Pair<Double, Double> {
    val finiteValues = values.filter { it.isFinite() && it >= 0.0 }
    if (finiteValues.isEmpty()) return 0.0 to 1.0
    val minimum = finiteValues.minOrNull() ?: 0.0
    val maximum = finiteValues.maxOrNull() ?: 1.0
    if (minimum == maximum) return 0.0 to maximum.coerceAtLeast(1.0) * EQUAL_VALUE_UPPER_SCALE
    val padding = (maximum - minimum) * CHART_RANGE_PADDING_FRACTION
    return (minimum - padding).coerceAtLeast(0.0) to maximum + padding
}

private fun formatVolume(kg: Double, weightUnit: WeightUnit): String {
    val displayValue = if (weightUnit == WeightUnit.LBS) kg * 2.20462 else kg
    return if (displayValue >= 1000.0) {
        (displayValue / 1000).toFixedDecimals(1) + "k"
    } else {
        displayValue.toFixedDecimals(0)
    }
}

internal fun formatShortDate(instant: Instant, timeZone: TimeZone = TimeZone.currentSystemDefault()): String {
    val ldt = instant.toLocalDateTime(timeZone)
    val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val monthStr = monthNames.getOrNull(ldt.monthNumber - 1) ?: "Jan"
    return "$monthStr ${ldt.dayOfMonth}"
}

private fun formatDateTime(instant: Instant, timeZone: TimeZone = TimeZone.currentSystemDefault()): String {
    val ldt = instant.toLocalDateTime(timeZone)
    val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val monthStr = monthNames.getOrNull(ldt.monthNumber - 1) ?: "Jan"
    val hourStr = ldt.hour.toString().padStart(2, '0')
    val minuteStr = ldt.minute.toString().padStart(2, '0')
    return "${ldt.dayOfMonth} $monthStr ${ldt.year}, $hourStr:$minuteStr"
}
