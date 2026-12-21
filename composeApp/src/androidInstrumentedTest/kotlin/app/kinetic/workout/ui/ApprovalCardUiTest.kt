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
import app.kinetic.workout.assistant.ToolApproval
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.ui.screens.assistant.ApprovalCard
import app.kinetic.workout.ui.theme.KineticTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ApprovalCardUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var approvals = 0

    private fun show(approval: ToolApproval) {
        composeRule.mainClock.autoAdvance = false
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
