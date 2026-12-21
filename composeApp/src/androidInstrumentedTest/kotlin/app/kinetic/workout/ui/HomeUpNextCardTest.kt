package app.kinetic.workout.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutPlanProgress
import app.kinetic.workout.domain.model.WorkoutPlanPhase
import app.kinetic.workout.domain.repository.ActiveSessionHeader
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.presentation.workout.UpNextWorkout
import app.kinetic.workout.presentation.workout.WorkoutUiState
import app.kinetic.workout.ui.screens.home.UpNextCard
import app.kinetic.workout.ui.theme.KineticTheme
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.core.theme.PaletteTheme
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class HomeUpNextCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val activeStart = LocalDateTime(2026, 10, 5, 12, 0).toInstant(TimeZone.currentSystemDefault())

    private val upNext = UpNextWorkout(
        "plan", "Strength foundation", 0,
        WorkoutPlanDay(1, template = WorkoutTemplate(id = "template", name = "Upper body strength")),
    )

    @Test
    fun narrowCardKeepsHierarchyAndAccessibleActions() = assertCardLayout(1f)

    @Test
    fun largeTextWrapsWithoutClipping() = assertCardLayout(2f)

    @Test
    fun lightCardKeepsHierarchyAndAccessibleActions() = assertCardLayout(1f, light = true)

    private fun assertCardLayout(fontScale: Float, light: Boolean = false) {
        composeRule.setContent {
            BoxWithConstraints {
                val density = with(LocalDensity.current) { maxWidth.toPx() } / 288f
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    KineticTheme(if (light) {
                        PaletteTheme.parse(ThemePresets.sources.getValue("GitHub Light")).getOrThrow()
                    } else {
                        ThemePresets.default
                    }) {
                        Box(Modifier.requiredWidth(288.dp).padding(16.dp).testTag("card_viewport")) {
                            UpNextCard(
                                WorkoutUiState(
                                    isLoading = false, upNextWorkout = upNext,
                                    planProgress = WorkoutPlanProgress(
                                        3, 8, 37, false, 1, 8, currentWeek = 4, phase = WorkoutPlanPhase.TRAINING,
                                    ),
                                ), null,
                                onResume = {}, onStart = {}, onSkip = {}, onConfigure = {},
                            )
                        }
                    }
                }
            }
        }
        saveCardImage("kin210-card-${fontScale}x-${if (light) "light" else "dark"}.png")
        val labels = listOf("Up next", "Upper body strength", "Strength foundation · Workout 1 · 0 exercises", "Start workout")
        labels.forEach { label ->
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(label).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            composeRule.runOnIdle {
                assertEquals(1, layouts.size)
                assertTextFits(label, layouts.single())
                assertEquals(fontScale, layouts.single().layoutInput.density.fontScale, 0f)
            }
        }
        val title = composeRule.onNodeWithText(labels[1]).fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithText("Week 4 of 8 · Training").assertDoesNotExist()
        composeRule.onNodeWithText("3/8 sessions").assertDoesNotExist()
        val metadata = composeRule.onNodeWithText(labels[2]).fetchSemanticsNode().boundsInRoot
        val button = composeRule.onNodeWithText(labels[3]).fetchSemanticsNode().boundsInRoot
        assertTrue(title.bottom <= metadata.top)
        assertTrue(metadata.bottom <= button.top)
        composeRule.onNodeWithContentDescription("Workout options")
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Start workout").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun overflowKeepsSkipAndChooseCallbacks() {
        var skips = 0
        var choices = 0
        composeRule.setContent {
            MaterialTheme {
                UpNextCard(
                    WorkoutUiState(isLoading = false, upNextWorkout = upNext), null,
                    onResume = {}, onStart = {}, onSkip = { skips++ },
                    onConfigure = { choices++ },
                )
            }
        }
        composeRule.onNodeWithText("Skip").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Workout options").performClick()
        composeRule.onNodeWithText("Skip").performClick()
        composeRule.onNodeWithContentDescription("Workout options").performClick()
        composeRule.onNodeWithText("Choose another workout").performClick()
        composeRule.runOnIdle {
            assertEquals(1, skips)
            assertEquals(1, choices)
        }
    }

    @Test
    fun loadingEmptyPlanMissingTemplateAndErrorRemainVisible() {
        val state = mutableStateOf(WorkoutUiState())
        composeRule.setContent {
            MaterialTheme {
                UpNextCard(state.value, null, {}, {}, {}, {})
            }
        }
        composeRule.onNodeWithText("Loading…").assertIsDisplayed()
        composeRule.onNodeWithText("Start workout").assertIsNotEnabled()
        composeRule.runOnIdle { state.value = WorkoutUiState(isLoading = false) }
        composeRule.onNodeWithText("No active routine").assertIsDisplayed()
        val plan = WorkoutPlan(id = "plan", name = "Strength")
        composeRule.runOnIdle { state.value = state.value.copy(activePlan = plan) }
        composeRule.onNodeWithText("Add a workout to Strength.").assertIsDisplayed()
        composeRule.runOnIdle {
            state.value = state.value.copy(activePlan = plan.copy(days = listOf(WorkoutPlanDay(1))))
        }
        composeRule.onNodeWithText("Choose a workout for Strength.").assertIsDisplayed()
        composeRule.runOnIdle {
            state.value = state.value.copy(
                upNextWorkout = upNext.copy(day = WorkoutPlanDay(1)), message = "Could not skip this workout",
            )
        }
        composeRule.onNodeWithText("Workout", substring = false).assertIsDisplayed()
        composeRule.onNodeWithText("Could not skip this workout").assertIsDisplayed()
    }

    @Test
    fun activeSessionWithoutUpNextUsesActualNameAndResume() {
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                UpNextCard(
                    WorkoutUiState(isLoading = true, isSkipping = true),
                    ActiveSessionHeader("active", name = "Evening mobility", startedAt = activeStart),
                    onResume = {}, onStart = { error("Must resume") }, onSkip = {},
                    onConfigure = {}, modifier = Modifier.testTag("card_viewport"),
                )
            }
        }
        composeRule.onNodeWithText("In progress").assertIsDisplayed()
        composeRule.onNodeWithText("Evening mobility").assertIsDisplayed()
        composeRule.onNodeWithText("Loading…").assertDoesNotExist()
        composeRule.onNodeWithText("Resume workout").performClick()
        saveCardImage("kin210-card-active.png")
    }

    @Test
    fun activeSessionArrivalDismissesUpNextMenu() {
        val active = mutableStateOf<ActiveSessionHeader?>(null)
        composeRule.setContent {
            MaterialTheme {
                UpNextCard(
                    WorkoutUiState(isLoading = false, upNextWorkout = upNext), active.value,
                    onResume = {}, onStart = {}, onSkip = { error("Must not skip") },
                    onConfigure = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Workout options").performClick()
        composeRule.onNodeWithText("Skip").assertIsDisplayed()
        composeRule.onNodeWithText(", Oct", substring = true).assertDoesNotExist()
        composeRule.runOnIdle {
            active.value = ActiveSessionHeader(
                "active", name = "Actual session", startedAt = activeStart,
            )
        }
        composeRule.onNodeWithText("Skip").assertDoesNotExist()
        composeRule.onNodeWithText("Upper body strength").assertDoesNotExist()
        composeRule.onNodeWithText("Actual session").assertIsDisplayed()
        composeRule.onNodeWithText(", Oct 5", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Resume workout").assertIsDisplayed()
    }

    private fun saveCardImage(name: String) {
        val image = composeRule.onNodeWithTag("card_viewport").captureToImage().asAndroidBitmap()
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        File(cache, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertTextFits(label: String, layout: TextLayoutResult) {
        // Compose can retain a paragraph's full constraint width while returning a
        // narrower natural Text size. Check rendered lines, not that empty paragraph space.
        assertFalse("$label must not overflow vertically", layout.didOverflowHeight)
        repeat(layout.lineCount) { line ->
            assertFalse("$label must not ellipsize", layout.isLineEllipsized(line))
            assertTrue("$label line $line must fit horizontally",
                layout.getLineLeft(line) >= -1f && layout.getLineRight(line) <= layout.size.width + 1f)
            assertTrue("$label line $line must fit vertically", layout.getLineBottom(line) <= layout.size.height + 1f)
        }
    }
}
