package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Check_box
import com.composables.icons.materialsymbols.outlined.Check_box_outline_blank

private const val SECTION_LEVEL = 2
private const val SUBSECTION_LEVEL = 3

/** List levels past this one stop indenting, so deep lists stay readable on a narrow screen. */
private const val MAX_INDENTED_DEPTH = 4
private const val MIN_NUMBER_DIGITS = 2

private val PARAGRAPH_GAP = 12.dp
private val SECTION_GAP = 24.dp
private val SUBSECTION_GAP = 18.dp
private val HEADING_CONTENT_GAP = 6.dp
private val RULE_GAP = 20.dp
private val LEAD_IN_GAP = 8.dp
private val ITEM_GAP = 6.dp
private val LOOSE_ITEM_GAP = 12.dp

private val BULLET_COLUMN = 18.dp
private val DEEP_BULLET_COLUMN = 12.dp
private val DIGIT_WIDTH = 10.dp
private val NUMBER_PADDING = 10.dp
private val TASK_ICON = 20.dp
private val TASK_COLUMN = 28.dp
private val QUOTE_BAR = 3.dp
private val QUOTE_INSET = 14.dp

private val CODE_INSET = 3.dp
private val CODE_CORNER = 4.dp
private const val CODE_ASCENT = 0.95f
private const val CODE_DESCENT = 0.3f

private val BULLETS = listOf("•", "◦", "▪")

/** Bullet for a list at [depth], 0 being top level. */
internal fun bulletMarker(depth: Int): String = BULLETS[depth.coerceAtLeast(0) % BULLETS.size]

/**
 * Renders an assistant reply as GitHub-flavoured Markdown, filling the width it is given.
 *
 * Pass [streaming] while [text] is still growing, so syntax that has only partly arrived is closed
 * or held back instead of showing as raw symbols. Only the last, growing block is parsed and
 * recomposed as text arrives. Parsing is synchronous, so there is never an empty loading frame.
 * Text colour follows [LocalContentColor].
 */
@Composable
fun AssistantMarkdown(text: String, modifier: Modifier = Modifier, streaming: Boolean = false) {
    val uriHandler = LocalUriHandler.current
    val linkColor = MaterialTheme.colorScheme.primary
    val document = remember(uriHandler, linkColor) {
        val links = MarkdownLinks(
            styles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
            // Opening throws when no installed app can handle the address.
            listener = LinkInteractionListener { link -> (link as? LinkAnnotation.Url)?.let { runCatching { uriHandler.openUri(it.url) } } },
        )
        MarkdownDocument(MarkdownBlockParser(links))
    }
    val blocks = remember(document, text, streaming) { document.update(text, streaming) }
    Column(modifier = modifier.fillMaxWidth()) {
        var previous: MarkdownNode? = null
        blocks.forEachIndexed { index, block ->
            if (block.nodes.isNotEmpty()) {
                key(index) { MarkdownBlockContent(block, topGap = gapBetween(previous, block.nodes.first())) }
                previous = block.nodes.last()
            }
        }
    }
}

@Composable
private fun MarkdownBlockContent(block: MarkdownBlock, topGap: Dp) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = topGap)) { MarkdownNodes(block.nodes, depth = 0) }
}

/** Space above [next]: headings open a section and sit close to what they introduce. */
internal fun gapBetween(previous: MarkdownNode?, next: MarkdownNode, tight: Boolean = false): Dp = when {
    previous == null -> 0.dp
    previous is MarkdownNode.Heading -> HEADING_CONTENT_GAP
    next is MarkdownNode.Heading -> if (next.level <= SECTION_LEVEL) SECTION_GAP else SUBSECTION_GAP
    previous is MarkdownNode.Rule || next is MarkdownNode.Rule -> RULE_GAP
    tight -> ITEM_GAP
    previous is MarkdownNode.Paragraph && next is MarkdownNode.Items -> LEAD_IN_GAP
    else -> PARAGRAPH_GAP
}

@Composable
private fun MarkdownNodes(nodes: List<MarkdownNode>, depth: Int, tight: Boolean = false) {
    nodes.forEachIndexed { index, node ->
        MarkdownNodeContent(node, depth, topGap = gapBetween(nodes.getOrNull(index - 1), node, tight))
    }
}

@Composable
private fun MarkdownNodeContent(node: MarkdownNode, depth: Int, topGap: Dp) {
    val modifier = Modifier.padding(top = topGap)
    when (node) {
        is MarkdownNode.Paragraph -> MarkdownText(node.text, MaterialTheme.typography.bodyLarge, modifier.fillMaxWidth())
        is MarkdownNode.Heading -> MarkdownText(node.text, headingStyle(node.level), modifier.fillMaxWidth().semantics { heading() })
        is MarkdownNode.Items -> MarkdownItems(node, depth, modifier)
        is MarkdownNode.Quote -> MarkdownQuote(node, depth, modifier)
        is MarkdownNode.Code -> AssistantMarkdownCode(node, modifier)
        is MarkdownNode.Table -> AssistantMarkdownTable(node, modifier)
        MarkdownNode.Rule -> HorizontalDivider(modifier = modifier, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun headingStyle(level: Int): TextStyle = when {
    level <= SECTION_LEVEL -> MaterialTheme.typography.titleLarge
    level == SUBSECTION_LEVEL -> MaterialTheme.typography.titleMedium
    else -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)
}

@Composable
private fun MarkdownQuote(quote: MarkdownNode.Quote, depth: Int, modifier: Modifier) {
    val barColor = MaterialTheme.colorScheme.outlineVariant
    val bar = Modifier.drawBehind {
        val width = QUOTE_BAR.toPx()
        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
        drawRoundRect(barColor, topLeft = Offset(left, 0f), size = Size(width, size.height), cornerRadius = CornerRadius(width / 2))
    }
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
        Column(modifier = modifier.fillMaxWidth().then(bar).padding(start = QUOTE_INSET)) { MarkdownNodes(quote.children, depth) }
    }
}

@Composable
private fun MarkdownItems(list: MarkdownNode.Items, depth: Int, modifier: Modifier) {
    val digits = maxOf(MIN_NUMBER_DIGITS, (list.items.lastOrNull()?.number?.length ?: 0) - 1)
    // Digits grow with the font size; every item reserves the same column so wrapped lines align.
    val fontScale = LocalDensity.current.fontScale
    val markerWidth = when {
        list.ordered -> (DIGIT_WIDTH * digits + NUMBER_PADDING) * fontScale
        depth >= MAX_INDENTED_DEPTH -> DEEP_BULLET_COLUMN
        else -> BULLET_COLUMN
    }
    Column(modifier = modifier.fillMaxWidth()) {
        list.items.forEachIndexed { index, item ->
            val gap = if (index == 0) 0.dp else if (list.loose) LOOSE_ITEM_GAP else ITEM_GAP
            MarkdownItem(item, depth, markerWidth, topGap = gap, tight = !list.loose)
        }
    }
}

@Composable
private fun MarkdownItem(item: MarkdownNode.Item, depth: Int, markerWidth: Dp, topGap: Dp, tight: Boolean) {
    val style = MaterialTheme.typography.bodyLarge
    val markerColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = Modifier.fillMaxWidth().padding(top = topGap)) {
        when {
            item.checked != null -> {
                val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
                Box(modifier = Modifier.width(TASK_COLUMN).height(lineHeight), contentAlignment = Alignment.CenterStart) {
                    Icon(
                        if (item.checked) MaterialSymbols.Outlined.Check_box else MaterialSymbols.Outlined.Check_box_outline_blank,
                        contentDescription = if (item.checked) "Done" else "Not done",
                        tint = if (item.checked) MaterialTheme.colorScheme.primary else markerColor,
                        modifier = Modifier.size(TASK_ICON),
                    )
                }
            }
            item.number != null -> Text(
                text = item.number,
                style = style.copy(fontFeatureSettings = "tnum"),
                color = markerColor,
                softWrap = false,
                modifier = Modifier.width(markerWidth),
            )
            else -> Text(
                text = bulletMarker(depth),
                style = style,
                color = markerColor,
                softWrap = false,
                // The bullet is decoration; screen readers read the item itself.
                modifier = Modifier.width(markerWidth).clearAndSetSemantics {},
            )
        }
        Column(modifier = Modifier.weight(1f)) { MarkdownNodes(item.children, depth + 1, tight) }
    }
}

/** Text with a rounded background behind inline code, which wraps with the line and is not part of copied text. */
@Composable
internal fun MarkdownText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    textAlign: TextAlign = TextAlign.Unspecified,
) {
    val hasCode = remember(text) { text.hasStringAnnotations(INLINE_CODE_TAG, 0, text.length) }
    if (!hasCode) {
        Text(text = text, modifier = modifier, style = style, color = color, textAlign = textAlign)
        return
    }
    val codeColor = MaterialTheme.colorScheme.surfaceContainerHighest
    // Read only while drawing, so a new layout never recomposes the text.
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        modifier = modifier.drawBehind { layout?.let { drawInlineCode(it, codeColor) } },
        style = style,
        color = color,
        textAlign = textAlign,
        onTextLayout = { layout = it },
    )
}

private fun DrawScope.drawInlineCode(layout: TextLayoutResult, color: Color) {
    val text = layout.layoutInput.text
    val fontSize = layout.layoutInput.style.fontSize.toPx()
    val inset = CODE_INSET.toPx()
    text.getStringAnnotations(INLINE_CODE_TAG, 0, text.length).filter { it.end > it.start }.forEach { span ->
        for (line in layout.getLineForOffset(span.start)..layout.getLineForOffset(span.end - 1)) {
            val start = maxOf(span.start, layout.getLineStart(line))
            val end = minOf(span.end, layout.getLineEnd(line, visibleEnd = true))
            if (start >= end) continue
            val first = layout.getBoundingBox(start)
            val last = layout.getBoundingBox(end - 1)
            val left = minOf(first.left, last.left) - inset
            val top = layout.getLineBaseline(line) - fontSize * CODE_ASCENT
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(maxOf(first.right, last.right) + inset - left, fontSize * (CODE_ASCENT + CODE_DESCENT)),
                cornerRadius = CornerRadius(CODE_CORNER.toPx()),
            )
        }
    }
}
