@file:Suppress("MagicNumber")

package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import app.kinetic.workout.ui.components.ExerciseSection
import app.kinetic.workout.ui.components.SetDurationTimer
import app.kinetic.workout.ui.components.SetInputState
import app.kinetic.workout.ui.components.SetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SetDurationTimerUiTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun missingDurationReportsOneCorrectionAndStaysUnchecked() {
        val messages = mutableListOf<String>()
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(exerciseUi = ExerciseInSessionUi(ExerciseInSession(
                    exercise = Exercise("hang", "Dead Hang", trackingType = ExerciseTrackingType.DURATION), order = 0)),
                    onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.KG, activeWorkoutPresentation = true,
                    onInvalidCompletion = { messages.add(it) })
            }
        }
        composeRule.onNodeWithContentDescription("Mark set complete").performClick().assertIsOff()
        composeRule.runOnIdle { assertEquals(listOf("Enter a duration"), messages) }
    }

    @Test fun historyDurationRowsRemainManualWithoutLiveTimerControls() {
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(exerciseUi = ExerciseInSessionUi(ExerciseInSession(
                    exercise = Exercise("hang", "Dead Hang", trackingType = ExerciseTrackingType.DURATION), order = 0)),
                    onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.KG, modifier = Modifier.width(288.dp))
            }
        }
        composeRule.onNodeWithContentDescription("Start set 1 timer").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Stop set 1 timer").assertDoesNotExist()
    }

    @Test fun stopResumeAndCompleteCaptureExactElapsedTimeIndependentlyPerRow() {
        var now = 1_000L
        var first by mutableStateOf(SetInputState(durationSeconds = "30"))
        var second by mutableStateOf(SetInputState())
        var logged: String? = null
        composeRule.setContent {
            MaterialTheme {
                Column(Modifier.width(328.dp)) {
                    listOf(first, second).forEachIndexed { index, input ->
                        SetRow(setType = SetType.Normal, weight = "", reps = "", trackingValue = "",
                            completed = input.completed, ghostedWeight = null, ghostedReps = null, ghostedTrackingValue = null,
                            displayLabel = (index + 1).toString(), trackingType = ExerciseTrackingType.DURATION,
                            placeholderDurationSeconds = "120",
                            durationSeconds = input.durationSeconds, showDurationTimer = true, durationTimer = input.durationTimer,
                            durationTimerClock = { now }, onWeightChange = {}, onRepsChange = {},
                            onTrackingValueChange = {}, onSetTypeChange = {},
                            onDurationChange = { if (index == 0) first = first.copy(durationSeconds = it) else second = second.copy(durationSeconds = it) },
                            onDurationTimerChange = { timer, seconds ->
                                if (index == 0) first = first.copy(durationTimer = timer, durationSeconds = seconds)
                                else second = second.copy(durationTimer = timer, durationSeconds = seconds)
                            },
                            onCompletedChange = { if (index == 0) { logged = first.durationSeconds; first = first.copy(completed = it) } })
                    }
                }
            }
        }
        composeRule.onNodeWithContentDescription("Start set 1 timer").performClick()
        composeRule.runOnIdle { now = 3_700 }
        composeRule.onNodeWithContentDescription("Stop set 1 timer").performClick()
        composeRule.runOnIdle {
            assertEquals("32", first.durationSeconds)
            assertEquals("", second.durationSeconds)
            now = 20_000
        }
        composeRule.onNodeWithContentDescription("Start set 1 timer").performClick()
        composeRule.runOnIdle { now = 20_300 }
        // Complete before the next ticker update: the log must still capture 33 seconds.
        composeRule.onAllNodesWithContentDescription("Mark set complete")[0].performClick()
        composeRule.runOnIdle { assertEquals("33", logged); assertFalse(first.durationTimer.running) }
        composeRule.onNodeWithContentDescription("Start set 1 timer").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Start set 2 timer").performClick()
        composeRule.runOnIdle {
            assertEquals("0", second.durationSeconds)
            now = 25_300
        }
        composeRule.waitUntil(5_000) { second.durationSeconds == "5" }
        composeRule.onNodeWithContentDescription("Stop set 2 timer").performClick()
        composeRule.runOnIdle { assertEquals("5", second.durationSeconds); assertEquals("33", first.durationSeconds) }
    }

    @Test fun productionSectionStopsBeforeLoggingAndKeepsFailedLogTime() {
        var inputs = emptyList<SetInputState>()
        var logged = 0L
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(exerciseUi = ExerciseInSessionUi(ExerciseInSession(
                    exercise = Exercise("hang", "Dead Hang", trackingType = ExerciseTrackingType.DURATION), order = 0)),
                    onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.KG, activeWorkoutPresentation = true,
                    onRetainInputs = { _, value -> inputs = value },
                    onLogDurationAtOrder = { _, _, seconds, _, result -> logged = seconds; result(false) },
                    modifier = Modifier.width(288.dp))
            }
        }
        composeRule.onNodeWithContentDescription("Start set 1 timer").performClick()
        composeRule.waitUntil(5_000) { (inputs.firstOrNull()?.durationSeconds?.toLongOrNull() ?: 0) > 0 }
        composeRule.onNodeWithContentDescription("Mark set complete").performClick()
        composeRule.runOnIdle {
            assertTrue(logged > 0)
            assertEquals(logged.toString(), inputs.single().durationSeconds)
            assertFalse(inputs.single().completed)
            assertFalse(inputs.single().durationTimer.running)
        }
        composeRule.onNodeWithContentDescription("Start set 1 timer").performClick()
        composeRule.onNodeWithContentDescription("Stop set 1 timer").performClick()
        composeRule.onNodeWithContentDescription("Set 1, type Normal").performClick()
        composeRule.onNodeWithText("Remove set").performClick()
        composeRule.runOnIdle {
            assertEquals("", inputs.single().durationSeconds)
            assertEquals(SetDurationTimer(), inputs.single().durationTimer)
        }
    }

    @Test fun runningTimerSurvivesSavedRowRestoration() {
        val restoration = StateRestorationTester(composeRule)
        var inputs = emptyList<SetInputState>()
        restoration.setContent {
            MaterialTheme {
                ExerciseSection(exerciseUi = ExerciseInSessionUi(ExerciseInSession(
                    exercise = Exercise("hang", "Dead Hang", trackingType = ExerciseTrackingType.DURATION), order = 0)),
                    onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.KG, activeWorkoutPresentation = true,
                    onRetainInputs = { _, value -> inputs = value }, modifier = Modifier.width(288.dp))
            }
        }
        composeRule.onNodeWithContentDescription("Start set 1 timer").performClick()
        var startedAt: Long? = null
        composeRule.runOnIdle { startedAt = inputs.single().durationTimer.startedAtMillis }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.runOnIdle { assertEquals(startedAt, inputs.single().durationTimer.startedAtMillis) }
        composeRule.onNodeWithContentDescription("Stop set 1 timer").performClick()
        composeRule.runOnIdle {
            assertTrue(startedAt != null)
            assertFalse(inputs.single().durationTimer.running)
            assertTrue(inputs.single().durationTimer.accumulatedMillis > 0)
        }
    }

    @Test fun minimizeAndReopenResumeRetainedTimerWithoutLogging() {
        var visible by mutableStateOf(true)
        var retained = emptyList<SetInputState>()
        var logs = 0
        composeRule.setContent {
            if (visible) MaterialTheme {
                ExerciseSection(exerciseUi = ExerciseInSessionUi(ExerciseInSession(
                    exercise = Exercise("hang", "Dead Hang", trackingType = ExerciseTrackingType.DURATION), order = 0)),
                    onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.KG, activeWorkoutPresentation = true,
                    retainedInputs = retained, onRetainInputs = { _, value -> retained = value },
                    onLogDurationAtOrder = { _, _, _, _, _ -> logs++ }, modifier = Modifier.width(288.dp))
            }
        }
        composeRule.onNodeWithContentDescription("Start set 1 timer").performClick()
        var startedAt: Long? = null
        composeRule.runOnIdle { startedAt = retained.single().durationTimer.startedAtMillis; visible = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { visible = true }
        composeRule.waitUntil(5_000) { (retained.single().durationSeconds.toLongOrNull() ?: 0) > 0 }
        composeRule.runOnIdle {
            assertEquals(startedAt, retained.single().durationTimer.startedAtMillis)
            assertEquals(0, logs)
        }
        composeRule.onNodeWithContentDescription("Stop set 1 timer").performClick()
    }
}
