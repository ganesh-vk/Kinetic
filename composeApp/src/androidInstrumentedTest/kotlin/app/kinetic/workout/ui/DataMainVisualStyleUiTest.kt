package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.presentation.data.DataUiState
import app.kinetic.workout.presentation.data.ProgressionPoint
import app.kinetic.workout.presentation.data.WeeklyVolume
import app.kinetic.workout.ui.components.ProgressionLineChart
import app.kinetic.workout.ui.screens.data.DataContent
import app.kinetic.workout.ui.screens.data.components.DataVisualStyle
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.roundToInt

class DataMainVisualStyleUiTest {
    @get:Rule val composeRule = createComposeRule()

    private val instant = LocalDate(2026, 10, 5).atStartOfDayIn(TimeZone.currentSystemDefault())

    @Test
    @Suppress("LongMethod")
    fun dataStyleUsesThemePrimaryAndFullEndpointWithoutChangingDefaultChart() {
        val dark = mutableStateOf(true)
        val dataStyle = mutableStateOf(true)
        var density = 1f
        var expected = Color.Unspecified
        composeRule.setContent {
            density = LocalDensity.current.density
            MaterialTheme(colorScheme = if (dark.value) darkColorScheme() else lightColorScheme()) {
                expected = MaterialTheme.colorScheme.primary
                Surface {
                    ProgressionLineChart(listOf(ProgressionPoint(instant, 25.0, "Oct 5"),
                        ProgressionPoint(instant, 100.0, "Oct 5")), Modifier.width(288.dp),
                        unit = "kg", useDataStyle = dataStyle.value)
                }
            }
        }
        listOf(true, false).forEach { isDark ->
            listOf(true, false).forEach { styled ->
                composeRule.runOnIdle { dark.value = isDark; dataStyle.value = styled }
                val chart = composeRule.onNodeWithContentDescription("2026-10-05: 25.0 kg, 2026-10-05: 100.0 kg")
                val bounds = chart.fetchSemanticsNode().boundsInRoot
                assertEquals((if (styled) 200f else 160f) * density, bounds.height, 1f)
                val pixels = chart.captureToImage().toPixelMap()
                val x = (pixels.width - 8 * density).roundToInt()
                val y = (8 * density).roundToInt()
                assertColor(expected, pixels[x, y])
                if (styled) {
                    // The solid final dot extends in every direction, including toward the canvas edge.
                    val radius = (2 * density).roundToInt()
                    assertColor(expected, pixels[x + radius, y])
                    assertColor(expected, pixels[x, y - radius])
                }
                chart.performTouchInput { click(Offset(width - 8 * density, 8 * density)) }
                composeRule.onNodeWithContentDescription("Oct 5, 2026: 100.0 kg").assertIsDisplayed()
                assertEquals(bounds, chart.fetchSemanticsNode().boundsInRoot)
            }
        }
    }

    @Test
    fun dataStyleSinglePointHitAndAccessibleSelectionResetWithChangedDatasetAtLargeText() {
        val points = mutableStateOf(listOf(ProgressionPoint(instant, 10.0, "Oct 5")))
        var density = 1f
        composeRule.setContent {
            density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                MaterialTheme {
                    ProgressionLineChart(points.value, Modifier.width(288.dp), unit = "kg", useDataStyle = true)
                }
            }
        }
        val single = composeRule.onNodeWithContentDescription("2026-10-05: 10.0 kg")
        single.performTouchInput { click(Offset(width / 2f, height - 8 * density)) }
        composeRule.onNodeWithContentDescription("Oct 5, 2026: 10.0 kg").assertDoesNotExist()
        single.performTouchInput { click(Offset(width / 2f, 8 * density)) }
        composeRule.onNodeWithContentDescription("Oct 5, 2026: 10.0 kg").assertIsDisplayed()
        composeRule.runOnIdle {
            points.value = listOf(ProgressionPoint(instant, 5.0, "Oct 5"), ProgressionPoint(instant, 20.0, "Oct 5"))
        }
        composeRule.onNodeWithContentDescription("Oct 5, 2026: 10.0 kg").assertDoesNotExist()
        val chart = composeRule.onNodeWithContentDescription("2026-10-05: 5.0 kg, 2026-10-05: 20.0 kg")
        val bounds = chart.fetchSemanticsNode().boundsInRoot
        performPointAction(chart, "Next point")
        composeRule.onNodeWithContentDescription("Oct 5, 2026: 5.0 kg").assertIsDisplayed()
        performPointAction(chart, "Next point")
        composeRule.onNodeWithContentDescription("Oct 5, 2026: 20.0 kg").assertIsDisplayed()
        performPointAction(chart, "Previous point")
        composeRule.onNodeWithContentDescription("Oct 5, 2026: 5.0 kg").assertIsDisplayed()
        assertEquals(bounds, chart.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun weeklyVolumeDrawAndHitGeometryAgreeAtFinalEndpoint() {
        var density = 1f
        var accent = Color.Unspecified
        composeRule.setContent {
            density = LocalDensity.current.density
            MaterialTheme(colorScheme = darkColorScheme()) {
                accent = MaterialTheme.colorScheme.primary
                DataContent(DataUiState(isLoading = false, weeklyVolumeHistory = listOf(
                    WeeklyVolume(instant, 25.0, 1), WeeklyVolume(instant, 100.0, 1),
                )), {}, {}, {}, {}, {}, {}, {}, {})
            }
        }
        val description = "2026-10-05: 25 KG, 2026-10-05: 100 KG"
        composeRule.onNode(dataVerticalList).performScrollToNode(hasContentDescription(description))
        val chart = composeRule.onNodeWithContentDescription(description).assertIsDisplayed()
        val pixels = chart.captureToImage().toPixelMap()
        assertColor(accent, pixels[(pixels.width - 8 * density).roundToInt(), (8 * density).roundToInt()])
        chart.performTouchInput { click(Offset(width - 8 * density, 8 * density)) }
        composeRule.onNodeWithContentDescription("Oct 5, 2026: 100 KG").assertIsDisplayed()
    }

    @Test
    fun textTabsKeepAccentIndicatorAndWeeklyGoalActionAtLargeText() {
        var accent = Color.Unspecified
        var density = 1f
        var edits = 0
        composeRule.setContent {
            density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    accent = MaterialTheme.colorScheme.primary
                    Box(Modifier.width(288.dp)) {
                        DataContent(DataUiState(isLoading = false), {}, {}, {}, {}, {}, { edits++ }, {}, {})
                    }
                }
            }
        }
        listOf("Overview", "Progression", "Consistency").forEach { label ->
            val tab = composeRule.onNode(hasText(label) and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            tab.performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
            val layouts = mutableListOf<TextLayoutResult>()
            tab.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            composeRule.runOnIdle {
                val layout = layouts.single()
                assertEquals(1, layout.lineCount)
                assertFalse(layout.isLineEllipsized(0))
                assertTrue(layout.getLineRight(0) <= layout.size.width + 1f)
            }
            val pixels = tab.captureToImage().toPixelMap()
            // The short accent pill sits 4-7 dp above the selected tab's bottom edge.
            assertColor(accent, pixels[pixels.width / 2, pixels.height - (5.5f * density).roundToInt()])
        }
        composeRule.onNodeWithText("0 / 3 workouts").assertIsDisplayed()
        composeRule.onNodeWithText("Weekly goal").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, edits) }
    }

    private fun performPointAction(chart: SemanticsNodeInteraction, label: String) {
        val action = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }
        composeRule.runOnIdle { assertTrue(action.action()) }
    }

    private fun assertColor(expected: Color, actual: Color) {
        assertEquals(expected.red, actual.red, 0.04f)
        assertEquals(expected.green, actual.green, 0.04f)
        assertEquals(expected.blue, actual.blue, 0.04f)
    }
}
