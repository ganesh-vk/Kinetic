package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.markdown.compose.LocalBulletListHandler
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.elements.MarkdownCheckBox
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.BulletHandler
import com.mikepenz.markdown.model.ReferenceLinkHandler
import com.mikepenz.markdown.model.ReferenceLinkHandlerImpl
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.markdownAnimations
import com.mikepenz.markdown.model.markdownDimens
import com.mikepenz.markdown.model.markdownPadding
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

private const val CODE_FENCE = "```"

/** A top-level list item marker at the start of an unindented line. */
private val LIST_ITEM_MARKER = Regex("""^(?:[-*+]|\d{1,9}[.)])(?:\s|$)""")

/** An ATX heading at the start of a block. */
private val HEADING = Regex("""^ {0,3}#{1,6}(?:\s|$)""")
private val BLOCK_SPACING = 6.dp
private val ELEMENT_SPACING = 2.dp
private val LIST_SPACING = 2.dp
private val HEADING_TOP_SPACING = 6.dp
private val CODE_CORNER = 8.dp
private val QUOTE_BAR_WIDTH = 3.dp
private val NESTED_BULLETS = listOf("•", "◦", "▪")

private val assistantComponents = markdownComponents(
    checkbox = { MarkdownCheckBox(it.content, it.node, it.typography.text) },
    table = { AssistantMarkdownTable(it) },
)

/** Nested bullet lists cycle markers so each level reads apart. */
private val nestedBulletHandler = BulletHandler { _, _, _, _, depth -> bulletMarker(depth) }

/** Bullet for a list at [depth], 0 being top level. */
internal fun bulletMarker(depth: Int): String = NESTED_BULLETS[depth.coerceAtLeast(0) % NESTED_BULLETS.size]

/** True when [block] opens with an ATX heading, which gets extra space above it. */
internal fun startsWithHeading(block: String): Boolean = HEADING.containsMatchIn(block)

/**
 * Renders an assistant reply as GitHub-flavoured Markdown, filling the width it is given.
 *
 * The reply is split into top-level blocks so a streaming reply only re-parses and
 * recomposes its last, growing block; finished blocks are skipped. Parsing is synchronous
 * and keyed on the block text, so a streaming reply never shows an empty loading frame
 * between tokens. Text colour follows [LocalContentColor].
 */
@Composable
fun AssistantMarkdown(text: String, modifier: Modifier = Modifier) {
    // Without assertions the parser falls back to plain text instead of throwing on odd partial input.
    val parser = remember { MarkdownParser(GFMFlavourDescriptor(), assertionsEnabled = false) }
    val linkHandler = remember { ReferenceLinkHandlerImpl() }
    val blocks = remember(text) { splitMarkdownBlocks(text) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(BLOCK_SPACING)) {
        CompositionLocalProvider(LocalBulletListHandler provides nestedBulletHandler) {
            blocks.forEachIndexed { index, block ->
                key(index) {
                    val top = if (index > 0 && startsWithHeading(block)) HEADING_TOP_SPACING else 0.dp
                    MarkdownBlock(block = block, parser = parser, linkHandler = linkHandler, modifier = Modifier.padding(top = top))
                }
            }
        }
    }
}

@Composable
private fun MarkdownBlock(block: String, parser: MarkdownParser, linkHandler: ReferenceLinkHandler, modifier: Modifier = Modifier) {
    val state = remember(block) {
        val content = closeOpenCodeFence(block)
        State.Success(
            node = parser.buildMarkdownTreeFromString(content),
            content = content,
            linksLookedUp = true,
            referenceLinkHandler = linkHandler,
        )
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val body = type.bodyLarge
    Markdown(
        state = state,
        colors = markdownColor(
            text = LocalContentColor.current,
            codeBackground = colors.surfaceContainerHighest,
            inlineCodeBackground = colors.surfaceContainerHighest,
            dividerColor = colors.outlineVariant,
            tableBackground = colors.surfaceContainerHigh,
        ),
        typography = markdownTypography(
            h1 = type.titleLarge,
            h2 = type.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp),
            h3 = type.titleMedium,
            h4 = body.copy(fontWeight = FontWeight.SemiBold),
            h5 = type.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            h6 = type.bodyMedium.copy(fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant),
            text = body,
            code = type.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            inlineCode = body.copy(fontFamily = FontFamily.Monospace),
            quote = body.copy(color = colors.onSurfaceVariant),
            paragraph = body,
            ordered = body,
            bullet = body,
            list = body,
            textLink = TextLinkStyles(style = SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline)),
            table = type.bodyMedium,
        ),
        modifier = modifier.fillMaxWidth(),
        padding = markdownPadding(
            block = ELEMENT_SPACING,
            list = LIST_SPACING,
            listItemTop = LIST_SPACING,
            listItemBottom = LIST_SPACING,
        ),
        dimens = markdownDimens(codeBackgroundCornerSize = CODE_CORNER, blockQuoteThickness = QUOTE_BAR_WIDTH),
        components = assistantComponents,
        // Size animations on every streamed token make the list jitter.
        animations = markdownAnimations(animateTextSize = { this }),
    )
}

/**
 * Splits [text] into top-level Markdown blocks that parse the same on their own as they do
 * inside the whole reply.
 *
 * Blocks break only at blank lines outside code fences, and only when the next line starts a
 * new top-level block: an indented line (list item continuation, indented code) or a list item
 * following a block that contains a list stays in the same block, so loose lists keep their
 * numbering. Blank lines between blocks are dropped; a trailing partial block is kept as is.
 */
internal fun splitMarkdownBlocks(text: String): List<String> {
    val splitter = BlockSplitter()
    text.lines().forEach(splitter::accept)
    return splitter.finish()
}

private class BlockSplitter {
    private val blocks = mutableListOf<String>()
    private val current = mutableListOf<String>()
    private var pendingBlankLines = 0
    private var inFence = false
    private var hasListItem = false

    fun accept(line: String) {
        when {
            line.isNotBlank() -> acceptContent(line)
            inFence -> current += line
            current.isNotEmpty() -> pendingBlankLines++
        }
    }

    fun finish(): List<String> {
        flush()
        return blocks
    }

    private fun acceptContent(line: String) {
        if (pendingBlankLines > 0 && startsNewBlock(line)) flush()
        repeat(pendingBlankLines) { current += "" }
        pendingBlankLines = 0
        val isFence = line.trimStart().startsWith(CODE_FENCE)
        if (!inFence && !isFence && LIST_ITEM_MARKER.containsMatchIn(line)) hasListItem = true
        if (isFence) inFence = !inFence
        current += line
    }

    private fun startsNewBlock(line: String): Boolean =
        !line.first().isWhitespace() && !(hasListItem && LIST_ITEM_MARKER.containsMatchIn(line))

    private fun flush() {
        if (current.isNotEmpty()) blocks += current.joinToString("\n")
        current.clear()
        pendingBlankLines = 0
        hasListItem = false
    }
}

/**
 * Closes a code fence left open by a partial (streaming) reply so the parser keeps every
 * received line inside the code block instead of dropping the last one.
 */
internal fun closeOpenCodeFence(text: String): String {
    val fenceCount = text.lineSequence().count { it.trimStart().startsWith(CODE_FENCE) }
    return if (fenceCount % 2 == 0) text else "$text\n$CODE_FENCE"
}
