package app.kinetic.workout.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.preferences.DayOfWeek
import app.kinetic.workout.ui.components.ExercisePickerSheet
import app.kinetic.workout.ui.components.WorkoutReminderDaysDialog
import app.kinetic.workout.ui.components.WorkoutReminderTimeDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsRedesignTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun reminderTimeKeepsValidationAndRecovery() {
        var savedTime: String? = null
        composeRule.setContent {
            MaterialTheme {
                WorkoutReminderTimeDialog("25:90", {}, { savedTime = it })
            }
        }

        composeRule.onNodeWithText("Save").assertIsNotEnabled()
        composeRule.onNodeWithText("Use HH:MM, from 00:00 to 23:59.").assertIsDisplayed()
        val timeInput = composeRule.onNodeWithText("24-hour time")
        timeInput.performTextClearance()
        timeInput.performTextInput("09:30")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.runOnIdle { assertEquals("09:30", savedTime) }
    }

    @Test
    fun reminderDaysExposeCheckboxStateAndKeepAtLeastOneDay() {
        var savedDays: Set<DayOfWeek>? = null
        composeRule.setContent {
            MaterialTheme {
                WorkoutReminderDaysDialog(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), {}, { savedDays = it })
            }
        }

        composeRule.onNodeWithText("Monday").assertHeightIsAtLeast(48.dp).assertIsOn().performClick().assertIsOff()
        composeRule.onNodeWithText("Wednesday").assertIsOn().performClick().assertIsOn()
        composeRule.onNodeWithText("Save").performClick()
        composeRule.runOnIdle { assertEquals(setOf(DayOfWeek.WEDNESDAY), savedDays) }
    }

    @Test
    fun catalogFiltersKeepSelectionAndExerciseCallbacks() {
        var selectedId: String? = null
        val exercises = listOf(
            Exercise(id = "press", name = "Incline press", primaryMuscleGroup = MuscleGroup.CHEST),
            Exercise(id = "row", name = "Cable row", primaryMuscleGroup = MuscleGroup.BACK),
        )
        composeRule.setContent {
            MaterialTheme { ExercisePickerSheet(exercises, {}, { selectedId = it }, {}) }
        }

        composeRule.onNode(hasText("Chest", ignoreCase = true) and role(Role.RadioButton))
            .assertHeightIsAtLeast(48.dp).performClick().assertIsSelected()
        composeRule.onNodeWithText("Incline press").assertIsDisplayed()
        composeRule.onNodeWithText("Cable row").assertDoesNotExist()
        composeRule.onNodeWithText("Incline press").performClick()
        composeRule.runOnIdle { assertEquals("press", selectedId) }
    }

    private fun role(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)
}
