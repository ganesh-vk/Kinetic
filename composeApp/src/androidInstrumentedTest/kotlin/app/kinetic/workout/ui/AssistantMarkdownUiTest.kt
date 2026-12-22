package app.kinetic.workout.ui

import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.ui.screens.assistant.AssistantMarkdown
import app.kinetic.workout.ui.theme.KineticTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AssistantMarkdownUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val opened = mutableListOf<String>()
    private var copied: String? = null

    private fun show(markdown: String, fontScale: Float = 2f) {
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
                error("No app can open this")
            }
        }
        val clipboard = object : ClipboardManager {
            override fun setText(annotatedString: AnnotatedString) {
                copied = annotatedString.text
            }

            override fun getText(): AnnotatedString? = null
        }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalUriHandler provides uriHandler,
                LocalClipboardManager provides clipboard,
            ) {
                KineticTheme(ThemePresets.default) {
                    SelectionContainer {
                        AssistantMarkdown(markdown, Modifier.testTag("reply").requiredWidth(320.dp).verticalScroll(rememberScrollState()))
                    }
                }
            }
        }
    }

    private fun assertInsideReply(text: String) {
        val reply = composeRule.onNodeWithTag("reply").getUnclippedBoundsInRoot()
        val bounds = composeRule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$text overflows", bounds.left >= reply.left && bounds.right <= reply.right + 1.dp)
    }

    @Test
    fun narrowTableFillsTheWidthAndReadsCellsWithHeaders() {
        show("| Lift | Sets |\n|---|---|\n| Squat | 3 |", fontScale = 1f)

        composeRule.onNodeWithContentDescription("Lift: Squat, Sets: 3").assertIsDisplayed().assertWidthIsAtLeast(318.dp)
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).assertCountEquals(1)
        assertInsideReply("3")
    }

    @Test
    fun wideTableScrollsAtLargeFonts() {
        show("| Exercise | Sets | Reps | Weight | Notes |\n|---|---|---|---|---|\n| Bench press | 3 | 8 | 80 kg | Paused |")

        composeRule.onNodeWithText("Paused", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun codeCopiesItsExactTextFromALargeEnoughTarget() {
        show("```kotlin\nval a = 1\n  // " + "long ".repeat(40) + "\n```")

        composeRule.onNodeWithContentDescription("Copy code").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()

        assertEquals("val a = 1\n  // " + "long ".repeat(40), copied)
        composeRule.onNodeWithContentDescription("Copied").assertIsDisplayed()
    }

    @Test
    fun headingsAreExposedAndLongWordsStayInside() {
        val word = "x".repeat(200)
        show("## Plan\n\n10. $word")

        composeRule.onNodeWithText("Plan").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onAllNodesWithText("10.").assertCountEquals(1)
        assertInsideReply(word)
    }

    @Test
    fun failingToOpenALinkDoesNotCrash() {
        show("[Guide](https://example.com)")

        composeRule.onNodeWithText("Guide").performTouchInput { click(Offset(height / 2f, height / 2f)) }

        composeRule.runOnIdle { assertEquals(listOf("https://example.com"), opened) }
    }
}
