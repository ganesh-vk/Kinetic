@file:Suppress("MagicNumber") // Narrow/large-text fixtures.

package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.visual.ChartPoint
import app.kinetic.workout.assistant.visual.ColorRole
import app.kinetic.workout.assistant.visual.DrawnShape
import app.kinetic.workout.assistant.visual.ParagraphStyle
import app.kinetic.workout.assistant.visual.RecordItem
import app.kinetic.workout.assistant.visual.ShapeKind
import app.kinetic.workout.assistant.visual.TemplateLine
import app.kinetic.workout.assistant.visual.Visual
import app.kinetic.workout.assistant.visual.VisualAction
import app.kinetic.workout.assistant.visual.VisualBlock
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.stats.RadarMuscle
import app.kinetic.workout.ui.screens.assistant.visual.VisualCard
import app.kinetic.workout.ui.screens.assistant.visual.VisualHandlers
import app.kinetic.workout.ui.theme.KineticTheme
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AssistantVisualUiTest {
    @get:Rule val composeRule = createComposeRule()

    private val points = listOf(ChartPoint("1 Jan", 80.0, "1 Jan 2026"), ChartPoint("8 Jan", 85.0, "8 Jan 2026"), ChartPoint("15 Jan", 82.5, "15 Jan 2026"))

    private val everyBlock = Visual(
        "Everything",
        listOf(
            listOf(VisualBlock.Paragraph("Heading", ParagraphStyle.Heading)),
            listOf(VisualBlock.Stat("Best", "120 kg", "+5 kg"), VisualBlock.Stat("Sessions", "14"), VisualBlock.Progress("Goal", 0.6f, "60%")),
            listOf(VisualBlock.OneRepMax(100.0, 5, WeightUnit.KG, OneRepMaxFormula.EPLEY)),
            listOf(VisualBlock.Plates(100.0, 20.0, listOf(20.0, 10.0, 5.0), WeightUnit.KG)),
            listOf(VisualBlock.Chart("Top set", points, "kg")),
            listOf(VisualBlock.Chart("Bodyweight", points, "kg", zoomed = true)),
            listOf(VisualBlock.Chart("Wave", points, "%", bars = true, example = true)),
            listOf(VisualBlock.Chart("Single", points.take(1), "kg", bars = true)),
            listOf(VisualBlock.Muscles("Push muscles", mapOf(MuscleGroup.CHEST to 6.0, MuscleGroup.TRICEPS to 3.0))),
            listOf(VisualBlock.Balance("Last 3 months", mapOf(RadarMuscle.CHEST to 10.0, RadarMuscle.LEGS to 4.0))),
            listOf(VisualBlock.Calendar(2026, 6, setOf(1, 10), FirstDayOfWeek.MONDAY)),
            listOf(
                VisualBlock.Records(
                    WeightUnit.KG,
                    listOf(RecordItem("bench", "Bench press", PersonalRecordDimension.WEIGHT, 100.0, 5, Instant.parse("2026-06-01T10:00:00Z"), 116.7, 500.0)),
                ),
            ),
            listOf(VisualBlock.Template("t1", "Push", listOf(TemplateLine("Incline dumbbell bench press", "3 × 10")))),
            listOf(VisualBlock.Routine("r1", "Strength", listOf("Push", "Pull"))),
            listOf(
                VisualBlock.Drawing(
                    "Bar path of a squat",
                    200f,
                    listOf(
                        DrawnShape(ShapeKind.Line, listOf(10f, 10f, 60f, 60f), stroke = ColorRole.Muted, dashed = true),
                        DrawnShape(ShapeKind.Arrow, listOf(60f, 20f, 60f, 20f), stroke = ColorRole.Primary),
                        DrawnShape(ShapeKind.Rect, listOf(100f, 20f, 40f, 30f), fill = ColorRole.Surface),
                        DrawnShape(ShapeKind.Circle, listOf(200f, 40f, 20f), fill = ColorRole.Success, opacity = 0.5f),
                        DrawnShape(ShapeKind.Arc, listOf(260f, 40f, 20f, 0f, 90f), stroke = ColorRole.Warning),
                        DrawnShape(ShapeKind.Path, path = "M 10.0 150.0 C 60.0 100.0 120.0 190.0 200.0 150.0", stroke = ColorRole.Tertiary),
                        DrawnShape(ShapeKind.Text, listOf(319f, 190f), text = "Mid-foot", textSize = 32f),
                    ),
                ),
            ),
            listOf(VisualBlock.Button("Start Push", VisualAction.StartTemplate("t1"))),
            listOf(VisualBlock.Button("Plan next week", VisualAction.Send("Plan"))),
        ),
    )

    @Test
    fun everyBlockRendersAtNarrowWidthAndLargeText() {
        val fontScale = mutableStateOf(1f)
        val theme = mutableStateOf(ThemePresets.default)
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale.value)) {
                KineticTheme(theme.value) {
                    Box(Modifier.requiredWidth(288.dp)) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            VisualCard(everyBlock, canSend = false, handlers = VisualHandlers({ null }, {}), modifier = Modifier.testTag("card"))
                        }
                    }
                }
            }
        }
        listOf(1f, 2f).forEach { scale ->
            listOf("Dracula", "GitHub Light").mapNotNull { ThemePresets.sources[it] }.forEach { source ->
                composeRule.runOnIdle {
                    fontScale.value = scale
                    theme.value = PaletteTheme.parse(source).getOrThrow()
                }
                composeRule.onNodeWithTag("card").assertWidthIsEqualTo(288.dp)
                listOf("Heading", "Best", "Example", "Strength", "Bench press").forEach {
                    composeRule.onNodeWithText(it, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
                }
                composeRule.onNodeWithContentDescription("Bar path of a squat").performScrollTo().assertIsDisplayed()
                // The chart sits in its own sideways scroller at large text, so scroll the page to its label instead.
                composeRule.onNodeWithText("Top set", substring = true, useUnmergedTree = true).performScrollTo()
                composeRule.onNodeWithContentDescription("Top set. 3 points", substring = true).assertExists()
                composeRule.onNodeWithContentDescription("Push muscles: Chest 6 sets", substring = true).performScrollTo().assertIsDisplayed()
                composeRule.onNode(hasText("Start Push") and hasClickAction()).performScrollTo().assertHeightIsAtLeast(48.dp)
                composeRule.onNode(hasText("Plan next week") and hasClickAction()).performScrollTo().assertIsNotEnabled()
            }
        }
    }

    @Test
    fun buttonsRunTheirActionAndSayWhyNothingHappened() {
        val actions = mutableListOf<VisualAction>()
        val visual = Visual("Next", listOf(listOf(VisualBlock.Button("Open Push", VisualAction.OpenTemplate("t1")))))
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                VisualCard(visual, canSend = true, handlers = VisualHandlers({ actions += it; "This template no longer exists." }, {}))
            }
        }

        composeRule.onNode(hasText("Open Push") and hasClickAction()).performClick()

        composeRule.onNodeWithText("This template no longer exists.").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(listOf<VisualAction>(VisualAction.OpenTemplate("t1")), actions) }
    }
}
