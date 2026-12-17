package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import app.kinetic.workout.ui.components.ExerciseSection
import app.kinetic.workout.ui.components.SetInputState
import app.kinetic.workout.ui.theme.KineticTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WorkoutRedesignInteractionTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun removingExtraThenMiddleRowKeepsGuidancePositionalAndTypedValuesOnSurvivors() {
        val history = (1..3).map { RecordedSet(it, reps = it + 7, weightKg = it * 10.0) }
        val exercise = ExerciseInSession(exercise = Exercise("press", "Press"), order = 0,
            plannedSetTargets = (1..3).map { TemplateSetTarget(it) })
        var drafts = emptyList<SetInputState>()
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ExerciseSection(ExerciseInSessionUi(exercise, history, history), onLogSet = { _, _, _, _, _ -> },
                        onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {}, unitSystem = WeightUnit.KG,
                        activeWorkoutPresentation = true, onSetsChanged = { _, rows -> drafts = rows })
                }
            }
        }
        fun remove(number: Int) {
            composeRule.onNodeWithContentDescription("Set $number, type Normal").performScrollTo().performClick()
            composeRule.onNodeWithText("Remove set").performClick()
        }
        fun checkPrevious() {
            history.forEach { composeRule.onNodeWithText("${it.weightKg!!.toInt()} × ${it.reps}").assertExists() }
        }
        composeRule.onNodeWithText("Add set").performScrollTo().performClick()
        remove(4)
        checkPrevious()
        composeRule.onNodeWithText("Add set").performScrollTo().performClick()
        val third = hasAnyAncestor(hasTestTag("exercise-set-3"))
        val weight = composeRule.onNode(third and hasContentDescription("Weight input"))
        val reps = composeRule.onNode(third and hasContentDescription("Reps input"))
        weight.performScrollTo().performClick().assertIsFocused()
        composeRule.onNodeWithText("30", useUnmergedTree = true).assertDoesNotExist()
        reps.performClick().assertIsFocused()
        composeRule.onNodeWithText("30", useUnmergedTree = true).assertExists()
        reps.performTextInput("17")
        remove(2)
        checkPrevious()
        composeRule.onNodeWithText("20", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("30", useUnmergedTree = true).assertExists()
        composeRule.runOnIdle {
            assertEquals(listOf(1, 3, 4), drafts.map { it.setOrder })
            assertEquals("17", drafts[1].reps)
        }
        composeRule.onNode(third and hasContentDescription("Mark set complete")).performScrollTo().performClick()
        composeRule.runOnIdle {
            assertEquals(20.0, drafts[1].weightKg)
            assertEquals("17", drafts[1].reps)
        }
    }

    @Test
    fun removingWarmupKeepsWorkingGuidanceOnWorkingSets() {
        val history = listOf(RecordedSet(1, SetType.Warmup, reps = 10, weightKg = 20.0),
            RecordedSet(2, reps = 8, weightKg = 60.0), RecordedSet(3, reps = 6, weightKg = 70.0))
        val exercise = ExerciseInSession(exercise = Exercise("press", "Press"), order = 0,
            plannedSetTargets = listOf(TemplateSetTarget(1, SetType.Warmup), TemplateSetTarget(2), TemplateSetTarget(3)))
        var drafts = emptyList<SetInputState>()
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ExerciseSection(ExerciseInSessionUi(exercise, history, history), onLogSet = { _, _, _, _, _ -> },
                        onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {}, unitSystem = WeightUnit.KG,
                        activeWorkoutPresentation = true, onSetsChanged = { _, rows -> drafts = rows })
                }
            }
        }
        composeRule.onNodeWithText("20 × 10").assertExists()
        composeRule.onNodeWithContentDescription("Set 1, type Warm-up").performScrollTo().performClick()
        composeRule.onNodeWithText("Remove set").performClick()
        composeRule.onNodeWithText("20 × 10").assertDoesNotExist()
        composeRule.onNodeWithText("60 × 8").assertExists()
        composeRule.onNodeWithText("70 × 6").assertExists()
        val first = hasAnyAncestor(hasTestTag("exercise-set-2"))
        composeRule.onNode(first and hasContentDescription("Mark set complete")).performScrollTo().performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(2, 3), drafts.map { it.setOrder })
            assertEquals(60.0, drafts[0].weightKg)
            assertEquals("8", drafts[0].reps)
        }
    }

    @Test
    fun exerciseRestClockOpensPickerAndReportsConfiguredDuration() {
        val rest = mutableStateOf<Int?>(null)
        var openCalls = 0
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ExerciseSection(
                        exerciseUi = ExerciseInSessionUi(exercise = ExerciseInSession(
                            exercise = Exercise("bench", "Bench"), order = 0,
                        )),
                        onLogSet = { _, _, _, _, _ -> },
                        onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                        onWeightUnitSelected = {}, unitSystem = WeightUnit.KG,
                        activeWorkoutPresentation = true,
                        restSeconds = rest.value, onOpenRestTimer = { openCalls++ },
                    )
                }
            }
        }
        composeRule.onNodeWithText("Rest 00:00").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Rest 00:00").assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertEquals(1, openCalls)
            rest.value = 75
        }
        composeRule.onNodeWithContentDescription("Rest 01:15").assertIsDisplayed()
        composeRule.runOnIdle { rest.value = 0 }
        composeRule.onNodeWithContentDescription("Rest 00:00").assertIsDisplayed()
    }

    @Test
    @Suppress("LongMethod")
    fun advancedTableAtLargeFontFitsViewportAndPreservesPriorAndBlankDrafts() {
        val prior = RecordedSet(id = 3, reps = 8, weightKg = 62.567)
        val persistedSets = mutableStateOf(emptyList<RecordedSet>())
        val logs = mutableListOf<Pair<Int, RecordedSet>>()
        val removals = mutableListOf<Pair<Int, Int>>()
        var drafts: List<SetInputState> = emptyList()
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                KineticTheme(ThemePresets.default) {
                    Column(
                        modifier = Modifier
                            .width(320.dp)
                            .verticalScroll(rememberScrollState())
                            .testTag("workout-viewport"),
                    ) {
                        ExerciseSection(
                            exerciseUi = ExerciseInSessionUi(
                                exercise = ExerciseInSession(
                                    sessionExerciseId = 17,
                                    exercise = Exercise(id = "bench", name = "Bench press"),
                                    order = 2,
                                    sets = persistedSets.value,
                                    plannedSetTargets = listOf(TemplateSetTarget(order = 3), TemplateSetTarget(order = 7)),
                                ),
                                lastSessionSets = listOf(prior),
                                suggestedSets = listOf(prior),
                            ),
                            onLogSet = { _, _, _, _, _ -> },
                            onLogSetAtOrder = { exerciseOrder, setOrder, reps, weightKg, setType, rpe, onResult ->
                                val recorded = RecordedSet(id = setOrder, reps = reps, weightKg = weightKg, setType = setType, rpe = rpe)
                                logs.add(exerciseOrder to recorded)
                                persistedSets.value = listOf(recorded)
                                onResult(true)
                            },
                            onRemoveLoggedSet = { exerciseOrder, setOrder, onResult ->
                                removals.add(exerciseOrder to setOrder)
                                persistedSets.value = persistedSets.value.filterNot { it.id == setOrder }
                                onResult(true)
                            },
                            onSetsChanged = { _, inputs -> drafts = inputs },
                            onSwapExercise = {},
                            onAddExercise = {},
                            onUpdateNotes = {},
                            onWeightUnitSelected = {},
                            unitSystem = WeightUnit.KG,
                            advancedTrackingMode = AdvancedTrackingMode.RPE,
                            activeWorkoutPresentation = true,
                        )
                    }
                }
            }
        }

        val firstRow = hasAnyAncestor(hasTestTag("exercise-set-3"))
        val blankRow = hasAnyAncestor(hasTestTag("exercise-set-7"))
        val weight = composeRule.onNode(firstRow and hasContentDescription("Weight input"))
        val reps = composeRule.onNode(firstRow and hasContentDescription("Reps input"))
        val blankWeight = composeRule.onNode(blankRow and hasContentDescription("Weight input"))
        val blankReps = composeRule.onNode(blankRow and hasContentDescription("Reps input"))
        val emptyEditableText = SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))
        weight.assert(emptyEditableText)
        reps.assert(emptyEditableText)
        blankWeight.assert(emptyEditableText)
        blankReps.assert(emptyEditableText)
        composeRule.onNodeWithTag("workout-viewport").assertWidthIsAtLeast(320.dp)
        val tableBounds = composeRule.onNodeWithTag("exercise-set-3").getUnclippedBoundsInRoot()
        assertTrue(tableBounds.right - tableBounds.left <= 320.dp)
        val initialWeightBounds = weight.getUnclippedBoundsInRoot()
        assertTrue(initialWeightBounds.left >= tableBounds.left)
        assertTrue(initialWeightBounds.right <= tableBounds.right)

        composeRule.onNode(firstRow and hasContentDescription("Mark set complete"))
            .performScrollTo().assertIsDisplayed().assertIsOff()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        val scrolledWeightBounds = weight.getUnclippedBoundsInRoot()
        assertEquals(initialWeightBounds.left.value, scrolledWeightBounds.left.value, 0.5f)
        composeRule.runOnIdle {
            assertEquals(listOf(2 to prior), logs)
            assertEquals(listOf(prior), persistedSets.value)
        }
        composeRule.onNode(firstRow and hasContentDescription("Mark set incomplete"))
            .performScrollTo().assertIsDisplayed().assertIsOn().performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(2 to 3), removals)
            assertTrue(persistedSets.value.isEmpty())
            assertEquals(listOf(3, 7), drafts.map { it.setOrder })
            assertEquals("62.57", drafts[0].weight)
            assertEquals(62.567, drafts[0].weightKg)
            assertEquals("8", drafts[0].reps)
            assertTrue(drafts.none { it.completed })
        }

        weight.performScrollTo().assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            .assertTextEquals("62.57").performClick().assertIsFocused()
        weight.performTextClearance()
        weight.performTextInput("72.5")
        weight.assertIsFocused().assertTextEquals("72.5")
        Espresso.closeSoftKeyboard()
        reps.performScrollTo().assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            .assertTextEquals("8").performClick().assertIsFocused()
        reps.performTextClearance()
        reps.performTextInput("9")
        reps.assertIsFocused().assertTextEquals("9")
        Espresso.closeSoftKeyboard()
        weight.performScrollTo().performClick().assertIsFocused().assertTextEquals("72.5")
        Espresso.closeSoftKeyboard()
        blankWeight.assert(emptyEditableText)
        blankReps.assert(emptyEditableText)
        composeRule.onNode(firstRow and hasContentDescription("Mark set complete"))
            .performScrollTo().assertIsDisplayed().assertIsOff()
        composeRule.runOnIdle {
            assertEquals(1, logs.size)
            assertEquals(1, removals.size)
            assertEquals("72.5", drafts[0].weight)
            assertEquals(72.5, drafts[0].weightKg)
            assertEquals("9", drafts[0].reps)
            assertEquals(SetType.Normal, drafts[0].setType)
            assertEquals("", drafts[1].weight)
            assertEquals("", drafts[1].reps)
            assertTrue(drafts.none { it.completed })
        }
    }
}
