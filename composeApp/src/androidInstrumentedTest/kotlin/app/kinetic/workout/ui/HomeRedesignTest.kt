package app.kinetic.workout.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.repository.ActiveSessionHeader
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.presentation.home.ActivityDay
import app.kinetic.workout.presentation.home.HomeUiState
import app.kinetic.workout.presentation.workout.PlanSchedule
import app.kinetic.workout.presentation.workout.WorkoutUiState
import app.kinetic.workout.ui.components.ActivityHeatmap
import app.kinetic.workout.ui.screens.home.HistoryFooter
import app.kinetic.workout.ui.screens.home.HomeContent
import app.kinetic.workout.ui.screens.home.UpNextCard
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeRedesignTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun searchAndMonthAreCollapsedByDefaultAndCanBeToggled() {
        val state = mutableStateOf(HomeUiState(isLoading = false))
        composeRule.setContent { MaterialTheme { HomeFixture(state.value) } }

        composeRule.onNodeWithContentDescription("Previous month").assertDoesNotExist()
        composeRule.onNodeWithTag("activity_week").performClick()
        composeRule.onNodeWithContentDescription("Previous month").assertExists()
        composeRule.onNodeWithTag("activity_week").performClick()
        composeRule.onNodeWithContentDescription("Previous month").assertDoesNotExist()

        composeRule.onNodeWithText("Filter").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Search workouts").performClick()
        composeRule.onNodeWithText("Filter").assertExists()
        composeRule.onNodeWithContentDescription("Hide search").performClick()
        composeRule.onNodeWithText("Filter").assertDoesNotExist()
        composeRule.runOnIdle { state.value = state.value.copy(searchQuery = "Press", activeFilterCount = 1) }
        composeRule.onNodeWithText("Filter (1)").assertExists()
    }

    @Test
    fun expansionPagingAndCollapseStayAfterVisibleRows() {
        val workouts = (1..12).map(::workout)
        val state = mutableStateOf(HomeUiState(
            filteredWorkouts = workouts.take(10), isLoading = false, hasMoreHistory = true,
        ))
        var loads = 0
        composeRule.setContent {
            MaterialTheme {
                HomeFixture(
                    state = state.value,
                    onToggle = {
                        val expanded = !state.value.isShowingAllWorkouts
                        state.value = state.value.copy(
                            isShowingAllWorkouts = expanded,
                            filteredWorkouts = if (expanded) workouts.take(11) else workouts.take(10),
                            hasMoreHistory = true,
                        )
                    },
                    onLoadMore = {
                        loads++
                        state.value = state.value.copy(filteredWorkouts = workouts, hasMoreHistory = false)
                    },
                )
            }
        }

        assertFooterAfter("10")
        composeRule.onNodeWithText("Show more").performClick()
        assertFooterAfter("11")
        composeRule.onNodeWithText("Load more").performClick()
        assertFooterAfter("12")
        composeRule.onNodeWithText("Load more").assertDoesNotExist()
        composeRule.onNodeWithText("Show less").performClick()
        assertFooterAfter("10")
        composeRule.onNodeWithText("Show more").assertIsDisplayed()
        composeRule.onNodeWithText("Workout 11").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, loads) }
    }

    @Test
    fun filteredShortHistoryDoesNotOfferFalseExpansion() {
        composeRule.setContent {
            MaterialTheme {
                HomeFixture(HomeUiState(
                    filteredWorkouts = listOf(workout(1)), searchQuery = "Workout 1",
                    activeFilterCount = 1, isLoading = false,
                ))
            }
        }
        composeRule.onNodeWithTag("home_scroll").performScrollToNode(hasTestTag("history_1"))
        composeRule.onNodeWithTag("history_1").assertIsDisplayed().assert(hasText("Workout 1"))
        composeRule.onNodeWithTag("history_header")
            .assert(!hasAnyDescendant(hasText("Show more") or hasText("Show less")))
        scrollToFooter()
        composeRule.onNodeWithText("Show more").assertDoesNotExist()
        composeRule.onNodeWithText("Load more").assertDoesNotExist()
        composeRule.onNodeWithText("Filter (1)").assertExists()
    }

    @Test
    fun emptyFilteredExpandedHistoryKeepsCollapseAfterEmptyState() {
        composeRule.setContent {
            MaterialTheme {
                HomeFixture(HomeUiState(
                    searchQuery = "missing", activeFilterCount = 1,
                    isShowingAllWorkouts = true, isLoading = false,
                ))
            }
        }
        scrollToFooter()
        composeRule.onNodeWithText("No matching workouts").assertIsDisplayed()
        composeRule.onNodeWithText("Show less").assertIsDisplayed()
        val empty = composeRule.onNodeWithText("No matching workouts").fetchSemanticsNode().boundsInRoot
        val footer = composeRule.onNodeWithTag("history_footer").fetchSemanticsNode().boundsInRoot
        assertTrue(empty.bottom <= footer.top)
        composeRule.onNodeWithText("Show more").assertDoesNotExist()
        composeRule.onNodeWithText("Load more").assertDoesNotExist()
    }

    @Test
    fun unfilteredEmptyHistoryHasNoExpansionOrPaging() {
        composeRule.setContent {
            MaterialTheme { HomeFixture(HomeUiState(isLoading = false)) }
        }
        scrollToFooter()
        composeRule.onNodeWithText("No workouts yet").assertIsDisplayed()
        composeRule.onNodeWithText("Show more").assertDoesNotExist()
        composeRule.onNodeWithText("Show less").assertDoesNotExist()
        composeRule.onNodeWithText("Load more").assertDoesNotExist()
    }

    @Test
    fun loadingFooterDoesNotAllowExpansionOrPaging() {
        composeRule.setContent {
            MaterialTheme {
                HistoryFooter(
                    HomeUiState(isLoading = true, isShowingAllWorkouts = true, hasMoreHistory = true), {}, {},
                )
            }
        }
        composeRule.onNodeWithText("Show less").assertIsNotEnabled()
        composeRule.onNodeWithText("Load more").assertIsNotEnabled()
    }

    @Test
    fun scheduledStartAndSecondaryRouteKeepTheirCallbacks() {
        var starts = 0
        var opens = 0
        composeRule.setContent {
            MaterialTheme {
                UpNextCard(
                    WorkoutUiState(isLoading = false, upNextWorkout = schedule), null,
                    onResume = {}, onStart = { assertEquals(schedule, it); starts++ },
                    onSkip = {}, onReschedule = {}, onConfigure = { opens++ },
                )
            }
        }
        composeRule.onNodeWithText("Start workout").performClick()
        composeRule.onNodeWithText("Choose another workout").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Workout options").performClick()
        composeRule.onNodeWithText("Choose another workout").performClick()
        composeRule.runOnIdle { assertEquals(1, starts); assertEquals(1, opens) }
    }

    @Test
    fun activeWorkoutResumesInsteadOfStartingOrEditingSchedule() {
        var resumes = 0
        composeRule.setContent {
            MaterialTheme {
                UpNextCard(
                    WorkoutUiState(isLoading = true, isScheduleBusy = true, upNextWorkout = schedule),
                    ActiveSessionHeader("active", "Actual active workout", workout(1).startedAt),
                    onResume = { resumes++ }, onStart = { error("Must not start another workout") },
                    onSkip = { error("Must not skip") }, onReschedule = { error("Must not reschedule") },
                    onConfigure = {},
                )
            }
        }
        composeRule.onNodeWithText("Resume workout").performClick()
        composeRule.onNodeWithText("In progress").assertIsDisplayed()
        composeRule.onNodeWithText("Actual active workout").assertIsDisplayed()
        composeRule.onNodeWithText("Next scheduled workout").assertDoesNotExist()
        composeRule.onNodeWithText("Training · Day 1", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Start workout").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Workout options").performClick()
        composeRule.onNodeWithText("Skip").assertDoesNotExist()
        composeRule.onNodeWithText("Reschedule").assertDoesNotExist()
        composeRule.onNodeWithText("Choose another workout").assertIsEnabled()
        composeRule.runOnIdle { assertEquals(1, resumes) }
    }

    @Test
    fun unscheduledHomeStillOffersStartWorkout() {
        var opens = 0
        composeRule.setContent {
            MaterialTheme {
                UpNextCard(
                    WorkoutUiState(isLoading = false), null, onResume = {}, onStart = {},
                    onSkip = {}, onReschedule = {}, onConfigure = { opens++ },
                )
            }
        }
        composeRule.onNodeWithText("Start workout").performClick()
        composeRule.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    fun scheduledStartIsDisabledWhileScheduleIsBusy() {
        composeRule.setContent {
            MaterialTheme {
                UpNextCard(
                    WorkoutUiState(isLoading = false, isScheduleBusy = true, upNextWorkout = schedule), null,
                    onResume = {}, onStart = {}, onSkip = {}, onReschedule = {}, onConfigure = {},
                )
            }
        }
        composeRule.onNodeWithText("Start workout").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Workout options").performClick()
        composeRule.onNodeWithText("Skip").assertIsNotEnabled()
        composeRule.onNodeWithText("Reschedule").assertIsNotEnabled()
        composeRule.onNodeWithText("Choose another workout").assertIsEnabled()
    }

    @Test
    fun calendarPreservesCountsSelectionNavigationAndTouchTargets() {
        var selected: LocalDate? = null
        var month: LocalDate? = null
        val date = LocalDate(2026, 9, 1)
        composeRule.setContent {
            MaterialTheme {
                ActivityHeatmap(
                    activityDays = listOf(ActivityDay(
                        LocalDateTime(2026, 9, 1, 12, 0).toInstant(TimeZone.currentSystemDefault()), 0.0, 2,
                    )),
                    selectedMonth = date, canGoBack = true, canGoForward = false,
                    selectedDay = date, onMonthChange = { month = it }, onDaySelected = { selected = it },
                )
            }
        }
        composeRule.onNodeWithContentDescription("September 1, 2026, 2 workouts, selected")
            .assertIsSelected().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithContentDescription("Previous month").performClick()
        composeRule.onNodeWithContentDescription("Next month").assertIsNotEnabled()
        composeRule.runOnIdle { assertEquals(date, selected); assertEquals(LocalDate(2026, 8, 1), month) }
    }

    private fun scrollToFooter() {
        composeRule.onNodeWithTag("home_scroll").performScrollToNode(hasTestTag("history_footer"))
    }

    private fun assertFooterAfter(lastSessionId: String) {
        composeRule.onNodeWithTag("home_scroll").performScrollToNode(hasTestTag("history_header"))
        composeRule.onNodeWithTag("history_header")
            .assert(!hasAnyDescendant(hasText("Show more") or hasText("Show less")))
        scrollToFooter()
        val row = composeRule.onNodeWithTag("history_$lastSessionId").fetchSemanticsNode().boundsInRoot
        val footer = composeRule.onNodeWithTag("history_footer").fetchSemanticsNode().boundsInRoot
        assertTrue(row.bottom <= footer.top)
    }

    @Composable
    private fun HomeFixture(state: HomeUiState, onToggle: () -> Unit = {}, onLoadMore: () -> Unit = {}) {
        HomeContent(
            state = state, workoutState = WorkoutUiState(isLoading = false),
            onNavigateToWorkout = {}, onNavigateToActiveWorkout = {}, onStartUpNext = {},
            onSkipUpNext = {}, onRescheduleUpNext = { _, _ -> }, onNavigateToHistoricWorkout = {},
            onCreateHistoricWorkout = {}, onSearchQueryChanged = {},
            onShowFilters = {}, onHideFilters = {}, onClearFilters = {}, onClearDateFilter = {},
            onFilterThisWeek = {}, onFilterThisMonth = {}, onFilterLastThreeMonths = {},
            onToggleWorkoutHistory = onToggle, onLoadMoreHistory = onLoadMore,
            onActivityMonthChange = {}, onDaySelected = {}, onDismissPlanCompletion = {},
            onRepeatPlan = {}, onExtendPlan = {}, onArchivePlan = {}, onChooseAnotherPlan = {},
        )
    }

    private fun workout(number: Int) = WorkoutSession(
        sessionId = number.toString(), name = "Workout $number",
        startedAt = Instant.parse("2026-09-01T12:00:00Z"), status = SessionStatus.COMPLETED,
    )

    private val schedule = PlanSchedule(
        "plan", "Training", 0,
        WorkoutPlanDay(1, template = WorkoutTemplate("next", "Next scheduled workout")),
        LocalDate(2026, 9, 1),
    )
}
