package app.kinetic.workout.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kinetic.workout.domain.stats.PlanAdherencePeriod
import app.kinetic.workout.domain.stats.PlanAdherenceReport
import app.kinetic.workout.presentation.data.WeeklyVolume
import app.kinetic.workout.ui.screens.data.PlanAdherenceCard
import app.kinetic.workout.ui.screens.data.RecentWeeks
import app.kinetic.workout.ui.screens.data.WeeklyGoalCard
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DataConsistencyTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun weeklyGoalKeepsActualCountAndExposesEditAction() {
        var edits = 0
        composeRule.setContent {
            MaterialTheme {
                WeeklyGoalCard(WeeklyVolume(Instant.parse("2026-09-21T00:00:00Z"), 0.0, 5), 3) { edits++ }
            }
        }

        composeRule.onNodeWithText("5 / 3 workouts").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("5 of 3 workouts").assertIsDisplayed()
        composeRule.onNodeWithText("Weekly goal").performClick()
        composeRule.runOnIdle { assertEquals(1, edits) }
    }

    @Test
    fun recentWeeksUseDatesAndPutLatestFirst() {
        val older = Instant.parse("2026-09-14T12:00:00Z")
        val newer = Instant.parse("2026-09-21T12:00:00Z")
        composeRule.setContent {
            MaterialTheme {
                RecentWeeks(listOf(WeeklyVolume(older, 0.0, 1), WeeklyVolume(newer, 0.0, 3)), 3) {}
            }
        }

        val zone = TimeZone.currentSystemDefault()
        val olderDay = older.toLocalDateTime(zone).date.dayOfMonth
        val newerDay = newer.toLocalDateTime(zone).date.dayOfMonth
        val olderNode = composeRule.onNodeWithText("Sep $olderDay–${olderDay + 6}, 2026")
        val newerNode = composeRule.onNodeWithText("Sep $newerDay–${newerDay + 6}, 2026")
        olderNode.assertIsDisplayed()
        newerNode.assertIsDisplayed()
        assertEquals(true, newerNode.fetchSemanticsNode().boundsInRoot.top < olderNode.fetchSemanticsNode().boundsInRoot.top)
        composeRule.onNodeWithText("W1").assertDoesNotExist()
    }

    @Test
    fun emptyRecentWeeksOfferWorkoutAction() {
        var starts = 0
        composeRule.setContent {
            MaterialTheme { RecentWeeks(emptyList(), 3) { starts++ } }
        }

        composeRule.onNodeWithText("No previous weeks").assertIsDisplayed()
        composeRule.onNodeWithText("Start workout").performClick()
        composeRule.runOnIdle { assertEquals(1, starts) }
    }

    @Test
    fun emptyPlanAdherenceShowsPeriodAndPlansAction() {
        var opens = 0
        val report = PlanAdherenceReport.empty(
            PlanAdherencePeriod(LocalDate(2026, 9, 1), LocalDate(2026, 9, 29)),
        )
        composeRule.setContent {
            MaterialTheme { PlanAdherenceCard(report, { opens++ }) }
        }

        composeRule.onNodeWithText("Sep 1–29, 2026", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("View plans").performClick()
        composeRule.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    fun manualOnlyHistoryDoesNotShowZeroOutOfZeroPlannedSessions() {
        val report = PlanAdherenceReport(
            period = PlanAdherencePeriod(LocalDate(2026, 9, 1), LocalDate(2026, 9, 29)),
            plannedCompletions = 0,
            skippedOccurrences = 0,
            rescheduledOccurrences = 0,
            manualCompletions = 2,
            plannedOccurrences = 0,
        )
        composeRule.setContent {
            MaterialTheme { PlanAdherenceCard(report, {}) }
        }

        composeRule.onNodeWithText("0 / 0 planned sessions", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Manual", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("View plans").assertIsDisplayed()
    }

    @Test
    fun missingWeekUsesZeroAndKeepsGoalActionAccessible() {
        var edits = 0
        composeRule.setContent { MaterialTheme { WeeklyGoalCard(null, 0) { edits++ } } }

        composeRule.onNodeWithText("0 / 1 workouts").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("0 of 1 workouts").assertIsDisplayed()
        composeRule.onNodeWithText("Weekly goal").performClick()
        composeRule.runOnIdle { assertEquals(1, edits) }
    }
}
