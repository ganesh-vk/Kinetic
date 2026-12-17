package app.kinetic.workout.ui.screens.data

import androidx.compose.foundation.Canvas
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import app.kinetic.workout.ui.components.PRRecordTile
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.toFixedDecimals
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.data.AnalyticsRange
import app.kinetic.workout.presentation.data.DataScreenModel
import app.kinetic.workout.presentation.data.DataUiState
import app.kinetic.workout.domain.stats.PlanAdherenceReport
import app.kinetic.workout.presentation.data.ProgressionMode
import app.kinetic.workout.presentation.data.WeeklyVolume
import app.kinetic.workout.ui.components.ProgressionLineChart
import app.kinetic.workout.ui.components.ChartSelectedValue
import app.kinetic.workout.ui.components.ChartValue
import app.kinetic.workout.ui.components.chartReadoutDate
import app.kinetic.workout.ui.components.chartPointSelection
import app.kinetic.workout.ui.components.LineChartGeometry
import app.kinetic.workout.ui.screens.data.components.DataChoices
import app.kinetic.workout.ui.screens.data.components.DataChartViewport
import app.kinetic.workout.ui.screens.data.components.DataSection
import app.kinetic.workout.ui.screens.data.components.DataVisualStyle
import app.kinetic.workout.ui.components.SparseDateAxis
import app.kinetic.workout.ui.components.weeklyDateTicks
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Arrow_drop_down
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.composables.icons.materialsymbols.outlined.Search
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.no_data_yet
import kotlinx.datetime.TimeZone
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.math.round
import kotlin.math.sign
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.IntOffset
import app.kinetic.workout.presentation.data.MuscleWeeklySets
import app.kinetic.workout.presentation.data.ProgressionPoint
import app.kinetic.workout.presentation.data.periodChange
import app.kinetic.workout.presentation.exercise.ExerciseProgressionMetric
import app.kinetic.workout.presentation.exercise.formatExerciseDuration
import app.kinetic.workout.ui.components.ChoiceBottomSheet
import app.kinetic.workout.ui.components.ChoiceBottomSheetOption
import app.kinetic.workout.ui.screens.data.components.GroupedDataSelectionSheet
import com.composables.icons.materialsymbols.outlined.Info
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val CHART_GRID_LINE_COUNT = 4
private const val CHART_GRID_DIVISIONS = 3f
private const val DISPLAY_DECIMAL_SCALE = 10.0
private const val VOLUME_THOUSAND = 1_000.0
private const val VOLUME_MILLION = 1_000_000.0
private const val VOLUME_BILLION = 1_000_000_000.0
private const val VOLUME_TRILLION = 1_000_000_000_000.0
private const val WEEK_END_DAY_OFFSET = 6
private const val MONTH_ABBREVIATION_LENGTH = 3
private const val METRIC_STACK_FONT_SCALE = 1.3f
private const val WEEKLY_SETS_TARGET_MIN = 10.0
private const val WEEKLY_SETS_TARGET_MAX = 20.0
private const val WEEKLY_SETS_SCALE_MIN = 25.0
private const val SECONDS_PER_MINUTE = 60.0
private const val WEEKLY_SETS_BAND_ALPHA = 0.18f
private const val WEEKLY_SETS_OFF_TARGET_ALPHA = 0.45f
private const val WEEKLY_SETS_EDGE_ALPHA = 0.35f
private val TAB_INDICATOR_WIDTH = 20.dp
private val TAB_INDICATOR_INSET = 4.dp

@Composable
fun DataScreen(
    screenModel: DataScreenModel,
    onNavigateToMonthlyReport: () -> Unit = {},
    modifier: Modifier = Modifier,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToWorkout: () -> Unit = {},
    onNavigateToExerciseStats: (String) -> Unit = {},
) {
    val state by screenModel.state.collectAsState()
    DataDateEffect(screenModel, browsingReport = false)
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (state.isLoading) {
            CircularProgressIndicator()
        } else {
            DataContent(
                state = state,
                onSelectRange = screenModel::selectAnalyticsRange,
                onSelectAllWorkouts = screenModel::selectAllWorkoutsProgression,
                onSelectExercise = screenModel::selectProgressionExercise,
                onSelectTemplate = screenModel::selectProgressionTemplate,
                onNavigateToMonthlyReport = {
                    screenModel.refreshForCurrentDate()
                    onNavigateToMonthlyReport()
                },
                onNavigateToSettings = onNavigateToSettings,
                onNavigateToWorkout = onNavigateToWorkout,
                onNavigateToExerciseStats = onNavigateToExerciseStats,
                onSelectMetric = screenModel::selectProgressionMetric,
            )
        }
    }
}

@Composable
internal fun DataDateEffect(screenModel: DataScreenModel, browsingReport: Boolean) {
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(screenModel, browsingReport) {
        screenModel.refreshForCurrentDate(browsingReport)
        val midnight = scope.launch {
            while (true) {
                delay(screenModel.millisUntilTomorrow())
                screenModel.refreshForCurrentDate(browsingReport)
            }
        }
        onPauseOrDispose { midnight.cancel() }
    }
}

private enum class DataTab(val label: String) {
    OVERVIEW("Overview"),
    PROGRESSION("Progression"),
    CONSISTENCY("Consistency"),
}

/** Equal-width text tabs with a short accent pill that follows the pager, including mid-swipe. */
@Composable
private fun DataTabRow(
    pagerState: PagerState,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val centers = remember { mutableStateMapOf<Int, Float>() }
    val primary = MaterialTheme.colorScheme.primary
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val tabWidth = with(LocalDensity.current) { (constraints.maxWidth / DataTab.entries.size).toDp() }
        val scroll = rememberScrollState()
        val center = centers[pagerState.settledPage]
        val viewport = constraints.maxWidth
        LaunchedEffect(center, viewport, scroll.maxValue) {
            if (center != null && scroll.maxValue > 0) {
                scroll.animateScrollTo((center - viewport / 2f).roundToInt().coerceIn(0, scroll.maxValue))
            }
        }
        Box(Modifier.horizontalScroll(scroll)) {
            Row(Modifier.selectableGroup()) {
                DataTab.entries.forEachIndexed { index, tab ->
                    val isSelected = pagerState.currentPage == index
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .widthIn(min = maxOf(48.dp, tabWidth))
                            .onGloballyPositioned { centers[index] = it.positionInParent().x + it.size.width / 2f }
                            .selectable(selected = isSelected, role = Role.Tab, onClick = { onTabSelected(index) })
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            modifier = Modifier.width(IntrinsicSize.Max),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            color = if (isSelected) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (centers.size == DataTab.entries.size) {
                Box(
                    Modifier.align(Alignment.BottomStart)
                        .offset {
                            val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                .coerceIn(0f, DataTab.entries.lastIndex.toFloat())
                            val lower = position.toInt()
                            val from = centers.getValue(lower)
                            val to = centers[lower + 1] ?: from
                            val center = from + (to - from) * (position - lower)
                            IntOffset((center - TAB_INDICATOR_WIDTH.toPx() / 2f).roundToInt(), -TAB_INDICATOR_INSET.roundToPx())
                        }
                        .size(TAB_INDICATOR_WIDTH, 3.dp)
                        .clip(CircleShape)
                        .background(primary),
                )
            }
        }
    }
}

@Composable
internal fun DataContent(
    state: DataUiState,
    onSelectRange: (AnalyticsRange) -> Unit,
    onSelectAllWorkouts: () -> Unit,
    onSelectExercise: (String) -> Unit,
    onSelectTemplate: (String) -> Unit,
    onNavigateToMonthlyReport: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToWorkout: () -> Unit,
    onSelectMetric: (ExerciseProgressionMetric) -> Unit = {},
    onNavigateToExerciseStats: (String) -> Unit = {},
) {
    val pagerState = rememberPagerState { DataTab.entries.size }
    val scope = rememberCoroutineScope()
    val scrollStates = DataTab.entries.map { rememberLazyListState() }

    Column(modifier = Modifier.fillMaxSize()) {
        DataTabRow(
            pagerState = pagerState,
            onTabSelected = { index ->
                scope.launch {
                    if (pagerState.currentPage == index) {
                        scrollStates[index].animateScrollToItem(0)
                    } else {
                        pagerState.animateScrollToPage(index)
                    }
                }
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )

        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { page ->
            val tab = DataTab.entries[page]
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = scrollStates[page],
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (tab) {
                    DataTab.OVERVIEW -> {
                        if (state.promoteReport) item { MonthlyReportEntryCard(state, onNavigateToMonthlyReport) }
                        item { PeriodSnapshot(state, onSelectRange) }
                        item {
                            DataSection(title = "Weekly volume") {
                                WeeklyVolumeChart(state.weeklyVolumeHistory, state.weeklyVolumeChangePercent, state.weightUnit)
                            }
                        }
                        if (state.recentRecords.isNotEmpty()) item {
                            DataSection(title = "Recent records") {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(state.recentRecords, key = { it.exerciseId }) { record ->
                                        PRRecordTile(
                                            record = record,
                                            weightUnit = state.weightUnit,
                                            onClick = { onNavigateToExerciseStats(record.exerciseId) },
                                        )
                                    }
                                }
                            }
                        }
                        if (!state.promoteReport) item { MonthlyReportEntryCard(state, onNavigateToMonthlyReport) }
                    }
                    DataTab.PROGRESSION -> {
                        item {
                            DataSection(title = "${rangeHeading(state.analyticsRange)} trend") {
                                AnalyticsRangeSelector(state.analyticsRange, onSelectRange)
                                ProgressionAnalysis(state, onSelectAllWorkouts, onSelectExercise, onSelectTemplate,
                                    onSelectMetric)
                            }
                        }
                        item { WeeklySetsSection(state.muscleWeeklySets) }
                    }
                    DataTab.CONSISTENCY -> {
                        item {
                            WeeklyGoalCard(state.consistencyHistory.lastOrNull(), state.weeklyWorkoutGoal,
                                onNavigateToSettings)
                        }
                        item {
                            DataSection(title = "Recent weeks") {
                                RecentWeeks(state.consistencyHistory.dropLast(1), state.weeklyWorkoutGoal,
                                    onNavigateToWorkout)
                            }
                        }
                        item {
                            PlanAdherenceCard(
                                monthly = state.planAdherence,
                                onNavigateToWorkout = onNavigateToWorkout,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthlyReportEntryCard(
    state: DataUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val month = state.overviewMonth
    val report = state.monthlyReport?.takeIf { it.month == month && it.hasAnyData }
    val accent = if (state.promoteReport) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (state.promoteReport) DataVisualStyle.selection else DataVisualStyle.surface,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Monthly report",
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                )
                Text(month.label(), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                report?.let {
                    val workouts = if (it.workoutCount == 1) "1 workout" else "${it.workoutCount} workouts"
                    Text("$workouts · ${formatCompactVolume(it.volumeKg, state.weightUnit)} " +
                        weightUnitLabel(state.weightUnit), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(
                imageVector = MaterialSymbols.Outlined.Chevron_right,
                contentDescription = null,
                tint = accent,
            )
        }
    }
}

@Composable
internal fun PlanAdherenceCard(
    monthly: PlanAdherenceReport?,
    onNavigateToWorkout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DataSection(
        title = "Plan adherence",
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = adherenceContentDescription(monthly)
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            monthly?.adherencePercent?.toInt()?.let { percent ->
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            monthly?.let {
                Text(
                    text = dateRangeLabel(it.period.startDate, it.period.endDateInclusive),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (monthly == null || !monthly.hasAnyData) {
                FlowRow(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("No plan activity", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onNavigateToWorkout) { Text("View plans", color = MaterialTheme.colorScheme.primary) }
                }
            } else {
                if (monthly.hasTrackedPlan) {
                    Text(
                        text = "${monthly.plannedCompletions} / ${monthly.plannedOccurrences} planned sessions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    TextButton(onClick = onNavigateToWorkout) { Text("View plans", color = MaterialTheme.colorScheme.primary) }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 240.dp || LocalDensity.current.fontScale > METRIC_STACK_FONT_SCALE) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AdherenceMetric("Skipped", monthly.skippedOccurrences, Modifier)
                            AdherenceMetric("Moved", monthly.rescheduledOccurrences, Modifier)
                            AdherenceMetric("Manual", monthly.manualCompletions, Modifier)
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            AdherenceMetric("Skipped", monthly.skippedOccurrences, Modifier.weight(1f))
                            AdherenceMetric("Moved", monthly.rescheduledOccurrences, Modifier.weight(1f))
                            AdherenceMetric("Manual", monthly.manualCompletions, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdherenceMetric(label: String, value: Int, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            value.toString(),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun adherenceContentDescription(
    monthly: PlanAdherenceReport?,
): String = monthly?.let {
    "Plan adherence: ${it.adherencePercent?.toInt()?.let { percent -> "$percent percent" } ?: "no percentage"}, " +
        "${it.plannedOccurrences} planned, ${it.skippedOccurrences} skipped, " +
        "${it.rescheduledOccurrences} moved, ${it.manualCompletions} manual."
} ?: "Plan adherence: no activity."

@Composable
fun AnalyticsRangeSelector(
    selected: AnalyticsRange,
    onSelect: (AnalyticsRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    DataChoices(
        label = "Analytics range",
        options = AnalyticsRange.entries.map { it to rangeLabel(it) },
        selected = selected,
        onSelect = onSelect,
        modifier = modifier,
        description = ::trendLabel,
        fillWidth = true,
    )
}

private fun rangeLabel(range: AnalyticsRange): String = when (range) {
    AnalyticsRange.ONE_MONTH -> "1M"
    AnalyticsRange.THREE_MONTHS -> "3M"
    AnalyticsRange.SIX_MONTHS -> "6M"
    AnalyticsRange.ONE_YEAR -> "1Y"
    AnalyticsRange.ALL_TIME -> "All"
}

private fun trendLabel(range: AnalyticsRange): String = when (range) {
    AnalyticsRange.ONE_MONTH -> "1 month"
    AnalyticsRange.THREE_MONTHS -> "3 months"
    AnalyticsRange.SIX_MONTHS -> "6 months"
    AnalyticsRange.ONE_YEAR -> "1 year"
    AnalyticsRange.ALL_TIME -> "All time"
}

private fun rangeHeading(range: AnalyticsRange): String = when (range) {
    AnalyticsRange.ONE_MONTH -> "1-month"
    AnalyticsRange.THREE_MONTHS -> "3-month"
    AnalyticsRange.SIX_MONTHS -> "6-month"
    AnalyticsRange.ONE_YEAR -> "1-year"
    AnalyticsRange.ALL_TIME -> "All-time"
}

@Composable
private fun PeriodSnapshot(state: DataUiState, onSelectRange: (AnalyticsRange) -> Unit) {
    val volume = state.weeklyVolumeHistory.sumOf { it.volumeKg }
    val displayVolume = formatCompactVolume(volume, state.weightUnit)
    val fullDisplayVolume = volume.kgToDisplay(state.weightUnit)
    val sets = state.weeklyVolumeHistory.sumOf { it.setCount }
    val workouts = state.weeklyVolumeHistory.sumOf { it.workoutCount }
    val compared = state.currentPeriodTotals?.let { current -> state.previousPeriodTotals?.let { current to it } }
    val period = trendLabel(state.analyticsRange).lowercase()
    val volumeChange = compared?.let { (current, previous) -> periodChange(current.volumeKg, previous.volumeKg, asPercent = true) }
    val setsChange = compared?.let { (current, previous) ->
        periodChange(current.setCount.toDouble(), previous.setCount.toDouble(), asPercent = true)
    }
    val workoutsChange = compared?.let { (current, previous) ->
        periodChange(current.workoutCount.toDouble(), previous.workoutCount.toDouble(), asPercent = false)
    }
    DataSection(title = "${rangeHeading(state.analyticsRange)} summary") {
        AnalyticsRangeSelector(state.analyticsRange, onSelectRange)
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            PeriodSnapshotMetric(
                label = "Volume",
                value = displayVolume,
                unit = weightUnitLabel(state.weightUnit),
                accessibilityValue = "$fullDisplayVolume ${weightUnitLabel(state.weightUnit)}",
                emphasized = true,
                change = volumeChange?.let { PeriodChange(it, "%", period) },
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackMetrics = maxWidth < 240.dp || LocalDensity.current.fontScale > METRIC_STACK_FONT_SCALE
                if (stackMetrics) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PeriodSnapshotMetric(
                            label = "Sets",
                            value = sets.toString(),
                            change = setsChange?.let { PeriodChange(it, "%", period) },
                        )
                        PeriodSnapshotMetric(
                            label = "Workouts",
                            value = workouts.toString(),
                            change = workoutsChange?.let { PeriodChange(it, "", period) },
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        PeriodSnapshotMetric(
                            label = "Sets",
                            value = sets.toString(),
                            modifier = Modifier.weight(1f),
                            change = setsChange?.let { PeriodChange(it, "%", period) },
                        )
                        PeriodSnapshotMetric(
                            label = "Workouts",
                            value = workouts.toString(),
                            modifier = Modifier.weight(1f),
                            change = workoutsChange?.let { PeriodChange(it, "", period) },
                        )
                    }
                }
            }
        }
    }
}

/** A signed change from the previous equal-length period; [suffix] is "%" or empty for counts. */
private data class PeriodChange(val amount: Long, val suffix: String, val period: String) {
    val text: String
        get() = when {
            amount > 0 -> "\u2191 $amount$suffix"
            amount < 0 -> "\u2193 ${-amount}$suffix"
            else -> "No change"
        }

    val description: String
        get() {
            val size = if (suffix == "%") "${kotlin.math.abs(amount)} percent" else "${kotlin.math.abs(amount)}"
            return when {
                amount > 0 -> "up $size from the previous $period"
                amount < 0 -> "down $size from the previous $period"
                else -> "no change from the previous $period"
            }
        }
}

@Composable
private fun PeriodSnapshotMetric(
    label: String,
    value: String,
    unit: String? = null,
    accessibilityValue: String? = null,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    change: PeriodChange? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "$label: ${accessibilityValue ?: if (unit == null) value else "$value $unit"}" +
                    (change?.let { ", ${it.description}" } ?: "")
            },
    ) {
        PeriodMetricValue(
            value = value,
            unit = unit,
            accessibilityValue = accessibilityValue,
            modifier = Modifier.fillMaxWidth(),
            emphasized = emphasized,
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            change?.let {
                Text(it.text, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium,
                    color = DataVisualStyle.deltaColor(it.amount.sign))
            }
        }
    }
}

@Composable
private fun PeriodMetricValue(
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    accessibilityValue: String? = null,
    emphasized: Boolean = false,
) {
    val unitStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        text = buildAnnotatedString {
            append(value)
            if (unit != null) {
                withStyle(unitStyle.toSpanStyle()) { append("\u00A0$unit") }
            }
        },
        modifier = modifier.semantics {
            contentDescription = accessibilityValue ?: if (unit == null) value else "$value $unit"
        },
        style = if (emphasized) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeeklySetsSection(sets: List<MuscleWeeklySets>) {
    var showInfo by remember { mutableStateOf(false) }
    DataSection(title = "Weekly sets", action = {
        // Shift the 48 dp target so the smaller glyph lines up with the section's content edge.
        IconButton(onClick = { showInfo = true }, modifier = Modifier.offset(x = 15.dp)) {
            Icon(MaterialSymbols.Outlined.Info, contentDescription = "About weekly sets",
                modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }) {
        if (sets.isEmpty()) {
            EmptyChart()
        } else {
            val scaleMax = maxOf(WEEKLY_SETS_SCALE_MIN, sets.maxOf { it.averageSets })
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                sets.forEach { WeeklySetsRow(it, scaleMax) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("0", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatSets(scaleMax), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (showInfo) {
        BasicAlertDialog(onDismissRequest = { showInfo = false }) {
            Surface(
                shape = AlertDialogDefaults.shape,
                color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
            ) {
                Column(Modifier.padding(start = 24.dp, end = 12.dp, top = 24.dp, bottom = 6.dp)) {
                    Text("Weekly sets", Modifier.padding(end = 12.dp).semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        color = AlertDialogDefaults.titleContentColor)
                    Spacer(Modifier.height(16.dp))
                    Text("About 10–20 sets per muscle each week suits most lifters building muscle. " +
                        "Sets are averaged over the selected range.", Modifier.padding(end = 12.dp),
                        style = MaterialTheme.typography.bodyMedium, color = AlertDialogDefaults.textContentColor)
                    TextButton(onClick = { showInfo = false }, modifier = Modifier.align(Alignment.End)) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun WeeklySetsRow(entry: MuscleWeeklySets, scaleMax: Double) {
    val inTarget = entry.averageSets in WEEKLY_SETS_TARGET_MIN..WEEKLY_SETS_TARGET_MAX
    val status = when {
        entry.averageSets < WEEKLY_SETS_TARGET_MIN -> "below"
        entry.averageSets > WEEKLY_SETS_TARGET_MAX -> "above"
        else -> "within"
    }
    val name = formatMuscleGroup(entry.muscleGroup)
    val primary = MaterialTheme.colorScheme.primary
    val track = DataVisualStyle.track
    val edge = MaterialTheme.colorScheme.onSurface.copy(alpha = WEEKLY_SETS_EDGE_ALPHA)
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = "$name: ${formatSets(entry.averageSets)} sets per week, $status the 10 to 20 target"
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(formatSets(entry.averageSets), style = MaterialTheme.typography.labelLarge,
                color = if (inTarget) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            fun x(value: Double) = size.width * (value / scaleMax).toFloat().coerceIn(0f, 1f)
            val barHeight = 6.dp.toPx()
            val barTop = (size.height - barHeight) / 2f
            val radius = CornerRadius(barHeight / 2f)
            drawRoundRect(track, Offset(0f, barTop), Size(size.width, barHeight), radius)
            val bandStart = x(WEEKLY_SETS_TARGET_MIN)
            val bandEnd = x(WEEKLY_SETS_TARGET_MAX)
            drawRect(primary.copy(alpha = WEEKLY_SETS_BAND_ALPHA), Offset(bandStart, 0f), Size(bandEnd - bandStart, size.height))
            drawRoundRect(if (inTarget) primary else primary.copy(alpha = WEEKLY_SETS_OFF_TARGET_ALPHA), Offset(0f, barTop),
                Size(x(entry.averageSets).coerceAtLeast(barHeight), barHeight), radius)
            listOf(bandStart, bandEnd).forEach { edgeX ->
                drawLine(edge, Offset(edgeX, 0f), Offset(edgeX, size.height), strokeWidth = 1.dp.toPx())
            }
        }
    }
}

private fun formatSets(value: Double): String {
    val rounded = round(value * DISPLAY_DECIMAL_SCALE) / DISPLAY_DECIMAL_SCALE
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

@Composable
private fun WeeklyVolumeChart(history: List<WeeklyVolume>, change: Int?, weightUnit: WeightUnit) {
    if (history.none { it.volumeKg > 0.0 }) {
        EmptyChart()
        return
    }
    val current = history.last()
    val inset = with(LocalDensity.current) { 8.dp.toPx() }
    val geometry = remember(history, inset) { LineChartGeometry(history.map { it.volumeKg }, inset) }
    val zone = TimeZone.currentSystemDefault()
    val dates = remember(history, zone) { history.map { it.weekStart.toLocalDateTime(zone).date } }
    var selectedIndex by remember(history, weightUnit) { mutableStateOf<Int?>(null) }
    val readouts = remember(history, dates, weightUnit) {
        history.mapIndexed { index, week ->
            ChartValue(chartReadoutDate(dates[index]), week.volumeKg.kgToDisplay(weightUnit), weightUnitLabel(weightUnit))
        }
    }
    val labels = remember(dates, readouts) {
        readouts.mapIndexed { index, point -> "${dates[index]}: ${point.value} ${point.unit}" }
    }
    Column {
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                Text(
                    "${formatVolume(current.volumeKg, weightUnit)} ${weightUnitLabel(weightUnit)}",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text("This week", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (change != null) {
                Surface(color = DataVisualStyle.track, shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = if (change >= 0) "+$change%" else "$change%",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = DataVisualStyle.deltaColor(change.sign),
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        ChartSelectedValue(readouts, selectedIndex, color = MaterialTheme.colorScheme.primary)
        DataChartViewport { chartWidth ->
            val fontScale = LocalDensity.current.fontScale
            val axisWidth = 44.dp * fontScale
            val tickCount = ((chartWidth - axisWidth) / (68.dp * fontScale)).toInt().coerceAtLeast(2)
            val ticks = remember(dates, tickCount) { weeklyDateTicks(dates, tickCount) }
            Column {
                Row(Modifier.fillMaxWidth().height(200.dp)) {
                    Column(Modifier.width(axisWidth).fillMaxHeight().padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween) {
                        Text(formatCompactVolume(geometry.maximum, weightUnit), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("0", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    WeeklyVolumePlot(geometry, Modifier.weight(1f).fillMaxHeight()
                        .chartPointSelection(labels, selectedIndex, { selectedIndex = it }, coordinates = geometry::points), selectedIndex)
                }
                SparseDateAxis(ticks, Modifier.padding(start = axisWidth + 8.dp, end = 8.dp))
            }
        }
    }
}

@Composable
private fun WeeklyVolumePlot(geometry: LineChartGeometry, modifier: Modifier, selectedIndex: Int?) {
    val primary = MaterialTheme.colorScheme.primary
    val grid = DataVisualStyle.grid
    Canvas(modifier) {
        val plotLeft = 8.dp.toPx()
        val plotRight = size.width - 8.dp.toPx()
        val plotTop = 8.dp.toPx()
        val plotBottom = size.height - 8.dp.toPx()
        val plotWidth = (plotRight - plotLeft).coerceAtLeast(0f)
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(0f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))
        repeat(CHART_GRID_LINE_COUNT) { line ->
            val y = plotTop + plotHeight * line / CHART_GRID_DIVISIONS
            val x = plotLeft + plotWidth * line / CHART_GRID_DIVISIONS
            drawLine(grid, Offset(plotLeft, y), Offset(plotRight, y), pathEffect = dash)
            drawLine(grid, Offset(x, plotTop), Offset(x, plotBottom), pathEffect = dash)
        }
        val coordinates = geometry.points(size)
        if (coordinates.size > 1) {
            drawPath(geometry.area, Brush.verticalGradient(
                listOf(primary.copy(alpha = 0.25f), primary.copy(alpha = 0f)),
                startY = plotTop, endY = plotBottom,
            ))
            drawPath(geometry.line, primary, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        (selectedIndex?.let { coordinates.getOrNull(it) } ?: coordinates.lastOrNull())?.let { latest ->
            if (selectedIndex != null) {
                drawLine(primary.copy(alpha = 0.25f), Offset(latest.x, plotTop), Offset(latest.x, plotBottom),
                    strokeWidth = 1.dp.toPx())
            }
            drawCircle(primary.copy(alpha = 0.16f), 7.dp.toPx(), latest)
            drawCircle(primary, 3.5.dp.toPx(), latest)
        }
    }
}

private sealed interface ProgressionSource {
    data object AllWorkouts : ProgressionSource
    data class Workout(val templateId: String) : ProgressionSource
    data class ExerciseSource(val exerciseId: String) : ProgressionSource
}

@Composable
private fun ProgressionAnalysis(
    state: DataUiState,
    onSelectAllWorkouts: () -> Unit,
    onSelectExercise: (String) -> Unit,
    onSelectTemplate: (String) -> Unit,
    onSelectMetric: (ExerciseProgressionMetric) -> Unit,
) {
    var showSourcePicker by remember { mutableStateOf(false) }
    var showMetricPicker by remember { mutableStateOf(false) }
    val metric = state.progressionMetric.takeIf { state.progressionMode == ProgressionMode.EXERCISE }
    val (sourceLabel, source) = when (state.progressionMode) {
        ProgressionMode.EXERCISE -> (state.exerciseFrequency.firstOrNull { it.exerciseId == state.selectedProgressionExerciseId }
            ?.exerciseName ?: "Select exercise") to state.selectedProgressionExerciseId?.let(ProgressionSource::ExerciseSource)
        ProgressionMode.TEMPLATE -> (state.progressionTemplateOptions.firstOrNull { it.templateId == state.selectedProgressionTemplateId }
            ?.templateName ?: "Select workout") to state.selectedProgressionTemplateId?.let(ProgressionSource::Workout)
        ProgressionMode.VOLUME -> "All workouts" to ProgressionSource.AllWorkouts
    }
    val latest = state.progressionData.lastOrNull()?.value ?: 0.0
    Column {
        PickerRow(sourceLabel, { showSourcePicker = true }, "Select progression")
        Spacer(Modifier.height(12.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                Text(
                    progressionValueText(latest, metric, state.weightUnit),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(latestProgressionLabel(metric), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (metric != null && state.progressionMetricOptions.size > 1) {
                MetricChip(progressionMetricLabel(metric)) { showMetricPicker = true }
            }
        }
        ProgressionChart(state.progressionData, metric, state.weightUnit)
    }
    if (showSourcePicker) {
        GroupedDataSelectionSheet(
            title = "Progression",
            groups = listOf<Pair<String?, List<Pair<ProgressionSource, String>>>>(
                null to listOf(ProgressionSource.AllWorkouts to "All workouts"),
                "Workouts" to state.progressionTemplateOptions.map {
                    ProgressionSource.Workout(it.templateId) to it.templateName
                },
                "Exercises" to state.exerciseFrequency.map {
                    ProgressionSource.ExerciseSource(it.exerciseId) to it.exerciseName
                },
            ),
            exerciseAliases = state.exerciseFrequency.associate<_, ProgressionSource, List<String>> {
                ProgressionSource.ExerciseSource(it.exerciseId) to it.aliases
            },
            selected = source,
            onSelect = { selected ->
                when (selected) {
                    ProgressionSource.AllWorkouts -> onSelectAllWorkouts()
                    is ProgressionSource.Workout -> onSelectTemplate(selected.templateId)
                    is ProgressionSource.ExerciseSource -> onSelectExercise(selected.exerciseId)
                }
                showSourcePicker = false
            },
            onDismiss = { showSourcePicker = false },
        )
    }
    if (showMetricPicker && metric != null) {
        ChoiceBottomSheet(
            title = "Metric",
            options = state.progressionMetricOptions.map { ChoiceBottomSheetOption(it, progressionMetricLabel(it)) },
            selected = metric,
            onSelect = { onSelectMetric(it); showMetricPicker = false },
            onDismiss = { showMetricPicker = false },
        )
    }
}

@Composable
private fun ProgressionChart(data: List<ProgressionPoint>, metric: ExerciseProgressionMetric?, weightUnit: WeightUnit) {
    val minPlotWidth = LocalDensity.current.fontScale.let { if (it > 1f) 240.dp * it else 0.dp }
    if (data.isEmpty()) {
        ProgressionLineChart(data = data, modifier = Modifier.fillMaxWidth(), useDataStyle = true)
        return
    }
    val maxValue = data.maxOf { it.value }
    when (metric) {
        ExerciseProgressionMetric.TOTAL_REPS -> ProgressionLineChart(data = data, modifier = Modifier.fillMaxWidth(),
            axisMaxLabel = maxValue.toLong().toString(), minPlotWidth = minPlotWidth, useDataStyle = true)
        ExerciseProgressionMetric.DURATION -> ProgressionLineChart(
            data = data.map { it.copy(value = it.value / SECONDS_PER_MINUTE) }, modifier = Modifier.fillMaxWidth(),
            unit = "min", axisMaxLabel = formatExerciseDuration(maxValue.toLong()), minPlotWidth = minPlotWidth,
            useDataStyle = true)
        else -> {
            val chartData = if (weightUnit == WeightUnit.KG) data else data.map { it.copy(value = it.value * 2.20462) }
            val minimumKg = if (weightUnit == WeightUnit.LBS) 1.0 / 2.20462 else 1.0
            ProgressionLineChart(data = chartData, modifier = Modifier.fillMaxWidth(),
                unit = weightUnitLabel(weightUnit),
                axisMaxLabel = formatCompactVolume(maxValue.coerceAtLeast(minimumKg), weightUnit),
                minPlotWidth = minPlotWidth, useDataStyle = true)
        }
    }
}

@Composable
private fun MetricChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
            .semantics { contentDescription = "Progression metric: $label" }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface)
            Icon(MaterialSymbols.Outlined.Arrow_drop_down, null, Modifier.size(20.dp),
                MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun progressionMetricLabel(metric: ExerciseProgressionMetric): String = when (metric) {
    ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX -> "e1RM"
    ExerciseProgressionMetric.TOP_SET -> "Top set"
    ExerciseProgressionMetric.BEST_SET_VOLUME -> "Best set volume"
    ExerciseProgressionMetric.TOTAL_VOLUME -> "Volume"
    ExerciseProgressionMetric.TOTAL_REPS -> "Total reps"
    ExerciseProgressionMetric.DURATION -> "Duration"
}

/** Workout and all-workout progressions plot volume, so a null metric reads as volume. */
internal fun latestProgressionLabel(metric: ExerciseProgressionMetric?): String {
    val label = progressionMetricLabel(metric ?: ExerciseProgressionMetric.TOTAL_VOLUME)
    return "Latest ${if (metric == ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX) label else label.lowercase()}"
}

internal fun progressionValueText(value: Double, metric: ExerciseProgressionMetric?, weightUnit: WeightUnit): String =
    when (metric) {
        ExerciseProgressionMetric.TOTAL_REPS -> value.toLong().toString()
        ExerciseProgressionMetric.DURATION -> formatExerciseDuration(value.toLong())
        ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX, ExerciseProgressionMetric.TOP_SET ->
            "${formatWeight(value, weightUnit)} ${weightUnitLabel(weightUnit)}"
        else -> "${formatVolume(value, weightUnit)} ${weightUnitLabel(weightUnit)}"
    }

private fun formatWeight(kg: Double, weightUnit: WeightUnit): String {
    val value = if (weightUnit == WeightUnit.LBS) kg * 2.20462 else kg
    val rounded = round(value * DISPLAY_DECIMAL_SCALE) / DISPLAY_DECIMAL_SCALE
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toFixedDecimals(1)
}

@Composable
private fun PickerRow(label: String, onClick: () -> Unit, description: String) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics { contentDescription = "$description: $label" }
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MaterialSymbols.Outlined.Search, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(9.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(MaterialSymbols.Outlined.Arrow_drop_down, null, Modifier.size(20.dp),
            MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun WeeklyGoalCard(current: WeeklyVolume?, goal: Int, onEditGoal: () -> Unit) {
    val safeGoal = goal.coerceAtLeast(1)
    val count = current?.workoutCount ?: 0
    DataSection(title = "This week", action = {
        TextButton(onClick = onEditGoal) { Text("Weekly goal", color = MaterialTheme.colorScheme.primary) }
    }) {
        Text("$count / $safeGoal workouts", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface)
        GoalProgress(count, safeGoal)
    }
}

@Composable
internal fun RecentWeeks(history: List<WeeklyVolume>, goal: Int, onNavigateToWorkout: () -> Unit) {
    val zone = TimeZone.currentSystemDefault()
    val safeGoal = goal.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (history.isEmpty()) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("No previous weeks", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onNavigateToWorkout) { Text("Start workout", color = MaterialTheme.colorScheme.primary) }
            }
        }
        history.asReversed().forEach { week ->
            val start = week.weekStart.toLocalDateTime(zone).date
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(dateRangeLabel(start, start.plus(WEEK_END_DAY_OFFSET, DateTimeUnit.DAY)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${week.workoutCount} / $safeGoal", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface)
                }
                GoalProgress(week.workoutCount, safeGoal)
            }
        }
    }
}

@Composable
private fun GoalProgress(count: Int, goal: Int) {
    LinearProgressIndicator(
        progress = { weeklyGoalProgress(count, goal) },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).clearAndSetSemantics {
            contentDescription = "$count of ${goal.coerceAtLeast(1)} workouts"
        },
        color = MaterialTheme.colorScheme.primary,
        trackColor = DataVisualStyle.track,
        drawStopIndicator = {},
    )
}

internal fun weeklyGoalProgress(count: Int, goal: Int): Float =
    (count.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f)

internal fun dateRangeLabel(start: LocalDate, end: LocalDate): String {
    fun month(date: LocalDate) = date.month.name.take(MONTH_ABBREVIATION_LENGTH).lowercase()
        .replaceFirstChar { it.uppercase() }
    return when {
        start.year != end.year -> "${month(start)} ${start.dayOfMonth}, ${start.year} – " +
            "${month(end)} ${end.dayOfMonth}, ${end.year}"
        start.month != end.month -> "${month(start)} ${start.dayOfMonth} – ${month(end)} ${end.dayOfMonth}, ${end.year}"
        else -> "${month(start)} ${start.dayOfMonth}–${end.dayOfMonth}, ${end.year}"
    }
}

@Composable
private fun EmptyChart() {
    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(Res.string.no_data_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatMuscleGroup(group: MuscleGroup): String = group.name.lowercase()
    .split('_').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }

private fun formatVolume(kg: Double, weightUnit: WeightUnit): String {
    val value = if (weightUnit == WeightUnit.LBS) kg * 2.20462 else kg
    return if (value >= 1000.0) "${(value / 1000).toFixedDecimals(1)}k" else value.toFixedDecimals(0)
}

internal fun formatCompactVolume(kg: Double, weightUnit: WeightUnit): String {
    val converted = if (weightUnit == WeightUnit.LBS) kg * 2.20462 else kg
    if (converted.isNaN() || converted <= 0.0) return "0"
    if (!converted.isFinite()) return "∞"
    var (divisor, suffix) = when {
        converted >= VOLUME_TRILLION -> VOLUME_TRILLION to "T"
        converted >= VOLUME_BILLION -> VOLUME_BILLION to "B"
        converted >= VOLUME_MILLION -> VOLUME_MILLION to "M"
        converted >= VOLUME_THOUSAND -> VOLUME_THOUSAND to "k"
        else -> 1.0 to ""
    }
    var rounded = round(converted / divisor * DISPLAY_DECIMAL_SCALE) / DISPLAY_DECIMAL_SCALE
    val roundsToNextUnit = if (suffix.isEmpty()) round(converted) >= VOLUME_THOUSAND else rounded >= VOLUME_THOUSAND
    if (roundsToNextUnit) {
        when (suffix) {
            "" -> {
                divisor = VOLUME_THOUSAND
                suffix = "k"
            }
            "k" -> {
                divisor = VOLUME_MILLION
                suffix = "M"
            }
            "M" -> {
                divisor = VOLUME_BILLION
                suffix = "B"
            }
            "B" -> {
                divisor = VOLUME_TRILLION
                suffix = "T"
            }
        }
        rounded = round(converted / divisor * DISPLAY_DECIMAL_SCALE) / DISPLAY_DECIMAL_SCALE
    }
    val number = if (suffix.isEmpty()) {
        round(converted).toLong().toString()
    } else if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        rounded.toString()
    }
    return number + suffix
}
