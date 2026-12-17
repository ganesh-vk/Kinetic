@file:Suppress("MagicNumber") // Narrow-screen fixtures and screenshot encoding quality.

package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.presentation.data.DataUiState
import app.kinetic.workout.presentation.data.ProgressionMode
import app.kinetic.workout.presentation.data.ExerciseFrequency
import app.kinetic.workout.presentation.data.ExercisePersonalRecordGroup
import app.kinetic.workout.presentation.data.MainMuscleGroupSets
import app.kinetic.workout.presentation.data.MonthlyTrendPoint
import app.kinetic.workout.presentation.data.ProgressionPoint
import app.kinetic.workout.presentation.data.RadarMuscle
import app.kinetic.workout.presentation.data.RadarMuscleDistribution
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.presentation.data.WeeklyVolume
import app.kinetic.workout.presentation.data.calculateMonthlyProgressReport
import app.kinetic.workout.ui.screens.data.DataContent
import app.kinetic.workout.ui.screens.data.MonthlyReportContent
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

internal val dataVerticalList = hasScrollToIndexAction() and
    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

class DataDesignIntegrationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun reportMovesAboveSummaryThenReturnsBelowVolume() {
        val december = ReportMonth(2026, Month.DECEMBER)
        val report = calculateMonthlyProgressReport(december, emptyList(), emptyList(), emptyList(), emptyList(),
            TimeZone.UTC, 3, OneRepMaxFormula.EPLEY).copy(workoutCount = 12, volumeKg = 12400.0, hasAnyData = true)
        val state = mutableStateOf(fixture().copy(today = LocalDate(2027, 1, 5), monthlyReport = report))
        var opens = 0
        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface {
                    Box(Modifier.requiredWidth(320.dp)) {
                        DataContent(state.value, {}, {}, {}, {}, { opens++ }, {}, {})
                    }
                }
            }
        }
        fun top(label: String) = composeRule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.top
        assertTrue(top("December 2026") < top("3-month summary"))
        capture("promoted", true, 1f)
        composeRule.onNodeWithText("Monthly report").performClick()
        composeRule.runOnIdle {
            assertEquals(1, opens)
            state.value = state.value.copy(today = LocalDate(2027, 1, 6))
        }
        composeRule.onNode(dataVerticalList).performScrollToNode(hasText("Monthly report"))
        assertTrue(top("January 2027") > top("Weekly volume"))
        tab("Overview").performClick()
        composeRule.onNodeWithText("3-month summary").assertIsDisplayed()
    }

    @Test
    fun populatedDarkTabsKeepValuesAndNavigation() = assertPopulatedTabs(dark = true, fontScale = 1f)

    @Test
    fun populatedLightTabsKeepValuesAndNavigation() = assertPopulatedTabs(dark = false, fontScale = 1f)

    @Test
    fun populatedLargeTextTabsKeepValuesAndNavigation() = assertPopulatedTabs(dark = true, fontScale = 2f)

    @Test
    fun populatedMonthlyReportKeepsEverySectionAndRecordNavigation() {
        val month = ReportMonth(2026, Month.SEPTEMBER)
        val report = calculateMonthlyProgressReport(month, emptyList(), emptyList(), emptyList(), emptyList(),
            TimeZone.UTC, 3, OneRepMaxFormula.EPLEY).copy(
            workoutCount = 12, trainingDays = 12, totalSets = 144, volumeKg = 12400.0,
            durationSeconds = 21600, hasAnyData = true, personalRecordCount = 2, streakWeeks = 3,
            workoutDates = setOf(3, 7, 12, 15, 18, 21, 26, 29).map { LocalDate(2026, 9, it) }.toSet(),
            rolling12Months = Month.entries.take(9).mapIndexed { index, entry ->
                MonthlyTrendPoint(ReportMonth(2026, entry), entry.name.take(1), index + 4,
                    21600, 12400.0, 144, entry == Month.SEPTEMBER)
            },
            radarMuscles = RadarMuscle.entries.mapIndexed { index, muscle ->
                RadarMuscleDistribution(muscle, 12.0 + index * 4, 8.0 + index * 2)
            },
            mainMuscleGroups = listOf(MainMuscleGroupSets(MuscleGroup.CHEST, "Chest", 32.0)),
            exercisePRGroups = listOf(ExercisePersonalRecordGroup("bench", "Bench press", MuscleGroup.CHEST,
                emptyList())),
        )
        var selected: String? = null
        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface {
                    MonthlyReportContent(DataUiState(isLoading = false, monthlyReport = report),
                        { selected = it }, Modifier.requiredWidth(320.dp).fillMaxSize())
                }
            }
        }
        capture("monthly-trend", dark = true, fontScale = 1f)
        listOf("Summary", "Personal records", "Workout days", "Muscle distribution").forEachIndexed { index, title ->
            composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(index + 1)
            composeRule.onNodeWithText(title).assertIsDisplayed()
            capture("monthly-${title.lowercase().replace(' ', '-')}", dark = true, fontScale = 1f)
        }
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Bench press"))
        composeRule.onNodeWithText("Bench press").performClick()
        composeRule.runOnIdle { assertEquals("bench", selected) }
    }

    private fun assertPopulatedTabs(dark: Boolean, fontScale: Float) {
        val state = mutableStateOf(fixture())
        var settings = 0
        var reports = 0
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    Surface {
                        Box(Modifier.requiredWidth(320.dp)) {
                            DataContent(state.value, { state.value = state.value.copy(analyticsRange = it) },
                                { state.value = state.value.copy(progressionMode = ProgressionMode.VOLUME) }, {}, {},
                                { reports++ }, { settings++ }, {})
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithContentDescription("Volume: 300 KG").assertIsDisplayed()
        capture("overview", dark, fontScale)
        composeRule.onNode(dataVerticalList).performScrollToNode(hasText("Monthly report"))
        composeRule.onNodeWithText("Monthly report").performClick()

        tab("Progression").performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithContentDescription("Select progression: Bench press").assertIsDisplayed()
        if (fontScale == 1f) {
            val chart = composeRule.onNodeWithContentDescription("2026-09-14: 100.0 KG, 2026-09-21: 200.0 KG")
                .assertIsDisplayed().fetchSemanticsNode()
            assertEquals("The whole plot must fit a 320dp phone", chart.size.width.toFloat(),
                chart.boundsInRoot.width, 1f)
        }
        capture("progression", dark, fontScale)

        tab("Consistency").performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithText("3 / 3 workouts").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("3 of 3 workouts").assertIsDisplayed()
        composeRule.onNodeWithText("Weekly goal").performClick()
        capture("consistency", dark, fontScale)
        composeRule.runOnIdle {
            assertEquals(1, settings)
            assertEquals(1, reports)
        }
    }

    private fun capture(section: String, dark: Boolean, fontScale: Float) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "kin228-$section-${if (dark) "dark" else "light"}-$fontScale.png"
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?.let { File(it).apply { mkdirs() } } ?: context.cacheDir
        File(directory, name).outputStream().use { output ->
            composeRule.onRoot().captureToImage().asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)
        }
    }

    private fun tab(label: String) = composeRule.onNode(hasText(label) and
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    private fun fixture(): DataUiState {
        val older = Instant.parse("2026-09-14T12:00:00Z")
        val newer = Instant.parse("2026-09-21T12:00:00Z")
        val weeks = listOf(WeeklyVolume(older, 100.0, 2, 8), WeeklyVolume(newer, 200.0, 3, 12))
        return DataUiState(
            today = LocalDate(2026, 9, 21),
            isLoading = false,
            weeklyVolumeHistory = weeks,
            consistencyHistory = weeks,
            selectedProgressionExerciseId = "bench",
            exerciseFrequency = listOf(ExerciseFrequency("bench", "Bench press", 5, newer)),
            progressionData = listOf(ProgressionPoint(older, 100.0, "Sep 14"),
                ProgressionPoint(newer, 200.0, "Sep 21")),
        )
    }
}
