package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordAchievement
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.presentation.data.ExercisePersonalRecordGroup
import app.kinetic.workout.presentation.data.MonthlyChange
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.presentation.data.calculateMonthlyProgressReport
import app.kinetic.workout.ui.screens.data.MonthlyReportAppBar
import app.kinetic.workout.ui.screens.data.components.MonthlyCalendarHeatmap
import app.kinetic.workout.ui.screens.data.components.MonthlyPersonalRecords
import app.kinetic.workout.ui.screens.data.components.MonthlySummaryCards
import app.kinetic.workout.ui.screens.data.components.formatSummaryVolume
import app.kinetic.workout.ui.theme.KineticTheme
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MonthlyReportPanelsStyleTest {
    @get:Rule
    val composeRule = createComposeRule()
    private var fixtureDensity = 0f

    @Test
    fun narrowLargeTextSummaryKeepsValuesFirstAndPreviousMonthSemantics() {
        val report = calculateMonthlyProgressReport(
            month = ReportMonth(2024, Month.FEBRUARY), completedSessions = emptyList(),
            bodyweightEntries = emptyList(), measurementDefinitions = emptyList(), measurementCheckIns = emptyList(),
            timeZone = TimeZone.UTC, weeklyGoal = 3, oneRepMaxFormula = OneRepMaxFormula.EPLEY,
            today = LocalDate(2024, 2, 29),
        ).copy(workoutCount = 12, totalSets = 48, volumeKg = 12345.0, durationSeconds = 5400,
            previousWorkouts = MonthlyChange(12.0, 10.0, 20.0))
        showNarrow { MonthlySummaryCards(report, WeightUnit.LBS) }

        composeRule.onNodeWithContentDescription("Workouts: 12, change from previous month: ↑ 2")
            .assertIsDisplayed()
        val values = listOf("Workouts" to "12", "Duration" to "1h 30min",
            "Volume" to "${formatSummaryVolume(report.volumeKg, WeightUnit.LBS)} LBS", "Sets" to "48")
        values.forEach { (label, value) ->
            val valueNode = composeRule.onNodeWithText(value, useUnmergedTree = true).performScrollTo()
            assertTextFits(valueNode)
            val labelNode = composeRule.onNodeWithText(label, useUnmergedTree = true).performScrollTo()
            assertTextFits(labelNode)
            assertTrue(valueNode.getUnclippedBoundsInRoot().top < labelNode.getUnclippedBoundsInRoot().top)
        }
    }

    @Test
    fun narrowLargeTextCalendarKeepsLeapDaysWeekStartAndScrollAccess() = assertCalendar(light = false)

    @Test
    fun lightNarrowLargeTextCalendarKeepsLeapDaysWeekStartAndScrollAccess() = assertCalendar(light = true)

    @Test
    fun narrowLargeTextRecordsKeepDimensionMaximaUnitsAndNavigation() {
        val unit = mutableStateOf(WeightUnit.KG)
        var selectedExercise: String? = null
        val achievements = listOf(
            record(1, 90.0, 108.0, 540.0, setOf(PersonalRecordDimension.WEIGHT, PersonalRecordDimension.SET_VOLUME)),
            record(2, 100.0, 115.0, 500.0,
                setOf(PersonalRecordDimension.WEIGHT, PersonalRecordDimension.ESTIMATED_ONE_REP_MAX)),
        )
        showNarrow {
            MonthlyPersonalRecords(
                listOf(ExercisePersonalRecordGroup("bench", "Bench press", MuscleGroup.CHEST, achievements)),
                2, unit.value, { selectedExercise = it },
            )
        }

        assertTextFits(composeRule.onNodeWithText("2 new PRs"))
        WeightUnit.entries.forEach { weightUnit ->
            composeRule.runOnIdle { unit.value = weightUnit }
            listOf("Weight" to 100.0, "1RM" to 115.0, "Volume" to 540.0).forEach { (label, kg) ->
                val value = "${kg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}"
                composeRule.onNodeWithContentDescription("$label: $value", useUnmergedTree = true)
                    .performScrollTo().assertIsDisplayed()
                assertTextFits(composeRule.onNodeWithText(value, useUnmergedTree = true))
            }
        }
        composeRule.onNodeWithText("Bench press").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals("bench", selectedExercise) }
    }

    @Test
    fun narrowLargeTextEmptyRecordsKeepRecoveryCopy() {
        showNarrow { MonthlyPersonalRecords(emptyList(), 0, WeightUnit.KG, {}) }
        assertTextFits(composeRule.onNodeWithText("0 new PRs"))
        assertTextFits(composeRule.onNodeWithText("No new personal records this month"))
    }

    @Test
    fun narrowLargeTextMonthNavigationKeepsTitleAndDisabledBounds() {
        var backs = 0
        var nexts = 0
        showNarrow { MonthlyReportAppBar("Monthly report", false, true, { backs++ }, {}, { nexts++ }) }
        assertTextFits(composeRule.onNodeWithText("Monthly report"))
        composeRule.onNodeWithContentDescription("Previous month").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Next month").performClick()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.runOnIdle { assertEquals(1, backs); assertEquals(1, nexts) }
    }

    private fun assertCalendar(light: Boolean) {
        val workoutDays = setOf(4, 29)
        showNarrow(light) {
            MonthlyCalendarHeatmap(ReportMonth(2024, Month.FEBRUARY),
                workoutDays.map { LocalDate(2024, 2, it) }.toSet(), 2, FirstDayOfWeek.SUNDAY)
        }
        val sunday = composeRule.onNodeWithText("Sun").fetchSemanticsNode().boundsInRoot
        val monday = composeRule.onNodeWithText("Mon").fetchSemanticsNode().boundsInRoot
        assertTrue(sunday.left < monday.left)
        val fourth = composeRule.onNodeWithContentDescription("2024-02-04: Workout").fetchSemanticsNode().boundsInRoot
        assertEquals(sunday.center.x, fourth.center.x, 1f)
        (1..29).forEach { day ->
            val status = if (day in workoutDays) "Workout" else "No workout"
            composeRule.onNodeWithContentDescription("${LocalDate(2024, 2, day)}: $status").assertExists()
        }
        assertTextFits(scrollCalendarNodeIntoView(composeRule.onNodeWithText("Sat")))
        scrollCalendarNodeIntoView(composeRule.onNodeWithContentDescription("2024-02-29: Workout"))
        scrollCalendarNodeIntoView(composeRule.onNodeWithContentDescription("2024-02-28: No workout"))
        assertTextFits(composeRule.onNodeWithText("2 training days").performScrollTo())
        assertTextFits(composeRule.onNodeWithText("2-week streak").performScrollTo())
        assertTextFits(scrollCalendarNodeIntoView(composeRule.onNodeWithText("Sat")))
    }

    private fun record(id: Int, weightKg: Double, oneRepMaxKg: Double, volumeKg: Double,
        dimensions: Set<PersonalRecordDimension>) = PersonalRecordAchievement(
        sessionId = "session", exerciseId = "bench", exerciseName = "Bench press", exerciseOrder = 0,
        setId = id, set = RecordedSet(id = id, reps = 5, weightKg = weightKg),
        achievedAt = Instant.parse("2024-02-29T12:00:00Z"), dimensions = dimensions,
        estimatedOneRepMaxKg = oneRepMaxKg, setVolumeKg = volumeKg,
    )

    private fun showNarrow(light: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent {
            BoxWithConstraints {
                val density = with(LocalDensity.current) { maxWidth.toPx() } / 280f
                fixtureDensity = density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                    KineticTheme(if (light) {
                        PaletteTheme.parse(ThemePresets.sources.getValue("GitHub Light")).getOrThrow()
                    } else ThemePresets.default) {
                        Box(Modifier.requiredWidth(280.dp).testTag("monthly-panels-viewport")
                            .verticalScroll(rememberScrollState())) { content() }
                    }
                }
            }
        }
    }

    private fun assertTextFits(node: SemanticsNodeInteraction) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.size)
        val layout = layouts.single()
        val message = "${layout.layoutInput.text.text} must fit at 2×: size=${layout.size}, " +
            "paragraph=${layout.multiParagraph.width}×${layout.multiParagraph.height}, " +
            "constraints=${layout.layoutInput.constraints}"
        assertEquals(message, 2f, layout.layoutInput.density.fontScale, 0f)
        // Text can shrink to intrinsic width while its paragraph retains the available width.
        // Check the rendered lines instead of the paragraph-box didOverflowWidth flag.
        (0 until layout.lineCount).forEach { line ->
            assertTrue("$message, line[$line]=${layout.getLineLeft(line)}..${layout.getLineRight(line)}",
                layout.getLineLeft(line) >= -1f && layout.getLineRight(line) <= layout.size.width + 1f)
            assertFalse(message, layout.isLineEllipsized(line))
        }
        assertTrue(message, layout.multiParagraph.height <= layout.size.height + 1f)
    }

    private fun scrollCalendarNodeIntoView(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        // performScrollTo only scrolls the nearest ancestor: the calendar's horizontal viewport.
        node.performScrollTo()
        val viewport = composeRule.onNodeWithTag("monthly-panels-viewport")
        val targetBounds = node.getUnclippedBoundsInRoot()
        val viewportBounds = viewport.getUnclippedBoundsInRoot()
        val distance = when {
            targetBounds.top < viewportBounds.top -> targetBounds.top - viewportBounds.top
            targetBounds.bottom > viewportBounds.bottom -> targetBounds.bottom - viewportBounds.bottom
            else -> 0.dp
        }
        if (distance != 0.dp) {
            // Unclipped bounds use the node's overridden density; ScrollBy takes pixels.
            val pixels = distance.value * fixtureDensity
            viewport.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pixels) }
        }
        node.assertIsDisplayed()
        val visibleBounds = node.getUnclippedBoundsInRoot()
        val tolerance = (1f / fixtureDensity).dp
        assertTrue("Calendar node must fit vertically: $visibleBounds in $viewportBounds",
            visibleBounds.top >= viewportBounds.top - tolerance &&
                visibleBounds.bottom <= viewportBounds.bottom + tolerance)
        return node
    }
}
