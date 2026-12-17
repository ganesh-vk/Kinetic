package app.kinetic.workout.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kinetic.workout.data.exercise.BuiltInExerciseDatabase
import app.kinetic.workout.ui.components.ExercisePickerSheet
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CatalogTaxonomyUiTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun newMuscleFiltersFindAndSelectTheirActualBuiltIns() {
        val examples = listOf(
            "Adductors" to "builtin-machine-hip-adduction",
            "Hip flexors" to "builtin-hip-flexor-stretch",
            "Tibialis anterior" to "builtin-tibialis-raise",
        )
        val exercises = BuiltInExerciseDatabase.exercises.filter { exercise -> examples.any { it.second == exercise.id } }
        var selected: String? = null
        composeRule.setContent {
            MaterialTheme { ExercisePickerSheet(exercises, {}, { selected = it }, {}) }
        }
        examples.forEach { (label, id) ->
            composeRule.onNode(hasText(label) and hasClickAction()).performScrollTo().performClick()
            val exercise = exercises.single { it.id == id }
            composeRule.onNodeWithText(exercise.name).assertIsDisplayed().performClick()
            composeRule.runOnIdle { assertEquals(id, selected) }
        }
    }
}
