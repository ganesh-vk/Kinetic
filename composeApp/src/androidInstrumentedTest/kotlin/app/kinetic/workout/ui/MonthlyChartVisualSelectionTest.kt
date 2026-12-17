@file:Suppress("MagicNumber")

package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.data.MonthlyReportMetric
import app.kinetic.workout.presentation.data.MonthlyTrendPoint
import app.kinetic.workout.presentation.data.RadarMuscle
import app.kinetic.workout.presentation.data.RadarMuscleDistribution
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.ui.screens.data.components.MonthlyBarChartSection
import app.kinetic.workout.ui.screens.data.components.MonthlyMuscleRadarChartSection
import app.kinetic.workout.ui.theme.KineticTheme
import kotlinx.datetime.Month
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MonthlyChartVisualSelectionTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun previousMonthValueKeepsReadableContrastInLightTheme() {
        var density = 1f
        var background = Color.Unspecified
        composeRule.setContent {
            density = LocalDensity.current.density
            KineticTheme(PaletteTheme.parse(ThemePresets.sources.getValue("GitHub Light")).getOrThrow()) {
                background = MaterialTheme.colorScheme.surfaceContainerHigh
                MonthlyMuscleRadarChartSection(ReportMonth(2026, Month.OCTOBER),
                    RadarMuscle.entries.map { RadarMuscleDistribution(it, 10.0, 5.0) }, emptyList())
            }
        }
        val chart = composeRule.onNodeWithContentDescription("October 2026, Core: 10 sets", substring = true)
        repeat(7) {
            val next = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Next point" }
            composeRule.runOnIdle { assertTrue(next.action()) }
        }
        val pixels = composeRule.onNodeWithContentDescription("September 2026 · Core: 5 sets")
            .assertIsDisplayed().captureToImage().toPixelMap()
        // Inspect the first numeric glyph, excluding the independently styled unit/context.
        val contrast = (pixels.height / 2 until pixels.height - (12 * density).toInt()).maxOf { y ->
            ((12 * density).toInt() until (26 * density).toInt()).maxOf { x ->
                val ink = pixels[x, y]
                (maxOf(ink.luminance(), background.luminance()) + 0.05f) /
                    (minOf(ink.luminance(), background.luminance()) + 0.05f)
            }
        }
        assertTrue("Previous-month value contrast: $contrast", contrast >= 4.5f)
    }

    @Test
    fun barTopsRemainSelectableAfterFontScaleChanges() {
        val fontScale = mutableStateOf(1f)
        var density = 1f
        val points = Month.values().mapIndexed { index, month ->
            MonthlyTrendPoint(ReportMonth(2026, month), month.name.take(1), if (index == 0) 5 else 1,
                3600, 100.0, 10, index == 0)
        }
        composeRule.setContent {
            density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale.value)) {
                KineticTheme(ThemePresets.default) {
                    Column(Modifier.width(288.dp).verticalScroll(rememberScrollState())) {
                        MonthlyBarChartSection("January 2026", "5", null, points,
                            MonthlyReportMetric.WORKOUTS, WeightUnit.KG, {})
                    }
                }
            }
        }
        listOf(1f, 2f).forEach { scale ->
            composeRule.runOnIdle { fontScale.value = scale }
            val chart = composeRule.onNodeWithContentDescription("Workouts, monthly trend.", substring = true)
            chart.performScrollTo()
            val chartSize = chart.fetchSemanticsNode().size
            chart.performTouchInput { click(Offset(chartSize.width / 24f, 4 * density)) }
            composeRule.onNodeWithContentDescription("January 2026: 5 workouts")
                .performScrollTo().assertIsDisplayed()
            chart.performScrollTo()
            chart.performTouchInput {
                click(Offset(chartSize.width * 1.5f / 12, 4 * density + (chartSize.height - 8 * density) * 0.8f))
            }
            composeRule.onNodeWithContentDescription("February 2026: 1 workouts")
                .performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun radarComparisonRetainsAccessibleSeriesAndMonthReadoutsAtLargeText() {
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                KineticTheme(ThemePresets.default) {
                    Column(Modifier.width(288.dp).verticalScroll(rememberScrollState())) {
                        MonthlyMuscleRadarChartSection(ReportMonth(2026, Month.OCTOBER),
                            RadarMuscle.entries.map { RadarMuscleDistribution(it, 10.0, 5.0) }, emptyList())
                    }
                }
            }
        }
        val chart = composeRule.onNodeWithContentDescription("October 2026, Core: 10 sets", substring = true)
        fun selectNextPoint() {
            val next = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Next point" }
            composeRule.runOnIdle { assertTrue(next.action()) }
        }
        selectNextPoint()
        composeRule.onNodeWithContentDescription("October 2026 · Core: 10 sets")
            .performScrollTo().assertIsDisplayed()
        repeat(6) { selectNextPoint() }
        composeRule.onNodeWithContentDescription("September 2026 · Core: 5 sets")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("September 2026, previous month, dashed series").assertExists()
        composeRule.onNodeWithContentDescription("October 2026, current month, solid series").assertExists()
    }
}
