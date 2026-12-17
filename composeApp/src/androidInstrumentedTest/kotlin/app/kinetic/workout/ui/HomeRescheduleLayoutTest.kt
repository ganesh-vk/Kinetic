package app.kinetic.workout.ui

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.presentation.workout.PlanSchedule
import app.kinetic.workout.ui.screens.home.RescheduleWorkoutDialog
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeRescheduleLayoutTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var originalFontScale: Float? = null

    @After
    fun restoreFontScale() {
        originalFontScale?.let { updateActivityFontScale(it) }
    }

    @Test
    fun optionsRemainReadableAndSaveTheirDates() {
        assertOptionsFitAndSave(fontScale = 1f)
    }

    @Test
    fun optionsWrapWithoutClippingAtDoubleFontScale() {
        assertOptionsFitAndSave(fontScale = 2f)
    }

    @Test
    fun cancelDoesNotSaveSelectedDate() {
        var dismissed = false
        var saved = false
        showDialog(fontScale = 1f, onDismiss = { dismissed = true }, onConfirm = { saved = true })

        composeRule.onNodeWithText("+3 days").performClick()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertTrue(dismissed)
            assertFalse(saved)
        }
    }

    private fun assertOptionsFitAndSave(fontScale: Float) {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        var savedDate: LocalDate? = null
        showDialog(fontScale, onConfirm = { savedDate = it })

        listOf(0 to "Today", 1 to "+1 day", 3 to "+3 days", 7 to "+1 week").forEach { (days, label) ->
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(label, useUnmergedTree = true)
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(1, layouts.size)
            val layout = layouts.single()
            assertEquals("$label must use the requested text size", fontScale, layout.layoutInput.density.fontScale, 0f)
            assertEquals("$label must not wrap characters", 1, layout.lineCount)
            // Compose lays the paragraph out at the full constraint width, so compare rendered bounds
            // with the natural Text size instead of hasVisualOverflow.
            assertFalse("$label must fit without clipping", layout.didOverflowHeight)
            assertTrue("$label must fit without clipping",
                layout.getLineLeft(0) >= -1f && layout.getLineRight(0) <= layout.size.width + 1f)

            composeRule.onNodeWithText(label).performClick()
            composeRule.onNodeWithText("Save").assertIsDisplayed().performClick()
            composeRule.runOnIdle { assertEquals(today.plus(days, DateTimeUnit.DAY), savedDate) }
        }
    }

    private fun showDialog(
        fontScale: Float,
        onDismiss: () -> Unit = {},
        onConfirm: (LocalDate) -> Unit,
    ) {
        originalFontScale = composeRule.activity.resources.configuration.fontScale
        updateActivityFontScale(fontScale)
        composeRule.setContent {
            MaterialTheme {
                RescheduleWorkoutDialog(
                    occurrence = PlanSchedule("plan", "Training", 0, WorkoutPlanDay(1), LocalDate(2026, 10, 4)),
                    onDismiss = onDismiss,
                    onConfirm = onConfirm,
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun updateActivityFontScale(fontScale: Float) {
        composeRule.runOnUiThread {
            val resources = composeRule.activity.resources
            // Dialogs own their AndroidComposeView, so update its source configuration.
            val configuration = Configuration(resources.configuration).apply { this.fontScale = fontScale }
            resources.updateConfiguration(configuration, resources.displayMetrics)
        }
    }
}
