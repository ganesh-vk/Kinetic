package app.kinetic.workout.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import kotlin.time.Duration.Companion.seconds
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import app.kinetic.workout.ui.components.ExerciseSection
import app.kinetic.workout.ui.components.SetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class WorkoutGuidanceUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun treadmillFocusHidesOnlyTheHintAndEmptyCompletionUsesIt() {
        var logged: Long? = null
        val run = Exercise("run", "Treadmill", trackingType = ExerciseTrackingType.DURATION)
        val history = listOf(RecordedSet(1, reps = 1, weightKg = null, duration = 1234.seconds))
        compose.setContent {
            MaterialTheme {
                ExerciseSection(ExerciseInSessionUi(ExerciseInSession(exercise = run, order = 0), history, history),
                    onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.KG, activeWorkoutPresentation = true,
                    onLogDurationAtOrder = { _, _, duration, _, result -> logged = duration; result(true) })
            }
        }
        compose.onNodeWithContentDescription("Duration input").performClick()
        compose.onNodeWithText("20:34", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Mark set complete").performClick()
        compose.runOnIdle { assertEquals(1234L, logged) }
    }

    @Test fun ordinaryDarkSuggestionsStayMutedUntilEntry() = checkSuggestion(SetType.Normal, true)
    @Test fun ordinaryLightSuggestionsStayMutedUntilEntry() = checkSuggestion(SetType.Normal, false)
    @Test fun dropDarkSuggestionsStayMutedUntilEntry() = checkSuggestion(SetType.Drop, true)
    @Test fun dropLightSuggestionsStayMutedUntilEntry() = checkSuggestion(SetType.Drop, false)

    private fun checkSuggestion(type: SetType, dark: Boolean) {
        val occurrence = ExerciseInSession(exercise = Exercise("bench", "Bench"), order = 0,
            sessionExerciseId = 1, targetWeightKg = 60.0, plannedSetTargets = listOf(TemplateSetTarget(1, type, 8)))
        val ui = mutableStateOf(ExerciseInSessionUi(occurrence))
        var fill = Color.Unspecified
        compose.setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                fill = MaterialTheme.colorScheme.surfaceContainerHigh
                Surface {
                    ExerciseSection(ui.value, onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {},
                        onAddExercise = {}, onUpdateNotes = {}, unitSystem = WeightUnit.KG,
                        activeWorkoutPresentation = true, modifier = Modifier.width(328.dp))
                }
            }
        }
        for ((description, value) in listOf("Weight input" to "60", "Reps input" to "8")) {
            val node = compose.onNodeWithContentDescription(description)
            node.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
            val muted = contrast(node.captureToImage().toPixelMap(), fill)
            node.performTextReplacement(value)
            node.assertTextEquals(value)
            val entered = contrast(node.captureToImage().toPixelMap(), fill)
            assertTrue("$description guidance must be visibly muted", entered > muted * 1.5f)
        }
        // Late history must not clear genuine entries that happen to match planned targets.
        compose.runOnIdle { ui.value = ui.value.copy(suggestedSets = listOf(RecordedSet(1, type, 10, 65.0))) }
        compose.onNodeWithContentDescription("Weight input").assertTextEquals("60")
        compose.onNodeWithContentDescription("Reps input").assertTextEquals("8")
    }

    private fun contrast(pixels: androidx.compose.ui.graphics.PixelMap, fill: Color): Float {
        var maximum = 0f
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val color = pixels[x, y]
            maximum = maxOf(maximum, abs(color.red - fill.red) + abs(color.green - fill.green) + abs(color.blue - fill.blue))
        }
        return maximum
    }

    @Test fun trophyExplainsAllCategoriesAndRetainsSetActions() {
        var selected: SetType? = null
        var removed = false
        compose.setContent {
            MaterialTheme {
                SetRow(setType = SetType.Drop, weight = "60", reps = "8", trackingValue = "", completed = true,
                    ghostedWeight = null, ghostedReps = null, ghostedTrackingValue = null, displayLabel = "D",
                    regularSetLabel = "1", isPersonalRecord = true, recordDimensions = PersonalRecordDimension.entries.toSet(),
                    onWeightChange = {}, onRepsChange = {}, onTrackingValueChange = {}, onCompletedChange = {},
                    onSetTypeChange = { selected = it }, onDelete = { removed = true }, modifier = Modifier.width(328.dp))
            }
        }
        val icon = compose.onNodeWithContentDescription("Set 1, type Drop set, Personal record")
        icon.performClick()
        listOf("Personal record", "Highest weight", "Highest estimated 1RM", "Highest set volume").forEach {
            compose.onNodeWithText(it).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Normal").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(SetType.Normal, selected) }
        icon.performClick()
        compose.onNodeWithText("Remove set").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(removed) }
    }
}
