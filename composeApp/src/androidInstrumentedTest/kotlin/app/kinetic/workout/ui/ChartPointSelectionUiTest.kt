package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.data.ProgressionPoint
import app.kinetic.workout.presentation.data.MonthlyReportMetric
import app.kinetic.workout.presentation.data.MonthlyTrendPoint
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.presentation.data.RadarMuscle
import app.kinetic.workout.presentation.data.RadarMuscleDistribution
import app.kinetic.workout.presentation.exercise.ExerciseProgressionMetric
import app.kinetic.workout.presentation.exercise.ExerciseProgressionPoint
import app.kinetic.workout.presentation.home.ActivityDay
import app.kinetic.workout.ui.components.ActivityHeatmap
import app.kinetic.workout.ui.components.ProgressionLineChart
import app.kinetic.workout.ui.screens.exercise.ExerciseProgressionChart
import app.kinetic.workout.ui.screens.data.components.MonthlyBarChartSection
import app.kinetic.workout.ui.screens.data.components.MonthlyMuscleRadarChartSection
import app.kinetic.workout.ui.theme.KineticTheme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class ChartPointSelectionUiTest {
    @get:Rule val composeRule = createComposeRule()
    private val date = LocalDate(2026, 10, 3)
    private val instant = date.atStartOfDayIn(TimeZone.currentSystemDefault())

    @Test
    fun narrowProgressionSelectsSinglePointClearsChangedDataAndOffersAccessibleActions() {
        val data = mutableStateOf(listOf(ProgressionPoint(instant, 10.0, "Oct 3")))
        val theme = mutableStateOf(ThemePresets.default)
        val fontScale = mutableStateOf(1f)
        var density = 1f
        composeRule.setContent {
            density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale.value)) {
                KineticTheme(theme.value) {
                    ProgressionLineChart(data.value, Modifier.width(288.dp), unit = "kg")
                }
            }
        }
        val label = "2026-10-03: 10.0 kg"
        val chart = composeRule.onNodeWithContentDescription(label)
        chart.performTouchInput { click(Offset(width / 2f, height - 8 * density)) }
        composeRule.onNodeWithContentDescription("Oct 3, 2026: 10.0 kg").assertDoesNotExist()
        val initialBounds = chart.fetchSemanticsNode().boundsInRoot
        chart.performTouchInput { click(Offset(width / 2f, 8 * density)) }
        composeRule.onNodeWithContentDescription("Oct 3, 2026: 10.0 kg").assertIsDisplayed()
        assertEquals(initialBounds, chart.fetchSemanticsNode().boundsInRoot)
        composeRule.runOnIdle {
            data.value = listOf(ProgressionPoint(instant, 20.0, "Oct 3"))
            theme.value = PaletteTheme.parse(ThemePresets.sources.getValue("AMOLED Pure Black")).getOrThrow()
            fontScale.value = 2f
        }
        composeRule.onNodeWithContentDescription("Oct 3, 2026: 10.0 kg").assertDoesNotExist()
        val updated = composeRule.onNodeWithContentDescription("2026-10-03: 20.0 kg")
        val enlargedBounds = updated.fetchSemanticsNode().boundsInRoot
        val actions = updated.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        composeRule.runOnIdle { assertTrue(actions.first { it.label == "Next point" }.action()) }
        composeRule.onNodeWithContentDescription("Oct 3, 2026: 20.0 kg").assertIsDisplayed()
        assertEquals(enlargedBounds, updated.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun monthlyBarSelectionShowsMonthAndUnitsAndResetsWhenMetricChanges() {
        val metric = mutableStateOf(MonthlyReportMetric.WORKOUTS)
        val month = ReportMonth(2026, Month.OCTOBER)
        var density = 1f
        composeRule.setContent {
            density = LocalDensity.current.density
            KineticTheme(ThemePresets.default) {
                MonthlyBarChartSection("October 2026", "5", null,
                    listOf(MonthlyTrendPoint(month, "O", 5, 3600, 100.0, 10, true)),
                    metric.value, WeightUnit.KG, { metric.value = it }, Modifier.width(288.dp))
            }
        }
        composeRule.onNodeWithContentDescription("Workouts, monthly trend. October 2026: 5")
            .performTouchInput { click(Offset(width / 2f, 2 * density)) }
        composeRule.onNodeWithContentDescription("October 2026: 5 workouts").assertIsDisplayed()
        composeRule.runOnIdle { metric.value = MonthlyReportMetric.SETS }
        composeRule.onNodeWithContentDescription("October 2026: 5 workouts").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Sets, monthly trend. October 2026: 10")
            .performTouchInput { click(Offset(width / 2f, 2 * density)) }
        composeRule.onNodeWithContentDescription("October 2026: 10 sets").assertIsDisplayed()
    }

    @Test
    fun radarSelectsCurrentAndPreviousPlottedValuesWithMonthAndUnit() {
        var density = 1f
        composeRule.setContent {
            density = LocalDensity.current.density
            KineticTheme(ThemePresets.default) {
                MonthlyMuscleRadarChartSection(ReportMonth(2026, Month.OCTOBER),
                    listOf(RadarMuscleDistribution(RadarMuscle.CORE, 10.0, 5.0)),
                    emptyList(), Modifier.width(288.dp))
            }
        }
        val chart = composeRule.onNodeWithContentDescription("October 2026, Core: 10 sets", substring = true)
        chart.performTouchInput { click(Offset(width / 2f + 80 * density, height / 2f)) }
        composeRule.onNodeWithContentDescription("October 2026 · Core: 10 sets").assertIsDisplayed()
        chart.performTouchInput { click(Offset(width / 2f + 40 * density, height / 2f)) }
        composeRule.onNodeWithContentDescription("September 2026 · Core: 5 sets").assertIsDisplayed()
    }

    @Test
    fun exerciseUnitsUpdateWithMetricAndWeightUnitWithoutStaleHitCoordinates() {
        val metric = mutableStateOf(ExerciseProgressionMetric.DURATION)
        val unit = mutableStateOf(WeightUnit.KG)
        val selected = mutableStateOf<Int?>(null)
        var density = 1f
        composeRule.setContent {
            density = LocalDensity.current.density
            KineticTheme(ThemePresets.default) {
                Column(Modifier.width(288.dp)) {
                    ExerciseProgressionChart(listOf(ExerciseProgressionPoint("1", instant, 90.0, "Oct 3")),
                        metric.value, unit.value, selected.value, { selected.value = it })
                }
            }
        }
        composeRule.onNodeWithContentDescription("2026-10-03: 01:30 min:sec")
            .performTouchInput { click(Offset(165 * density, 20 * density)) }
        composeRule.runOnIdle { assertEquals(0, selected.value); metric.value = ExerciseProgressionMetric.TOP_SET }
        composeRule.onNodeWithContentDescription("2026-10-03: 90.0 KG").assertIsDisplayed()
        composeRule.runOnIdle { unit.value = WeightUnit.LBS; selected.value = null }
        composeRule.onNodeWithContentDescription("2026-10-03: 198.4 LBS")
            .performTouchInput { click(Offset(165 * density, 20 * density)) }
        composeRule.runOnIdle { assertEquals(0, selected.value) }
    }

    @Test
    fun exerciseSameDateSelectsNearestValueNotFirstXAndRejectsDistantTap() {
        val selected = mutableStateOf<Int?>(null)
        var density = 1f
        val points = listOf(10.0, 100.0).mapIndexed { index, value ->
            ExerciseProgressionPoint("$index", instant, value, "Oct 3")
        }
        composeRule.setContent {
            density = LocalDensity.current.density
            KineticTheme(ThemePresets.default) {
                Column(Modifier.width(288.dp)) {
                    ExerciseProgressionChart(points, ExerciseProgressionMetric.TOTAL_REPS, WeightUnit.KG,
                        selected.value, { selected.value = it })
                }
            }
        }
        val chart = composeRule.onNodeWithContentDescription("2026-10-03: 10 reps, 2026-10-03: 100 reps")
        chart.performTouchInput { click(Offset(165 * density, 20 * density)) }
        composeRule.runOnIdle { assertEquals(1, selected.value) }
        chart.performTouchInput { click(Offset(10 * density, 75 * density)) }
        composeRule.runOnIdle { assertEquals(1, selected.value) }
        chart.performTouchInput { click(Offset(165 * density, 130 * density)) }
        composeRule.runOnIdle { assertEquals(0, selected.value) }
    }

    @Test
    fun calendarWorkoutDotHasNoFillAndSelectionOutlineSurvivesEveryPreset() {
        val theme = mutableStateOf(ThemePresets.default)
        val selected = mutableStateOf<LocalDate?>(null)
        var expectedFill = Color.Unspecified
        var selectedFill = Color.Unspecified
        var primary = Color.Unspecified
        composeRule.setContent {
            KineticTheme(theme.value) {
                primary = MaterialTheme.colorScheme.primary
                expectedFill = MaterialTheme.colorScheme.surface
                selectedFill = MaterialTheme.colorScheme.surface
                Surface {
                    ActivityHeatmap(listOf(ActivityDay(instant, 100.0, 2)), LocalDate(2026, 10, 1),
                        false, false, {}, modifier = Modifier.width(336.dp), selectedDay = selected.value,
                        onDaySelected = { selected.value = it })
                }
            }
        }
        ThemePresets.sources.forEach { (_, source) ->
            composeRule.runOnIdle {
                theme.value = PaletteTheme.parse(source).getOrThrow()
                selected.value = null
            }
            val node = composeRule.onNodeWithContentDescription("October 3, 2026, 2 workouts")
            val pixels = node.captureToImage().toPixelMap()
            assertColor(expectedFill, pixels[(pixels.width * 0.25f).toInt(), pixels.height / 2])
            // The dot spans 36–39dp of a 48dp cell, above the ring's 43dp inner edge.
            val dotY = (pixels.height * 37.5f / 48f).toInt()
            assertColor(primary, pixels[pixels.width / 2, dotY])
            // Avoid sampling the transient Android tap ripple as the selected background.
            node.performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
            val selectedNode = composeRule.onNodeWithContentDescription("October 3, 2026, 2 workouts, selected")
            val selectedPixels = selectedNode.captureToImage().toPixelMap()
            assertColor(selectedFill, selectedPixels[(selectedPixels.width * 0.25f).toInt(), selectedPixels.height / 2])
            assertColor(primary, selectedPixels[selectedPixels.width / 2, dotY])
            assertColor(selectedFill, selectedPixels[selectedPixels.width / 2, (selectedPixels.height * 41f / 48f).toInt()])
            assertTrue((0 until selectedPixels.width).any { x ->
                val c = selectedPixels[x, selectedPixels.height / 2]
                abs(c.red - primary.red) < 0.04f && abs(c.green - primary.green) < 0.04f && abs(c.blue - primary.blue) < 0.04f
            })
            composeRule.onNodeWithText("3", useUnmergedTree = true).assertIsDisplayed()
        }
    }

    private fun assertColor(expected: Color, actual: Color) {
        assertEquals(expected.red, actual.red, 0.04f)
        assertEquals(expected.green, actual.green, 0.04f)
        assertEquals(expected.blue, actual.blue, 0.04f)
    }
}
