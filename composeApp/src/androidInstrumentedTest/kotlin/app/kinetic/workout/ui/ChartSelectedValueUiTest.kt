package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.presentation.data.ProgressionPoint
import app.kinetic.workout.ui.components.ChartSelectedValue
import app.kinetic.workout.ui.components.ChartValue
import app.kinetic.workout.ui.components.ProgressionLineChart
import app.kinetic.workout.ui.theme.KineticTheme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChartSelectedValueUiTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    @Suppress("LongMethod")
    fun readoutReservesSpaceAndKeepsHierarchyWithoutClippingAcrossThemesAndFontScales() {
        val values = listOf(ChartValue("Oct 5, 2026", "82.5", "kg"),
            ChartValue("September 2026 · Shoulders", "123456.5", "sets"))
        val selected = mutableStateOf<Int?>(null)
        val fontScale = mutableStateOf(1f)
        val theme = mutableStateOf(ThemePresets.default)
        var primary = Color.Unspecified
        var muted = Color.Unspecified
        var container = Color.Unspecified
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale.value)) {
                KineticTheme(theme.value) {
                    primary = MaterialTheme.colorScheme.primary
                    muted = MaterialTheme.colorScheme.onSurfaceVariant
                    container = MaterialTheme.colorScheme.surfaceContainerHigh
                    ChartSelectedValue(values, selected.value, Modifier.width(248.dp).testTag("readout"))
                }
            }
        }
        ThemePresets.sources.values.forEach { source ->
            listOf(1f, 2f).forEach { scale ->
                composeRule.runOnIdle {
                    theme.value = PaletteTheme.parse(source).getOrThrow()
                    fontScale.value = scale
                    selected.value = null
                }
                composeRule.onNodeWithContentDescription(values[0].description).assertDoesNotExist()
                val initialBounds = composeRule.onNodeWithTag("readout").fetchSemanticsNode().boundsInRoot
                values.indices.forEach { index ->
                    composeRule.runOnIdle { selected.value = index }
                    val point = values[index]
                    val readout = composeRule.onNodeWithContentDescription(point.description).assertIsDisplayed()
                    assertEquals(LiveRegionMode.Polite, readout.fetchSemanticsNode().config[SemanticsProperties.LiveRegion])
                    assertEquals(initialBounds, composeRule.onNodeWithTag("readout").fetchSemanticsNode().boundsInRoot)
                    val contextLayouts = mutableListOf<TextLayoutResult>()
                    val valueLayouts = mutableListOf<TextLayoutResult>()
                    composeRule.onNodeWithText(point.context, useUnmergedTree = true)
                        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(contextLayouts) }
                    composeRule.onNodeWithText("${point.value} ${point.unit}", useUnmergedTree = true)
                        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(valueLayouts) }
                    composeRule.runOnIdle {
                        val context = contextLayouts.single()
                        val value = valueLayouts.single()
                        listOf(context, value).forEach { layout ->
                            // Compose's paragraph can retain maxWidth after Text shrinks to its intrinsic width.
                            // Check rendered lines, not didOverflowWidth's paragraph-box comparison.
                            repeat(layout.lineCount) { line ->
                                assertTrue("Text must fit at ${scale}×: ${layout.layoutInput.text}",
                                    layout.getLineLeft(line) >= -1f && layout.getLineRight(line) <= layout.size.width + 1f)
                                assertTrue("Text must not be truncated", !layout.isLineEllipsized(line))
                            }
                            assertTrue("Text height must fit", layout.multiParagraph.height <= layout.size.height + 1f)
                        }
                        assertEquals(muted, context.layoutInput.style.color)
                        assertEquals(primary, value.layoutInput.style.color)
                        val unitStyle = value.layoutInput.text.spanStyles.single().item
                        assertEquals(muted, unitStyle.color)
                        assertTrue(unitStyle.fontSize.value < value.layoutInput.style.fontSize.value)
                        assertTrue(context.layoutInput.style.fontSize.value < value.layoutInput.style.fontSize.value)
                    }
                    val pixels = readout.captureToImage().toPixelMap()
                    val fill = pixels[pixels.width / 2, 2]
                    assertEquals(container.red, fill.red, 0.04f)
                    assertEquals(container.green, fill.green, 0.04f)
                    assertEquals(container.blue, fill.blue, 0.04f)
                }
            }
        }
    }

    @Test
    fun progressionAxisAndPlotStayAlignedWhileInspectingDifferentValuesAtLargeText() {
        val fontScale = mutableStateOf(1f)
        val date = LocalDate(2026, 10, 5).atStartOfDayIn(TimeZone.currentSystemDefault())
        val points = listOf(ProgressionPoint(date, 5.0, "Oct 5"), ProgressionPoint(date, 123456.5, "Oct 5"))
        val description = "2026-10-05: 5.0 kg, 2026-10-05: 123456.5 kg"
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale.value)) {
                KineticTheme(ThemePresets.default) {
                    Column(Modifier.width(288.dp)) {
                        ProgressionLineChart(points, unit = "kg", axisMaxLabel = "123k", minPlotWidth = 280.dp * fontScale.value)
                    }
                }
            }
        }
        listOf(1f, 2f).forEach { scale ->
            composeRule.runOnIdle { fontScale.value = scale }
            val chart = composeRule.onNodeWithContentDescription(description)
            val initialBounds = chart.fetchSemanticsNode().boundsInRoot
            val axis = composeRule.onNodeWithText("123k").fetchSemanticsNode().boundsInRoot
            assertTrue(axis.top >= initialBounds.top && axis.bottom <= initialBounds.bottom)
            repeat(2) {
                val actions = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions]
                composeRule.runOnIdle { actions.first { it.label == "Previous point" }.action() }
            }
            composeRule.onNodeWithContentDescription("Oct 5, 2026: 5.0 kg").assertIsDisplayed()
            assertEquals(initialBounds, chart.fetchSemanticsNode().boundsInRoot)
            val actions = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            composeRule.runOnIdle { actions.first { it.label == "Next point" }.action() }
            composeRule.onNodeWithContentDescription("Oct 5, 2026: 123456.5 kg").assertIsDisplayed()
            assertEquals(initialBounds, chart.fetchSemanticsNode().boundsInRoot)
            val readout = composeRule.onNodeWithContentDescription("Oct 5, 2026: 123456.5 kg")
            val readoutBounds = readout.fetchSemanticsNode().boundsInRoot
            composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
                .performSemanticsAction(SemanticsActions.ScrollBy) { it(10_000f, 0f) }
            readout.assertIsDisplayed()
            assertEquals(readoutBounds, readout.fetchSemanticsNode().boundsInRoot)
            if (scale > 1f) assertTrue(chart.fetchSemanticsNode().boundsInRoot.left < initialBounds.left)
        }
    }

    @Test
    fun fractionalDensityWrapBoundaryKeepsReservedHeightForEverySelection() {
        val selected = mutableStateOf<Int?>(null)
        val fontScale = mutableStateOf(1f)
        val values = listOf(ChartValue("Oct 5, 2026", "1", "kg"),
            ChartValue("September 2026", "123456.5", "sets"))
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2.625f, fontScale.value)) {
                KineticTheme(ThemePresets.default) {
                    val density = LocalDensity.current
                    val textWidth = rememberTextMeasurer().measure(values.last().context,
                        MaterialTheme.typography.labelMedium, softWrap = false).size.width
                    // One pixel below a measured line boundary exposes per-edge rounding differences.
                    val width = with(density) { (textWidth + 2 * 12.dp.roundToPx() - 1).toDp() }
                    ChartSelectedValue(values, selected.value, Modifier.width(width).testTag("fractional-readout"))
                }
            }
        }
        listOf(1f, 2f).forEach { scale ->
            composeRule.runOnIdle { fontScale.value = scale; selected.value = null }
            val slot = composeRule.onNodeWithTag("fractional-readout")
            val initialBounds = slot.fetchSemanticsNode().boundsInRoot
            values.indices.forEach { index ->
                composeRule.runOnIdle { selected.value = index }
                composeRule.onNodeWithContentDescription(values[index].description).assertIsDisplayed()
                assertEquals(initialBounds, slot.fetchSemanticsNode().boundsInRoot)
            }
        }
    }

    @Test
    fun durationNumbersStayProminentWhileEachUnitIsSmallerAndMuted() {
        var primary = Color.Unspecified
        var muted = Color.Unspecified
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                primary = MaterialTheme.colorScheme.primary
                muted = MaterialTheme.colorScheme.onSurfaceVariant
                ChartSelectedValue(listOf(ChartValue("October 2026", "1h 30min")), 0, Modifier.width(248.dp))
            }
        }
        composeRule.onNodeWithContentDescription("October 2026: 1h 30min").assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText("1h 30min", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        composeRule.runOnIdle {
            val input = layouts.single().layoutInput
            assertEquals(primary, input.style.color)
            assertEquals(listOf("h", "min"), input.text.spanStyles.map { input.text.text.substring(it.start, it.end) })
            input.text.spanStyles.forEach { span ->
                assertEquals(muted, span.item.color)
                assertTrue(span.item.fontSize.value < input.style.fontSize.value)
            }
        }
    }
}
