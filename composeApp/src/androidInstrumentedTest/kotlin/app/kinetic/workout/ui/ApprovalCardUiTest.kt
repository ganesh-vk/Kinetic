package app.kinetic.workout.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.ApprovalKind
import app.kinetic.workout.assistant.ApprovalRow
import app.kinetic.workout.assistant.ApprovalSection
import app.kinetic.workout.assistant.ExercisePreview
import app.kinetic.workout.assistant.RoutinePreview
import app.kinetic.workout.assistant.ToolApproval
import app.kinetic.workout.assistant.WorkoutPreview
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.ui.screens.assistant.ApprovalCard
import app.kinetic.workout.ui.theme.KineticTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ApprovalCardUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var approvals = 0

    private val routine = RoutinePreview(
        description = "Strength block",
        weeks = 8,
        deloadWeeks = emptySet(),
        deloadEveryWeeks = 4,
        becomesActive = true,
        workouts = List(7) { index ->
            val first = index == 0
            WorkoutPreview(
                name = "Workout ${index + 1}",
                description = if (first) "Heavy" else null,
                muscleSets = if (first) mapOf(MuscleGroup.CHEST to 3) else emptyMap(),
                heatScores = if (first) mapOf(MuscleGroup.CHEST to 3.0) else emptyMap(),
                exercises = listOf(
                    ExercisePreview("Bench Press ${index + 1}", "3 × 8", restSeconds = 90, extra = "80 kg"),
                    ExercisePreview("Plank ${index + 1}", "2 sets", restSeconds = 60, extra = null),
                ),
            )
        },
    )

    private fun show(approval: ToolApproval) {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KineticTheme(ThemePresets.default) {
                    ApprovalCard(approval, onApprove = { approvals++ }, onDecline = {}, modifier = Modifier.requiredSize(320.dp, 360.dp))
                }
            }
        }
    }

    @Test
    fun longPreviewScrollsWhileButtonsStayVisibleAtLargeFonts() {
        val rows = List(20) { ApprovalRow("$it. Bench Press", "3 × 10") } + ApprovalRow("Name", "B", before = "A")
        show(ToolApproval("create_template", "Push", "Create template", preview = listOf(ApprovalSection(rows = rows))))
        composeRule.mainClock.advanceTimeBy(1_000)

        composeRule.onNodeWithText("Approve").assertIsDisplayed()
        composeRule.onNodeWithText("Decline").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Name: from A to B").performScrollTo()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithContentDescription("Name: from A to B").assertIsDisplayed()
        composeRule.onNodeWithText("Approve").assertIsDisplayed()
    }

    @Test
    fun routineShowsItsScheduleMusclesAndExercises() {
        show(ToolApproval("create_routine", "Upper Lower", "Create routine", routine = routine))

        listOf(
            "Create routine", "Becomes active", "Upper Lower", "Strength block", "8 weeks", "Deload every 4 weeks", "Workout 1", "Heavy", "Chest · 3 sets",
        ).forEach { composeRule.onNodeWithText(it).assertExists() }
        composeRule.onNodeWithContentDescription("Bench Press 1: 3 × 8 · Rest 90 s · 80 kg").assertExists()
        composeRule.onNodeWithContentDescription("Plank 1: 2 sets · Rest 60 s").assertExists()
        composeRule.onNodeWithText("No end").assertDoesNotExist()
    }

    @Test
    fun longRoutineScrollsWhileButtonsStayVisibleAtLargeFonts() {
        show(ToolApproval("create_routine", "Upper Lower", "Create routine", routine = routine))
        composeRule.onNodeWithText("Approve").assertIsNotEnabled().performClick()
        composeRule.onNodeWithText("Decline").assertIsNotEnabled()
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(0, approvals)

        composeRule.onNodeWithContentDescription("Plank 7: 2 sets · Rest 60 s").performScrollTo()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithContentDescription("Plank 7: 2 sets · Rest 60 s").assertIsDisplayed()
        composeRule.onNodeWithText("Decline").assertIsDisplayed()
        composeRule.onNodeWithText("Approve").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(100)
        assertEquals(1, approvals)
    }

    @Test
    fun deleteIgnoresTapsUntilTheCardHasBeenVisible() {
        show(ToolApproval("delete_template", "Push", "Delete template", ApprovalKind.Destructive))
        composeRule.onNodeWithText("Delete").assertIsNotEnabled().performClick()
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(0, approvals)

        composeRule.onNodeWithText("Delete").performClick()
        composeRule.mainClock.advanceTimeBy(100)
        assertEquals(1, approvals)
    }
}
