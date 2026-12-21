package app.kinetic.workout.ui.screens.assistant

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import org.intellij.markdown.parser.LinkMap

internal enum class ColumnAlignment { Start, Center, End }

/** One rendered element of a reply. Compared by value so unchanged elements skip recomposition. */
@Immutable
internal sealed interface MarkdownNode {
    data class Paragraph(val text: AnnotatedString) : MarkdownNode
    data class Heading(val level: Int, val text: AnnotatedString) : MarkdownNode
    data class Items(val items: List<Item>, val ordered: Boolean, val loose: Boolean) : MarkdownNode
    data class Quote(val children: List<MarkdownNode>) : MarkdownNode
    data class Code(val text: String, val language: String?) : MarkdownNode
    data class Table(val alignments: List<ColumnAlignment>, val header: List<AnnotatedString>, val rows: List<List<AnnotatedString>>) : MarkdownNode
    data object Rule : MarkdownNode

    /** A list item; [number] is null for bullets and [checked] is null unless it is a task. */
    @Immutable
    data class Item(val number: String?, val checked: Boolean?, val children: List<MarkdownNode>)
}

/** A parsed top-level block. [links] holds every reference label it uses and the address it resolved to. */
@Immutable
internal class MarkdownBlock(
    val source: String,
    val nodes: List<MarkdownNode>,
    val definitions: Map<String, String>,
    val links: Map<String, String?>,
)

internal fun normaliseLabel(label: String): String = LinkMap.normalizeLabel(label.trim()).toString()

/**
 * A reply as parsed blocks, updated as its text grows. Blocks that can no longer change are neither
 * scanned nor parsed again and keep their identity, so a streaming reply only redraws its end.
 */
internal class MarkdownDocument(private val parser: MarkdownBlockParser) {
    private var source = ""
    private var blocks = emptyList<MarkdownBlock>()

    /** Blocks before this one are final for any text that extends [source]; it starts at [settledEnd]. */
    private var settledCount = 0
    private var settledEnd = 0

    fun update(text: String, streaming: Boolean): List<MarkdownBlock> {
        val updated = if ('\r' in text) text.replace("\r\n", "\n").replace('\r', '\n') else text
        if (!updated.regionMatches(0, source, 0, settledEnd)) {
            settledCount = 0
            settledEnd = 0
        }
        val previous = blocks
        val ranges = markdownBlockRanges(updated, from = settledEnd)
        val result = previous.take(settledCount).toMutableList()
        ranges.forEachIndexed { index, range ->
            val prepared = if (streaming && index == ranges.lastIndex) {
                // The splitter drops the line break that tells a finished last line from a growing one.
                val lineBreak = if (updated.indexOf('\n', range.last) >= 0) "\n" else ""
                completeStreamingBlock(replaceMath(updated.substring(range) + lineBreak, streaming = true))
            } else {
                replaceMath(updated.substring(range))
            }
            result += previous.getOrNull(result.size)?.takeIf { it.source == prepared } ?: parse(prepared, result)
        }
        resolveLateDefinitions(result)
        settle(updated, ranges)
        source = updated
        blocks = result
        return result
    }

    private fun parse(prepared: String, before: List<MarkdownBlock>): MarkdownBlock = parser.parse(
        source = prepared,
        definitions = definitionsOf(before),
        referenced = labelsUsedBy(before),
    )

    private fun labelsUsedBy(blocks: List<MarkdownBlock>): Set<String> = blocks.flatMapTo(mutableSetOf()) { it.links.keys }

    private fun definitionsOf(blocks: List<MarkdownBlock>): Map<String, String> {
        val definitions = mutableMapOf<String, String>()
        blocks.forEach { block -> block.definitions.forEach { (label, url) -> definitions.getOrPut(label) { url } } }
        return definitions
    }

    /** Links are usually defined at the end of a reply, after the blocks that use them. */
    private fun resolveLateDefinitions(result: MutableList<MarkdownBlock>) {
        val definitions = definitionsOf(result)
        result.forEachIndexed { index, block ->
            if (block.links.any { (label, url) -> definitions[label] != url }) {
                result[index] = parser.parse(block.source, definitions, referenced = labelsUsedBy(result.take(index)))
            }
        }
    }

    private fun settle(text: String, ranges: List<IntRange>) {
        // Whether a line starts a new block is only certain once the whole line is known.
        val lastStartsForSure = ranges.isNotEmpty() && text.indexOf('\n', ranges.last().first) >= 0
        val index = if (lastStartsForSure) ranges.lastIndex else ranges.lastIndex - 1
        if (index >= 0) {
            settledCount += index
            settledEnd = ranges[index].first
        }
    }
}
