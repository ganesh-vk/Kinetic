@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.screens.data

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.presentation.data.DataScreenModel
import app.kinetic.workout.presentation.data.DataUiState
import app.kinetic.workout.presentation.data.MonthlyReportMetric
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.ui.screens.data.components.DataVisualStyle
import app.kinetic.workout.ui.screens.data.components.MonthlyBarChartSection
import app.kinetic.workout.ui.screens.data.components.MonthlyCalendarHeatmap
import app.kinetic.workout.ui.screens.data.components.MonthlyMuscleRadarChartSection
import app.kinetic.workout.ui.screens.data.components.MonthlyPersonalRecords
import app.kinetic.workout.ui.screens.data.components.MonthlySummaryCards
import app.kinetic.workout.ui.screens.data.components.VOLUME_DELTA_MIN_KG
import app.kinetic.workout.ui.screens.data.components.deltaSign
import app.kinetic.workout.ui.screens.data.components.formatCountDelta
import app.kinetic.workout.ui.screens.data.components.formatDurationDelta
import app.kinetic.workout.ui.screens.data.components.formatReportDuration
import app.kinetic.workout.ui.screens.data.components.formatSummaryVolume
import app.kinetic.workout.ui.screens.data.components.formatVolumeDelta
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Arrow_back
import com.composables.icons.materialsymbols.outlined.Chevron_left
import com.composables.icons.materialsymbols.outlined.Chevron_right

@Composable
fun MonthlyReportScreen(
    screenModel: DataScreenModel,
    onBack: () -> Unit = {},
    onNavigateToExerciseStats: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()
    DataDateEffect(screenModel, browsingReport = true)
    val today = state.today
    val currentMonth = ReportMonth(today.year, today.month)
    val canGoPrevious = state.earliestReportMonth?.let { it != state.reportMonth } == true
    val canGoNext = state.reportMonth != currentMonth

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            MonthlyReportAppBar(
                title = "Monthly report",
                canGoPrevious = canGoPrevious,
                canGoNext = canGoNext,
                onBack = onBack,
                onPrevious = screenModel::previousReportMonth,
                onNext = screenModel::nextReportMonth,
            )
        },
    ) { paddingValues ->
        if (state.isLoading || state.monthlyReport?.month != state.reportMonth) {
            Column(
                modifier = Modifier.fillMaxSize().padding(paddingValues),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            MonthlyReportContent(
                state = state,
                onNavigateToExerciseStats = onNavigateToExerciseStats,
                modifier = Modifier.fillMaxSize().padding(paddingValues),
            )
        }
    }
}

@Composable
internal fun MonthlyReportAppBar(
    title: String,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onBack: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        val stackNavigation = maxWidth < 288.dp || LocalDensity.current.fontScale > 1.3f
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Arrow_back,
                        contentDescription = "Back",
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                if (!stackNavigation) {
                    MonthlyReportMonthNavigation(canGoPrevious, canGoNext, onPrevious, onNext)
                }
            }
            if (stackNavigation) {
                MonthlyReportMonthNavigation(
                    canGoPrevious, canGoNext, onPrevious, onNext,
                    Modifier.align(Alignment.End),
                )
            }
        }
    }
}

@Composable
private fun MonthlyReportMonthNavigation(
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.clip(RoundedCornerShape(16.dp)).background(DataVisualStyle.surface)) {
        IconButton(onClick = onPrevious, enabled = canGoPrevious) {
            Icon(
                imageVector = MaterialSymbols.Outlined.Chevron_left,
                contentDescription = "Previous month",
            )
        }
        IconButton(onClick = onNext, enabled = canGoNext) {
            Icon(
                imageVector = MaterialSymbols.Outlined.Chevron_right,
                contentDescription = "Next month",
            )
        }
    }
}

@Composable
internal fun MonthlyReportContent(
    state: DataUiState,
    onNavigateToExerciseStats: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val report = state.monthlyReport ?: return
    var selectedMetric by rememberSaveable { mutableStateOf(MonthlyReportMetric.WORKOUTS) }

    val headlineValue = when (selectedMetric) {
        MonthlyReportMetric.WORKOUTS -> report.workoutCount.toString()
        MonthlyReportMetric.DURATION -> report.durationSeconds?.let(::formatReportDuration) ?: "—"
        MonthlyReportMetric.VOLUME -> {
            "${formatSummaryVolume(report.volumeKg, state.weightUnit)} ${weightUnitLabel(state.weightUnit).lowercase()}"
        }
        MonthlyReportMetric.SETS -> report.totalSets.toString()
    }

    val headlineDelta = when (selectedMetric) {
        MonthlyReportMetric.WORKOUTS -> formatCountDelta(report.previousWorkouts)
        MonthlyReportMetric.DURATION -> formatDurationDelta(report.previousDurationSeconds)
        MonthlyReportMetric.VOLUME -> formatVolumeDelta(report.previousVolume, state.weightUnit)
        MonthlyReportMetric.SETS -> formatCountDelta(report.previousSets)
    }

    val headlineDeltaSign = when (selectedMetric) {
        MonthlyReportMetric.WORKOUTS -> report.previousWorkouts.deltaSign()
        MonthlyReportMetric.DURATION -> report.previousDurationSeconds.deltaSign()
        MonthlyReportMetric.VOLUME -> report.previousVolume.deltaSign(VOLUME_DELTA_MIN_KG)
        MonthlyReportMetric.SETS -> report.previousSets.deltaSign()
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            MonthlyBarChartSection(
                monthLabel = report.month.label(),
                currentValueText = headlineValue,
                deltaText = headlineDelta,
                deltaSign = headlineDeltaSign,
                points = report.rolling12Months,
                selectedMetric = selectedMetric,
                weightUnit = state.weightUnit,
                onSelectMetric = { selectedMetric = it },
            )
        }

        item {
            MonthlySummaryCards(
                report = report,
                weightUnit = state.weightUnit,
            )
        }

        item {
            MonthlyPersonalRecords(
                exercisePRGroups = report.exercisePRGroups,
                totalPRCount = report.personalRecordCount,
                weightUnit = state.weightUnit,
                onNavigateToExerciseStats = onNavigateToExerciseStats,
            )
        }

        item {
            MonthlyCalendarHeatmap(
                month = report.month,
                workoutDates = report.workoutDates,
                streakWeeks = report.streakWeeks,
                firstDayOfWeek = state.firstDayOfWeek,
            )
        }

        item {
            MonthlyMuscleRadarChartSection(
                currentMonth = report.month,
                radarMuscles = report.radarMuscles,
                mainMuscleGroups = report.mainMuscleGroups,
            )
        }
    }
}
