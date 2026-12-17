@file:Suppress("MagicNumber") // Pixel tolerances and narrow/large-text fixtures.

package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.ui.screens.data.components.DataChoices
import app.kinetic.workout.ui.screens.data.components.DataSection
import app.kinetic.workout.ui.screens.data.components.DataVisualStyle
import app.kinetic.workout.ui.theme.KineticTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DataSharedControlsStyleTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun trackFreeChoicesSitOnTheSectionSurfaceInEveryPreset() {
        val theme = mutableStateOf(ThemePresets.default)
        val selected = mutableStateOf("first")
        var surface = Color.Unspecified
        composeRule.setContent {
            KineticTheme(theme.value) {
                surface = DataVisualStyle.surface
                Surface(color = surface) {
                    DataChoices("Metric", listOf("first" to "First", "second" to "Second"), selected.value,
                        { selected.value = it }, Modifier.testTag("track"))
                }
            }
        }

        ThemePresets.sources.forEach { (_, source) ->
            composeRule.runOnIdle {
                theme.value = PaletteTheme.parse(source).getOrThrow()
                selected.value = "first"
            }
            val first = composeRule.onNodeWithContentDescription("Metric: First").assertIsSelected()
            val second = composeRule.onNodeWithContentDescription("Metric: Second").assertIsNotSelected()
            val firstPixels = first.captureToImage().toPixelMap()
            val secondPixels = second.captureToImage().toPixelMap()
            // Only the selected label gets a pill; the row itself has no track.
            assertColor(surface, firstPixels[firstPixels.width / 2, 1])
            assertColor(surface, secondPixels[secondPixels.width / 2, 1])
            val pixels = composeRule.onNodeWithTag("track").captureToImage().toPixelMap()
            assertColor(surface, pixels[pixels.width - 1, pixels.height / 2])
            // Semantic activation avoids carrying a platform-rendered tap ripple into the next palette sample.
            second.assertHeightIsAtLeast(48.dp)
                .performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }.assertIsSelected()
            first.assertIsNotSelected()
        }
    }

    @Test
    fun narrowLargeTextChoicesKeepFullLabelsAndCallbacks() {
        val labels = listOf("1M", "3M", "6M", "1Y", "All")
        val selected = mutableStateOf("1 mo")
        val callbacks = mutableListOf<String>()
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                KineticTheme(ThemePresets.default) {
                    Box(Modifier.requiredWidth(288.dp)) {
                        DataChoices("Range", labels.map { it to it }, selected.value,
                            { callbacks += it; selected.value = it })
                    }
                }
            }
        }
        val nodes = labels.map { composeRule.onNodeWithContentDescription("Range: $it") }
        labels.zip(nodes).forEach { (label, node) ->
            node.performScrollTo().assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            composeRule.runOnIdle {
                val layout = layouts.single()
                assertEquals(label, layout.layoutInput.text.text)
                assertEquals(2f, layout.layoutInput.density.fontScale, 0f)
                assertEquals(1, layout.lineCount)
                assertFalse(layout.hasVisualOverflow)
                assertFalse(layout.isLineEllipsized(0))
            }
            node.performClick().assertIsSelected()
            nodes.filter { it != node }.forEach { it.assertIsNotSelected() }
        }
        composeRule.runOnIdle { assertEquals(labels, callbacks) }
    }

    @Test
    fun sectionKeepsHeadingSemanticsAndBorderlessThemeSurface() {
        val theme = mutableStateOf(ThemePresets.default)
        var surface = Color.Unspecified
        composeRule.setContent {
            KineticTheme(theme.value) {
                surface = DataVisualStyle.surface
                DataSection("Volume", Modifier.testTag("section")) { Text("120 kg") }
            }
        }
        ThemePresets.sources.forEach { (_, source) ->
            composeRule.runOnIdle { theme.value = PaletteTheme.parse(source).getOrThrow() }
            composeRule.onNodeWithText("Volume")
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            composeRule.onNodeWithText("120 kg").assertIsDisplayed()
            val pixels = composeRule.onNodeWithTag("section").captureToImage().toPixelMap()
            assertColor(surface, pixels[0, pixels.height / 2])
            assertColor(surface, pixels[pixels.width - 1, pixels.height / 2])
        }
    }

    private fun assertColor(expected: Color, actual: Color) {
        assertEquals(expected.red, actual.red, 0.02f)
        assertEquals(expected.green, actual.green, 0.02f)
        assertEquals(expected.blue, actual.blue, 0.02f)
    }
}
