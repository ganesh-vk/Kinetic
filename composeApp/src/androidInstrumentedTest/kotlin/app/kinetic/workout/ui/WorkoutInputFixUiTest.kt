package app.kinetic.workout.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import app.kinetic.workout.ui.components.ExercisePickerSheet
import app.kinetic.workout.ui.components.ExerciseSection
import app.kinetic.workout.ui.components.SetRow
import app.kinetic.workout.ui.components.EditExerciseSheet
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.RecordedSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WorkoutInputFixUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun ordinaryBodyweightHidesLoadAndUnitsWhileRepsLogAtLargeText() {
        var logged: Double? = null
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    ExerciseSection(ExerciseInSessionUi(ExerciseInSession(
                        exercise = Exercise("plain", "Body", equipment = setOf(Equipment.BODYWEIGHT)), order = 0,
                        plannedSetTargets = listOf(TemplateSetTarget(1, targetReps = 8)),
                    )), onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                        onWeightUnitSelected = {}, unitSystem = WeightUnit.LBS,
                        onLogSetAtOrder = { _, _, _, load, _, _, result -> logged = load; result(true) }, modifier = Modifier.width(328.dp))
                }
            }
        }
        compose.onNodeWithContentDescription("Weight input").assertDoesNotExist()
        compose.onNodeWithContentDescription("Weight unit, LBS. Select unit").assertDoesNotExist()
        compose.onNodeWithContentDescription("Reps input").assertIsDisplayed()
        compose.onNodeWithContentDescription("Mark set complete").performClick()
        compose.runOnIdle { assertEquals(0.0, logged) }
    }

    @Test fun weightedBodyweightShowsAddedLoadInPoundsAndRelogsOnlyExternalKilograms() {
        var logged: Double? = null
        compose.setContent {
            MaterialTheme {
                ExerciseSection(ExerciseInSessionUi(ExerciseInSession(
                    exercise = Exercise("builtin-weighted-pull-up", "Renamed", equipment = setOf(Equipment.BODYWEIGHT)), order = 0,
                    sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 100.0, bodyweightKg = 80.0)),
                )), onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.LBS,
                    onLogSetAtOrder = { _, _, _, load, _, _, result -> logged = load; result(true) }, modifier = Modifier.width(328.dp))
            }
        }
        compose.onNodeWithContentDescription("Added weight input").assertIsDisplayed()
        compose.onNodeWithText("44.09").assertIsDisplayed()
        compose.onNodeWithContentDescription("Mark set incomplete").performClick()
        compose.onNodeWithContentDescription("Mark set complete").performClick()
        compose.runOnIdle { assertEquals(20.0, logged) }
    }

    @Test fun ordinaryCatalogDefinitionHasNoWeightUnitControl() {
        compose.setContent {
            MaterialTheme {
                EditExerciseSheet(exercise = Exercise("plain", "Body", equipment = setOf(Equipment.BODYWEIGHT)),
                    onDismiss = {}, onSaved = {})
            }
        }
        compose.onNodeWithText("Weight unit").assertDoesNotExist()
        compose.onNodeWithText("Tracking").performScrollTo().assertIsDisplayed()
    }

    @Test fun pickerFindsTyposAndAliasesWithRelevantRankingAndSelection() {
        var selected: String? = null
        compose.setContent {
            MaterialTheme {
                ExercisePickerSheet(listOf(
                    Exercise("incline", "Incline Bench Press"),
                    Exercise("squat", "Squat"),
                    Exercise("bench", "Bench Press", aliases = listOf("Chest Press")),
                ), {}, { selected = it }, {})
            }
        }
        compose.onNode(hasSetTextAction()).performTextReplacement("becnh press")
        val bench = compose.onNodeWithText("Bench Press").assertIsDisplayed().getUnclippedBoundsInRoot()
        val incline = compose.onNodeWithText("Incline Bench Press").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(bench.top < incline.top)
        compose.onNodeWithText("Squat").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("chest pres")
        compose.onNodeWithText("Incline Bench Press").assertDoesNotExist()
        compose.onNodeWithText("Bench Press").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("bench", selected) }
    }

    @Test fun zeroPlannedWeightCanBeLoggedWithoutReplacingItWithSuggestion() {
        var loggedLoad: Double? = null
        var loggedReps: Int? = null
        compose.setContent {
            MaterialTheme {
                ExerciseSection(ExerciseInSessionUi(ExerciseInSession(
                    exercise = Exercise("bench", "Bench"), order = 0, targetWeightKg = 0.0,
                    plannedSetTargets = listOf(TemplateSetTarget(1, targetReps = 8)),
                )), onLogSet = { _, reps, load, _, _ -> loggedLoad = load; loggedReps = reps },
                    onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {}, unitSystem = WeightUnit.KG,
                    onLogSetAtOrder = { _, _, reps, load, _, _, result -> loggedLoad = load; loggedReps = reps; result(true) },
                    modifier = Modifier.width(328.dp))
            }
        }
        compose.onNodeWithContentDescription("Mark set complete").performClick()
        compose.runOnIdle {
            assertEquals(0.0, loggedLoad)
            assertEquals(8, loggedReps)
        }
        compose.onNodeWithContentDescription("Mark set incomplete").assertIsDisplayed()
    }

    @Test fun effortAndPreviousValuesOmitIntegralDecimalsButKeepHalves() {
        val value = mutableStateOf("8.0")
        compose.setContent {
            MaterialTheme {
                SetRow(setType = SetType.Normal, weight = "0", reps = "8", trackingValue = value.value,
                    completed = false, ghostedWeight = "0", ghostedReps = "8", ghostedTrackingValue = value.value,
                    displayLabel = "1", advancedTrackingMode = AdvancedTrackingMode.RPE,
                    onWeightChange = {}, onRepsChange = {}, onTrackingValueChange = {}, onSetTypeChange = {}, onCompletedChange = {},
                    modifier = Modifier.width(328.dp))
            }
        }
        compose.onNodeWithContentDescription("RPE 8. Select RPE").assertIsDisplayed()
        compose.onNodeWithText("0 × 8\n@ 8 rpe").assertIsDisplayed()
        compose.onNodeWithText("8.0").assertDoesNotExist()
        compose.runOnIdle { value.value = "8.5" }
        compose.onNodeWithContentDescription("RPE 8.5. Select RPE").assertIsDisplayed()
        compose.onNodeWithText("0 × 8\n@ 8.5 rpe").assertIsDisplayed()
    }
}
