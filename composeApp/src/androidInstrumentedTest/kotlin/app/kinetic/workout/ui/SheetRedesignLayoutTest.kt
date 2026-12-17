package app.kinetic.workout.ui

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.DayOfWeek
import app.kinetic.workout.ui.components.MultiSelectSheet
import app.kinetic.workout.ui.components.WorkoutReminderDaysDialog
import app.kinetic.workout.ui.screens.plan.TemplatePickerDialog
import app.kinetic.workout.ui.theme.KineticTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SheetRedesignLayoutTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var originalFontScale: Float? = null

    @After
    fun restoreFontScale() {
        originalFontScale?.let { updateActivityFontScale(it) }
    }

    @Test
    fun shortMuscleSheetKeepsFooterAndConfirmsScrolledSelectionAtLargeFont() {
        var confirmed: Set<MuscleGroup>? = null
        setFontScale(1.5f)
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                MultiSelectSheet(
                    title = "Muscles",
                    options = MuscleGroup.entries,
                    displayMapper = { it.name },
                    selectedValues = setOf(MuscleGroup.CHEST),
                    onConfirm = { confirmed = it },
                    onDismiss = {},
                    modifier = Modifier.height(300.dp).testTag("sheet-viewport"),
                )
            }
        }

        assertRenderedFontScale(1.5f, "Muscles", "Cancel", "Done")
        assertFooterFits("Cancel")
        assertFooterFits("Done")
        composeRule.onNodeWithText("CHEST").assertIsOn().performClick().assertIsOff()
        composeRule.onNodeWithText("FULL_BODY").performScrollTo().assertIsOff().performClick().assertIsOn()
        composeRule.runOnIdle { assertNull(confirmed) }
        assertFooterFits("Cancel")
        assertFooterFits("Done")
        composeRule.onNodeWithText("Done").performClick()
        composeRule.runOnIdle { assertEquals(setOf(MuscleGroup.FULL_BODY), confirmed) }
    }

    @Test
    fun shortMuscleSheetCancelDoesNotCommitPendingSelection() {
        var confirmed: Set<MuscleGroup>? = null
        var dismissals = 0
        setFontScale(1.5f)
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                MultiSelectSheet(
                    title = "Muscles",
                    options = MuscleGroup.entries,
                    displayMapper = { it.name },
                    selectedValues = emptySet(),
                    onConfirm = { confirmed = it },
                    onDismiss = { dismissals++ },
                    modifier = Modifier.height(240.dp).testTag("sheet-viewport"),
                )
            }
        }

        assertRenderedFontScale(1.5f, "Muscles", "Cancel", "Done")
        composeRule.onNodeWithText("FULL_BODY").performScrollTo().performClick().assertIsOn()
        assertFooterFits("Cancel")
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.runOnIdle {
            assertEquals(1, dismissals)
            assertNull(confirmed)
        }
    }

    @Test
    fun shortTemplateSheetKeepsCreateActionWhileScrollingAndSelecting() {
        var selectedId: String? = null
        var creations = 0
        val templates = List(20) { WorkoutTemplate(id = "template-$it", name = "Workout $it") }
        setFontScale(1.5f)
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                TemplatePickerDialog(
                    templates = templates,
                    onTemplateSelected = { selectedId = it },
                    onCreateTemplate = { creations++ },
                    onDismiss = {},
                    modifier = Modifier.height(300.dp).testTag("sheet-viewport"),
                )
            }
        }

        assertRenderedFontScale(1.5f, "Attach workout", "Create new workout")
        assertFooterFits("Create new workout")
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Workout 19"))
        composeRule.onNodeWithText("Workout 19").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("template-19", selectedId) }
        assertFooterFits("Create new workout")
        composeRule.onNodeWithText("Create new workout").performClick()
        composeRule.runOnIdle { assertEquals(1, creations) }
    }

    @Test
    fun emptyTemplateSheetKeepsCreateActionAtLargeFont() {
        var creations = 0
        setFontScale(1.5f)
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                TemplatePickerDialog(
                    templates = emptyList(),
                    onTemplateSelected = {},
                    onCreateTemplate = { creations++ },
                    onDismiss = {},
                    modifier = Modifier.height(240.dp).testTag("sheet-viewport"),
                )
            }
        }

        assertRenderedFontScale(1.5f, "Attach workout", "Create new workout")
        composeRule.onNodeWithText("No saved workouts").assertIsDisplayed()
        assertFooterFits("Create new workout")
        composeRule.onNodeWithText("Create new workout").performClick()
        composeRule.runOnIdle { assertEquals(1, creations) }
    }

    @Test
    fun shortReminderSheetKeepsSaveAndOneDayMinimumAtDoubleFontScale() {
        var confirmed: Set<DayOfWeek>? = null
        setFontScale(2f)
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                WorkoutReminderDaysDialog(
                    initialDays = setOf(DayOfWeek.MONDAY),
                    onDismiss = {},
                    onConfirm = { confirmed = it },
                    modifier = Modifier.height(300.dp).testTag("sheet-viewport"),
                )
            }
        }

        assertRenderedFontScale(2f, "Reminder days", "Cancel", "Save")
        assertFooterFits("Cancel")
        assertFooterFits("Save")
        composeRule.onNodeWithText("Monday").performScrollTo().assertIsOn().performClick().assertIsOn()
        composeRule.onNodeWithText("Sunday").performScrollTo().assertIsOff().performClick().assertIsOn()
        composeRule.onNodeWithText("Monday").performScrollTo().performClick().assertIsOff()
        composeRule.onNodeWithText("Sunday").performScrollTo().performClick().assertIsOn()
        composeRule.runOnIdle { assertNull(confirmed) }
        assertFooterFits("Cancel")
        assertFooterFits("Save")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.runOnIdle { assertEquals(setOf(DayOfWeek.SUNDAY), confirmed) }
    }

    @Test
    fun shortReminderSheetCancelDoesNotCommitPendingDaysAtLargeFont() {
        var confirmed: Set<DayOfWeek>? = null
        var dismissals = 0
        setFontScale(1.5f)
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                WorkoutReminderDaysDialog(
                    initialDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY),
                    onDismiss = { dismissals++ },
                    onConfirm = { confirmed = it },
                    modifier = Modifier.height(240.dp).testTag("sheet-viewport"),
                )
            }
        }

        assertRenderedFontScale(1.5f, "Reminder days", "Cancel", "Save")
        assertFooterFits("Cancel")
        assertFooterFits("Save")
        composeRule.onNodeWithText("Monday").performScrollTo().assertIsOn().performClick().assertIsOff()
        composeRule.onNodeWithText("Wednesday").performScrollTo().assertIsOn().performClick().assertIsOn()
        composeRule.onNodeWithText("Sunday").performScrollTo().performClick().assertIsOn()
        assertFooterFits("Cancel")
        assertFooterFits("Save")
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.runOnIdle {
            assertEquals(1, dismissals)
            assertNull(confirmed)
        }
    }

    private fun assertFooterFits(label: String) {
        val viewport = composeRule.onNodeWithTag("sheet-viewport").getUnclippedBoundsInRoot()
        val action = composeRule.onNodeWithText(label).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        val bounds = action.getUnclippedBoundsInRoot()
        assertTrue("$label must remain inside the sheet", bounds.top >= viewport.top && bounds.bottom <= viewport.bottom)
    }

    private fun setFontScale(fontScale: Float) {
        originalFontScale = composeRule.activity.resources.configuration.fontScale
        updateActivityFontScale(fontScale)
    }

    @Suppress("DEPRECATION")
    private fun updateActivityFontScale(fontScale: Float) {
        composeRule.runOnUiThread {
            val resources = composeRule.activity.resources
            // Sheets create their own AndroidComposeView; an outer LocalDensity override is insufficient.
            val configuration = Configuration(resources.configuration).apply { this.fontScale = fontScale }
            resources.updateConfiguration(configuration, resources.displayMetrics)
        }
    }

    private fun assertRenderedFontScale(expectedFontScale: Float, vararg labels: String) {
        labels.forEach { label ->
            val results = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            assertTrue("Expected rendered text for $label", results.isNotEmpty())
            assertEquals("Rendered font scale must match the fixture for $label",
                expectedFontScale, results.single().layoutInput.density.fontScale, 0f)
        }
    }
}
