package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.ui.components.BottomNavScreen
import app.kinetic.workout.ui.components.KineticBottomNavBar
import app.kinetic.workout.ui.components.KineticTopAppBar
import app.kinetic.workout.ui.theme.KineticTheme
import app.kinetic.workout.core.theme.ThemePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DesignSystemRedesignTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun themedNavigationRetainsSelectionLabelsAndDestinations() {
        val destinations = mutableListOf<BottomNavScreen>()
        navigationFixture(fontScale = 1f, onNavigate = { destinations += it })
        assertNavigationLabelsFit(fontScale = 1f)
        val home = tab("Home").fetchSemanticsNode().boundsInRoot
        listOf("Workout", "Data", "Settings").forEach { label ->
            assertEquals("Normal text should retain one Material navigation row", home.top,
                tab(label).fetchSemanticsNode().boundsInRoot.top, 0f)
        }
        assertEveryDestinationSelectable(destinations)
    }

    @Test
    fun narrowNavigationWithDoubleFontScaleUsesTwoRowsWithoutClippingLabels() {
        val destinations = mutableListOf<BottomNavScreen>()
        navigationFixture(fontScale = 2f, onNavigate = { destinations += it })
        assertNavigationLabelsFit(fontScale = 2f)
        val home = tab("Home").fetchSemanticsNode().boundsInRoot
        val workout = tab("Workout").fetchSemanticsNode().boundsInRoot
        val data = tab("Data").fetchSemanticsNode().boundsInRoot
        val settings = tab("Settings").fetchSemanticsNode().boundsInRoot
        assertEquals("Home and Workout should share the first row", home.top, workout.top, 0f)
        assertEquals("Data and Settings should share the second row", data.top, settings.top, 0f)
        assertTrue("The second row must sit below the first", data.top >= home.bottom)
        assertTrue("First-row targets must not overlap", workout.left >= home.right)
        assertTrue("Second-row targets must not overlap", settings.left >= data.right)
        assertEveryDestinationSelectable(destinations)
    }

    @Test
    fun bundledTypographyAndBackControlRenderWithAccessibleTarget() {
        var backs = 0
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                Column {
                    KineticTopAppBar(title = "Workout details", onBack = { backs++ })
                    Text("72.5 kg · 8 reps")
                }
            }
        }

        composeRule.onNodeWithContentDescription("Back")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("72.5 kg · 8 reps").assertExists()
        composeRule.runOnIdle { assertEquals(1, backs) }
    }

    private fun navigationFixture(fontScale: Float, onNavigate: (BottomNavScreen) -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = fontScale)) {
                KineticTheme(ThemePresets.default) {
                    var current by remember { mutableStateOf(BottomNavScreen.HOME) }
                    KineticBottomNavBar(
                        currentRoute = current.route,
                        onNavigate = {
                            current = it
                            onNavigate(it)
                        },
                        modifier = Modifier.width(320.dp),
                    )
                }
            }
        }
    }

    private fun assertNavigationLabelsFit(fontScale: Float) {
        listOf("Home", "Workout", "Data", "Settings").forEach { label ->
            tab(label).assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            val results = mutableListOf<TextLayoutResult>()
            val text = composeRule.onNodeWithText(label, useUnmergedTree = true)
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            assertEquals("Expected one rendered label for $label", 1, results.size)
            val result = results.single()
            val diagnostic = "$label: size=${result.size}, paragraph=${result.multiParagraph.width}x${result.multiParagraph.height}, " +
                "constraints=${result.layoutInput.constraints}, density=${result.layoutInput.density}, " +
                "style=${result.layoutInput.style}, overflowWidth=${result.didOverflowWidth}, " +
                "overflowHeight=${result.didOverflowHeight}, exceededLines=${result.multiParagraph.didExceedMaxLines}"
            assertEquals(label, result.layoutInput.text.text)
            assertEquals("$label must retain the supplied font scale", fontScale, result.layoutInput.density.fontScale, 0f)
            assertEquals("$label must retain the theme's full label size", 12.sp, result.layoutInput.style.fontSize)
            assertEquals("$label must stay on one line", 1, result.lineCount)
            assertFalse("$label must not overflow its bounds. $diagnostic", result.hasVisualOverflow)
            assertFalse("$label must not be ellipsized. $diagnostic", result.isLineEllipsized(0))
            assertEquals("$label must render every character. $diagnostic", label.length, result.getLineEnd(0, visibleEnd = true))
            val textBounds = text.fetchSemanticsNode().boundsInRoot
            val targetBounds = tab(label).fetchSemanticsNode().boundsInRoot
            assertTrue("$label must fit horizontally inside its target",
                textBounds.left >= targetBounds.left && textBounds.right <= targetBounds.right)
            assertTrue("$label must fit vertically inside its target",
                textBounds.top >= targetBounds.top && textBounds.bottom <= targetBounds.bottom)
        }
    }

    private fun assertEveryDestinationSelectable(destinations: List<BottomNavScreen>) {
        tab("Home").assertIsSelected()
        listOf("Home", "Workout", "Data", "Settings").forEach { label ->
            tab(label).performClick().assertIsSelected()
        }
        composeRule.runOnIdle {
            assertEquals(listOf(BottomNavScreen.HOME, BottomNavScreen.WORKOUT, BottomNavScreen.DATA, BottomNavScreen.SETTINGS), destinations)
        }
    }

    private fun tab(label: String) = composeRule.onNode(
        hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
    )
}
