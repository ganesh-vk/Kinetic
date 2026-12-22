package app.kinetic.workout.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Density
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.ui.components.DeleteSheet
import app.kinetic.workout.ui.screens.assistant.ProviderTextField
import app.kinetic.workout.ui.theme.KineticTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class DeleteSheetUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bothButtonsStayReachableAtLargeText() {
        var confirmed = 0
        var dismissed = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KineticTheme(ThemePresets.default) {
                    DeleteSheet("Clear app data?", { confirmed++ }, { dismissed++ }, message = "Long text. ".repeat(80), confirmLabel = "Clear")
                }
            }
        }
        composeRule.onNodeWithText("Clear").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        assertEquals(1 to 1, confirmed to dismissed)
    }

    @Test
    fun typedApiKeyCannotBeCopied() {
        var key by mutableStateOf("sk-secret")
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                Column { ProviderTextField(key, { key = it }, "API key", "", KeyboardType.Password, masked = true) }
            }
        }
        val field = composeRule.onNode(hasSetTextAction())
        field.performClick()
        field.performTextInputSelection(TextRange(0, key.length))
        val config = field.fetchSemanticsNode().config
        assertNull(config.getOrElseNullable(SemanticsActions.CopyText) { null })
        assertNull(config.getOrElseNullable(SemanticsActions.CutText) { null })
    }
}
