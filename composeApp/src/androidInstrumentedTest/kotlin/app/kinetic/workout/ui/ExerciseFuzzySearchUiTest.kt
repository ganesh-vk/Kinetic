@file:Suppress("MagicNumber") // Fixture session counts.

package app.kinetic.workout.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.presentation.data.DataUiState
import app.kinetic.workout.presentation.data.ExerciseFrequency
import app.kinetic.workout.ui.components.ExercisePickerSheet
import app.kinetic.workout.ui.screens.data.DataContent
import app.kinetic.workout.ui.screens.data.components.DataSelectionSheet
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExerciseFuzzySearchUiTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun dataExerciseSelectorFindsTyposAndRetainsSelectionCallback() = assertDataQuery("becnh pres")

    @Test fun dataExerciseSelectorFindsFuzzyAliases() = assertDataQuery("chesst press")

    @Test fun exactNamesRankBeforeAliasesAndTypoMatches() {
        composeRule.setContent {
            MaterialTheme {
                DataSelectionSheet("Exercise", listOf("typo" to "Benc Press", "alias" to "Other Press", "exact" to "Bench Press"),
                    null, {}, {}, exerciseAliases = mapOf("alias" to listOf("Bench Press")))
            }
        }
        composeRule.onNodeWithText("Search").performTextInput("Bench Press")
        val exact = composeRule.onNode(hasText("Bench Press") and radio()).getUnclippedBoundsInRoot()
        val alias = composeRule.onNode(hasText("Other Press") and radio()).getUnclippedBoundsInRoot()
        val typo = composeRule.onNode(hasText("Benc Press") and radio()).getUnclippedBoundsInRoot()
        assertTrue(exact.top < alias.top)
        assertTrue(alias.top < typo.top)
    }

    @Test fun addAndReplacePickersKeepTheSameFuzzyCatalogMatcher() {
        val replacing = mutableStateOf(false)
        var selected: String? = null
        composeRule.setContent {
            MaterialTheme {
                ExercisePickerSheet(listOf(Exercise("bench", "Bench Press", aliases = listOf("Chest Press")),
                    Exercise("squat", "Squat")), {}, { selected = it }, {}, replacing = replacing.value)
            }
        }
        composeRule.onNodeWithText("Search exercises...").performTextInput("becnh pres")
        composeRule.onNodeWithText("Bench Press").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("bench", selected); selected = null; replacing.value = true }
        composeRule.onNodeWithText("Replace exercise").assertIsDisplayed()
        composeRule.onNodeWithText("Bench Press").performClick()
        composeRule.runOnIdle { assertEquals("bench", selected) }
    }

    @Test fun unrelatedWorkoutSelectorStillUsesItsExistingLiteralFilter() {
        composeRule.setContent {
            MaterialTheme { DataSelectionSheet("Workout", listOf("push" to "Bench Day"), null, {}, {}) }
        }
        composeRule.onNodeWithText("Search").performTextInput("becnh")
        composeRule.onNodeWithText("No matches").assertIsDisplayed()
        composeRule.onNodeWithText("Bench Day").assertDoesNotExist()
    }

    private fun assertDataQuery(query: String) {
        val date = Instant.parse("2026-09-20T12:00:00Z")
        val state = mutableStateOf(DataUiState(isLoading = false, selectedProgressionExerciseId = "row",
            exerciseFrequency = listOf(ExerciseFrequency("row", "Dumbbell Row", 3, date),
                ExerciseFrequency("bench", "Bench Press", 2, date, aliases = listOf("Chest Press")))))
        var selected: String? = null
        composeRule.setContent {
            MaterialTheme {
                DataContent(state.value, {}, {}, { selected = it; state.value = state.value.copy(selectedProgressionExerciseId = it) },
                    {}, {}, {}, {}, {})
            }
        }
        composeRule.onNode(hasText("Progression") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        composeRule.onNodeWithContentDescription("Select progression: Dumbbell Row").performClick()
        composeRule.onNodeWithText("Search").performTextInput(query)
        composeRule.onNode(hasText("Bench Press") and radio()).assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("bench", selected) }
        composeRule.onNodeWithContentDescription("Select progression: Bench Press").assertIsDisplayed()
    }

    private fun radio() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
}
