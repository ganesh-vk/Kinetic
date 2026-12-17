package app.kinetic.workout.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.text.TextLayoutResult
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.data.AnalyticsRange
import app.kinetic.workout.presentation.data.DataUiState
import app.kinetic.workout.presentation.data.ExerciseFrequency
import app.kinetic.workout.presentation.data.ProgressionTemplateOption
import app.kinetic.workout.presentation.data.MonthlyReportMetric
import app.kinetic.workout.presentation.data.MonthlyTrendPoint
import app.kinetic.workout.presentation.data.MuscleWeeklySets
import app.kinetic.workout.presentation.data.ProgressionMode
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.ui.screens.data.AnalyticsRangeSelector
import app.kinetic.workout.ui.screens.data.DataContent
import app.kinetic.workout.ui.screens.data.components.DataSelectionSheet
import app.kinetic.workout.ui.screens.data.components.MonthlyBarChartSection
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.ui.theme.KineticTheme
import kotlinx.datetime.Instant
import kotlinx.datetime.Month
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DataRedesignTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun narrowRangesSpanContentWidthWithAllCallbacks() {
        assertRangeLayout(320.dp, 1f)
    }

    @Test
    fun normalRangesSpanContentWidthWithAllCallbacks() {
        assertRangeLayout(360.dp, 1f)
    }

    @Test
    fun narrowLargeTextRangesKeepFullLabelsAndScrollableSelection() {
        assertRangeLayout(320.dp, 2f)
    }

    @Test
    fun tabsKeepRangeAcrossSectionsAndExposeConsistencyActions() {
        var settings = 0
        composeRule.setContent {
            var state by remember { mutableStateOf(DataUiState(isLoading = false)) }
            MaterialTheme {
                Fixture(state, onRange = { state = state.copy(analyticsRange = it) }, onSettings = { settings++ })
            }
        }
        composeRule.onNodeWithContentDescription("Analytics range: 1 month").performClick()
        val tabWidths = listOf("Overview", "Progression", "Consistency").map { tab(it).getUnclippedBoundsInRoot().width }
        tabWidths.forEach { assertEquals(tabWidths.first().value, it.value, 1f) }
        tab("Progression").performClick().assertIsSelected().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription("Analytics range: 1 month").assertIsSelected()
        composeRule.onNodeWithContentDescription("Select progression: Select exercise").assertIsDisplayed()
        tab("Consistency").performClick().assertIsSelected()
        composeRule.onNodeWithText("0 / 3 workouts").assertIsDisplayed()
        composeRule.onNodeWithText("Weekly goal").performClick()
        composeRule.runOnIdle { assertEquals(1, settings) }
    }

    @Test
    fun overviewStillOpensMonthlyReport() {
        var opens = 0
        composeRule.setContent {
            MaterialTheme { Fixture(DataUiState(isLoading = false), onReport = { opens++ }) }
        }
        composeRule.onNode(dataVerticalList).performScrollToNode(hasText("Monthly report"))
        composeRule.onNodeWithText("Monthly report").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    fun exerciseSheetSupportsSearchAndCurrentSelection() {
        var selectedId: String? = null
        val date = Instant.parse("2026-09-21T12:00:00Z")
        composeRule.setContent {
            var state by remember {
                mutableStateOf(DataUiState(isLoading = false, selectedProgressionExerciseId = "bench",
                    exerciseFrequency = listOf(
                        ExerciseFrequency("bench", "Bench press", 4, date),
                        ExerciseFrequency("row", "Dumbbell row", 3, date),
                    )))
            }
            MaterialTheme {
                Fixture(state, onExercise = {
                    selectedId = it
                    state = state.copy(selectedProgressionExerciseId = it)
                })
            }
        }
        tab("Progression").performClick()
        composeRule.onNodeWithContentDescription("Select progression: Bench press").performClick()
        composeRule.onNode(hasText("Bench press") and role(Role.RadioButton)).assertIsSelected()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Search").performTextInput("row")
        composeRule.onNode(hasText("Dumbbell row") and role(Role.RadioButton)).performClick()
        composeRule.runOnIdle { assertEquals("row", selectedId) }
        composeRule.onNodeWithContentDescription("Select progression: Dumbbell row").assertIsDisplayed()
    }

    @Test
    fun progressionPickerGroupsAllWorkoutsWorkoutsAndExercises() {
        val date = Instant.parse("2026-09-21T12:00:00Z")
        var allWorkouts = 0
        composeRule.setContent {
            var state by remember {
                mutableStateOf(DataUiState(isLoading = false, selectedProgressionExerciseId = "bench",
                    exerciseFrequency = listOf(ExerciseFrequency("bench", "Bench press", 4, date)),
                    progressionTemplateOptions = listOf(ProgressionTemplateOption("upper", "Upper body", 4, date))))
            }
            MaterialTheme {
                Fixture(state, onAllWorkouts = {
                    allWorkouts++
                    state = state.copy(progressionMode = ProgressionMode.VOLUME)
                })
            }
        }
        tab("Progression").performClick()
        composeRule.onNodeWithContentDescription("Select progression: Bench press").performClick()
        composeRule.onNodeWithText("Workouts").assertIsDisplayed()
        composeRule.onNodeWithText("Exercises").assertIsDisplayed()
        composeRule.onNode(hasText("Upper body") and role(Role.RadioButton)).assertIsNotSelected()
        composeRule.onNode(hasText("All workouts") and role(Role.RadioButton)).performClick()
        composeRule.runOnIdle { assertEquals(1, allWorkouts) }
        composeRule.onNodeWithContentDescription("Select progression: All workouts").assertIsDisplayed()
        composeRule.onNodeWithText("Latest volume").assertIsDisplayed()
    }

    @Test
    fun emptySelectionSheetKeepsSearchAndEmptyState() {
        composeRule.setContent {
            MaterialTheme {
                DataSelectionSheet<String>("Exercise", emptyList(), null, {}, {})
            }
        }
        composeRule.onNodeWithText("No data yet").assertIsDisplayed()
        composeRule.onNodeWithText("Search").performTextInput("bench")
        composeRule.onNodeWithText("No data yet").assertIsDisplayed()
    }

    @Test
    fun filteredSelectionSheetOffersNoMatchesState() {
        composeRule.setContent {
            MaterialTheme { DataSelectionSheet("Exercise", listOf("bench" to "Bench press"), "bench", {}, {}) }
        }
        composeRule.onNodeWithText("Search").performTextInput("squat")
        composeRule.onNodeWithText("No matches").assertIsDisplayed()
        composeRule.onNode(hasText("Bench press") and role(Role.RadioButton)).assertDoesNotExist()
    }

    @Test
    fun workoutChoiceSheetKeepsSelectedWorkoutAndCallback() {
        val date = Instant.parse("2026-09-21T12:00:00Z")
        var selectedId: String? = null
        composeRule.setContent {
            var state by remember {
                mutableStateOf(DataUiState(isLoading = false, progressionMode = ProgressionMode.TEMPLATE,
                    selectedProgressionTemplateId = "upper", progressionTemplateOptions = listOf(
                        ProgressionTemplateOption("upper", "Upper body", 4, date),
                        ProgressionTemplateOption("lower", "Lower body", 3, date),
                    )))
            }
            MaterialTheme {
                Fixture(state, onTemplate = {
                    selectedId = it
                    state = state.copy(selectedProgressionTemplateId = it)
                })
            }
        }
        tab("Progression").performClick()
        composeRule.onNodeWithContentDescription("Select progression: Upper body").performClick()
        composeRule.onNode(hasText("Upper body") and role(Role.RadioButton)).assertIsSelected()
        composeRule.onNode(hasText("Lower body") and role(Role.RadioButton)).performClick()
        composeRule.runOnIdle { assertEquals("lower", selectedId) }
        composeRule.onNodeWithContentDescription("Select progression: Lower body").assertIsDisplayed()
    }

    @Test
    fun narrowLargeTextTabsKeepFullSingleLineLabelsAndScrollableSelection() {
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                MaterialTheme {
                    Box(Modifier.requiredWidth(320.dp)) { Fixture(DataUiState(isLoading = false)) }
                }
            }
        }

        listOf("Overview", "Progression", "Consistency").forEach { label ->
            val node = tab(label)
            node.performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
            composeRule.runOnIdle {
                assertEquals(1, layouts.size)
                val layout = layouts.single()
                assertEquals(label, layout.layoutInput.text.text)
                assertEquals(2f, layout.layoutInput.density.fontScale, 0f)
                assertEquals(1, layout.lineCount)
                assertFalse(layout.hasVisualOverflow)
                assertFalse(layout.isLineEllipsized(0))
            }
            node.performClick().assertIsSelected()
        }
        composeRule.onNodeWithText("0 / 3 workouts").assertIsDisplayed()
        tab("Overview").performScrollTo().performClick().assertIsSelected()
        tab("Consistency").performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithText("Weekly goal").assertIsDisplayed()
    }

    @Test
    fun fittingTabsKeepFullLabels() {
        var boundsScale = 1f
        composeRule.setContent {
            BoxWithConstraints {
                // Model a 480dp viewport within the device's physical width, not an offscreen wider box.
                boundsScale = maxWidth.value / 480f
                val density = with(LocalDensity.current) { maxWidth.toPx() } / 480f
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1f)) {
                    MaterialTheme {
                        Box(Modifier.requiredWidth(480.dp)) { Fixture(DataUiState(isLoading = false)) }
                    }
                }
            }
        }

        listOf("Overview", "Progression", "Consistency").forEach { label ->
            val node = tab(label)
            node.assertIsDisplayed().assertHeightIsAtLeast((48f * boundsScale).dp)
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
            composeRule.runOnIdle {
                assertEquals(1, layouts.size)
                val layout = layouts.single()
                assertEquals(label, layout.layoutInput.text.text)
                assertEquals(1f, layout.layoutInput.density.fontScale, 0f)
                assertEquals(1, layout.lineCount)
                assertFalse("$label must fit: size=${layout.size}, paragraph=" +
                    "${layout.multiParagraph.width}×${layout.multiParagraph.height}, " +
                    "maxWidth=${layout.layoutInput.constraints.maxWidth}, " +
                    "widthOverflow=${layout.didOverflowWidth}, heightOverflow=${layout.didOverflowHeight}",
                    layout.hasVisualOverflow)
                assertFalse(layout.isLineEllipsized(0))
            }
        }
    }

    @Test
    fun progressionShowsWeeklySetsWithShortInfoAndNoMuscleVolume() {
        composeRule.setContent {
            MaterialTheme {
                Fixture(DataUiState(isLoading = false,
                    muscleWeeklySets = listOf(MuscleWeeklySets(MuscleGroup.CHEST, 12.0))))
            }
        }
        tab("Progression").performClick()
        composeRule.onNodeWithText("Muscle volume").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Select muscle group", substring = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("About weekly sets").performScrollTo().assertIsDisplayed()
            .assertTouchHeightIsEqualTo(48.dp).assertTouchWidthIsEqualTo(48.dp).performClick()
        composeRule.onNodeWithText("About 10–20 sets per muscle each week suits most lifters building muscle. " +
            "Sets are averaged over the selected range.").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.onNodeWithText("Sets are averaged over the selected range.", substring = true).assertDoesNotExist()
    }

    @Test
    fun consistencyNoHistoryKeepsWorkoutAndPlansNavigation() {
        var opens = 0
        composeRule.setContent {
            MaterialTheme { Fixture(DataUiState(isLoading = false), onWorkout = { opens++ }) }
        }
        tab("Consistency").performClick()
        composeRule.onNode(dataVerticalList).performScrollToNode(hasText("Start workout"))
        composeRule.onNodeWithText("Start workout").assertIsDisplayed().performClick()
        composeRule.onNode(dataVerticalList).performScrollToNode(hasText("View plans"))
        composeRule.onNodeWithText("View plans").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(2, opens) }
    }

    @Test
    fun monthlyMetricChoicesAndChartValuesRemainAccessible() {
        val month = ReportMonth(2026, Month.SEPTEMBER)
        composeRule.setContent {
            var metric by remember { mutableStateOf(MonthlyReportMetric.WORKOUTS) }
            MaterialTheme {
                MonthlyBarChartSection(month.label(), "4", null,
                    listOf(MonthlyTrendPoint(month, "S", 4, 3600, 100.0, 12, true)),
                    metric, WeightUnit.KG, { metric = it })
            }
        }
        composeRule.onNodeWithContentDescription("Workouts, monthly trend. September 2026: 4").assertIsDisplayed()
        MonthlyReportMetric.entries.forEach { metric ->
            composeRule.onNodeWithContentDescription("Report metric: ${metric.label}")
                .performScrollTo().assertHeightIsAtLeast(48.dp).performClick().assertIsSelected()
        }
        composeRule.onNodeWithContentDescription("Sets, monthly trend. September 2026: 12").assertIsDisplayed()
    }

    private fun assertRangeLayout(viewportWidth: Dp, fontScale: Float) {
        val descriptions = listOf("1 month", "3 months", "6 months", "1 year", "All time")
        val labels = listOf("1M", "3M", "6M", "1Y", "All")
        val callbacks = mutableListOf<AnalyticsRange>()
        composeRule.setContent {
            BoxWithConstraints {
                val density = with(LocalDensity.current) { maxWidth.toPx() } / viewportWidth.value
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    KineticTheme(ThemePresets.default) {
                        var selected by remember { mutableStateOf(AnalyticsRange.THREE_MONTHS) }
                        Box(Modifier.requiredWidth(viewportWidth).padding(horizontal = 20.dp)) {
                            AnalyticsRangeSelector(selected, {
                                callbacks += it
                                selected = it
                            }, Modifier.testTag("range-viewport"))
                        }
                    }
                }
            }
        }

        val nodes = descriptions.map { composeRule.onNodeWithContentDescription("Analytics range: $it") }
        val viewport = composeRule.onNodeWithTag("range-viewport").getUnclippedBoundsInRoot()
        // Bounds/assertions use the test owner's density, not the viewport's LocalDensity override.
        val boundsScale = (viewport.right - viewport.left).value / (viewportWidth.value - 40f)
        val pixelTolerance = 1f / composeRule.density.density
        val bounds = nodes.map { it.getUnclippedBoundsInRoot() }
        bounds.zipWithNext().forEach { (left, right) -> assertTrue(right.left >= left.right - pixelTolerance.dp) }
        val scroll = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange]
        if (fontScale == 1f) {
            nodes.forEach { it.assertIsDisplayed() }
            // Equal cells span the content width so the row lines up with both card edges.
            assertEquals(viewport.left.value, bounds.first().left.value, 4f * pixelTolerance)
            assertEquals(viewport.right.value, bounds.last().right.value, 4f * pixelTolerance)
            bounds.forEach { assertEquals(bounds.first().width.value, it.width.value, 4f * pixelTolerance) }
            assertEquals(0f, scroll.maxValue(), 0f)
        } else {
            assertTrue(bounds.last().right > viewport.right)
            assertTrue(scroll.maxValue() > 0f)
        }
        nodes[1].assertIsSelected()
        nodes.forEachIndexed { index, node ->
            node.performScrollTo().assertIsDisplayed()
                .assertHeightIsAtLeast((48f * boundsScale - pixelTolerance).dp)
                .assertWidthIsAtLeast((48f * boundsScale - pixelTolerance).dp)
            val visibleBounds = node.getUnclippedBoundsInRoot()
            assertTrue(visibleBounds.left >= viewport.left && visibleBounds.right <= viewport.right)
            assertRangeLabelFits(node, labels[index], fontScale)
            node.performClick().assertIsSelected()
            nodes.filterIndexed { otherIndex, _ -> otherIndex != index }.forEach { it.assertIsNotSelected() }
        }
        composeRule.runOnIdle { assertEquals(AnalyticsRange.entries.toList(), callbacks) }
    }

    private fun assertRangeLabelFits(node: SemanticsNodeInteraction, label: String, fontScale: Float) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
        composeRule.runOnIdle {
            assertEquals(1, layouts.size)
            val layout = layouts.single()
            assertEquals(label, layout.layoutInput.text.text)
            assertEquals(fontScale, layout.layoutInput.density.fontScale, 0f)
            assertEquals(1, layout.lineCount)
            assertFalse("$label must fit at ${fontScale}×: size=${layout.size}, paragraph=" +
                "${layout.multiParagraph.width}×${layout.multiParagraph.height}, " +
                "maxWidth=${layout.layoutInput.constraints.maxWidth}, " +
                "widthOverflow=${layout.didOverflowWidth}, heightOverflow=${layout.didOverflowHeight}",
                layout.hasVisualOverflow)
            assertFalse(layout.isLineEllipsized(0))
        }
    }

    private fun role(value: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, value)
    private fun tab(label: String) = composeRule.onNode(hasText(label) and role(Role.Tab))

    @Composable
    private fun Fixture(
        state: DataUiState,
        onRange: (AnalyticsRange) -> Unit = {},
        onAllWorkouts: () -> Unit = {},
        onExercise: (String) -> Unit = {},
        onTemplate: (String) -> Unit = {},
        onReport: () -> Unit = {},
        onSettings: () -> Unit = {},
        onWorkout: () -> Unit = {},
    ) {
        DataContent(state, onRange, onAllWorkouts, onExercise, onTemplate, onReport, onSettings, onWorkout)
    }
}
