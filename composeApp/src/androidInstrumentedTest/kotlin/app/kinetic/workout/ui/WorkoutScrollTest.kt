package app.kinetic.workout.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.ui.screens.workout.ActiveWorkoutSummary
import kotlinx.datetime.Clock
import org.junit.Assert.assertEquals
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import app.kinetic.workout.ui.components.ExerciseSection
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class WorkoutScrollTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun elapsedClockDoesNotRecomposeTheParentContent() {
        var parentCompositions = 0
        // The workout duration shows whole minutes, so start just before the next minute boundary.
        val session = WorkoutSession(sessionId = "active", name = "Workout", startedAt = Clock.System.now() - 55.seconds)
        composeRule.setContent {
            MaterialTheme {
                SideEffect { parentCompositions++ }
                ActiveWorkoutSummary(session, WeightUnit.KG, collapsed = false, onHeatmapClick = {})
            }
        }
        val durationMatcher = SemanticsMatcher("Elapsed duration") { node ->
            node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
                .any { it.text.matches(Regex("[0-9]+ min")) }
        }
        fun durationText() = composeRule.onAllNodes(durationMatcher)
            .fetchSemanticsNodes().single().config[SemanticsProperties.Text].single().text
        val initialDuration = durationText()
        val initialCompositions = parentCompositions

        composeRule.waitUntil(timeoutMillis = 65_000) { durationText() != initialDuration }

        composeRule.runOnIdle { assertEquals(initialCompositions, parentCompositions) }
    }

    @Test
    fun incompleteSetDraftSurvivesExerciseLeavingLazyComposition() {
        val exercises = List(40) { index ->
            ExerciseInSessionUi(
                exercise = ExerciseInSession(
                    sessionExerciseId = index.toLong() + 1,
                    exercise = Exercise(id = "exercise-$index", name = "Exercise $index"),
                    order = index,
                ),
            )
        }
        composeRule.setContent {
            MaterialTheme {
                LazyColumn(modifier = Modifier.height(360.dp).testTag("exercises")) {
                    items(exercises, key = { it.exercise.sessionExerciseId }, contentType = { "exercise" }) { exercise ->
                        ExerciseSection(
                            exerciseUi = exercise,
                            onLogSet = { _, _, _, _, _ -> },
                            onSwapExercise = {},
                            onAddExercise = {},
                            onUpdateNotes = {},
                            unitSystem = WeightUnit.KG,
                            activeWorkoutPresentation = true,
                            modifier = Modifier.height(400.dp),
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithContentDescription("Weight input").performTextInput("72.5")
        composeRule.onNodeWithContentDescription("Reps input").performTextInput("8")
        composeRule.onNodeWithTag("exercises").performScrollToIndex(39)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exercises").performScrollToIndex(0)

        composeRule.onNodeWithContentDescription("Weight input").assertTextEquals("72.5")
        composeRule.onNodeWithContentDescription("Reps input").assertTextEquals("8")
    }
}
