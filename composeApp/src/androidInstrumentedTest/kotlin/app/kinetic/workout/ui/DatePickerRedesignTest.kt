package app.kinetic.workout.ui

import android.content.res.Configuration
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.ui.components.ScrollableDatePickerDialog
import app.kinetic.workout.ui.theme.KineticTheme
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DatePickerRedesignTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var highlightColor = Color.Unspecified
    private var originalFontScale: Float? = null

    @After
    fun restoreFontScale() {
        originalFontScale?.let { updateActivityFontScale(it) }
    }

    @Test
    fun septemberAndYearRemainReadableAndSelectableOnShortPhoneAtDoubleFontScale() {
        var savedDate: LocalDate? = null
        showShortPhonePicker(LocalDate(2024, 9, 15), fontScale = 2f) { savedDate = it }

        val month = composeRule.onNode(hasContentDescription("September") and radioButton())
        assertLabelFits("Sep", expectedFontScale = 2f)
        assertCenteredSelection(month)
        assertCenteredSelection(composeRule.onNode(hasText("15") and radioButton()))
        assertCenteredSelection(composeRule.onNode(hasText("2024") and radioButton()))
        assertLabelFits("2024", expectedFontScale = 2f)

        selectYear(2023)
        assertCenteredSelection(composeRule.onNode(hasText("2023") and radioButton()))
        assertLabelFits("2023", expectedFontScale = 2f)
        month.assertIsSelected()
        composeRule.onNodeWithText("Done").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(LocalDate(2023, 9, 15), savedDate) }
    }

    @Test
    fun changingYearStillClampsLeapDayInCompactViewport() {
        var savedDate: LocalDate? = null
        showShortPhonePicker(LocalDate(2024, 2, 29), fontScale = 2f) { savedDate = it }

        assertLabelFits("29", expectedFontScale = 2f)
        assertCenteredSelection(composeRule.onNode(hasText("29") and radioButton()))
        composeRule.onNodeWithTag("date-picker-year-wheel").performTouchInput {
            swipeUp(startY = height * 0.9f, endY = height * 0.1f, durationMillis = 1_000)
        }
        assertCenteredSelection(composeRule.onNode(hasText("2023") and radioButton()))
        assertLabelFits("2023", expectedFontScale = 2f)
        assertLabelFits("28", expectedFontScale = 2f)
        assertCenteredSelection(composeRule.onNode(hasText("28") and radioButton()))
        composeRule.onNodeWithText("Done").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(LocalDate(2023, 2, 28), savedDate) }
    }

    @Test
    fun fullMonthNameIsRetainedWhenItFits() {
        showShortPhonePicker(LocalDate(2024, 9, 15), fontScale = 1f) {}

        assertCenteredSelection(composeRule.onNode(hasText("September") and radioButton()))
        assertLabelFits("September", expectedFontScale = 1f)
        composeRule.onNodeWithText("Sep").assertDoesNotExist()
    }

    private fun showShortPhonePicker(initialDate: LocalDate, fontScale: Float, onDateSelected: (LocalDate) -> Unit) {
        originalFontScale = composeRule.activity.resources.configuration.fontScale
        updateActivityFontScale(fontScale)
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                highlightColor = MaterialTheme.colorScheme.primaryContainer
                ScrollableDatePickerDialog(
                    initialDate = initialDate,
                    onDismiss = {},
                    onDateSelected = onDateSelected,
                    // A 360 x 480dp phone leaves this dialog viewport after 24dp margins.
                    modifier = Modifier.requiredWidth(312.dp).heightIn(max = 432.dp),
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun updateActivityFontScale(fontScale: Float) {
        composeRule.runOnUiThread {
            val resources = composeRule.activity.resources
            // Dialogs create their own AndroidComposeView; an outer LocalDensity override is insufficient.
            val configuration = Configuration(resources.configuration).apply { this.fontScale = fontScale }
            resources.updateConfiguration(configuration, resources.displayMetrics)
        }
    }

    private fun selectYear(year: Int) {
        composeRule.onNodeWithTag("date-picker-year-wheel")
            .performScrollToNode(hasText(year.toString()))
        composeRule.onNode(hasText(year.toString()) and radioButton()).assertIsDisplayed().performClick().assertIsSelected()
    }

    private fun assertCenteredSelection(node: SemanticsNodeInteraction) {
        node.assertIsSelected().assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        // Compose UI test cannot capture dialog windows below API 28.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val pixels = node.captureToImage().toPixelMap()
        val actual = pixels[3, pixels.height / 2]
        assertEquals("Selected row must coincide with the centre highlight", highlightColor.red, actual.red, 0.02f)
        assertEquals(highlightColor.green, actual.green, 0.02f)
        assertEquals(highlightColor.blue, actual.blue, 0.02f)
    }

    private fun assertLabelFits(label: String, expectedFontScale: Float) {
        val results = mutableListOf<TextLayoutResult>()
        val matcher = if (label == "Sep") hasText("Sep") or hasText("September") else hasText(label)
        composeRule.onNode(matcher, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertTrue("Expected rendered text for $label", results.isNotEmpty())
        val result = results.single()
        val diagnostic = "$label: size=${result.size}, paragraph=${result.multiParagraph.width}x${result.multiParagraph.height}, " +
            "constraints=${result.layoutInput.constraints}, density=${result.layoutInput.density}, " +
            "style=${result.layoutInput.style}, overflowWidth=${result.didOverflowWidth}, " +
            "overflowHeight=${result.didOverflowHeight}, exceededLines=${result.multiParagraph.didExceedMaxLines}"
        assertEquals("Rendered font scale must match the fixture. $diagnostic",
            expectedFontScale, result.layoutInput.density.fontScale, 0f)
        assertEquals("Rendered label must match the available width. $diagnostic", label, result.layoutInput.text.text)
        assertFalse("$label must not clip. $diagnostic", result.hasVisualOverflow)
    }

    private fun radioButton() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
}
