package app.kinetic.workout.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.pressKey
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.ui.components.ExerciseSection
import app.kinetic.workout.ui.components.SetInputState
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.presentation.workout.TimerMode
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import app.kinetic.workout.ui.components.PlanDayCard
import app.kinetic.workout.ui.components.TimerBottomBar
import app.kinetic.workout.ui.components.TimerBottomSheet
import app.kinetic.workout.ui.components.RestTimerBottomSheet
import app.kinetic.workout.ui.components.WarmupCalculatorAction
import app.kinetic.workout.ui.components.WarmupCalculatorSheet
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.ui.theme.KineticTheme
import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.parseColorHex
import app.kinetic.workout.domain.stats.WarmupPlan
import app.kinetic.workout.domain.stats.WarmupReference
import app.kinetic.workout.domain.stats.WarmupSuggestion
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CriticalFlowControlsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun invalidCompletionKeepsNumericInputFocusedAndUnchecked() {
        val messages = mutableListOf<String>()
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = ExerciseInSessionUi(ExerciseInSession(
                        sessionExerciseId = 1, exercise = Exercise("bench", "Bench"), order = 0)),
                    onLogSet = { _, _, _, _, _ -> error("Logged invalid set") },
                    onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {}, unitSystem = WeightUnit.KG,
                    activeWorkoutPresentation = true, onInvalidCompletion = { messages.add(it) },
                )
            }
        }
        val weight = composeRule.onNodeWithContentDescription("Weight input")
        weight.performClick().performTextInput("70")
        composeRule.onNodeWithContentDescription("Mark set complete").performClick().assertIsOff()
        weight.assertIsFocused().assertTextEquals("70")
        composeRule.runOnIdle { assertEquals(listOf("Enter reps"), messages) }
    }

    @Test
    fun removeSetActionKeepsFailedLogsAndDoesNotRehydrateDeletedOrders() {
        val first = RecordedSet(id = 1, reps = 8, weightKg = 60.0)
        val sets = mutableStateOf(listOf(first, first.copy(id = 2)))
        var shouldRemove = false
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = ExerciseInSessionUi(ExerciseInSession(
                        sessionExerciseId = 1, exercise = Exercise("bench", "Bench"), order = 0, sets = sets.value)),
                    onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.KG, onRemoveLoggedSet = { _, _, result -> result(shouldRemove) },
                )
            }
        }
        composeRule.onAllNodesWithContentDescription("Delete set").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Set 1, type Normal").performClick()
        composeRule.onNodeWithText("Remove set").performClick()
        composeRule.onNodeWithTag("exercise-set-1").assertExists()
        composeRule.onNode(hasContentDescription("Mark set incomplete") and hasAnyAncestor(hasTestTag("exercise-set-1"))).assertIsOn()
        composeRule.runOnIdle { shouldRemove = true }
        composeRule.onNodeWithContentDescription("Set 1, type Normal").performClick()
        composeRule.onNodeWithText("Remove set").performClick()
        composeRule.onNodeWithTag("exercise-set-1").assertDoesNotExist()
        composeRule.runOnIdle { sets.value = sets.value + first.copy(id = 3) }
        composeRule.onNodeWithTag("exercise-set-1").assertDoesNotExist()
        composeRule.onNodeWithTag("exercise-set-2").assertExists()
        composeRule.onNodeWithTag("exercise-set-3").assertExists()
    }

    @Test
    fun restoringEarlierSlotKeepsSurvivorFocusAndEditsOnItsStableOrder() {
        var drafts: List<SetInputState> = emptyList()
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = ExerciseInSessionUi(ExerciseInSession(
                        sessionExerciseId = 1, exercise = Exercise("bench", "Bench"), order = 0,
                        plannedSetTargets = listOf(TemplateSetTarget(1), TemplateSetTarget(2)),
                    )),
                    onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                    unitSystem = WeightUnit.KG, onSetsChanged = { _, inputs -> drafts = inputs },
                )
            }
        }
        composeRule.onNodeWithContentDescription("Set 1, type Normal").performClick()
        composeRule.onNodeWithText("Remove set").performClick()
        val survivor = composeRule.onNode(hasContentDescription("Weight input") and hasAnyAncestor(hasTestTag("exercise-set-2")))
        survivor.performClick().performTextInput("70")
        composeRule.onNodeWithContentDescription("Reps input").performTextInput("8")
        survivor.performClick().assertIsFocused()
        composeRule.onNodeWithText("Add set", ignoreCase = true).performClick()
        survivor.assertIsFocused().assertTextEquals("70").performTextInput("5")
        composeRule.onNode(hasContentDescription("Weight input") and hasAnyAncestor(hasTestTag("exercise-set-1"))).assertTextEquals("")
        composeRule.onAllNodesWithContentDescription("Mark set complete")[0].assertIsOff()
        composeRule.onAllNodesWithContentDescription("Mark set complete")[1].assertIsOff()
        composeRule.runOnIdle {
            assertEquals(listOf(1, 2), drafts.map { it.setOrder })
            assertEquals("", drafts[0].weight)
            assertEquals("", drafts[0].reps)
            assertEquals("705", drafts[1].weight)
            assertEquals("8", drafts[1].reps)
            assertTrue(drafts.none { it.completed })
        }
    }

    @Test
    fun openingAndStartingEitherClockDoesNotRestoreUnderlyingInputFocus() {
        val visible = mutableStateOf(false)
        val mode = mutableStateOf(TimerMode.TIMER)
        val text = mutableStateOf("")
        lateinit var closeKeyboard: () -> Unit
        composeRule.setContent {
            MaterialTheme {
                val focusManager = LocalFocusManager.current
                val keyboard = LocalSoftwareKeyboardController.current
                // Match ActiveWorkoutScreen's open/start/dismiss boundary, before dialog focus changes.
                closeKeyboard = { focusManager.clearFocus(force = true); keyboard?.hide() }
                androidx.compose.foundation.text.BasicTextField(
                    value = text.value, onValueChange = { text.value = it }, modifier = Modifier.testTag("underlying-input"),
                )
                if (visible.value) TimerBottomSheet(
                    initialMode = mode.value,
                    onDismiss = { closeKeyboard(); visible.value = false },
                    onTimerStarted = { _, _ -> closeKeyboard(); visible.value = false },
                )
            }
        }
        listOf(TimerMode.TIMER, TimerMode.STOPWATCH).forEach { clockMode ->
            composeRule.onNodeWithTag("underlying-input").performClick().assertIsFocused()
            composeRule.runOnIdle { closeKeyboard() }
            composeRule.onNodeWithTag("underlying-input").assertIsNotFocused()
            composeRule.runOnIdle { mode.value = clockMode; visible.value = true }
            composeRule.onNodeWithText("Start").performClick()
            composeRule.onNodeWithTag("underlying-input").assertIsNotFocused()
        }
        composeRule.onNodeWithTag("underlying-input").performClick().assertIsFocused()
        composeRule.runOnIdle { closeKeyboard(); visible.value = true }
        androidx.test.espresso.Espresso.pressBack()
        composeRule.onNodeWithTag("underlying-input").assertIsNotFocused()
    }

    @Test
    fun clearingNotesPersistsBeforeImeDoneAndSurvivesFreshEntry() {
        val visible = mutableStateOf(true)
        val storedNotes = mutableStateOf("Current notes")
        val entry = mutableStateOf(0)
        composeRule.setContent {
            MaterialTheme {
                if (visible.value) androidx.compose.runtime.key(entry.value) {
                    ExerciseSection(
                        exerciseUi = ExerciseInSessionUi(
                            ExerciseInSession(sessionExerciseId = 1, exercise = Exercise("bench", "Bench"), order = 0, notes = storedNotes.value),
                            lastSessionNotes = "Historical cue",
                        ),
                        onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {},
                        onUpdateNotes = { storedNotes.value = it }, unitSystem = WeightUnit.KG,
                        activeWorkoutPresentation = true,
                    )
                }
            }
        }
        composeRule.onNodeWithTag("exercise-notes").performTextClearance()
        composeRule.runOnIdle {
            assertEquals("", storedNotes.value)
            visible.value = false
        }
        composeRule.runOnIdle { entry.value++; visible.value = true }
        composeRule.onNodeWithTag("exercise-notes").assertEditableText("")
        composeRule.onNodeWithText("Last: Historical cue").assertIsDisplayed()
    }

    @Test
    fun pickerReportsUnstartedSelectionsForReopening() {
        val visible = mutableStateOf(true)
        val selection = mutableStateOf(TimerMode.TIMER to 125)
        var starts = 0
        composeRule.setContent {
            MaterialTheme {
                if (visible.value) TimerBottomSheet(
                    initialMode = selection.value.first,
                    defaultSeconds = selection.value.second,
                    onDismiss = { visible.value = false },
                    onTimerStarted = { _, _ -> starts++ },
                    onSelectionChanged = { mode, seconds -> selection.value = mode to seconds },
                )
            }
        }
        composeRule.onNodeWithTag("timer-mode-1").performClick()
        composeRule.runOnIdle {
            assertEquals(TimerMode.STOPWATCH to 125, selection.value)
            assertEquals(0, starts)
            visible.value = false
        }
        composeRule.runOnIdle { visible.value = true }
        composeRule.onNodeWithTag("timer-mode-1").assertIsSelected()
        composeRule.onNodeWithTag("timer-mode-0").performClick()
        composeRule.onNodeWithText("02:05").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, starts) }
    }

    @Test
    fun numericCursorUsesVisibleThemeForegroundAcrossPresets() {
        val theme = mutableStateOf(ThemePresets.default)
        var cursorArgb = 0
        composeRule.setContent {
            KineticTheme(theme.value) {
                cursorArgb = MaterialTheme.colorScheme.onSurface.toArgb()
                androidx.compose.runtime.key(theme.value) {
                    ExerciseSection(
                        exerciseUi = ExerciseInSessionUi(ExerciseInSession(exercise = Exercise("bench", "Bench"), order = 0)),
                        onLogSet = { _, _, _, _, _ -> }, onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {},
                        unitSystem = WeightUnit.KG,
                    )
                }
            }
        }
        ThemePresets.sources.forEach { (name, source) ->
            composeRule.runOnIdle { theme.value = PaletteTheme.parse(source).getOrThrow() }
            val field = composeRule.onNodeWithContentDescription("Weight input")
            field.performClick()
            composeRule.mainClock.autoAdvance = false
            composeRule.mainClock.advanceTimeBy(16)
            val pixels = field.captureToImage().toPixelMap()
            assertTrue("Cursor for $name", (0 until pixels.width).any { x ->
                (0 until pixels.height).any { y -> pixels[x, y].toArgb() == cursorArgb }
            })
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun warmupActionDisappearsForOnlyTheCardWithExistingWarmups() {
        val hasWarmups = mutableStateOf(false)
        val plan = WarmupPlan(
            reference = WarmupReference("previous", Instant.parse("2026-09-28T12:00:00Z"), 100.0, 8),
            suggestions = listOf(WarmupSuggestion(40, 40.0, 8)),
        )
        composeRule.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    WarmupCalculatorAction(plan, hasWarmups.value, {}, Modifier.testTag("first-warmup-action"))
                    WarmupCalculatorAction(plan, false, {}, Modifier.testTag("second-warmup-action"))
                }
            }
        }

        composeRule.onNodeWithTag("first-warmup-action").assertIsDisplayed()
        composeRule.onNodeWithTag("second-warmup-action").assertIsDisplayed()
        composeRule.runOnIdle { hasWarmups.value = true }
        composeRule.onNodeWithTag("first-warmup-action").assertDoesNotExist()
        composeRule.onNodeWithTag("second-warmup-action").assertIsDisplayed()
        composeRule.runOnIdle { hasWarmups.value = false }
        composeRule.onNodeWithTag("first-warmup-action").assertIsDisplayed()
    }

    @Test
    fun exerciseCardHidesWarmupSuggestionsAfterAWorkingSetIsLogged() {
        val sets = mutableStateOf(emptyList<RecordedSet>())
        val plan = WarmupPlan(
            reference = WarmupReference("previous", Instant.parse("2026-09-28T12:00:00Z"), 100.0, 8),
            suggestions = listOf(WarmupSuggestion(40, 40.0, 8)),
        )
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Bench Press"),
                            order = 1,
                            sets = sets.value,
                        ),
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = {},
                    unitSystem = WeightUnit.KG,
                    warmupPlan = plan,
                    onOpenWarmupCalculator = {},
                    activeWorkoutPresentation = true,
                )
            }
        }

        composeRule.onNodeWithText("Suggest warm-up sets", ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Exercise actions").performClick()
        composeRule.onNodeWithText("Warm-up sets").assertIsDisplayed()
        composeRule.onNodeWithText("Warm-up sets").performClick()
        composeRule.runOnIdle {
            sets.value = listOf(RecordedSet(id = 1, reps = 8, weightKg = 100.0, setType = SetType.Normal))
        }
        composeRule.onNodeWithContentDescription("Exercise actions").performClick()
        composeRule.onNodeWithText("Warm-up sets").assertDoesNotExist()
        composeRule.runOnIdle { sets.value = emptyList() }
        composeRule.onNodeWithText("Warm-up sets").assertIsDisplayed()
    }

    @Test
    fun warmupSheetKeepsSetDetailsWithoutTutorialCopyAndPreventsDuplicates() {
        var applications = 0
        val hasWarmups = mutableStateOf(false)
        val plan = WarmupPlan(
            reference = WarmupReference("previous", Instant.parse("2026-09-28T12:00:00Z"), 100.0, 8),
            suggestions = listOf(
                WarmupSuggestion(40, 40.0, 8),
                WarmupSuggestion(60, 60.0, 5),
                WarmupSuggestion(75, 75.0, 3),
            ),
        )
        composeRule.setContent {
            MaterialTheme {
                WarmupCalculatorSheet(
                    plan = plan,
                    weightUnit = WeightUnit.KG,
                    hasExistingWarmups = hasWarmups.value,
                    onDismiss = {},
                    onApply = { applications++ },
                )
            }
        }

        composeRule.onNodeWithText("Warm-up sets").assertIsDisplayed()
        composeRule.onNodeWithText("Last session ·", substring = true).assertIsDisplayed()
        listOf("40%", "40 KG × 8", "60%", "60 KG × 5", "75%", "75 KG × 3").forEach { text ->
            composeRule.onNodeWithText(text).assertIsDisplayed()
        }
        composeRule.onNodeWithText("Conservative ladder", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Applying adds", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Add warm-up sets", ignoreCase = true).performClick()
        composeRule.runOnIdle {
            assertEquals(1, applications)
            hasWarmups.value = true
        }
        composeRule.onNodeWithText("Warm-up sets already added.").assertIsDisplayed()
        composeRule.onNodeWithText("Add warm-up sets", ignoreCase = true).assertIsNotEnabled()
    }

    @Test
    fun planDayExposesIndependentScheduleStartEditAndRemoveActions() {
        var starts = 0
        var edits = 0
        var removes = 0
        var scheduledWeekday = 1
        composeRule.setContent {
            MaterialTheme {
                PlanDayCard(
                    day = WorkoutPlanDay(
                        dayNumber = 1,
                        label = "Day 1",
                        template = WorkoutTemplate(id = "template-1", name = "Full Body"),
                    ),
                    isHighlighted = true,
                    onStart = { starts++ },
                    onEdit = { edits++ },
                    onRemove = { removes++ },
                    scheduledWeekday = scheduledWeekday,
                    orderedWeekdays = (1..7).toList(),
                    onScheduledWeekdayChange = { scheduledWeekday = it },
                )
            }
        }

        composeRule.onNodeWithText("MON").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Tuesday").performClick()
        composeRule.onNodeWithText("Full Body").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Start Full Body").performClick()
        composeRule.onNodeWithContentDescription("Options for Full Body").performClick()
        composeRule.runOnIdle { assertEquals(0, removes) }
        composeRule.onNodeWithText("Remove").assertIsDisplayed().performClick()

        composeRule.runOnIdle {
            assertEquals(1, edits)
            assertEquals(1, starts)
            assertEquals(1, removes)
            assertEquals(2, scheduledWeekday)
        }
    }

    @Test
    fun restTimerSheetUsesSharedControlsAndKeepsDraftOnFailure() {
        var saveCalls = 0
        var savedSeconds: Int? = null
        var succeed = false
        composeRule.setContent {
            MaterialTheme {
                RestTimerBottomSheet(
                    initialSeconds = 92,
                    onDismiss = {},
                    onSave = { seconds, onResult ->
                        saveCalls++
                        savedSeconds = seconds
                        onResult(succeed)
                    },
                )
            }
        }

        // Normalized to the five-second wheel, shared presets, and no stopwatch mode.
        composeRule.onNodeWithText("01:30").assertIsDisplayed()
        composeRule.onNodeWithText("Stopwatch").assertDoesNotExist()
        composeRule.onNodeWithText("2:00").performClick()
        composeRule.onNodeWithText("02:00").assertIsDisplayed()

        composeRule.onNodeWithText("Save").performClick()
        composeRule.runOnIdle {
            assertEquals(120, savedSeconds)
            assertEquals(1, saveCalls)
        }
        composeRule.onNodeWithText("Could not save rest duration. Try again.").assertIsDisplayed()
        composeRule.onNodeWithText("02:00").assertIsDisplayed()
        composeRule.onNodeWithText("Save").assertIsEnabled()
        succeed = true
        composeRule.onNodeWithText("Save").performClick()
        composeRule.runOnIdle { assertEquals(2, saveCalls) }
    }

    @Test
    fun restTimerSheetSavesZeroAndBlocksRepeatSave() {
        var saveCalls = 0
        var dismissCalls = 0
        composeRule.setContent {
            MaterialTheme {
                RestTimerBottomSheet(
                    initialSeconds = 0,
                    onDismiss = { dismissCalls++ },
                    onSave = { _, _ -> saveCalls++ },
                )
            }
        }

        composeRule.onNodeWithText("00:00").assertIsDisplayed()
        composeRule.onNodeWithText("Start").assertDoesNotExist()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.runOnIdle {
            assertEquals(1, dismissCalls)
            assertEquals(0, saveCalls)
        }
        composeRule.onNodeWithText("Save").assertIsEnabled()
        composeRule.onNodeWithText("Save").performClick()
        composeRule.runOnIdle { assertEquals(1, saveCalls) }
        // While the save is in flight both actions stay disabled.
        composeRule.onNodeWithText("Save").assertIsNotEnabled()
        composeRule.onNodeWithText("Cancel").assertIsNotEnabled()
        composeRule.runOnIdle { assertEquals(1, saveCalls) }
    }

    @Test
    fun timerPickerStartsNormalizedTimerAndStopwatchModes() {
        val timerResult = mutableStateOf<Pair<TimerMode, Int>?>(null)
        composeRule.setContent {
            MaterialTheme {
                TimerBottomSheet(
                    defaultSeconds = 92,
                    onDismiss = {},
                    onTimerStarted = { mode, seconds -> timerResult.value = mode to seconds },
                )
            }
        }

        composeRule.onNodeWithText("01:30").assertIsDisplayed()
        composeRule.onNodeWithText("Start").performClick()
        composeRule.runOnIdle { assertEquals(TimerMode.TIMER to 90, timerResult.value) }

        timerResult.value = null
        composeRule.onNodeWithText("Stopwatch").performClick()
        composeRule.onNodeWithText("Start").performClick()
        composeRule.runOnIdle { assertEquals(TimerMode.STOPWATCH to 90, timerResult.value) }
    }

    @Test
    fun runningTimerExposesAdjustPauseResumeAndCancelActions() {
        var adjustment = 0
        var pauseResumeCalls = 0
        var cancelled = false
        val paused = mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme {
                TimerBottomBar(
                    mode = TimerMode.TIMER,
                    remainingSeconds = 6_075,
                    totalSeconds = 7_200,
                    isPaused = paused.value,
                    onAddTime = { adjustment += it },
                    onPauseResume = {
                        pauseResumeCalls++
                        paused.value = !paused.value
                    },
                    onSkip = { cancelled = true },
                    modifier = Modifier.width(320.dp),
                )
            }
        }

        val barBounds = composeRule.onNodeWithTag("timer-bottom-bar").getUnclippedBoundsInRoot()
        val decreaseBounds = composeRule.onNodeWithTag("timer-decrease").getUnclippedBoundsInRoot()
        val countdownBounds = composeRule.onNodeWithTag("timer-countdown", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val increaseBounds = composeRule.onNodeWithTag("timer-increase").getUnclippedBoundsInRoot()
        val pauseBounds = composeRule.onNodeWithTag("timer-pause-resume").getUnclippedBoundsInRoot()
        val cancelBounds = composeRule.onNodeWithTag("timer-cancel").getUnclippedBoundsInRoot()
        val rowBounds = listOf(pauseBounds, countdownBounds, decreaseBounds, increaseBounds, cancelBounds)
        val actionBounds = listOf(decreaseBounds, increaseBounds, pauseBounds, cancelBounds)

        assertEquals(320f, (barBounds.right - barBounds.left).value, 0.5f)
        val countdownCenterY = (countdownBounds.top.value + countdownBounds.bottom.value) / 2f
        rowBounds.forEach { bounds ->
            assertTrue(bounds.left >= barBounds.left)
            assertTrue(bounds.right <= barBounds.right)
            assertEquals(countdownCenterY, (bounds.top.value + bounds.bottom.value) / 2f, 0.5f)
        }
        rowBounds.zipWithNext().forEach { (left, right) -> assertTrue(left.right <= right.left) }
        actionBounds.forEach { bounds ->
            assertTrue(bounds.right - bounds.left >= 48.dp)
            assertTrue(bounds.bottom - bounds.top >= 48.dp)
        }
        assertTrue(countdownBounds.bottom - countdownBounds.top < 48.dp)

        composeRule.onNodeWithText("101:15").assertIsDisplayed()
        composeRule.onNodeWithText("-15s").performClick()
        composeRule.onNodeWithText("+15s").performClick()
        composeRule.onNodeWithContentDescription("Pause").performClick()
        composeRule.onNodeWithContentDescription("Resume").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Cancel timer").performClick()

        composeRule.runOnIdle {
            assertEquals(0, adjustment)
            assertEquals(2, pauseResumeCalls)
            assertTrue(cancelled)
        }
    }

    @Test
    fun completedSetCanBeUncheckedWithoutLosingItsDraftValues() {
        var removals = 0
        val theme = PaletteTheme.parse(ThemePresets.sources.getValue("AMOLED Pure Black")).getOrThrow()
        composeRule.setContent {
            KineticTheme(theme) {
                ExerciseSection(
                    exerciseUi = app.kinetic.workout.presentation.workout.ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Bench Press"),
                            order = 1,
                            sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 60.0)),
                        ),
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = {},
                    unitSystem = WeightUnit.KG,
                    onRemoveLoggedSet = { _, _, onResult ->
                        removals++
                        onResult(true)
                    },
                )
            }
        }

        val completedControl = composeRule.onNodeWithContentDescription("Mark set incomplete")
        completedControl.assertIsOn()
        val pixels = completedControl.captureToImage().toPixelMap()
        val completedColor = parseColorHex(theme.palette[PaletteSlot.Green]).toArgb()
        val primaryColor = parseColorHex(theme.palette[PaletteSlot.Blue]).toArgb()
        val colors = (0 until pixels.width).flatMap { x ->
            (0 until pixels.height).map { y -> pixels[x, y].toArgb() }
        }
        assertTrue(completedColor in colors)
        assertTrue(primaryColor !in colors)
        val completedBounds = completedControl.getUnclippedBoundsInRoot()
        assertTrue(completedBounds.right - completedBounds.left >= 48.dp)
        completedControl.performClick()
        composeRule.runOnIdle { assertEquals(1, removals) }
        composeRule.onNodeWithContentDescription("Mark set complete").assertIsOff()
        composeRule.onNodeWithContentDescription("Weight input").assertTextEquals("60")
        composeRule.onNodeWithContentDescription("Reps input").assertTextEquals("8")
    }

    @Test
    fun selectingRpeCompletesSetAndItCanThenBeUnlogged() {
        var loggedSet: RecordedSet? = null
        var removals = 0
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Bench Press"),
                            order = 1,
                        ),
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onLogSetAtOrder = { _, setOrder, reps, weightKg, setType, rpe, onResult ->
                        loggedSet = RecordedSet(setOrder, setType, reps, weightKg, rpe = rpe)
                        onResult(true)
                    },
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    onRemoveLoggedSet = { _, _, onResult ->
                        removals++
                        onResult(true)
                    },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = {},
                    unitSystem = WeightUnit.KG,
                    advancedTrackingMode = AdvancedTrackingMode.RPE,
                )
            }
        }

        composeRule.onNodeWithContentDescription("Weight input").performTextInput("80")
        composeRule.onNodeWithContentDescription("Reps input").performTextInput("5")
        composeRule.onNodeWithContentDescription("RPE not set. Select RPE").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("RPE 9").performScrollTo().performClick()
        composeRule.onNodeWithText("Done ✓").performClick()

        composeRule.runOnIdle {
            assertEquals(80.0, loggedSet?.weightKg)
            assertEquals(5, loggedSet?.reps)
            assertEquals(9.0, loggedSet?.rpe)
        }
        composeRule.onNodeWithContentDescription("Mark set incomplete").assertIsOn().performClick()
        composeRule.runOnIdle { assertEquals(1, removals) }
        composeRule.onNodeWithContentDescription("Mark set complete").assertIsOff()
    }

    @Test
    fun numericSetInputsKeepCursorAtEndAfterTap() {
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = app.kinetic.workout.presentation.workout.ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Bench Press"),
                            order = 1,
                            sets = listOf(RecordedSet(id = 1, reps = 10, weightKg = 100.0)),
                        ),
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = {},
                    unitSystem = WeightUnit.KG,
                )
            }
        }

        listOf("Weight input" to 3, "Reps input" to 2).forEach { (description, textLength) ->
            val field = composeRule.onNodeWithContentDescription(description)
            field.performClick()
            field.performTouchInput { click(Offset(1f, center.y)) }
            assertEquals(
                TextRange(textLength),
                field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
            )
        }
    }

    @Test
    fun priorGuidanceUpdatesWithoutReplacingEntriesWhenHistoryFinishesLoading() {
        val suggestions = mutableStateOf(emptyList<RecordedSet>())
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Bench Press"),
                            order = 1,
                            targetWeightKg = 60.0,
                            plannedSetTargets = listOf(
                                TemplateSetTarget(order = 1, targetReps = 8),
                                TemplateSetTarget(order = 2, targetReps = 8),
                            ),
                        ),
                        suggestedSets = suggestions.value,
                        lastSessionSets = suggestions.value,
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = {},
                    unitSystem = WeightUnit.KG,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            }
        }

        val weightInputs = composeRule.onAllNodesWithContentDescription("Weight input")
        val repsInputs = composeRule.onAllNodesWithContentDescription("Reps input")
        weightInputs[0].assertEditableText("")
        weightInputs[0].performTextInput("65")
        repsInputs[0].assertEditableText("")
        repsInputs[0].performTextInput("9")
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        weightInputs[1].assertEditableText("").assert(hasText("60"))
        repsInputs[1].assertEditableText("").assert(hasText("8"))

        composeRule.runOnIdle {
            suggestions.value = listOf(
                RecordedSet(id = 1, reps = 6, weightKg = 62.5),
                RecordedSet(id = 2, reps = 7, weightKg = 66.0),
            )
        }

        weightInputs[0].assertTextEquals("65")
        repsInputs[0].assertTextEquals("9")
        weightInputs[1].assertEditableText("")
        repsInputs[1].assertEditableText("")
        composeRule.onNodeWithText("62.5 × 6").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("66 × 7").performScrollTo().assertIsDisplayed()
        weightInputs[1].performScrollTo().assertIsDisplayed().assert(hasText("66"))
        repsInputs[1].performScrollTo().assertIsDisplayed().assert(hasText("7"))
    }

    @Test
    fun blankSetCompletionAdoptsCanonicalPriorValuesAndRollsBackOnWriteFailure() {
        var loggedSet: RecordedSet? = null
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Bench Press"),
                            order = 1,
                            plannedSetTargets = listOf(TemplateSetTarget(order = 1)),
                        ),
                        suggestedSets = listOf(RecordedSet(id = 1, reps = 7, weightKg = 62.567)),
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onLogSetAtOrder = { _, setOrder, reps, weightKg, setType, rpe, onResult ->
                        loggedSet = RecordedSet(setOrder, setType, reps, weightKg, rpe = rpe)
                        onResult(false)
                    },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = {},
                    unitSystem = WeightUnit.LBS,
                    activeWorkoutPresentation = true,
                )
            }
        }

        composeRule.onNodeWithContentDescription("Weight input").assertEditableText("")
        composeRule.onNodeWithContentDescription("Reps input").assertEditableText("")
        composeRule.onNodeWithContentDescription("Mark set complete").performClick()

        composeRule.runOnIdle {
            assertEquals(62.567, loggedSet?.weightKg)
            assertEquals(7, loggedSet?.reps)
        }
        composeRule.onNodeWithContentDescription("Mark set complete").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Weight input").assertTextEquals("137.94")
        composeRule.onNodeWithContentDescription("Reps input").assertTextEquals("7")
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    @Suppress("LongMethod")
    fun activeExerciseHeaderKeepsMovementAndPrimaryActionsAccessible() {
        var edits = 0
        var swaps = 0
        var removes = 0
        var movesUp = 0
        var movesDown = 0
        var reorderRequests = 0
        val selectedUnit = mutableStateOf(WeightUnit.KG)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialTheme {
                    ExerciseSection(
                        exerciseUi = app.kinetic.workout.presentation.workout.ExerciseInSessionUi(
                            exercise = ExerciseInSession(
                                exercise = Exercise(id = "exercise-1", name = "Single Arm Incline Cable Chest Press With Controlled Eccentric"),
                                order = 1,
                                sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 100.0)),
                            ),
                        ),
                        onLogSet = { _, _, _, _, _ -> },
                        onSwapExercise = { swaps++ },
                        onDeleteExercise = { removes++ },
                        onAddExercise = {},
                        onUpdateNotes = {},
                        onWeightUnitSelected = { selectedUnit.value = it },
                        unitSystem = selectedUnit.value,
                        onEditExerciseClick = { edits++ },
                        onExerciseClick = {},
                        onMoveUp = { movesUp++ },
                        onMoveDown = { movesDown++ },
                        onLongPress = { reorderRequests++ },
                        activeWorkoutPresentation = true,
                        onOpenRestTimer = {},
                        restSeconds = 90,
                        modifier = Modifier.width(320.dp).verticalScroll(rememberScrollState()),
                    )
                }
            }
        }

        val nameBounds = composeRule.onNodeWithTag("exercise-name").getUnclippedBoundsInRoot()
        val actionsBounds = composeRule.onNodeWithTag("exercise-actions").getUnclippedBoundsInRoot()
        val dockBounds = composeRule.onNodeWithTag("exercise-action-dock").getUnclippedBoundsInRoot()
        val notesBounds = composeRule.onNodeWithTag("exercise-notes").getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("Single Arm Incline Cable Chest Press With Controlled Eccentric").assertIsDisplayed()
        assertEquals(320f, (actionsBounds.right - actionsBounds.left).value, 0.5f)
        assertEquals(48f, (dockBounds.right - dockBounds.left).value, 0.5f)
        assertTrue(nameBounds.right - nameBounds.left >= 160.dp)
        assertTrue(nameBounds.bottom - nameBounds.top > 48.dp)
        val clockBounds = composeRule.onNodeWithContentDescription("Rest 01:30").getUnclippedBoundsInRoot()
        assertTrue(nameBounds.right <= clockBounds.left)
        assertTrue(clockBounds.right <= dockBounds.left)
        assertEquals(nameBounds.left.value, notesBounds.left.value, 0.5f)
        assertTrue(notesBounds.right <= actionsBounds.right)
        listOf("Rest 01:30", "Exercise actions").forEach { target ->
            val bounds = composeRule.onNodeWithContentDescription(target).getUnclippedBoundsInRoot()
            assertTrue(bounds.right - bounds.left >= 48.dp)
            assertTrue(bounds.bottom - bounds.top >= 48.dp)
        }
        composeRule.onNodeWithContentDescription("Weight unit: KG").assertDoesNotExist()
        val unitHeading = composeRule.onNodeWithContentDescription("Weight unit, KG. Select unit")
        val unitHeadingBounds = unitHeading.getUnclippedBoundsInRoot()
        assertTrue(unitHeadingBounds.right - unitHeadingBounds.left >= 48.dp)
        assertTrue(unitHeadingBounds.bottom - unitHeadingBounds.top >= 48.dp)
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Drag to reorder").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("exercise-name").performTouchInput { longClick() }
        composeRule.runOnIdle { assertEquals(1, reorderRequests) }

        val exerciseActions = composeRule.onNodeWithContentDescription("Exercise actions")
        exerciseActions.performClick()
        composeRule.onNodeWithText("Move up").performClick()
        exerciseActions.performClick()
        composeRule.onNodeWithText("Move down").performClick()
        exerciseActions.performClick()
        composeRule.onNodeWithText("Edit exercise").performClick()
        composeRule.onNodeWithContentDescription("Exercise actions").performClick()
        composeRule.onNodeWithText("Replace exercise").performClick()
        composeRule.onNodeWithContentDescription("Exercise actions").performClick()
        composeRule.onNodeWithText("Remove exercise").performClick()
        composeRule.runOnIdle {
            assertEquals(1, edits)
            assertEquals(1, swaps)
            assertEquals(1, removes)
            assertEquals(1, movesUp)
            assertEquals(1, movesDown)
        }

        unitHeading.performScrollTo().performClick()
        composeRule.onNodeWithText("Pounds (LB)").assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        composeRule.onNodeWithText("Pounds (LB)").assertDoesNotExist()

        unitHeading.performClick()
        composeRule.onNodeWithText("Pounds (LB)").performClick()
        composeRule.runOnIdle { assertEquals(WeightUnit.LBS, selectedUnit.value) }
        composeRule.onNodeWithContentDescription("Weight unit, LB. Select unit").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Weight input").performScrollTo().assertTextEquals("220.46")

        composeRule.onNodeWithContentDescription("Weight unit, LB. Select unit").performScrollTo().performClick()
        composeRule.onNodeWithText("Kilograms (KG)").performClick()
        composeRule.runOnIdle { assertEquals(WeightUnit.KG, selectedUnit.value) }
        composeRule.onNodeWithContentDescription("Weight input").assertTextEquals("100")
    }

    @Test
    fun setTypePickerUsesBottomSheetOptions() {
        var selectedType: SetType = SetType.Normal
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Bench Press"),
                            order = 0,
                            sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 60.0)),
                        ),
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = {},
                    onSetsChanged = { _, sets -> selectedType = sets.single().setType },
                    unitSystem = WeightUnit.KG,
                )
            }
        }

        composeRule.onNodeWithContentDescription("Set 1, type Normal").performClick()
        composeRule.onNodeWithText("Drop set").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(SetType.Drop, selectedType) }
    }

    @Test
    fun activeExerciseBoundaryMovementActionsStayDisabled() {
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = app.kinetic.workout.presentation.workout.ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Bench Press"),
                            order = 1,
                        ),
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = {},
                    unitSystem = WeightUnit.KG,
                    onMoveUp = null,
                    onMoveDown = null,
                    activeWorkoutPresentation = true,
                    modifier = Modifier.width(320.dp),
                )
            }
        }

        composeRule.onNodeWithContentDescription("Exercise actions").performClick()
        composeRule.onNodeWithText("Move up").assertIsNotEnabled()
        composeRule.onNodeWithText("Move down").assertIsNotEnabled()
    }

    @Test
    fun exerciseCardKeepsHistoricNameAndHelpTargetsAccessibleAtNarrowWidth() {
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Single Arm Incline Cable Press"),
                            order = 1,
                        ),
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = {},
                    unitSystem = WeightUnit.KG,
                    onEditExerciseClick = {},
                    modifier = Modifier.width(320.dp),
                )
            }
        }

        val nameBounds = composeRule.onNodeWithTag("exercise-name").getUnclippedBoundsInRoot()
        assertTrue(nameBounds.right - nameBounds.left >= 80.dp)
        val helpBounds = composeRule.onNodeWithContentDescription("Set type help").fetchSemanticsNode().touchBoundsInRoot
        assertTrue(helpBounds.height >= with(composeRule.density) { 48.dp.toPx() })
    }

    @Test
    fun activeExerciseNotesStayVisibleCompactAndSaveOnlyCurrentText() {
        var savedNotes: String? = null
        composeRule.setContent {
            MaterialTheme {
                ExerciseSection(
                    exerciseUi = app.kinetic.workout.presentation.workout.ExerciseInSessionUi(
                        exercise = ExerciseInSession(
                            exercise = Exercise(id = "exercise-1", name = "Bench Press"),
                            order = 1,
                        ),
                        lastSessionNotes = "Keep elbows tucked",
                    ),
                    onLogSet = { _, _, _, _, _ -> },
                    onSwapExercise = {},
                    onAddExercise = {},
                    onUpdateNotes = { savedNotes = it },
                    unitSystem = WeightUnit.KG,
                    activeWorkoutPresentation = true,
                    modifier = Modifier.width(320.dp),
                )
            }
        }

        composeRule.onNodeWithText("Last: Keep elbows tucked").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(null, savedNotes) }
        val notes = composeRule.onNodeWithTag("exercise-notes")
        notes.performTextInput("Current cue")
        composeRule.runOnIdle { assertEquals("Current cue", savedNotes) }
        composeRule.onNodeWithText("Last: Keep elbows tucked").assertDoesNotExist()
        notes.performImeAction()
        composeRule.runOnIdle { assertEquals("Current cue", savedNotes) }
        notes.performTextClearance()
        composeRule.runOnIdle { assertEquals("", savedNotes) }
        composeRule.onNodeWithText("Last: Keep elbows tucked").assertIsDisplayed()
        notes.performImeAction()
        composeRule.runOnIdle { assertEquals("", savedNotes) }
    }
}

private fun SemanticsNodeInteraction.assertEditableText(value: String) =
    assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(value)))
