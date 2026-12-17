package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.ui.components.SetRow
import app.kinetic.workout.ui.components.GuidancePopup
import app.kinetic.workout.ui.components.RpeGuidance
import app.kinetic.workout.ui.components.ExerciseSection
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SetRowViewportTest {
    @get:Rule val composeRule = createComposeRule()
    private var coordinateScale = 1f

    @Test fun narrowViewportFitsEveryTrackingMode() = checkViewport(288f, 1f)
    @Test fun phoneViewportKeepsEveryTrackingModeInColumns() = checkViewport(328f, 1f)
    @Test fun largeTextFitsEveryTrackingMode() = checkViewport(288f, 2f)
    @Test fun wideViewportFitsEveryTrackingMode() = checkViewport(600f, 1f)

    @Test fun setMatchesCheckmarkWhileEffortKeepsNumericInputHeight() {
        val mode = mutableStateOf(AdvancedTrackingMode.RPE)
        var effortFill = Color.Unspecified
        var background = Color.Unspecified
        var density = 1f
        composeRule.setContent {
            density = LocalDensity.current.density
            MaterialTheme {
                effortFill = MaterialTheme.colorScheme.surfaceContainerHigh
                background = MaterialTheme.colorScheme.surface
                Surface {
                    SetRow(setType = SetType.Normal, weight = "125.75", reps = "12", trackingValue = "8",
                        completed = false, ghostedWeight = null, ghostedReps = null, ghostedTrackingValue = null,
                        displayLabel = "1", advancedTrackingMode = mode.value, onWeightChange = {},
                        onRepsChange = {}, onTrackingValueChange = {}, onSetTypeChange = {}, onCompletedChange = {},
                        modifier = Modifier.width(328.dp))
                }
            }
        }
        listOf(AdvancedTrackingMode.RPE, AdvancedTrackingMode.RIR).forEach { tracking ->
            composeRule.runOnIdle { mode.value = tracking }
            val weightBounds = composeRule.onNodeWithContentDescription("Weight input").getUnclippedBoundsInRoot()
            listOf("${tracking.name} 8. Select ${tracking.name}" to effortFill).forEach { (description, fill) ->
                val node = composeRule.onNodeWithContentDescription(description)
                val bounds = node.getUnclippedBoundsInRoot()
                assertEquals(weightBounds.top.value, bounds.top.value, 0.5f)
                assertEquals(weightBounds.bottom.value, bounds.bottom.value, 0.5f)
                val pixels = node.captureToImage().toPixelMap()
                // A 48dp touch target alone is not enough: the old 32dp box left
                // this point unpainted, eight dp below the target's top edge.
                val color = pixels[pixels.width / 2, (4 * density).toInt()]
                assertEquals(fill.red, color.red, 0.04f)
                assertEquals(fill.green, color.green, 0.04f)
                assertEquals(fill.blue, color.blue, 0.04f)
            }
            val setBounds = composeRule.onNodeWithContentDescription("Set 1, type Normal").getUnclippedBoundsInRoot()
            assertEquals(48f, (setBounds.right - setBounds.left).value, 0.5f)
            assertEquals(48f, (setBounds.bottom - setBounds.top).value, 0.5f)
            val paintedSizes = listOf("Set 1, type Normal", "Mark set complete").map { description ->
                val pixels = composeRule.onNodeWithContentDescription(description).captureToImage().toPixelMap()
                val rows = (0 until pixels.height).filter { y ->
                    val c = pixels[pixels.width / 2, y]
                    kotlin.math.abs(c.red - background.red) > 0.002f ||
                        kotlin.math.abs(c.green - background.green) > 0.002f ||
                        kotlin.math.abs(c.blue - background.blue) > 0.002f
                }
                val columns = (0 until pixels.width).filter { x ->
                    val c = pixels[x, pixels.height / 2]
                    kotlin.math.abs(c.red - background.red) > 0.002f ||
                        kotlin.math.abs(c.green - background.green) > 0.002f ||
                        kotlin.math.abs(c.blue - background.blue) > 0.002f
                }
                (columns.last() - columns.first() + 1) to (rows.last() - rows.first() + 1)
            }
            assertEquals(paintedSizes[1], paintedSizes[0])
            assertEquals(30f * density, paintedSizes[0].first.toFloat(), 1f)
            assertEquals(30f * density, paintedSizes[0].second.toFloat(), 1f)
        }
    }

    @Test fun previousCopiesIntoEmptyInputs() {
        var weight by mutableStateOf("")
        var reps by mutableStateOf("")
        composeRule.setContent {
            MaterialTheme {
                Surface {
                    SetRow(setType = SetType.Normal, weight = weight, reps = reps, trackingValue = "",
                        completed = false, ghostedWeight = "50", ghostedReps = "12", ghostedTrackingValue = null,
                        placeholderWeight = "52.5", placeholderReps = "12", placeholderWeightSuggested = true,
                        onPreviousClick = { weight = "50"; reps = "12" },
                        displayLabel = "1", onWeightChange = { weight = it }, onRepsChange = { reps = it },
                        onTrackingValueChange = {}, onSetTypeChange = {}, onCompletedChange = {},
                        modifier = Modifier.width(328.dp))
                }
            }
        }
        composeRule.onNodeWithText("52.5", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("50 × 12").assertHasClickAction().performClick()
        composeRule.runOnIdle {
            assertEquals("50", weight)
            assertEquals("12", reps)
        }
        composeRule.onNodeWithText("52.5", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun exerciseRowHandlesHistoryArrivingAndSetCompletion() {
        val exercise = ExerciseInSession(
            exercise = Exercise("bench", "Bench"),
            order = 0,
            plannedSetTargets = listOf(TemplateSetTarget(order = 1)),
        )
        var previous by mutableStateOf(emptyList<RecordedSet>())
        var logged: Pair<Double?, Int>? = null
        composeRule.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ExerciseSection(
                        exerciseUi = ExerciseInSessionUi(exercise, lastSessionSets = previous),
                        onLogSet = { _, reps, weight, _, _ -> logged = weight to reps },
                        onSwapExercise = {},
                        onAddExercise = {},
                        onUpdateNotes = {},
                        unitSystem = WeightUnit.KG,
                        activeWorkoutPresentation = true,
                    )
                }
            }
        }
        composeRule.onNodeWithContentDescription("Mark set complete").performScrollTo().assertIsDisplayed()
        composeRule.runOnIdle {
            previous = listOf(RecordedSet(id = 1, setType = SetType.Normal, reps = 12, weightKg = 50.0))
        }
        composeRule.onNodeWithText("50 × 12").assertHasClickAction().performClick()
        composeRule.onNodeWithContentDescription("Mark set complete").performClick()
        composeRule.onNodeWithContentDescription("Mark set incomplete").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(50.0 to 12, logged) }
    }

    @Test fun singleAndMultilineNamesCenterInHeader() {
        val name = mutableStateOf("Bench")
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(exerciseUi = ExerciseInSessionUi(ExerciseInSession(
                    exercise = Exercise("bench", name.value), order = 0)),
                    onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.KG, onMoveUp = {}, onMoveDown = {}, activeWorkoutPresentation = true,
                    modifier = Modifier.width(320.dp))
            }
        }
        listOf("Bench", "Single Arm Incline Cable Chest Press With Controlled Eccentric").forEach { title ->
            composeRule.runOnIdle { name.value = title }
            val text = composeRule.onNodeWithTag("exercise-name-text", useUnmergedTree = true).getUnclippedBoundsInRoot()
            val header = composeRule.onNodeWithTag("exercise-actions").getUnclippedBoundsInRoot()
            assertEquals((header.top.value + header.bottom.value) / 2, (text.top.value + text.bottom.value) / 2, 0.5f)
        }
    }

    @Test fun largeTextGuidanceScrollsAndKeepsDismissAccessible() {
        var dismissed = false
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme { GuidancePopup("Intensity (RPE)", { RpeGuidance() }, { dismissed = true }) }
            }
        }
        composeRule.onNodeWithText("OK", ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("4+ reps left.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("OK", ignoreCase = true).performClick()
        composeRule.runOnIdle { assertTrue(dismissed) }
    }

    private fun checkViewport(width: Float, scale: Float) {
        // Simulate tablet constraints inside the phone test host; do not mistake a
        // width modifier clamped by the host for execution of the wide-table path.
        coordinateScale = if (width >= 600f) 0.5f else 1f
        val mode = mutableStateOf(AdvancedTrackingMode.NONE)
        val type = mutableStateOf(ExerciseTrackingType.WEIGHT_REPS)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * coordinateScale, scale)) {
                MaterialTheme {
                    Column(modifier = Modifier.width(width.dp).testTag("viewport")) {
                        SetRow(setType = SetType.Normal, weight = "125.75", reps = "12", trackingValue = "8.5",
                            completed = false, ghostedWeight = "122.5", ghostedReps = "10", ghostedTrackingValue = "8",
                            displayLabel = "1", advancedTrackingMode = mode.value, trackingType = type.value,
                             durationSeconds = "125", showDurationTimer = true, onWeightChange = {}, onRepsChange = {}, onTrackingValueChange = {},
                            onSetTypeChange = {}, onCompletedChange = {})
                    }
                }
            }
        }
        AdvancedTrackingMode.entries.forEach { tracking ->
            composeRule.runOnIdle { mode.value = tracking }
            assertFits("Weight input")
            assertFits("Reps input")
            assertFits("Mark set complete")
            if (tracking != AdvancedTrackingMode.NONE) assertFits("${tracking.name} 8.5. Select ${tracking.name}")
            if (scale == 1f) {
                val weight = composeRule.onNodeWithContentDescription("Weight input").getUnclippedBoundsInRoot()
                val complete = composeRule.onNodeWithContentDescription("Mark set complete").getUnclippedBoundsInRoot()
                assertEquals(weight.top.value, complete.top.value, 0.5f)
                val reps = composeRule.onNodeWithContentDescription("Reps input").getUnclippedBoundsInRoot()
                assertEquals(weight.top.value, reps.top.value, 0.5f)
                assertTrue("Previous precedes inputs", composeRule.onNodeWithText("122.5 × 10${if (tracking == AdvancedTrackingMode.NONE) "" else "\n@ 8 ${tracking.name.lowercase()}"}")
                    .getUnclippedBoundsInRoot().right <= weight.left)
            }
        }
        composeRule.runOnIdle { type.value = ExerciseTrackingType.DURATION }
        assertFits("Duration input")
        assertFits("Start set 1 timer")
        assertFits("Mark set complete")
    }

    private fun assertFits(description: String) {
        val viewport = composeRule.onNodeWithTag("viewport").getUnclippedBoundsInRoot()
        val control = composeRule.onNodeWithContentDescription(description).getUnclippedBoundsInRoot()
        assertTrue("$description left", control.left >= viewport.left)
        assertTrue("$description right", control.right <= viewport.right)
        val minimumWidth = if (description == "Mark set complete") 48.dp else 32.dp
        // Bounds are converted back from whole pixels, so an exact 48dp target can read as 47.99998dp.
        assertTrue("$description width", control.right - control.left >= minimumWidth * coordinateScale - 0.5.dp)
    }

}
