package app.kinetic.workout.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.presentation.home.ActivityDay
import app.kinetic.workout.ui.components.ActivityHeatmap
import app.kinetic.workout.ui.screens.data.components.MonthlyCalendarHeatmap
import app.kinetic.workout.ui.screens.data.components.DataVisualStyle
import app.kinetic.workout.ui.theme.KineticTheme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.io.File
import kotlin.math.abs

class WorkoutRepairPreviewTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun bothCalendarsShowWorkoutDots() {
        val date = LocalDate(2026, 10, 3)
        val showData = mutableStateOf(false)
        var background = Color.Unspecified
        var primary = Color.Unspecified
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                primary = MaterialTheme.colorScheme.primary
                background = primary.copy(alpha = 0.14f).compositeOver(DataVisualStyle.surface)
                Surface {
                    Column(Modifier.width(360.dp).padding(8.dp).testTag("preview")) {
                        if (showData.value) {
                            Text("Data", style = MaterialTheme.typography.titleMedium)
                            MonthlyCalendarHeatmap(ReportMonth(2026, Month.OCTOBER), setOf(date), 1, FirstDayOfWeek.MONDAY)
                        } else {
                            Text("Home", style = MaterialTheme.typography.titleMedium)
                            ActivityHeatmap(listOf(ActivityDay(date.atStartOfDayIn(TimeZone.currentSystemDefault()), 100.0, 2)),
                                LocalDate(2026, 10, 1), false, false, {})
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithContentDescription("October 3, 2026, 2 workouts").assertIsDisplayed()
        savePreview("home-calendar.png")
        composeRule.runOnIdle { showData.value = true }
        composeRule.onNodeWithContentDescription("2026-10-03: Workout").assertIsDisplayed()
        val pixels = composeRule.onNodeWithContentDescription("2026-10-03: Workout").captureToImage().toPixelMap()
        val outsideDate = pixels[pixels.width / 4, pixels.height / 2]
        assertEquals(background.red, outsideDate.red, 0.04f)
        assertEquals(background.green, outsideDate.green, 0.04f)
        assertEquals(background.blue, outsideDate.blue, 0.04f)
        assertTrue((pixels.height * 0.8f).toInt().until(pixels.height).any { y ->
            val c = pixels[pixels.width / 2, y]
            abs(c.red - primary.red) < 0.04f && abs(c.green - primary.green) < 0.04f && abs(c.blue - primary.blue) < 0.04f
        })
        savePreview("data-calendar.png")
    }

    private fun savePreview(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "kin188-previews").apply { mkdirs() }
        File(directory, name).outputStream().use {
            composeRule.onNodeWithTag("preview").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
