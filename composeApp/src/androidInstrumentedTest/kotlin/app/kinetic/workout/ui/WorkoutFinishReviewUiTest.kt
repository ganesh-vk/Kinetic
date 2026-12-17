package app.kinetic.workout.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.presentation.workout.ActiveWorkoutUiState
import app.kinetic.workout.presentation.workout.WorkoutFinishReview
import app.kinetic.workout.ui.screens.workout.WorkoutFinishReviewScreen
import kotlinx.datetime.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse

class WorkoutFinishReviewUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun reviewHeaderCentersBackAndTitleAtNormalText() = checkHeader(1f)
    @Test fun reviewHeaderCentersBackAndTitleAtLargeText() = checkHeader(2f)

    @Test fun saveRevealsInvalidTitleThenMinutes() {
        val state = mutableStateOf(ActiveWorkoutUiState(
            session = WorkoutSession("review", name = "Workout", startedAt = Instant.fromEpochMilliseconds(0)),
            finishReview = WorkoutFinishReview("", "Notes", 0),
        ))
        compose.setContent {
            MaterialTheme {
                WorkoutFinishReviewScreen(state.value, {}, { name, _, _, _ ->
                    state.value = state.value.copy(finishReview = state.value.finishReview!!.copy(name = name))
                }, { error("Invalid review submitted") })
            }
        }
        compose.onNodeWithText("Minutes").performScrollTo()
        compose.onNodeWithText("Save workout").performClick()
        compose.onNodeWithText("Enter a title").assertIsDisplayed()
        compose.onNodeWithText("Title").assertIsFocused().performTextReplacement("Workout")
        compose.onNodeWithText("Save workout").performClick()
        compose.onNodeWithText("Enter at least 1 minute").assertIsDisplayed()
        compose.onNodeWithText("Minutes").assertIsFocused()
    }

    @Test fun reviewUsesHoursMinutesAndDoesNotRoundUntilDurationIsEdited() {
        val state = mutableStateOf(ActiveWorkoutUiState(
            session = WorkoutSession("precise", name = "Workout", startedAt = Instant.fromEpochMilliseconds(0)),
            finishReview = WorkoutFinishReview("Workout", "", 3661),
        ))
        compose.setContent {
            MaterialTheme {
                WorkoutFinishReviewScreen(state.value, {}, { name, notes, seconds, input ->
                    state.value = state.value.copy(finishReview = state.value.finishReview!!.copy(
                        name = name, notes = notes, editedDuration = input, durationSeconds = seconds))
                }, {})
            }
        }
        compose.onNodeWithText("1h 1m").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Duration (seconds)").assertDoesNotExist()
        compose.onNodeWithText("Title").performTextReplacement("Edited")
        compose.runOnIdle { assertEquals(3661L, state.value.finishReview!!.durationSeconds) }
        compose.onNodeWithText("Hours").performScrollTo().performTextReplacement("2")
        compose.runOnIdle { assertEquals(7260L, state.value.finishReview!!.durationSeconds) }
        compose.onNodeWithText("Minutes").performTextReplacement("59")
        compose.runOnIdle { assertEquals(10740L, state.value.finishReview!!.durationSeconds) }
    }

    private fun checkHeader(fontScale: Float) {
        var back = false
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme {
                    WorkoutFinishReviewScreen(ActiveWorkoutUiState(
                        session = WorkoutSession("review", name = "Workout", startedAt = Instant.fromEpochMilliseconds(0)),
                        finishReview = WorkoutFinishReview("Workout", "", 120),
                    ), { back = true }, { _, _, _, _ -> }, {}, modifier = Modifier.width(288.dp))
                }
            }
        }
        val backBounds = compose.onNodeWithContentDescription("Back", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val title = compose.onNodeWithText("Review workout", useUnmergedTree = true).assertIsDisplayed()
        val titleBounds = title.getUnclippedBoundsInRoot()
        assertEquals((backBounds.top.value + backBounds.bottom.value) / 2,
            (titleBounds.top.value + titleBounds.bottom.value) / 2, 0.5f)
        assertTrue(backBounds.right <= titleBounds.left)
        val layouts = mutableListOf<TextLayoutResult>()
        title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(fontScale, layouts.single().layoutInput.density.fontScale, 0f)
        assertFalse(layouts.single().hasVisualOverflow)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle { assertTrue(back) }
    }

    @Test fun reviewEditsStayVisibleAndTemplateChoiceIsExplicitAfterSave() {
        val state = mutableStateOf(ActiveWorkoutUiState(
            session = WorkoutSession("review", name = "Workout", startedAt = Instant.fromEpochMilliseconds(0)),
            finishReview = WorkoutFinishReview("Workout", "", 120),
        ))
        val choices = mutableListOf<Boolean?>()
        var back = false
        compose.setContent {
            MaterialTheme {
                WorkoutFinishReviewScreen(state.value, onBack = { back = true }, onEdit = { name, notes, seconds, input ->
                    state.value = state.value.copy(finishReview = state.value.finishReview!!.copy(
                        name = name, notes = notes, editedDuration = input, durationSeconds = seconds, templateChoiceRequired = false))
                }, onConfirm = { choice ->
                    choices.add(choice)
                    state.value = state.value.copy(finishReview = state.value.finishReview!!.copy(templateChoiceRequired = choice == null))
                })
            }
        }
        compose.onNodeWithText("Title").performTextReplacement("My workout")
        compose.onNodeWithText("Minutes").performTextReplacement("3")
        compose.onNodeWithText("Notes (optional)").performScrollTo().performTextReplacement("Keep this note")
        compose.runOnIdle {
            assertEquals("My workout", state.value.finishReview!!.name)
            assertEquals(180L, state.value.finishReview!!.durationSeconds)
            assertEquals("Keep this note", state.value.finishReview!!.notes)
            assertTrue(choices.isEmpty())
        }
        compose.onNodeWithText("Save workout").performClick()
        compose.onNodeWithText("Update template?").assertIsDisplayed()
        compose.onNodeWithText("Keep existing").performClick()
        compose.runOnIdle { assertEquals(listOf(null, false), choices) }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle { assertTrue(back) }
    }

    @Test fun failedSaveLeavesErrorAndEditableReviewWhileBusySavePreventsResubmission() {
        val state = mutableStateOf(ActiveWorkoutUiState(
            session = WorkoutSession("review", name = "Workout", startedAt = Instant.fromEpochMilliseconds(0)),
            finishReview = WorkoutFinishReview("Workout", "Draft note", 120),
            message = "Could not finish workout. Please try again.",
        ))
        compose.setContent { MaterialTheme { WorkoutFinishReviewScreen(state.value, {}, { _, _, _, _ -> }, {}) } }
        compose.onNodeWithText("Could not finish workout. Please try again.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Draft note").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(isBusy = true) }
        compose.onNodeWithText("Saving…").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Back").assertIsNotEnabled()
    }
}
